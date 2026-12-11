#pragma once
// Configuración privada generada por tools/configure_telemetry.py (.secrets/ no se versiona).
// Las constantes tienen enlace interno, así que este encabezado puede incluirse en varias unidades.
#if __has_include("../.secrets/firmware_secrets.h")
#include "../.secrets/firmware_secrets.h"
#else
namespace BeeNetworkConfig {
constexpr char WIFI_SSID[] = "";
constexpr char WIFI_PASSWORD[] = "";
constexpr char INGEST_URL[] = "";
constexpr char AUDIO_URL[] = "";
constexpr char HISTORY_URL[] = "";
constexpr char DEVICE_ID[] = "";
constexpr char DEVICE_TOKEN[] = "";
constexpr char PUBLISHABLE_KEY[] = "";
constexpr char ROOT_CA[] = "";
}
#endif
