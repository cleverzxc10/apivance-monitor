#include "audio_streamer.h"
#include "network_secrets.h"
#include <HTTPClient.h>
#include <WiFi.h>
#include <WiFiClient.h>
#include <WiFiClientSecure.h>
#include <WiFiServer.h>
#include <cmath>
#include <esp_heap_caps.h>

namespace BeeAudioStreamer {
namespace {

i2s_port_t g_i2s_port = I2S_NUM_0;
WiFiServer g_audio_server(AUDIO_STREAM_PORT);
WiFiClient g_client;

portMUX_TYPE g_rms_mux = portMUX_INITIALIZER_UNLOCKED;
double g_latest_rms0 = 0.0;
double g_latest_rms1 = 0.0;
size_t g_total_words = 0;
bool g_client_active = false;
bool g_running = false;
bool g_server_started = false;

// ---------------------------------------------------------------------------
// Audio remoto bajo demanda (ESP32 -> HTTPS -> bee-audio -> Realtime -> apps)
// ---------------------------------------------------------------------------
volatile uint32_t g_remote_until_ms = 0;
volatile bool g_remote_flag = false;
QueueHandle_t g_free_chunks = nullptr;   // Búferes libres (punteros)
QueueHandle_t g_ready_chunks = nullptr;  // Bloques listos para subir
constexpr int kChunkPool = 3;

// Tablas estándar IMA/DVI ADPCM.
const int16_t kStepTable[89] = {
    7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
    50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
    337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
    2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
    15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767};
const int8_t kIndexTable[16] = {-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8};

struct AdpcmState {
  int32_t predictor = 0;
  int32_t index = 0;
};

inline uint8_t adpcmEncode(AdpcmState& s, int16_t sample) {
  int32_t step = kStepTable[s.index];
  int32_t diff = static_cast<int32_t>(sample) - s.predictor;
  uint8_t code = 0;
  if (diff < 0) { code = 8; diff = -diff; }
  int32_t delta = step >> 3;
  if (diff >= step) { code |= 4; diff -= step; delta += step; }
  step >>= 1;
  if (diff >= step) { code |= 2; diff -= step; delta += step; }
  step >>= 1;
  if (diff >= step) { code |= 1; delta += step; }
  s.predictor += (code & 8) ? -delta : delta;
  if (s.predictor > 32767) s.predictor = 32767;
  else if (s.predictor < -32768) s.predictor = -32768;
  s.index += kIndexTable[code];
  if (s.index < 0) s.index = 0;
  else if (s.index > 88) s.index = 88;
  return code;
}

inline void put16(uint8_t* p, uint16_t v) { p[0] = v & 0xFF; p[1] = v >> 8; }
inline void put32(uint8_t* p, uint32_t v) { for (int i = 0; i < 4; ++i) p[i] = (v >> (8 * i)) & 0xFF; }

// Formato del bloque (little-endian):
//  0 'B' 1 'A' 2 versión=1 3 canales | 4..7 secuencia | 8..9 Hz | 10..11 tramas por canal
//  12.. por canal: predictor int16, índice uint8, reservado | datos ADPCM planos por canal,
//  nibble bajo = muestra par.
struct RemoteEncoder {
  uint8_t* chunk = nullptr;
  size_t frame = 0;
  uint32_t sequence = 0;
  AdpcmState state[REMOTE_CHANNELS];

  void beginChunk() {
    chunk[0] = 'B'; chunk[1] = 'A'; chunk[2] = 1; chunk[3] = REMOTE_CHANNELS;
    put32(chunk + 4, ++sequence);
    put16(chunk + 8, SAMPLE_RATE);
    put16(chunk + 10, REMOTE_FRAMES);
    for (size_t c = 0; c < REMOTE_CHANNELS; ++c) {
      uint8_t* h = chunk + 12 + 4 * c;
      put16(h, static_cast<uint16_t>(static_cast<int16_t>(state[c].predictor)));
      h[2] = static_cast<uint8_t>(state[c].index);
      h[3] = 0;
    }
    frame = 0;
  }

  // Devuelve true cuando el bloque está completo.
  bool push(int16_t left, int16_t right) {
    const int16_t in[2] = {left, right};
    for (size_t c = 0; c < REMOTE_CHANNELS; ++c) {
      uint8_t* data = chunk + REMOTE_HEADER + c * (REMOTE_FRAMES / 2);
      const uint8_t code = adpcmEncode(state[c], in[c]);
      if ((frame & 1U) == 0) data[frame >> 1] = code;
      else data[frame >> 1] |= static_cast<uint8_t>(code << 4);
    }
    return ++frame >= REMOTE_FRAMES;
  }
};

bool remoteWanted() {
  return g_remote_flag && static_cast<int32_t>(g_remote_until_ms - millis()) > 0;
}

void uploadTask(void*) {
  WiFiClientSecure tls;
  tls.setCACert(BeeNetworkConfig::ROOT_CA);
  tls.setHandshakeTimeout(8);
  HTTPClient http;
  http.setReuse(true);  // Conexión TLS persistente: evita un handshake por bloque.
  http.setConnectTimeout(6000);
  http.setTimeout(6000);
  uint32_t failures = 0;
  for (;;) {
    uint8_t* chunk = nullptr;
    if (xQueueReceive(g_ready_chunks, &chunk, portMAX_DELAY) != pdTRUE || !chunk) continue;
    if (WiFi.status() == WL_CONNECTED && http.begin(tls, BeeNetworkConfig::AUDIO_URL)) {
      http.addHeader("Content-Type", "application/octet-stream");
      http.addHeader("apikey", BeeNetworkConfig::PUBLISHABLE_KEY);
      http.addHeader("X-Bee-Token", BeeNetworkConfig::DEVICE_TOKEN);
      const int status = http.POST(chunk, REMOTE_BYTES);
      if (status == 200) {
        failures = 0;
        if (http.getString().indexOf("\"listen\":true") >= 0) requestRemote(8000);
        else g_remote_flag = false;  // Nadie escucha: se detiene sin esperar al plazo.
      } else {
        ++failures;
        Serial.printf("[AudioRemoto] HTTP=%d\n", status);
        http.end();
        tls.stop();
        if (failures > 3) vTaskDelay(pdMS_TO_TICKS(2000));
      }
      http.end();
    }
    xQueueSend(g_free_chunks, &chunk, 0);
  }
}

bool startRemoteInfrastructure() {
  if (!strlen(BeeNetworkConfig::AUDIO_URL) || !strlen(BeeNetworkConfig::DEVICE_TOKEN)) {
    Serial.println("[AudioRemoto] Sin AUDIO_URL; ejecutar tools/configure_telemetry.py");
    return false;
  }
  g_free_chunks = xQueueCreate(kChunkPool, sizeof(uint8_t*));
  g_ready_chunks = xQueueCreate(kChunkPool, sizeof(uint8_t*));
  if (!g_free_chunks || !g_ready_chunks) return false;
  for (int i = 0; i < kChunkPool; ++i) {
    // Los bloques (16 kB) se ubican en PSRAM para no consumir RAM interna necesaria para TLS.
    uint8_t* buf = static_cast<uint8_t*>(heap_caps_malloc(REMOTE_BYTES, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT));
    if (!buf) buf = static_cast<uint8_t*>(malloc(REMOTE_BYTES));
    if (!buf) return false;
    xQueueSend(g_free_chunks, &buf, 0);
  }
  return xTaskCreatePinnedToCore(uploadTask, "bee-audio-up", 8192, nullptr, 1, nullptr, 0) == pdPASS;
}

void audioTask(void*) {
  int32_t raw_buffer[SAMPLES_PER_CHUNK];
  int16_t pcm_buffer[SAMPLES_PER_CHUNK];

  const bool remoteReady = startRemoteInfrastructure();
  RemoteEncoder encoder;
  bool wasRemote = false;

  // Filtro DC-blocker de 1 polo para ambos canales: y[n] = x[n] - x[n-1] + R * y[n-1]
  // R = 0.995 a 16 kHz proporciona corte a ~12.7 Hz eliminando todo offset DC del INMP441
  float dc_x[2] = {0.0f, 0.0f};
  float dc_y[2] = {0.0f, 0.0f};

  // Acumuladores de RMS integrados cada ~250 ms
  double sum_l = 0.0, sum_r = 0.0;
  double sum_sq_l = 0.0, sum_sq_r = 0.0;
  size_t count_l = 0, count_r = 0;
  unsigned long last_rms_update = millis();

  for (;;) {
    // 1. Iniciar servidor sólo cuando lwIP/Wi-Fi esté plenamente conectado
    if (WiFi.status() == WL_CONNECTED && !g_server_started) {
      g_audio_server.begin();
      g_server_started = true;
      Serial.printf("[AudioServer] Servidor PCM iniciado en puerto %d (IP=%s)\n",
                    AUDIO_STREAM_PORT, WiFi.localIP().toString().c_str());
    } else if (WiFi.status() != WL_CONNECTED && g_server_started) {
      g_server_started = false;
    }

    // 2. Gestión de clientes entrantes (escucha directa en la red local)
    if (g_server_started && g_audio_server.hasClient()) {
      WiFiClient newClient = g_audio_server.available();
      if (newClient) {
        if (g_client && g_client.connected()) {
          g_client.stop();
        }
        g_client = newClient;
        g_client.setNoDelay(true);
        g_client.setTimeout(1);

        // Descartar cabeceras HTTP entrantes
        unsigned long reqStart = millis();
        while (g_client.connected() && millis() - reqStart < 250) {
          if (g_client.available()) {
            String line = g_client.readStringUntil('\n');
            if (line == "\r" || line.length() == 0) break;
          } else {
            vTaskDelay(pdMS_TO_TICKS(5));
          }
        }

        g_client.print(
            "HTTP/1.1 200 OK\r\n"
            "Content-Type: audio/l16;rate=16000;channels=2\r\n"
            "Access-Control-Allow-Origin: *\r\n"
            "Connection: close\r\n\r\n");

        portENTER_CRITICAL(&g_rms_mux);
        g_client_active = true;
        portEXIT_CRITICAL(&g_rms_mux);

        Serial.printf("[AudioServer] Cliente conectado desde %s -> transmitiendo PCM en vivo\n",
                      g_client.remoteIP().toString().c_str());
      }
    }

    // Arranque / parada del codificador remoto.
    const bool remote = remoteReady && remoteWanted();
    if (remote && !wasRemote) {
      encoder.chunk = nullptr;
      Serial.println("[AudioRemoto] Una app solicita audio: subida activada");
    } else if (!remote && wasRemote) {
      if (encoder.chunk) { xQueueSend(g_free_chunks, &encoder.chunk, 0); encoder.chunk = nullptr; }
      Serial.println("[AudioRemoto] Sin oyentes: subida detenida");
    }
    wasRemote = remote;

    // 3. Lectura de I2S (único consumidor de I2S para evitar colisiones DMA)
    size_t bytes_read = 0;
    const esp_err_t err = i2s_read(g_i2s_port, raw_buffer, sizeof(raw_buffer), &bytes_read, pdMS_TO_TICKS(40));

    if (err == ESP_OK && bytes_read > 0) {
      const size_t words = bytes_read / sizeof(int32_t);

      for (size_t i = 0; i < words; ++i) {
        const size_t ch = (i & 1U); // 0 = Izquierdo (Cría), 1 = Derecho (Piquera)
        const int32_t sample = raw_buffer[i];

        // INMP441: 24 bits MSB en palabra de 32 bits.
        const float in_sample = static_cast<float>(sample >> 13);
        const float out_sample = in_sample - dc_x[ch] + 0.995f * dc_y[ch];
        dc_x[ch] = in_sample;
        dc_y[ch] = out_sample;

        int32_t scaled = static_cast<int32_t>(out_sample);
        if (scaled > 32767) scaled = 32767;
        else if (scaled < -32768) scaled = -32768;
        pcm_buffer[i] = static_cast<int16_t>(scaled);

        const double s = static_cast<double>(out_sample);
        if (ch == 0) {
          sum_l += s;
          sum_sq_l += s * s;
          ++count_l;
        } else {
          sum_r += s;
          sum_sq_r += s * s;
          ++count_r;
        }
      }

      // Codificación remota por pares estéreo completos.
      if (remote) {
        for (size_t i = 0; i + 1 < words; i += 2) {
          if (!encoder.chunk) {
            if (xQueueReceive(g_free_chunks, &encoder.chunk, 0) != pdTRUE) break;  // Subida atrasada: se descarta
            encoder.beginChunk();
          }
          if (encoder.push(pcm_buffer[i], pcm_buffer[i + 1])) {
            if (xQueueSend(g_ready_chunks, &encoder.chunk, 0) != pdTRUE) xQueueSend(g_free_chunks, &encoder.chunk, 0);
            encoder.chunk = nullptr;
          }
        }
      }

      // Transmisión directa por socket (red local)
      if (g_client && g_client.connected()) {
        const size_t to_write = words * sizeof(int16_t);
        const size_t written = g_client.write(reinterpret_cast<const uint8_t*>(pcm_buffer), to_write);
        if (written != to_write) {
          g_client.stop();
          portENTER_CRITICAL(&g_rms_mux);
          g_client_active = false;
          portEXIT_CRITICAL(&g_rms_mux);
          Serial.println("[AudioServer] Cliente desconectado");
        }
      } else if (g_client_active) {
        portENTER_CRITICAL(&g_rms_mux);
        g_client_active = false;
        portEXIT_CRITICAL(&g_rms_mux);
      }
    } else {
      vTaskDelay(pdMS_TO_TICKS(5));
    }

    // 4. Actualización periódica de RMS para telemetría Supabase
    const unsigned long now = millis();
    if (now - last_rms_update >= 250) {
      last_rms_update = now;
      if (count_l > 0 && count_r > 0) {
        const double mean_l = sum_l / count_l;
        const double mean_r = sum_r / count_r;
        const double var_l = (sum_sq_l / count_l) - (mean_l * mean_l);
        const double var_r = (sum_sq_r / count_r) - (mean_r * mean_r);

        portENTER_CRITICAL(&g_rms_mux);
        g_latest_rms0 = (var_l > 0.0) ? std::sqrt(var_l) : 0.0;
        g_latest_rms1 = (var_r > 0.0) ? std::sqrt(var_r) : 0.0;
        g_total_words += (count_l + count_r);
        portEXIT_CRITICAL(&g_rms_mux);
      }
      sum_l = sum_r = 0.0;
      sum_sq_l = sum_sq_r = 0.0;
      count_l = count_r = 0;
    }
  }
}

}  // namespace

bool begin(i2s_port_t port) {
  g_i2s_port = port;
  if (g_running) return true;

  const BaseType_t res = xTaskCreatePinnedToCore(
      audioTask, "bee-audio", 8192, nullptr, 2, nullptr, 1);
  if (res == pdPASS) {
    g_running = true;
    return true;
  }
  return false;
}

bool getRms(double& rms0, double& rms1, size_t& wordsRead) {
  if (!g_running) return false;
  portENTER_CRITICAL(&g_rms_mux);
  rms0 = g_latest_rms0;
  rms1 = g_latest_rms1;
  wordsRead = 512;  // Ventana de análisis estándar aceptada por Supabase (<= 8192)
  portEXIT_CRITICAL(&g_rms_mux);
  return true;
}

bool isClientConnected() {
  bool active = false;
  portENTER_CRITICAL(&g_rms_mux);
  active = g_client_active;
  portEXIT_CRITICAL(&g_rms_mux);
  return active;
}

void requestRemote(uint32_t durationMs) {
  g_remote_until_ms = millis() + durationMs;
  g_remote_flag = true;
}

bool isRemoteActive() { return remoteWanted(); }

}  // namespace BeeAudioStreamer
