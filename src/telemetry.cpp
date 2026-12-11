#include "telemetry.h"
#include "board_config.h"
#include <ArduinoJson.h>
#include <HTTPClient.h>
#include <WiFi.h>
#include <WiFiClientSecure.h>
#include <esp_timer.h>
#include <time.h>
#include <Preferences.h>
#include <esp_heap_caps.h>

#include "network_secrets.h"
#include "audio_streamer.h"

namespace BeeTelemetry {
namespace {
struct Packet { char body[4096]; uint32_t sequence; };
QueueHandle_t queue = nullptr;
char bootId[17] = {};
uint32_t sequence = 0;

// ---------------------------------------------------------------------------
// Registro histórico: una muestra por intervalo (120 s por defecto), alineada al reloj UTC.
// Las muestras esperan en un búfer circular en PSRAM (48 h a 2 min) hasta que bee-history
// confirma el lote; los reintentos son idempotentes en el servidor (boot_id + sequence).
// El búfer cubre cortes de red, no cortes de alimentación.
// ---------------------------------------------------------------------------
constexpr size_t kHistSlot = 1600;
constexpr size_t kHistCapacity = 1440;
constexpr size_t kHistBatch = 8;
constexpr size_t kBatchBytes = kHistBatch * kHistSlot + 64;
char* histRing = nullptr;
size_t histHead = 0;   // Índice del registro más antiguo
size_t histCount = 0;
uint32_t histDropped = 0;
SemaphoreHandle_t histLock = nullptr;
volatile uint32_t historyIntervalS = 120;
uint64_t lastHistorySlot = 0;
volatile uint32_t historyStored = 0;

void setHistoryInterval(uint32_t seconds) {
  if (seconds < 30 || seconds > 3600 || seconds == historyIntervalS) return;
  historyIntervalS = seconds;
  Preferences prefs;
  if (prefs.begin("bee_hist", false)) { prefs.putUInt("interval_s", seconds); prefs.end(); }
  Serial.printf("[Historial] Intervalo de registro actualizado a %lu s\n", static_cast<unsigned long>(seconds));
}

void parseHistoryInterval(const String& body) {
  const int key = body.indexOf("\"history_interval_s\":");
  if (key >= 0) setHistoryInterval(static_cast<uint32_t>(body.substring(key + 21).toInt()));
}

void historyPush(const char* body, size_t length) {
  if (!histRing || length + 1 > kHistSlot) return;
  xSemaphoreTake(histLock, portMAX_DELAY);
  if (histCount == kHistCapacity) {  // Lleno: se descarta el más antiguo
    histHead = (histHead + 1) % kHistCapacity;
    --histCount;
    ++histDropped;
  }
  char* slot = histRing + ((histHead + histCount) % kHistCapacity) * kHistSlot;
  memcpy(slot, body, length);
  slot[length] = '\0';
  ++histCount;
  xSemaphoreGive(histLock);
}

// Copia hasta kHistBatch registros antiguos en `out` como {"readings":[...]}; devuelve cuántos.
size_t historyPeek(char* out, size_t capacity, size_t& length) {
  xSemaphoreTake(histLock, portMAX_DELAY);
  size_t taken = 0;
  length = snprintf(out, capacity, "{\"readings\":[");
  while (taken < histCount && taken < kHistBatch) {
    const char* slot = histRing + ((histHead + taken) % kHistCapacity) * kHistSlot;
    const size_t n = strlen(slot);
    if (length + n + 4 > capacity) break;
    if (taken) out[length++] = ',';
    memcpy(out + length, slot, n);
    length += n;
    ++taken;
  }
  length += snprintf(out + length, capacity - length, "]}");
  xSemaphoreGive(histLock);
  return taken;
}

void historyPop(size_t n) {
  xSemaphoreTake(histLock, portMAX_DELAY);
  if (n > histCount) n = histCount;
  histHead = (histHead + n) % kHistCapacity;
  histCount -= n;
  xSemaphoreGive(histLock);
}

size_t historyPending() {
  if (!histLock) return 0;
  xSemaphoreTake(histLock, portMAX_DELAY);
  const size_t n = histCount;
  xSemaphoreGive(histLock);
  return n;
}

// Devuelve el código HTTP (negativo si no se intentó).
int uploadHistoryBatch(char* batch) {
  size_t length = 0;
  const size_t taken = historyPeek(batch, kBatchBytes, length);
  if (!taken) return -1;
  WiFiClientSecure client;
  client.setCACert(BeeNetworkConfig::ROOT_CA);
  client.setHandshakeTimeout(8);
  HTTPClient http;
  http.setConnectTimeout(6000);
  http.setTimeout(8000);
  http.setReuse(false);
  if (!http.begin(client, BeeNetworkConfig::HISTORY_URL)) return -2;
  http.addHeader("Content-Type", "application/json");
  http.addHeader("apikey", BeeNetworkConfig::PUBLISHABLE_KEY);
  http.addHeader("X-Bee-Token", BeeNetworkConfig::DEVICE_TOKEN);
  const int status = http.POST(reinterpret_cast<uint8_t*>(batch), length);
  if (status == 200) {
    const String body = http.getString();
    parseHistoryInterval(body);
    historyPop(taken);
    historyStored += taken;
    Serial.printf("[Historial] Lote de %u confirmado; pendientes=%u\n", static_cast<unsigned>(taken),
                  static_cast<unsigned>(historyPending()));
  } else if (status == 400 || status == 413) {
    historyPop(taken);  // Lote malformado: descartarlo evita bloquear la cola indefinidamente.
    Serial.printf("[Historial] Lote rechazado (HTTP=%d); descartado\n", status);
  } else {
    Serial.printf("[Historial] Fallo al subir lote HTTP=%d; se reintentará\n", status);
  }
  http.end();
  return status;
}

void nullable(JsonObject object, const char* key, double value) {
  if (std::isfinite(value)) object[key] = value;
  else object[key] = nullptr;
}
void climate(JsonObject object, const Climate& sensor) {
  object["status"] = sensor.status;
  nullable(object, "temperature_c", sensor.temperature);
  nullable(object, "humidity_rh", sensor.humidity);
}

void sender(void*) {
  WiFi.persistent(false);
  WiFi.mode(WIFI_STA);
  WiFi.setAutoReconnect(true);
  WiFi.setSleep(false);

  Preferences prefs;
  String activeSsid = BeeNetworkConfig::WIFI_SSID;
  String activePass = BeeNetworkConfig::WIFI_PASSWORD;
  if (prefs.begin("bee_wifi", false)) {
    activeSsid = prefs.getString("ssid", BeeNetworkConfig::WIFI_SSID);
    activePass = prefs.getString("pass", BeeNetworkConfig::WIFI_PASSWORD);
    prefs.end();
  }

  WiFi.begin(activeSsid.c_str(), activePass.c_str());
  unsigned long lastReconnect = millis();
  bool reportedConnection = false;
  bool clockStarted = false;
  for (;;) {
    if (WiFi.status() != WL_CONNECTED) {
      if (reportedConnection) Serial.println("[WiFi] Sin conexión; reconectando");
      reportedConnection = false;
      if (millis() - lastReconnect >= 15000) {
        WiFi.reconnect(); lastReconnect = millis();
        Serial.println("[WiFi] Intentando conectar a la red de 2,4 GHz");
      }
      vTaskDelay(pdMS_TO_TICKS(500));
      continue;
    }
    if (!reportedConnection) {
      Serial.printf("[WiFi] Conectado; IP=%s RSSI=%d dBm\n", WiFi.localIP().toString().c_str(), WiFi.RSSI());
      reportedConnection = true;
    }
    if (!clockStarted) {
      configTime(0, 0, "pool.ntp.org", "time.google.com");
      clockStarted = true;
    }
    if (time(nullptr) < 1700000000) {
      vTaskDelay(pdMS_TO_TICKS(500));
      continue;
    }
    // Subida del historial pendiente entre envíos en vivo (espera creciente ante fallos).
    static char* batch = static_cast<char*>(heap_caps_malloc(kBatchBytes, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT));
    static unsigned long nextHistoryAttempt = 0;
    static uint32_t historyBackoffMs = 2000;
    if (batch && historyPending() && static_cast<long>(millis() - nextHistoryAttempt) >= 0) {
      const int code = uploadHistoryBatch(batch);
      if (code == 200 || code == 400 || code == 413) {
        historyBackoffMs = 2000;
        nextHistoryAttempt = millis() + 300;
      } else {
        nextHistoryAttempt = millis() + historyBackoffMs;
        historyBackoffMs = historyBackoffMs * 2 > 60000 ? 60000 : historyBackoffMs * 2;
      }
    }
    Packet packet;
    if (xQueueReceive(queue, &packet, pdMS_TO_TICKS(500)) != pdTRUE) continue;
    WiFiClientSecure client;
    client.setCACert(BeeNetworkConfig::ROOT_CA);
    client.setHandshakeTimeout(5);
    HTTPClient http;
    http.setConnectTimeout(5000);
    http.setTimeout(5000);
    http.setReuse(false);
    if (!http.begin(client, BeeNetworkConfig::INGEST_URL)) {
      Serial.println("[Supabase] No se pudo preparar HTTPS");
      vTaskDelay(pdMS_TO_TICKS(1000));
      continue;
    }
    http.addHeader("Content-Type", "application/json");
    http.addHeader("apikey", BeeNetworkConfig::PUBLISHABLE_KEY);
    http.addHeader("X-Bee-Token", BeeNetworkConfig::DEVICE_TOKEN);
    const int status = http.POST(reinterpret_cast<uint8_t*>(packet.body), strlen(packet.body));
    bool audioWanted = false;
    if (status == 200) {
      // El servidor indica si alguna app está escuchando: activa la subida de audio bajo demanda.
      const String reply = http.getString();
      audioWanted = reply.indexOf("\"audio\":true") >= 0;
      parseHistoryInterval(reply);
      if (audioWanted) BeeAudioStreamer::requestRemote(8000);
    }
    Serial.printf("[Supabase] secuencia=%lu HTTP=%d%s\n", static_cast<unsigned long>(packet.sequence), status,
                  audioWanted ? " audio=solicitado" : "");
    http.end();
    if (status != 200) vTaskDelay(pdMS_TO_TICKS(2000));
  }
}
}  // namespace

void begin() {
  if (!strlen(BeeNetworkConfig::WIFI_SSID) || !strlen(BeeNetworkConfig::DEVICE_TOKEN) ||
      !strlen(BeeNetworkConfig::ROOT_CA)) {
    Serial.println("[WiFi] Telemetría sin configurar; ejecutar tools/configure_telemetry.py");
    return;
  }
  histLock = xSemaphoreCreateMutex();
  histRing = static_cast<char*>(heap_caps_malloc(kHistSlot * kHistCapacity, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT));
  if (!histRing) Serial.println("[Historial] Sin PSRAM para el búfer; registro histórico desactivado");
  {
    Preferences prefs;
    if (prefs.begin("bee_hist", true)) {
      const uint32_t saved = prefs.getUInt("interval_s", 120);
      prefs.end();
      if (saved >= 30 && saved <= 3600) historyIntervalS = saved;
    }
  }
  Serial.printf("[Historial] Registro cada %lu s; búfer de %u muestras en PSRAM\n",
                static_cast<unsigned long>(historyIntervalS), static_cast<unsigned>(kHistCapacity));
  snprintf(bootId, sizeof(bootId), "%08lx%08lx", static_cast<unsigned long>(esp_random()), static_cast<unsigned long>(esp_random()));
  queue = xQueueCreate(1, sizeof(Packet));
  if (!queue) { Serial.println("[WiFi] No se pudo crear la cola"); return; }
  if (xTaskCreatePinnedToCore(sender, "bee-wifi", 12288, nullptr, 1, nullptr, 0) != pdPASS) {
    vQueueDelete(queue); queue = nullptr;
    Serial.println("[WiFi] No se pudo iniciar la tarea de red");
    return;
  }
  Serial.println("[WiFi] Telemetría HTTPS iniciada; cola de última muestra");
}

void publish(const Snapshot& snapshot) {
  const time_t now = time(nullptr);
  // Sin hora válida no hay marca temporal fiable: no se publica ni se registra.
  // Con hora válida se sigue registrando aunque se pierda el Wi-Fi (el RTC conserva la hora).
  if (!queue || now < 1700000000) return;
  const bool online = WiFi.status() == WL_CONNECTED;
  const uint64_t slot = static_cast<uint64_t>(now) / historyIntervalS;
  const bool recordHistory = histRing && slot != lastHistorySlot;
  if (!online && !recordHistory) return;
  JsonDocument doc;
  doc["schema_version"] = 1;
  doc["device_id"] = BeeNetworkConfig::DEVICE_ID;
  doc["boot_id"] = bootId;
  doc["sequence"] = ++sequence;
  doc["uptime_ms"] = static_cast<uint64_t>(esp_timer_get_time() / 1000);
  struct tm utc;
  gmtime_r(&now, &utc);
  char timestamp[25];
  strftime(timestamp, sizeof(timestamp), "%Y-%m-%dT%H:%M:%SZ", &utc);
  doc["sampled_at"] = timestamp;
  doc["interval_ms"] = BoardConfig::SENSOR_INTERVAL_MS;
  climate(doc["brood"].to<JsonObject>(), snapshot.brood);
  climate(doc["upper"].to<JsonObject>(), snapshot.upper);
  auto weight = doc["weight"].to<JsonObject>();
  weight["status"] = snapshot.weight.status;
  nullable(weight, "kg", snapshot.weight.kilograms);
  nullable(weight, "raw", snapshot.weight.raw);
  nullable(weight, "min", snapshot.weight.minimum);
  nullable(weight, "max", snapshot.weight.maximum);
  nullable(weight, "range", snapshot.weight.range);
  weight["tare"] = snapshot.weight.tare;
  char factorText[48];
  if (std::isfinite(snapshot.weight.factor)) {
    snprintf(factorText, sizeof(factorText), "%.6f", static_cast<double>(snapshot.weight.factor));
    weight["counts_per_kg"] = serialized(factorText);
  } else {
    weight["counts_per_kg"] = nullptr;
  }
  weight["reference_kg"] = snapshot.weight.reference;
  weight["gain"] = snapshot.weight.gain;
  weight["calibrated"] = snapshot.weight.calibrated;
  weight["provisional"] = true;
  weight["profile_version"] = 1;
  weight["profile_checksum"] = snapshot.weight.checksum;
  auto acceleration = doc["acceleration"].to<JsonObject>();
  acceleration["status"] = snapshot.acceleration.status;
  nullable(acceleration, "x_ms2", snapshot.acceleration.x);
  nullable(acceleration, "y_ms2", snapshot.acceleration.y);
  nullable(acceleration, "z_ms2", snapshot.acceleration.z);
  nullable(acceleration, "magnitude_ms2", snapshot.acceleration.magnitude);
  acceleration["output_rate_hz"] = 100;
  auto audio = doc["audio"].to<JsonObject>();
  audio["status"] = snapshot.audio.status;
  nullable(audio, "rms_channel0", snapshot.audio.channel0);
  nullable(audio, "rms_channel1", snapshot.audio.channel1);
  audio["words"] = snapshot.audio.words;
  audio["sample_rate_hz"] = 16000;
  doc["network"]["rssi_dbm"] = WiFi.RSSI();
  doc["network"]["ip"] = WiFi.localIP().toString();
  doc["network"]["audio_port"] = 8080;
  Packet packet;
  if (doc.overflowed() || measureJson(doc) >= sizeof(packet.body)) {
    Serial.println("[Supabase] Paquete demasiado grande; muestra descartada"); return;
  }
  packet.sequence = sequence;
  const size_t length = serializeJson(doc, packet.body, sizeof(packet.body));
  if (recordHistory) {
    lastHistorySlot = slot;
    historyPush(packet.body, length);
  }
  if (online) xQueueOverwrite(queue, &packet);
}

bool configureWifi(const char* newSsid, const char* newPass) {
  if (!newSsid || strlen(newSsid) == 0) return false;
  Preferences prefs;
  if (!prefs.begin("bee_wifi", false)) return false;
  prefs.putString("ssid", newSsid);
  prefs.putString("pass", newPass ? newPass : "");
  prefs.end();
  Serial.printf("[WiFi] Credenciales almacenadas en NVS: SSID='%s'\n", newSsid);
  WiFi.disconnect();
  delay(150);
  WiFi.begin(newSsid, newPass ? newPass : "");
  return true;
}

void resetWifiToDefault() {
  Preferences prefs;
  if (prefs.begin("bee_wifi", false)) {
    prefs.clear();
    prefs.end();
  }
  Serial.println("[WiFi] Credenciales NVS restablecidas al valor por defecto.");
  WiFi.disconnect();
  delay(150);
  WiFi.begin(BeeNetworkConfig::WIFI_SSID, BeeNetworkConfig::WIFI_PASSWORD);
}

void printWifiStatus() {
  Preferences prefs;
  String activeSsid = BeeNetworkConfig::WIFI_SSID;
  if (prefs.begin("bee_wifi", false)) {
    activeSsid = prefs.getString("ssid", BeeNetworkConfig::WIFI_SSID);
    prefs.end();
  }

  Serial.println("\n=== Estado Wi-Fi Apivance ===");
  Serial.printf("SSID configurado: %s\n", activeSsid.c_str());
  Serial.printf("Estado conexión : %s\n", (WiFi.status() == WL_CONNECTED) ? "CONECTADO" : "DESCONECTADO");
  if (WiFi.status() == WL_CONNECTED) {
    Serial.printf("Dirección IP    : %s\n", WiFi.localIP().toString().c_str());
    Serial.printf("Intensidad RSSI : %d dBm\n", WiFi.RSSI());
    Serial.printf("Dirección MAC   : %s\n", WiFi.macAddress().c_str());
    Serial.println("Puerto Audio PCM: 8080");
    Serial.printf("Audio remoto    : %s\n", BeeAudioStreamer::isRemoteActive() ? "ACTIVO" : "inactivo");
  } else {
    Serial.println("Esperando enlace con el punto de acceso...");
  }
  Serial.printf("Historial       : cada %lu s | pendientes=%u | confirmados=%lu | descartados=%lu\n",
                static_cast<unsigned long>(historyIntervalS), static_cast<unsigned>(historyPending()),
                static_cast<unsigned long>(historyStored), static_cast<unsigned long>(histDropped));
  Serial.println("=============================\n");
}

}  // namespace BeeTelemetry
