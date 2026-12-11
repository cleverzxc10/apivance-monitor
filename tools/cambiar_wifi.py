#!/usr/bin/env python3
"""
=============================================================================
             APIVANCE - UTILIDAD DE CONFIGURACIÓN WI-FI RÁPIDA
=============================================================================
Permite cambiar la red Wi-Fi del dispositivo ESP32-S3 conectándolo vía USB,
sin necesidad de recompilar el firmware ni alterar código.

Uso Interactivo:
    python3 cambiar_wifi.py

Uso por Línea de Comandos:
    python3 cambiar_wifi.py --ssid "MiRed" --password "Clave123" [--port /dev/ttyACM0]
=============================================================================
"""

import sys
import os
import time
import argparse
import getpass
import json
from pathlib import Path

# Intentar importar pyserial, buscando en entornos locales si es necesario
try:
    import serial
    import serial.tools.list_ports
except ImportError:
    # Buscar en el virtualenv local si existe
    script_dir = Path(__file__).resolve().parent
    repo_root = script_dir.parent
    venv_site = repo_root / ".venv/lib"
    found = False
    if venv_site.exists():
        for p in venv_site.glob("python*/site-packages"):
            if p.exists() and str(p) not in sys.path:
                sys.path.insert(0, str(p))
                try:
                    import serial
                    import serial.tools.list_ports
                    found = True
                    break
                except ImportError:
                    pass
    if not found:
        print("\n[!] Error: Se requiere el paquete 'pyserial'.")
        print("    Instálalo ejecutando: pip install pyserial\n")
        sys.exit(1)


def find_esp32_ports():
    """Busca puertos serie que coincidan con el ESP32-S3."""
    ports = list(serial.tools.list_ports.comports())
    candidates = []
    for port in ports:
        desc = (port.description or "").lower()
        hwid = (port.hwid or "").lower()
        # El ESP32-S3 con USB CDC suele identificarse por 303a:1001 o 'espressif' o 'usb jtag/serial'
        if "303a" in hwid or "espressif" in desc or "usb jtag" in desc or "acm" in port.device.lower() or "usb" in port.device.lower():
            candidates.append(port.device)
    if not candidates and ports:
        candidates = [p.device for p in ports]
    return candidates


def update_local_secrets_file(ssid, password):
    """Actualiza .secrets/bee.local.json si existe en el entorno del proyecto."""
    try:
        script_dir = Path(__file__).resolve().parent
        for candidate_root in [script_dir.parent, script_dir]:
            secrets_file = candidate_root / ".secrets/bee.local.json"
            if secrets_file.exists():
                data = json.loads(secrets_file.read_text())
                data["wifi_ssid"] = ssid
                data["wifi_password"] = password
                secrets_file.write_text(json.dumps(data, indent=2) + "\n")
                print(f"[*] Archivo local '{secrets_file.name}' actualizado en sincronía.")
                break
    except Exception as e:
        pass


def configure_wifi_over_serial(port_name, ssid, password, timeout=20):
    """Envía el comando de configuración Wi-Fi al ESP32 y monitorea la respuesta."""
    print(f"\n[+] Abriendo puerto serie {port_name} a 115200 baudios...")
    try:
        ser = serial.Serial(port_name, 115200, timeout=1.0)
    except Exception as err:
        print(f"[!] Error al abrir {port_name}: {err}")
        return False

    time.sleep(1.2)  # Esperar estabilización de USB CDC
    ser.reset_input_buffer()

    print(f"[+] Enviando credenciales Wi-Fi: SSID='{ssid}'...")
    # Comando aceptado por el firmware: wifi "SSID" "PASSWORD"
    cmd = f'wifi "{ssid}" "{password}"\n'
    ser.write(cmd.encode("utf-8"))
    ser.flush()

    print("[+] Esperando confirmación y asignación de IP...")
    start_time = time.time()
    connected = False
    assigned_ip = None
    assigned_rssi = None

    while time.time() - start_time < timeout:
        line = ser.readline().decode("utf-8", errors="replace").strip()
        if not line:
            continue
        print(f"    [ESP32] {line}")

        if "Conectado; IP=" in line or "Dirección IP" in line or "CONECTADO OK" in line:
            connected = True
            # Intentar extraer la IP
            if "IP=" in line:
                try:
                    assigned_ip = line.split("IP=")[1].split()[0]
                except Exception:
                    pass
            if "RSSI=" in line:
                try:
                    assigned_rssi = line.split("RSSI=")[1].split()[0]
                except Exception:
                    pass

        if "Servidor PCM iniciado en puerto 8080" in line or (connected and assigned_ip):
            break

    # Pedir estado explícito si conectó
    if connected:
        time.sleep(0.5)
        ser.write(b"w\n")
        time.sleep(0.5)
        while ser.in_waiting:
            info_line = ser.readline().decode("utf-8", errors="replace").strip()
            if "Dirección IP" in info_line and not assigned_ip:
                assigned_ip = info_line.split(":")[-1].strip()
            if "Intensidad RSSI" in info_line and not assigned_rssi:
                assigned_rssi = info_line.split(":")[-1].strip()

    ser.close()

    print("\n" + "=" * 60)
    if connected:
        print("[OK] ¡CONFIGURACIÓN COMPLETADA CON ÉXITO!")
        print(f"     Red Wi-Fi       : {ssid}")
        if assigned_ip:
            print(f"     IP Asignada     : {assigned_ip}")
        if assigned_rssi:
            print(f"     Señal RSSI      : {assigned_rssi}")
        print("     Puerto Audio    : 8080 (Streaming PCM en vivo)")
        print("     Persistencia    : Guardado en NVS (Flash permanente)")
        print("=" * 60 + "\n")
        update_local_secrets_file(ssid, password)
        return True
    else:
        print("[!] No se recibió confirmación de conexión en el tiempo límite.")
        print("    Verifique que el SSID y la contraseña sean correctos y que la red sea de 2.4 GHz.")
        print("=" * 60 + "\n")
        return False


def main():
    parser = argparse.ArgumentParser(description="Configuración rápida de Wi-Fi para Apivance ESP32-S3")
    parser.add_argument("--ssid", "-s", help="Nombre de la red Wi-Fi (SSID)", default=None)
    parser.add_argument("--password", "-p", help="Contraseña de la red Wi-Fi", default=None)
    parser.add_argument("--port", help="Puerto serie (ej. /dev/ttyACM0 o COM3)", default=None)
    args = parser.parse_args()

    print("\n" + "=" * 60)
    print("      APIVANCE ESP32-S3 - CONFIGURADOR DE WI-FI")
    print("=" * 60)

    # 1. Determinar puerto
    port = args.port
    if not port:
        candidates = find_esp32_ports()
        if not candidates:
            print("[!] No se detectó ningún dispositivo serie ESP32 conectado por USB.")
            print("    Conecte el ESP32 mediante cable USB de datos y vuelva a intentar.")
            sys.exit(1)
        elif len(candidates) == 1:
            port = candidates[0]
            print(f"[*] Puerto ESP32 detectado automáticamente: {port}")
        else:
            print("[*] Varios dispositivos serie detectados:")
            for i, p in enumerate(candidates, 1):
                print(f"    {i}. {p}")
            choice = input(f"Seleccione el puerto (1-{len(candidates)}) [1]: ").strip()
            idx = int(choice) - 1 if choice.isdigit() and 1 <= int(choice) <= len(candidates) else 0
            port = candidates[idx]

    # 2. Solicitar credenciales si no se pasaron por CLI
    ssid = args.ssid
    if not ssid:
        ssid = input("\nIngrese el nombre de la red Wi-Fi (SSID): ").strip()
        while not ssid:
            ssid = input("El SSID no puede estar vacío. Ingrese el SSID: ").strip()

    password = args.password
    if password is None:
        password = getpass.getpass("Ingrese la contraseña Wi-Fi (oculta al escribir): ").strip()

    # 3. Configurar
    configure_wifi_over_serial(port, ssid, password)


if __name__ == "__main__":
    main()
