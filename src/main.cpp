#include <Arduino.h>
#include <Wire.h>
#include <Adafruit_ADXL345_U.h>
#include <Adafruit_SHT31.h>
#include <driver/i2s.h>
#include <Preferences.h>
#include <cmath>
#include <cstddef>
#include <cstring>

#include "board_config.h"
#include "telemetry.h"
#include "audio_streamer.h"

namespace {

constexpr uint8_t SHT31_BROOD_ADDRESS = 0x45;  // Bus 0: detectado físicamente en 0x45 (ADR a VDD).
constexpr uint8_t SHT31_UPPER_ADDRESS = 0x44;  // Segundo bus: misma dirección.
constexpr uint8_t ADXL345_ADDRESS = 0x53;
constexpr i2s_port_t I2S_PORT = I2S_NUM_0;
constexpr size_t AUDIO_SAMPLES = 512;

Adafruit_SHT31 sht31Brood = Adafruit_SHT31();
Adafruit_SHT31 sht31Upper = Adafruit_SHT31(&Wire1);
Adafruit_ADXL345_Unified accelerometer(34501);
Preferences preferences;
portMUX_TYPE hx711Mux = portMUX_INITIALIZER_UNLOCKED;

bool broodSensorReady = false;
bool upperSensorReady = false;
bool accelerometerReady = false;
bool audioReady = false;
BeeTelemetry::Snapshot telemetrySnapshot;

unsigned long lastSensorRead = 0;
unsigned long lastAudioReport = 0;
unsigned long lastI2cRetry = 0;
unsigned long lastUpperRetry = 0;
long tareOffset = 0;
float calibrationFactor = 0.0f;
bool scaleCalibrated = false;
bool scaleTared = false;
bool scaleStorageReady = false;
float referenceKilograms = 0.0f;
int32_t calibrationLoadedRaw = 0;

float accelOffsetX = 0.0f;
float accelOffsetY = 0.0f;
float accelOffsetZ = 0.0f;
bool accelCalibrated = false;

constexpr uint32_t SCALE_PROFILE_MAGIC = 0x42454531;
constexpr uint16_t SCALE_PROFILE_VERSION = 1;
constexpr uint8_t SCALE_HAS_TARE = 1;
constexpr uint8_t SCALE_HAS_CALIBRATION = 2;

constexpr uint32_t ACCEL_PROFILE_MAGIC = 0x42454532;
constexpr uint16_t ACCEL_PROFILE_VERSION = 1;

struct AccelProfile {
  uint32_t magic;
  uint16_t version;
  uint16_t flags;
  float offsetX;
  float offsetY;
  float offsetZ;
  uint32_t checksum;
};
static_assert(sizeof(AccelProfile) == 24, "Formato AccelProfile inesperado");

uint32_t accelProfileChecksum(const AccelProfile& profile) {
  const auto* bytes = reinterpret_cast<const uint8_t*>(&profile);
  uint32_t hash = 2166136261UL;
  for (size_t i = 0; i < offsetof(AccelProfile, checksum); ++i) {
    hash = (hash ^ bytes[i]) * 16777619UL;
  }
  return hash;
}

bool validAccelProfile(const AccelProfile& profile) {
  return profile.magic == ACCEL_PROFILE_MAGIC &&
         profile.version == ACCEL_PROFILE_VERSION &&
         profile.checksum == accelProfileChecksum(profile) &&
         std::isfinite(profile.offsetX) &&
         std::isfinite(profile.offsetY) &&
         std::isfinite(profile.offsetZ);
}

struct ScaleProfile {
  uint32_t magic;
  uint16_t version;
  uint8_t gain;
  uint8_t flags;
  uint8_t dout;
  uint8_t sck;
  uint16_t reserved;
  int32_t tare;
  float factor;
  float referenceKg;
  int32_t loadedRaw;
  uint32_t checksum;
};
static_assert(sizeof(ScaleProfile) == 32, "Formato persistente inesperado");

uint32_t profileChecksum(const ScaleProfile& profile) {
  const auto* bytes = reinterpret_cast<const uint8_t*>(&profile);
  uint32_t hash = 2166136261UL;
  for (size_t i = 0; i < offsetof(ScaleProfile, checksum); ++i) {
    hash = (hash ^ bytes[i]) * 16777619UL;
  }
  return hash;
}

bool validScaleProfile(const ScaleProfile& profile) {
  if (profile.magic != SCALE_PROFILE_MAGIC ||
      profile.version != SCALE_PROFILE_VERSION ||
      profile.gain != BoardConfig::HX711_GAIN ||
      profile.dout != BoardConfig::HX711_DOUT ||
      profile.sck != BoardConfig::HX711_SCK ||
      profile.checksum != profileChecksum(profile) ||
      !(profile.flags & SCALE_HAS_TARE) ||
      (profile.flags & ~(SCALE_HAS_TARE | SCALE_HAS_CALIBRATION)) ||
      profile.tare <= -8388608 || profile.tare >= 8388607) return false;
  if (profile.flags & SCALE_HAS_CALIBRATION) {
    return std::isfinite(profile.factor) && fabsf(profile.factor) > 1.0f &&
           std::isfinite(profile.referenceKg) && profile.referenceKg > 0.0f &&
           profile.loadedRaw > -8388608 && profile.loadedRaw < 8388607;
  }
  return true;
}

ScaleProfile currentScaleProfile() {
  ScaleProfile profile = {};
  profile.magic = SCALE_PROFILE_MAGIC;
  profile.version = SCALE_PROFILE_VERSION;
  profile.gain = BoardConfig::HX711_GAIN;
  profile.flags = (scaleTared ? SCALE_HAS_TARE : 0) |
                  (scaleCalibrated ? SCALE_HAS_CALIBRATION : 0);
  profile.dout = BoardConfig::HX711_DOUT;
  profile.sck = BoardConfig::HX711_SCK;
  profile.tare = tareOffset;
  profile.factor = calibrationFactor;
  profile.referenceKg = referenceKilograms;
  profile.loadedRaw = calibrationLoadedRaw;
  profile.checksum = profileChecksum(profile);
  return profile;
}

void printScaleStatus() {
  const ScaleProfile profile = currentScaleProfile();
  Serial.printf("[Calibración] perfil_v=%u A%u DT=%u SCK=%u tara=%ld "
                "factor=%.6f referencia_kg=%.3f carga_cruda=%ld "
                "checksum=%08lX tarada=%s estado=%s\n",
                profile.version, profile.gain, profile.dout, profile.sck,
                static_cast<long>(profile.tare), profile.factor,
                profile.referenceKg, static_cast<long>(profile.loadedRaw),
                static_cast<unsigned long>(profile.checksum),
                scaleTared ? "sí" : "no",
                scaleCalibrated ? "PROVISIONAL" : "sin_calibrar");
}

bool saveScaleProfile() {
  const ScaleProfile profile = currentScaleProfile();
  ScaleProfile restored = {};
  if (!scaleStorageReady || !validScaleProfile(profile) ||
      preferences.putBytes("profile", &profile, sizeof(profile)) != sizeof(profile) ||
      preferences.getBytes("profile", &restored, sizeof(restored)) != sizeof(restored) ||
      !validScaleProfile(restored) ||
      std::memcmp(&profile, &restored, sizeof(profile)) != 0) {
    Serial.println("[Calibración] ERROR: no se verificó el guardado en NVS");
    return false;
  }
  Serial.println("[Calibración] Perfil guardado y releído correctamente en NVS");
  printScaleStatus();
  return true;
}

void loadScaleProfile() {
  scaleStorageReady = preferences.begin("bee-scale", false);
  ScaleProfile profile = {};
  if (!scaleStorageReady || !preferences.isKey("profile")) {
    Serial.println("[Calibración] Sin perfil NVS versionado; hacer tara y calibración provisional");
    return;
  }
  if (preferences.getBytesLength("profile") != sizeof(profile) ||
      preferences.getBytes("profile", &profile, sizeof(profile)) != sizeof(profile) ||
      !validScaleProfile(profile)) {
    Serial.println("[Calibración] Perfil NVS incompatible o inválido; no se aplica");
    return;
  }
  tareOffset = profile.tare;
  calibrationFactor = profile.factor;
  referenceKilograms = profile.referenceKg;
  calibrationLoadedRaw = profile.loadedRaw;
  scaleTared = true;
  scaleCalibrated = (profile.flags & SCALE_HAS_CALIBRATION) != 0;
  Serial.println("[Calibración] Perfil NVS recuperado; sin tara automática");
  printScaleStatus();
}

void loadAccelProfile() {
  Preferences p;
  if (!p.begin("bee-accel", true)) return;
  if (!p.isKey("profile")) {
    p.end();
    Serial.println("[ADXL345] Sin perfil NVS; usando lecturas crudas");
    return;
  }
  AccelProfile profile = {};
  if (p.getBytes("profile", &profile, sizeof(profile)) == sizeof(profile) &&
      validAccelProfile(profile)) {
    accelOffsetX = profile.offsetX;
    accelOffsetY = profile.offsetY;
    accelOffsetZ = profile.offsetZ;
    accelCalibrated = (profile.flags & 1) != 0;
    Serial.printf("[ADXL345] Perfil NVS cargado: offsets=(%.3f, %.3f, %.3f) m/s² | estado=%s\n",
                  accelOffsetX, accelOffsetY, accelOffsetZ,
                  accelCalibrated ? "calibrado" : "crudo");
  } else {
    Serial.println("[ADXL345] Perfil NVS inválido o corrupto");
  }
  p.end();
}

bool saveAccelProfile() {
  Preferences p;
  if (!p.begin("bee-accel", false)) {
    Serial.println("[ADXL345] ERROR al abrir espacio NVS");
    return false;
  }
  AccelProfile profile = {};
  profile.magic = ACCEL_PROFILE_MAGIC;
  profile.version = ACCEL_PROFILE_VERSION;
  profile.flags = accelCalibrated ? 1 : 0;
  profile.offsetX = accelOffsetX;
  profile.offsetY = accelOffsetY;
  profile.offsetZ = accelOffsetZ;
  profile.checksum = accelProfileChecksum(profile);

  bool ok = (p.putBytes("profile", &profile, sizeof(profile)) == sizeof(profile));
  p.end();
  if (ok) {
    Serial.printf("[ADXL345] Offsets guardados en NVS: x=%.3f y=%.3f z=%.3f m/s²\n",
                  accelOffsetX, accelOffsetY, accelOffsetZ);
  } else {
    Serial.println("[ADXL345] ERROR guardando perfil en NVS");
  }
  return ok;
}

void resetAccelProfile() {
  accelOffsetX = 0.0f;
  accelOffsetY = 0.0f;
  accelOffsetZ = 0.0f;
  accelCalibrated = false;
  Preferences p;
  if (p.begin("bee-accel", false)) {
    p.remove("profile");
    p.end();
  }
  Serial.println("[ADXL345] Calibración restablecida; operando con lecturas crudas.");
}

void printStatus() {
  printScaleStatus();
  Serial.printf("[ADXL345] estado=%s | offsets=(%.3f, %.3f, %.3f) m/s²\n",
                accelCalibrated ? "CALIBRADO" : "crudo",
                accelOffsetX, accelOffsetY, accelOffsetZ);
  if (broodSensorReady && upperSensorReady) {
    const float tc = sht31Brood.readTemperature();
    const float hc = sht31Brood.readHumidity();
    const float ta = sht31Upper.readTemperature();
    const float ha = sht31Upper.readHumidity();
    Serial.printf("[SHT31] cría=%.2f°C/%.1f%% alza=%.2f°C/%.1f%% diff=%+.2f°C/%+.1f%%\n",
                  tc, hc, ta, ha, tc - ta, hc - ha);
  }
  Serial.printf("[Audio] listo=%s (I2S estéreo 16 kHz)\n", audioReady ? "sí" : "no");
}

void scanI2c() {
  Serial.println("\n[I2C] Escaneando bus...");
  Serial.printf("[I2C líneas] SDA=%d SCL=%d\n",
                digitalRead(BoardConfig::I2C_SDA),
                digitalRead(BoardConfig::I2C_SCL));
  uint8_t found = 0;

  for (uint8_t address = 1; address < 127; ++address) {
    Wire.beginTransmission(address);
    const uint8_t error = Wire.endTransmission();
    if (error == 0) {
      Serial.printf("[I2C] Dispositivo encontrado en 0x%02X\n", address);
      ++found;
    }
  }

  Serial.printf("[I2C] Total detectado: %u\n", found);
}

bool configureAudio() {
  const i2s_config_t config = {
      .mode = static_cast<i2s_mode_t>(I2S_MODE_MASTER | I2S_MODE_RX),
      .sample_rate = 16000,
      .bits_per_sample = I2S_BITS_PER_SAMPLE_32BIT,
      .channel_format = I2S_CHANNEL_FMT_RIGHT_LEFT,
      .communication_format = I2S_COMM_FORMAT_STAND_I2S,
      .intr_alloc_flags = ESP_INTR_FLAG_LEVEL1,
      .dma_buf_count = 8,
      .dma_buf_len = 256,
      .use_apll = false,
      .tx_desc_auto_clear = false,
      .fixed_mclk = 0,
      .mclk_multiple = I2S_MCLK_MULTIPLE_DEFAULT,
      .bits_per_chan = I2S_BITS_PER_CHAN_32BIT,
  };

  const i2s_pin_config_t pins = {
      .mck_io_num = I2S_PIN_NO_CHANGE,
      .bck_io_num = BoardConfig::I2S_BCLK,
      .ws_io_num = BoardConfig::I2S_WS,
      .data_out_num = I2S_PIN_NO_CHANGE,
      .data_in_num = BoardConfig::I2S_DATA_IN,
  };

  if (i2s_driver_install(I2S_PORT, &config, 0, nullptr) != ESP_OK) {
    Serial.println("[I2S] Error instalando el controlador");
    return false;
  }
  if (i2s_set_pin(I2S_PORT, &pins) != ESP_OK) {
    Serial.println("[I2S] Error asignando pines");
    i2s_driver_uninstall(I2S_PORT);
    return false;
  }

  i2s_zero_dma_buffer(I2S_PORT);
  Serial.println("[I2S] Configurado: estéreo, 16 kHz, 32 bits");
  if (!BeeAudioStreamer::begin(I2S_PORT)) {
    Serial.println("[I2S] Error iniciando servidor y tarea de audio");
    return false;
  }
  return true;
}

void reportClimate() {
  telemetrySnapshot.brood = {};
  telemetrySnapshot.upper = {};
  if (broodSensorReady) {
    const float temperature = sht31Brood.readTemperature();
    const float humidity = sht31Brood.readHumidity();
    if (isnan(temperature) || isnan(humidity)) {
      telemetrySnapshot.brood.status = "invalid";
      Serial.println("[SHT31 cría] Lectura inválida");
    } else {
      telemetrySnapshot.brood = {"ok", temperature, humidity};
      Serial.printf("[SHT31 cría] %.2f °C | %.2f %%RH\n", temperature, humidity);
    }
  }

  if (upperSensorReady) {
    const float temperature = sht31Upper.readTemperature();
    const float humidity = sht31Upper.readHumidity();
    if (isnan(temperature) || isnan(humidity)) {
      telemetrySnapshot.upper.status = "invalid";
      Serial.println("[SHT31 alza] Lectura inválida");
    } else {
      telemetrySnapshot.upper = {"ok", temperature, humidity};
      Serial.printf("[SHT31 alza] %.2f °C | %.2f %%RH\n", temperature, humidity);
    }
  }
}

void reportAcceleration() {
  telemetrySnapshot.acceleration = {};
  if (!accelerometerReady) return;

  sensors_event_t event;
  accelerometer.getEvent(&event);
  const float calX = event.acceleration.x - accelOffsetX;
  const float calY = event.acceleration.y - accelOffsetY;
  const float calZ = event.acceleration.z - accelOffsetZ;
  const float magnitude = std::sqrt(calX * calX + calY * calY + calZ * calZ);

  if (std::isfinite(magnitude)) {
    telemetrySnapshot.acceleration = {"ok", calX, calY, calZ, magnitude};
  } else {
    telemetrySnapshot.acceleration.status = "invalid";
  }

  Serial.printf("[ADXL345] x=%.3f y=%.3f z=%.3f m/s² | magnitud=%.3f%s\n",
                calX, calY, calZ, magnitude,
                accelCalibrated ? " (calibrado)" : " (crudo)");
}

bool waitHx711Ready(unsigned long timeoutMs) {
  const unsigned long started = millis();
  while (digitalRead(BoardConfig::HX711_DOUT) == HIGH) {
    if (millis() - started >= timeoutMs) return false;
    delay(1);
  }
  return true;
}

void resetHx711() {
  // PD_SCK alto durante >60 us apaga el HX711. Al volver a LOW reinicia
  // en canal A, ganancia 128. A 10 SPS, el asentamiento puede tardar 400 ms.
  digitalWrite(BoardConfig::HX711_SCK, HIGH);
  delayMicroseconds(80);
  digitalWrite(BoardConfig::HX711_SCK, LOW);
  delay(500);
}

bool readHx711Raw(int32_t& result, unsigned long timeoutMs = 500) {
  if (!waitHx711Ready(timeoutMs)) return false;

  uint32_t value = 0;
  portENTER_CRITICAL(&hx711Mux);
  for (uint8_t bit = 0; bit < 24; ++bit) {
    digitalWrite(BoardConfig::HX711_SCK, HIGH);
    delayMicroseconds(2);  // T2: 0.2 us mínimo y menos de 50 us.
    value = (value << 1) | static_cast<uint32_t>(digitalRead(BoardConfig::HX711_DOUT));
    digitalWrite(BoardConfig::HX711_SCK, LOW);
    delayMicroseconds(2);  // T3: 0.2 us mínimo.
  }

  // 25 pulsos totales: A128; 27 pulsos totales: A64.
  const uint8_t extraPulses = BoardConfig::HX711_GAIN == 64 ? 3 : 1;
  for (uint8_t pulse = 0; pulse < extraPulses; ++pulse) {
    digitalWrite(BoardConfig::HX711_SCK, HIGH);
    delayMicroseconds(2);
    digitalWrite(BoardConfig::HX711_SCK, LOW);
    delayMicroseconds(2);
  }
  portEXIT_CRITICAL(&hx711Mux);

  if (value & 0x800000UL) value |= 0xFF000000UL;
  result = static_cast<int32_t>(value);
  return true;
}

long readStableRaw(byte samples = 25) {
  int64_t sum = 0;
  for (byte i = 0; i < samples; ++i) {
    int32_t value = 0;
    if (!readHx711Raw(value, 1000)) return LONG_MIN;
    if (value == 8388607 || value == -8388608) return LONG_MIN;
    sum += value;
    delay(0);
  }
  return static_cast<long>(sum / samples);
}

void reportWeightRaw() {
  telemetrySnapshot.weight = {};
  telemetrySnapshot.weight.gain = BoardConfig::HX711_GAIN;
  telemetrySnapshot.weight.tare = tareOffset;
  telemetrySnapshot.weight.factor = scaleCalibrated ? calibrationFactor : NAN;
  telemetrySnapshot.weight.reference = referenceKilograms;
  telemetrySnapshot.weight.calibrated = scaleCalibrated;
  snprintf(telemetrySnapshot.weight.checksum, sizeof(telemetrySnapshot.weight.checksum), "%08lX",
           static_cast<unsigned long>(currentScaleProfile().checksum));
  constexpr size_t sampleCount = 10;
  int32_t minimum = INT32_MAX;
  int32_t maximum = INT32_MIN;
  int64_t sum = 0;
  for (size_t i = 0; i < sampleCount; ++i) {
    int32_t sample = 0;
    if (!readHx711Raw(sample, 500)) {
      telemetrySnapshot.weight.status = "timeout";
      Serial.printf("[HX711] NO_READY DOUT=%d; revisar alimentación, DOUT y SCK\n",
                    digitalRead(BoardConfig::HX711_DOUT));
      return;
    }
    if (sample < minimum) minimum = sample;
    if (sample > maximum) maximum = sample;
    sum += sample;
  }

  const long raw = static_cast<long>(sum / sampleCount);
  telemetrySnapshot.weight.raw = raw;
  telemetrySnapshot.weight.minimum = minimum;
  telemetrySnapshot.weight.maximum = maximum;
  telemetrySnapshot.weight.range = static_cast<double>(maximum) - minimum;
  if (maximum == 8388607 || minimum == -8388608) {
    telemetrySnapshot.weight.status = "saturated";
    Serial.printf("[HX711] A%u extremo ADC: %ld; lectura no calibrable\n",
                  BoardConfig::HX711_GAIN, raw);
    return;
  }
  if (raw == 0 && minimum == 0 && maximum == 0) {
    telemetrySnapshot.weight.status = "stuck_low";
    Serial.printf("[HX711] ERROR: 10/10 muestras en cero; DOUT parece atascado en LOW. "
                  "Revisar DT/SCK intercambiados, alimentación o módulo. DOUT=%d\n",
                  digitalRead(BoardConfig::HX711_DOUT));
    return;
  }

  telemetrySnapshot.weight.status = "ok";
  Serial.printf("[HX711] crudo=%ld min=%ld max=%ld rango=%ld",
                raw, static_cast<long>(minimum), static_cast<long>(maximum),
                static_cast<long>(maximum) - static_cast<long>(minimum));
  if (scaleCalibrated && fabsf(calibrationFactor) > 1.0f) {
    const float kilograms = static_cast<float>(raw - tareOffset) / calibrationFactor;
    telemetrySnapshot.weight.kilograms = kilograms;
    Serial.printf(" | %.3f kg_PROVISIONALES", kilograms);
  } else {
    Serial.print(" | sin calibrar");
  }
  Serial.println();
}

void printMenuCommands() {
  Serial.println("\n=== Apivance: Comandos de consola ===");
  Serial.println("  s          - Estado de sensores y perfiles");
  Serial.println("  t          - Báscula: tarar plataforma vacía");
  Serial.println("  c <kg>     - Báscula: calibrar con masa conocida (ej: c 0.511)");
  Serial.println("  v          - Báscula: voltajes orientativos del puente");
  Serial.println("  a          - Acelerómetro: ver lecturas y estado");
  Serial.println("  a cal      - Acelerómetro: calibrar offsets en reposo actual");
  Serial.println("  a cal flat - Acelerómetro: calibrar reposo horizontal (Z hacia arriba)");
  Serial.println("  a reset    - Acelerómetro: restablecer offsets a cero");
  Serial.println("  m          - Audio: vúmetro en vivo (15 s) para probar micrófono A y B");
  Serial.println("  k          - Clima: verificación comparativa SHT31 cría vs alza");
  Serial.println("  w, wifi    - Ver estado de conexión Wi-Fi, IP y señal");
  Serial.println("  wifi SSID PASS - Cambiar red Wi-Fi y almacenar en NVS");
  Serial.println("  wifi reset - Restablecer Wi-Fi predeterminado");
  Serial.println("  h          - Mostrar este menú");
  Serial.println("================================\n");
}

void reportBridgeVoltages() {
  // Solo para HX711 alimentado a 3V3. Cables adicionales de observación:
  // E+ -> GPIO1, E- -> GPIO2, A+ -> GPIO7, A- -> GPIO15.
  // Estos pines libres se configuran únicamente como entradas ADC sin pull-up.
  const uint8_t pins[] = {1, 2, 7, 15};
  const char* labels[] = {"E+", "E-", "A+", "A-"};
  float millivolts[4] = {};
  analogReadResolution(12);
  for (uint8_t i = 0; i < 4; ++i) {
    pinMode(pins[i], INPUT);
    analogSetPinAttenuation(pins[i], ADC_11db);
    analogReadMilliVolts(pins[i]);
    uint32_t sum = 0;
    for (uint8_t n = 0; n < 64; ++n) {
      sum += analogReadMilliVolts(pins[i]);
      delay(1);
    }
    millivolts[i] = sum / 64.0f;
    Serial.printf("[Puente ADC] %s GPIO%u: %.0f mV aproximados\n",
                  labels[i], pins[i], millivolts[i]);
  }
  Serial.printf("[Puente ADC] EXC=%.0f mV; A+ menos A-=%.0f mV (solo orientativo)\n",
                millivolts[0] - millivolts[1], millivolts[2] - millivolts[3]);
  Serial.println("[Puente ADC] ADC limitado cerca de los rieles; no sirve para calibrar ni medir diferencias pequeñas.");
}

void calibrateAccelerometer(bool forceFlat = false) {
  if (!accelerometerReady) {
    Serial.println("[ADXL345] ERROR: Sensor no detectado");
    return;
  }
  Serial.println("[ADXL345] Calibrando: mantenga la placa inmóvil durante 1 segundo...");
  float sumX = 0.0f;
  float sumY = 0.0f;
  float sumZ = 0.0f;
  constexpr size_t SAMPLES = 50;
  for (size_t i = 0; i < SAMPLES; ++i) {
    sensors_event_t event;
    accelerometer.getEvent(&event);
    sumX += event.acceleration.x;
    sumY += event.acceleration.y;
    sumZ += event.acceleration.z;
    delay(20);
  }
  const float meanX = sumX / SAMPLES;
  const float meanY = sumY / SAMPLES;
  const float meanZ = sumZ / SAMPLES;
  const float rawMag = std::sqrt(meanX * meanX + meanY * meanY + meanZ * meanZ);
  Serial.printf("[ADXL345] Medias en reposo: x=%.3f y=%.3f z=%.3f | mag=%.3f m/s²\n",
                meanX, meanY, meanZ, rawMag);

  constexpr float G = 9.80665f;
  float targetX = 0.0f, targetY = 0.0f, targetZ = 0.0f;

  if (forceFlat) {
    targetZ = G;
    Serial.printf("[ADXL345] Modo horizontal forzado: objetivo (0, 0, +%.2f m/s²)\n", G);
  } else {
    const float absX = fabsf(meanX);
    const float absY = fabsf(meanY);
    const float absZ = fabsf(meanZ);
    if (absZ >= absX && absZ >= absY) {
      targetZ = (meanZ >= 0.0f) ? G : -G;
      Serial.printf("[ADXL345] Eje dominante detectado: Z (%s%.2f m/s²)\n",
                    targetZ > 0 ? "+" : "-", G);
    } else if (absY >= absX && absY >= absZ) {
      targetY = (meanY >= 0.0f) ? G : -G;
      Serial.printf("[ADXL345] Eje dominante detectado: Y (%s%.2f m/s²)\n",
                    targetY > 0 ? "+" : "-", G);
    } else {
      targetX = (meanX >= 0.0f) ? G : -G;
      Serial.printf("[ADXL345] Eje dominante detectado: X (%s%.2f m/s²)\n",
                    targetX > 0 ? "+" : "-", G);
    }
  }

  accelOffsetX = meanX - targetX;
  accelOffsetY = meanY - targetY;
  accelOffsetZ = meanZ - targetZ;
  accelCalibrated = true;

  saveAccelProfile();
  reportAcceleration();
}

void runAudioMonitor() {
  if (!audioReady) {
    Serial.println("[I2S] Audio no configurado");
    return;
  }
  Serial.println("\n[Audio Monitor] Vúmetro en vivo (15 segundos; pulse cualquier tecla para salir)");
  Serial.println("  Estimule el Micrófono A (cría, canal0) y luego el B (piquera, canal1)");
  Serial.println("  -------------------------------------------------------------");

  const unsigned long start = millis();
  while (millis() - start < 15000) {
    if (Serial.available()) {
      while (Serial.available()) Serial.read();
      break;
    }
    double rmsL = 0.0, rmsR = 0.0;
    size_t words = 0;
    if (BeeAudioStreamer::getRms(rmsL, rmsR, words)) {
      char barL[16], barR[16];
      int lenL = constrain(static_cast<int>(rmsL / 300.0), 0, 15);
      int lenR = constrain(static_cast<int>(rmsR / 300.0), 0, 15);
      for (int b = 0; b < 15; ++b) {
        barL[b] = (b < lenL) ? '#' : '.';
        barR[b] = (b < lenR) ? '#' : '.';
      }
      barL[15] = '\0';
      barR[15] = '\0';

      Serial.printf("C0 (cría):    [%s] %5.0f  |  C1 (piquera): [%s] %5.0f\n",
                    barL, rmsL, barR, rmsR);
    }
    delay(100);
  }
  Serial.println("[Audio Monitor] Fin de la prueba de audio\n");
}

void checkClimateSensors() {
  Serial.println("\n=== [SHT31] Verificación comparativa de clima ===");
  if (!broodSensorReady) Serial.println("  Sensor cría (bus0 0x44): NO DETECTADO");
  if (!upperSensorReady) Serial.println("  Sensor alza (bus1 0x44): NO DETECTADO");
  if (broodSensorReady && upperSensorReady) {
    const float tCr = sht31Brood.readTemperature();
    const float hCr = sht31Brood.readHumidity();
    const float tAl = sht31Upper.readTemperature();
    const float hAl = sht31Upper.readHumidity();

    Serial.printf("  Cría (I2C0): %.2f °C | %.2f %%RH\n", tCr, hCr);
    Serial.printf("  Alza (I2C1): %.2f °C | %.2f %%RH\n", tAl, hAl);
    Serial.printf("  Delta (Cría - Alza): %+.2f °C | %+.2f %%RH\n",
                  tCr - tAl, hCr - hAl);
    Serial.println("  (Nota: juntos en banco, lo esperado de fábrica es |Delta T| <= 0.5 °C y |Delta RH| <= 3.0 %RH)");
  }
  Serial.println("=================================================\n");
}

void handleCommand(String command) {
  command.trim();
  if (command.isEmpty()) return;

  if (command.equalsIgnoreCase("h") || command.equalsIgnoreCase("?") || command.equalsIgnoreCase("help")) {
    printMenuCommands();
    return;
  }

  if (command.equalsIgnoreCase("v")) {
    reportBridgeVoltages();
    return;
  }

  if (command.equalsIgnoreCase("t")) {
    Serial.println("[Calibración] Tarando: retire toda masa añadida y no toque la plataforma...");
    const long raw = readStableRaw();
    if (raw == LONG_MIN || raw == 0) {
      Serial.println("[Calibración] RECHAZADA: lectura ausente o clavada en cero");
      return;
    }
    tareOffset = raw;
    scaleTared = true;
    if (saveScaleProfile()) {
      Serial.printf("[Calibración] Tara guardada: %ld\n", tareOffset);
    }
    return;
  }

  if (command.startsWith("c ") || command.startsWith("C ")) {
    const float knownKilograms = command.substring(2).toFloat();
    if (!std::isfinite(knownKilograms) || knownKilograms <= 0.0f) {
      Serial.println("[Calibración] Uso: c PESO_KG; ejemplo: c 10.0");
      return;
    }
    if (!scaleTared) {
      Serial.println("[Calibración] Primero hacer tara con la plataforma vacía: t");
      return;
    }
    Serial.printf("[Calibración] Leyendo masa conocida de %.3f kg; no toque la plataforma...\n",
                  knownKilograms);
    const long raw = readStableRaw();
    if (raw == LONG_MIN) {
      Serial.println("[Calibración] RECHAZADA: HX711 sin respuesta");
      return;
    }
    const long delta = raw - tareOffset;
    if (labs(delta) < 100) {
      Serial.printf("[Calibración] RECHAZADA: cambio insuficiente (%ld cuentas)\n", delta);
      return;
    }
    calibrationFactor = static_cast<float>(delta) / knownKilograms;
    referenceKilograms = knownKilograms;
    calibrationLoadedRaw = raw;
    scaleCalibrated = true;
    if (saveScaleProfile()) {
      Serial.printf("[Calibración] Factor PROVISIONAL guardado: %.6f cuentas/kg\n", calibrationFactor);
    }
    return;
  }

  if (command.equalsIgnoreCase("s")) {
    printStatus();
    return;
  }

  if (command.equalsIgnoreCase("a")) {
    Serial.printf("[ADXL345] Estado=%s | Offsets: x=%.3f y=%.3f z=%.3f m/s²\n",
                  accelCalibrated ? "CALIBRADO" : "crudo",
                  accelOffsetX, accelOffsetY, accelOffsetZ);
    reportAcceleration();
    return;
  }

  if (command.equalsIgnoreCase("a cal")) {
    calibrateAccelerometer(false);
    return;
  }

  if (command.equalsIgnoreCase("a cal flat")) {
    calibrateAccelerometer(true);
    return;
  }

  if (command.equalsIgnoreCase("a reset")) {
    resetAccelProfile();
    return;
  }

  if (command.equalsIgnoreCase("m")) {
    runAudioMonitor();
    return;
  }

  if (command.equalsIgnoreCase("k")) {
    checkClimateSensors();
    return;
  }

  if (command.equalsIgnoreCase("w") || command.equalsIgnoreCase("wifi") || command.equalsIgnoreCase("wifi status")) {
    BeeTelemetry::printWifiStatus();
    return;
  }

  if (command.startsWith("wifi ") || command.startsWith("WIFI ")) {
    String rest = command.substring(5);
    rest.trim();
    if (rest.equalsIgnoreCase("reset")) {
      BeeTelemetry::resetWifiToDefault();
      return;
    }
    if (rest.equalsIgnoreCase("status")) {
      BeeTelemetry::printWifiStatus();
      return;
    }
    String newSsid = "";
    String newPass = "";
    if (rest.startsWith("\"")) {
      int nextQuote = rest.indexOf('\"', 1);
      if (nextQuote > 1) {
        newSsid = rest.substring(1, nextQuote);
        String rem = rest.substring(nextQuote + 1);
        rem.trim();
        if (rem.startsWith("\"")) {
          int lastQuote = rem.indexOf('\"', 1);
          if (lastQuote > 1) newPass = rem.substring(1, lastQuote);
        } else {
          newPass = rem;
        }
      }
    } else {
      int spaceIdx = rest.indexOf(' ');
      if (spaceIdx > 0) {
        newSsid = rest.substring(0, spaceIdx);
        newPass = rest.substring(spaceIdx + 1);
        newPass.trim();
      } else {
        newSsid = rest;
        newPass = "";
      }
    }
    if (newSsid.length() > 0) {
      Serial.printf("[WiFi] Aplicando nuevo SSID: '%s'...\n", newSsid.c_str());
      BeeTelemetry::configureWifi(newSsid.c_str(), newPass.c_str());
    } else {
      Serial.println("[WiFi] Uso: wifi <SSID> <PASSWORD> o wifi reset");
    }
    return;
  }

  printMenuCommands();
}

void reportAudio() {
  telemetrySnapshot.audio = {};
  if (!audioReady) return;

  double rmsLeft = 0.0, rmsRight = 0.0;
  size_t words = 0;
  if (!BeeAudioStreamer::getRms(rmsLeft, rmsRight, words)) {
    telemetrySnapshot.audio.status = "no_data";
    Serial.println("[I2S] No se recibieron muestras");
    return;
  }

  telemetrySnapshot.audio = {"ok", rmsLeft, rmsRight, words};
  Serial.printf("[I2S] RMS AC canal0=%.0f canal1=%.0f | stream=%s | palabras=%u\n",
                rmsLeft, rmsRight,
                BeeAudioStreamer::isClientConnected() ? "STREAMING" : "IDLE",
                static_cast<unsigned>(words));
}

void printPinConfiguration() {
  Serial.println("\n=== Apivance: diagnóstico ESP32-S3 ===");
  Serial.printf("I2C SDA=%d SCL=%d\n", BoardConfig::I2C_SDA, BoardConfig::I2C_SCL);
  Serial.printf("I2C alza SDA=%d SCL=%d\n", BoardConfig::I2C_UPPER_SDA,
                BoardConfig::I2C_UPPER_SCL);
  Serial.printf("HX711 DOUT=%d SCK=%d\n", BoardConfig::HX711_DOUT, BoardConfig::HX711_SCK);
  Serial.printf("I2S BCLK=%d WS=%d DIN=%d\n", BoardConfig::I2S_BCLK,
                BoardConfig::I2S_WS, BoardConfig::I2S_DATA_IN);
}

}  // namespace

void setup() {
  Serial.begin(BoardConfig::SERIAL_BAUD);
  const unsigned long serialStart = millis();
  while (!Serial && millis() - serialStart < 5000) delay(10);
  delay(500);

  printPinConfiguration();
  if (BoardConfig::ENABLE_I2C_SENSORS) {
    pinMode(BoardConfig::I2C_SDA, INPUT_PULLUP);
    pinMode(BoardConfig::I2C_SCL, INPUT_PULLUP);
    delay(10);
    Serial.printf("[I2C eléctrico] SDA=%d SCL=%d (esperado: 1/1 en reposo)\n",
                  digitalRead(BoardConfig::I2C_SDA),
                  digitalRead(BoardConfig::I2C_SCL));
    Wire.begin(BoardConfig::I2C_SDA, BoardConfig::I2C_SCL);
    Wire.setClock(100000);
    Wire1.begin(BoardConfig::I2C_UPPER_SDA, BoardConfig::I2C_UPPER_SCL, 100000);
    scanI2c();

    broodSensorReady = sht31Brood.begin(SHT31_BROOD_ADDRESS);
    upperSensorReady = sht31Upper.begin(SHT31_UPPER_ADDRESS);
    accelerometerReady = accelerometer.begin(ADXL345_ADDRESS);

    Serial.printf("[SHT31 cría 0x44] %s\n", broodSensorReady ? "OK" : "NO DETECTADO");
    Serial.printf("[SHT31 alza bus1 0x44] %s\n", upperSensorReady ? "OK" : "NO DETECTADO");
    Serial.printf("[ADXL345 0x53] %s\n", accelerometerReady ? "OK" : "NO DETECTADO");

    if (accelerometerReady) {
      accelerometer.setRange(ADXL345_RANGE_4_G);
      accelerometer.setDataRate(ADXL345_DATARATE_100_HZ);
    }
  } else {
    Serial.println("[I2C] Desactivado para prueba exclusiva del HX711");
  }

  if (BoardConfig::ENABLE_HX711) {
    pinMode(BoardConfig::HX711_DOUT, INPUT);
    pinMode(BoardConfig::HX711_SCK, OUTPUT);
    digitalWrite(BoardConfig::HX711_SCK, LOW);
    resetHx711();
    int32_t discarded = 0;
    readHx711Raw(discarded, 1000);  // Selecciona la ganancia configurada.
    delay(500);  // Asentamiento tras cambiar ganancia.
  } else {
    Serial.println("[HX711] Desactivado por configuración");
  }
  loadScaleProfile();
  loadAccelProfile();
  audioReady = BoardConfig::ENABLE_AUDIO ? configureAudio() : false;
  if (!BoardConfig::ENABLE_AUDIO) {
    Serial.println("[I2S] Desactivado por configuración");
  }
  Serial.println("[Sistema] Inicio completado\n");
  printMenuCommands();
  BeeTelemetry::begin();
}

void loop() {
  const unsigned long now = millis();
  bool publishTelemetry = false;

  if (Serial.available()) {
    handleCommand(Serial.readStringUntil('\n'));
  }

  if (now - lastSensorRead >= BoardConfig::SENSOR_INTERVAL_MS) {
    lastSensorRead = now;
    reportClimate();
    reportAcceleration();
    if (BoardConfig::ENABLE_HX711) reportWeightRaw();
    publishTelemetry = true;
  }

  if (BoardConfig::ENABLE_I2C_SENSORS && !accelerometerReady &&
      now - lastI2cRetry >= 2000) {
    lastI2cRetry = now;
    scanI2c();
    accelerometerReady = accelerometer.begin(ADXL345_ADDRESS);
    Serial.printf("[ADXL345 0x53] %s\n",
                  accelerometerReady ? "OK" : "NO DETECTADO");
    if (accelerometerReady) {
      accelerometer.setRange(ADXL345_RANGE_4_G);
      accelerometer.setDataRate(ADXL345_DATARATE_100_HZ);
    }
  }

  if (BoardConfig::ENABLE_I2C_SENSORS && !upperSensorReady &&
      now - lastUpperRetry >= 5000) {
    lastUpperRetry = now;
    upperSensorReady = sht31Upper.begin(SHT31_UPPER_ADDRESS);
    Serial.printf("[SHT31 alza bus1 0x44] %s\n",
                  upperSensorReady ? "OK" : "NO DETECTADO");
  }

  if (now - lastAudioReport >= BoardConfig::AUDIO_REPORT_INTERVAL_MS) {
    lastAudioReport = now;
    reportAudio();
  }

  if (publishTelemetry) BeeTelemetry::publish(telemetrySnapshot);

  delay(10);
}

