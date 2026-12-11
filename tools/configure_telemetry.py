#!/usr/bin/env python3
"""Genera las configuraciones privadas del firmware y del visor Android."""
import json
from pathlib import Path

root = Path(__file__).resolve().parents[1]
path = root / ".secrets/bee.local.json"
if not path.exists():
    raise SystemExit("Falta .secrets/bee.local.json; configurar Wi-Fi y capacidades del dispositivo.")
c = json.loads(path.read_text(encoding="utf-8"))
required = ("wifi_ssid", "wifi_password", "supabase_url", "publishable_key", "device_id", "device_token", "viewer_token")
if any(not isinstance(c.get(key), str) or not c[key] for key in required):
    raise SystemExit("La configuración privada está incompleta.")
if not c["supabase_url"].startswith("https://"):
    raise SystemExit("Supabase debe usar HTTPS.")
ca = next((c for c in (root / ".secrets/GTS_Root_R4.pem", root / "config/GTS_Root_R4.pem", Path("/etc/ssl/certs/GTS_Root_R4.pem")) if c.exists()), None)
if ca is None:
    raise SystemExit("Falta la CA GTS Root R4 en el almacén de confianza del sistema.")
entries = {
    "WIFI_SSID": c["wifi_ssid"], "WIFI_PASSWORD": c["wifi_password"],
    "INGEST_URL": c["supabase_url"].rstrip("/") + "/functions/v1/bee-ingest?device_id=" + c["device_id"],
    "AUDIO_URL": c["supabase_url"].rstrip("/") + "/functions/v1/bee-audio?device_id=" + c["device_id"],
    "HISTORY_URL": c["supabase_url"].rstrip("/") + "/functions/v1/bee-history?device_id=" + c["device_id"],
    "DEVICE_ID": c["device_id"], "DEVICE_TOKEN": c["device_token"],
    "PUBLISHABLE_KEY": c["publishable_key"], "ROOT_CA": ca.read_text(),
}
header = "#pragma once\nnamespace BeeNetworkConfig {\n"
for name, value in entries.items():
    header += f"constexpr char {name}[] = {json.dumps(value, ensure_ascii=True)};\n"
header += "}\n"
destination = root / ".secrets/firmware_secrets.h"
if not destination.exists() or destination.read_text() != header:
    destination.write_text(header, encoding="utf-8")
destination.chmod(0o600)
props = {
    "supabase.url": c["supabase_url"], "supabase.publishableKey": c["publishable_key"],
    "bee.deviceId": c["device_id"], "bee.viewerToken": c["viewer_token"],
}
def escape(value: str) -> str:
    return value.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r")
destination = root / "android/bee.local.properties"
properties = "".join(f"{key}={escape(value)}\n" for key, value in props.items())
if not destination.exists() or destination.read_text() != properties:
    destination.write_text(properties, encoding="utf-8")
destination.chmod(0o600)
path.chmod(0o600)
print("Configuraciones de ESP32 y Android generadas; no se muestran claves ni contraseñas.")
