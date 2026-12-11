#pragma once
#include <Arduino.h>
#include <cstddef>
#include <driver/i2s.h>

namespace BeeAudioStreamer {

constexpr int AUDIO_STREAM_PORT = 8080;
constexpr int SAMPLE_RATE = 16000;
constexpr size_t SAMPLES_PER_CHUNK = 256; // 128 pares estéreo

// Audio remoto: bloques de 1 s, estéreo, IMA-ADPCM 4 bits (16 kB/s) hacia Supabase.
constexpr size_t REMOTE_FRAMES = 16000;
constexpr size_t REMOTE_CHANNELS = 2;
constexpr size_t REMOTE_HEADER = 12 + 4 * REMOTE_CHANNELS;
constexpr size_t REMOTE_BYTES = REMOTE_HEADER + REMOTE_CHANNELS * (REMOTE_FRAMES / 2);

bool begin(i2s_port_t port);
bool getRms(double& rms0, double& rms1, size_t& wordsRead);
bool isClientConnected();
// Mantiene la subida remota activa durante `durationMs` (renovado por las respuestas del servidor).
void requestRemote(uint32_t durationMs);
bool isRemoteActive();

}  // namespace BeeAudioStreamer
