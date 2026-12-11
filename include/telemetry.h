#pragma once
#include <Arduino.h>
#include <cmath>

namespace BeeTelemetry {
struct Climate {
  const char* status = "unavailable";
  float temperature = NAN;
  float humidity = NAN;
  Climate(const char* state = "unavailable", float t = NAN, float h = NAN)
      : status(state), temperature(t), humidity(h) {}
};
struct Weight {
  const char* status = "unavailable";
  double kilograms = NAN;
  double raw = NAN;
  double minimum = NAN;
  double maximum = NAN;
  double range = NAN;
  int32_t tare = 0;
  float factor = NAN;
  float reference = 0;
  uint8_t gain = 64;
  bool calibrated = false;
  char checksum[9] = {};
};
struct Acceleration {
  const char* status = "unavailable";
  float x = NAN, y = NAN, z = NAN, magnitude = NAN;
  Acceleration(const char* state = "unavailable", float vx = NAN, float vy = NAN, float vz = NAN, float total = NAN)
      : status(state), x(vx), y(vy), z(vz), magnitude(total) {}
};
struct Audio {
  const char* status = "unavailable";
  double channel0 = NAN, channel1 = NAN;
  size_t words = 0;
  Audio(const char* state = "unavailable", double rms0 = NAN, double rms1 = NAN, size_t count = 0)
      : status(state), channel0(rms0), channel1(rms1), words(count) {}
};
struct Snapshot {
  Climate brood, upper;
  Weight weight;
  Acceleration acceleration;
  Audio audio;
};
void begin();
void publish(const Snapshot& snapshot);
bool configureWifi(const char* newSsid, const char* newPass);
void resetWifiToDefault();
void printWifiStatus();
}  // namespace BeeTelemetry
