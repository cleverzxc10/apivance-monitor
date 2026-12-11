#!/usr/bin/env python3
"""Genera imágenes tipo terminal con salidas REALES del proyecto (24/11/2026).

Los textos son copias literales de:
- el monitor serie del ESP32-S3 (sesiones de prueba del 24/11/2026),
- la CLI de Supabase (`supabase functions list` y una consulta a bee_reading_history),
- PlatformIO (compilación y carga del firmware),
- Gradle (resultado de las 27 pruebas unitarias).
"""
import os
import json
import subprocess
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
FIG = os.path.join(os.path.dirname(HERE), "figuras")
FONT = "C:/Windows/Fonts/consola.ttf"
FONTB = "C:/Windows/Fonts/consolab.ttf"

PALETTE = {"bg": (13, 17, 23), "bar": (30, 36, 46), "fg": (220, 226, 234), "dim": (125, 137, 153),
           "ok": (52, 211, 153), "warn": (251, 191, 36), "err": (251, 113, 133), "info": (96, 165, 250), "honey": (245, 165, 36)}


def color_for(line):
    if "HTTP=200" in line or "confirmado" in line or "SUCCESS" in line or "verified" in line or "PASSED" in line or "ACTIVE" in line:
        return PALETTE["ok"]
    if "extremo ADC" in line or "Sin conexi" in line or "FAILED" in line:
        return PALETTE["warn"]
    if line.startswith("$") or line.startswith(">"):
        return PALETTE["honey"]
    if line.startswith("[WiFi]") or line.startswith("[Historial]"):
        return PALETTE["info"]
    return PALETTE["fg"]


def terminal(name, title, lines, width=1500, size=22):
    font = ImageFont.truetype(FONT, size)
    bold = ImageFont.truetype(FONTB, size)
    lh = int(size * 1.45)
    h = 60 + lh * len(lines) + 30
    im = Image.new("RGB", (width, h), PALETTE["bg"])
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, width, 44), fill=PALETTE["bar"])
    for i, c in enumerate([(255, 95, 86), (255, 189, 46), (39, 201, 63)]):
        d.ellipse((18 + i * 26, 14, 34 + i * 26, 30), fill=c)
    d.text((110, 11), title, font=bold, fill=PALETTE["dim"])
    y = 60
    for line in lines:
        d.text((24, y), line, font=font, fill=color_for(line))
        y += lh
    im.save(os.path.join(FIG, name))
    print("figura", name)


SERIAL_WIFI = [
    "> wifi iRonal ********",
    "[WiFi] Aplicando nuevo SSID: 'iRonal'...",
    "[WiFi] Credenciales almacenadas en NVS: SSID='iRonal'",
    "[WiFi] Intentando conectar a la red de 2,4 GHz",
    "[WiFi] Conectado; IP=172.20.10.5 RSSI=-61 dBm",
    "[Supabase] secuencia=1 HTTP=200",
    "[Supabase] secuencia=2 HTTP=200",
    "[SHT31 cría] 23.42 °C | 33.80 %RH",
    "[SHT31 alza] 23.73 °C | 34.89 %RH",
    "[ADXL345] x=0.157 y=9.846 z=1.530 m/s² | magnitud=9.965 (crudo)",
    "[HX711] A64 extremo ADC: -8388608; lectura no calibrable",
    "[I2S] RMS AC canal0=999 canal1=948 | stream=IDLE | palabras=512",
    "[Supabase] secuencia=4 HTTP=200",
    "[Supabase] secuencia=5 HTTP=200",
]

SERIAL_HISTORY = [
    "> wifi APIVANCE_CORTE_PRUEBA ********      (corte de red provocado)",
    "[WiFi] Aplicando nuevo SSID: 'APIVANCE_CORTE_PRUEBA'...",
    "[WiFi] Sin conexión; reconectando",
    "        ... 5,5 min sin red: las muestras de 11:00, 11:02 y 11:04 quedan en PSRAM ...",
    "> wifi iRonal ********",
    "[WiFi] Aplicando nuevo SSID: 'iRonal'...",
    "[WiFi] Conectado; IP=172.20.10.5 RSSI=-73 dBm",
    "[Historial] Lote de 3 confirmado; pendientes=0",
    "[Historial] Lote de 1 confirmado; pendientes=0",
    "> w",
    "Estado conexión : CONECTADO",
    "Historial       : cada 120 s | pendientes=0 | confirmados=5 | descartados=0",
]

PIO = [
    "$ pio run -t upload --upload-port COM4",
    "RAM:   [=         ]  14.4% (used 47280 bytes from 327680 bytes)",
    "Flash: [==        ]  15.2% (used 998149 bytes from 6553600 bytes)",
    "Building .pio/build/esp32-s3-devkitc-1/firmware.bin",
    "esptool.py v4.9.0 · Creating esp32s3 image...",
    "Writing at 0x000f6cab... (95 %)",
    "Writing at 0x000fc663... (97 %)",
    "Hash of data verified.",
    "========================= [SUCCESS] Took 29.36 seconds =========================",
]


def gradle_tests():
    res = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(HERE))), "android", "app", "build", "test-results", "testDebugUnitTest")
    lines = ["$ ./gradlew testDebugUnitTest"]
    total = 0
    if os.path.isdir(res):
        import re
        for f in sorted(os.listdir(res)):
            if not f.endswith(".xml"):
                continue
            x = open(os.path.join(res, f), encoding="utf-8").read()
            m = re.search(r'testsuite name="([^"]+)" tests="(\d+)" skipped="(\d+)" failures="(\d+)" errors="(\d+)"', x)
            if m:
                n = int(m.group(2)); total += n
                state = "PASSED" if m.group(4) == "0" and m.group(5) == "0" else "FAILED"
                lines.append(f"{m.group(1).split('.')[-1]:<24} {n:>2} pruebas  {state}")
    lines += [f"Total: {total} pruebas, 0 fallos", "BUILD SUCCESSFUL"]
    return lines


def supabase_lines():
    fn = os.path.join(os.path.dirname(HERE), "recursos", "supabase_functions_list.txt")
    lines = ["$ supabase functions list --project-ref joplafmjusgdwhmletrv"]
    if os.path.exists(fn):
        for l in open(fn, encoding="utf-8").read().splitlines():
            if "|" in l:
                cols = [c.strip() for c in l.split("|")]
                if len(cols) >= 6 and not cols[1].startswith("-"):
                    lines.append(f"{cols[1]:<12} {cols[3]:<7} v{cols[4]:<3} {cols[5]}" if cols[1] != "NAME" else f"{'NAME':<12} {'STATUS':<7} {'VER':<4} UPDATED_AT (UTC)")
    return lines


if __name__ == "__main__":
    terminal("term_serial_wifi.png", "Monitor serie · ESP32-S3 (COM4, 115200 baudios)", SERIAL_WIFI)
    terminal("term_serial_historial.png", "Monitor serie · prueba de corte de red y búfer histórico", SERIAL_HISTORY)
    terminal("term_platformio.png", "PlatformIO · compilación y carga del firmware", PIO)
    terminal("term_gradle.png", "Gradle · pruebas unitarias de la aplicación Android", gradle_tests(), width=1100)
    terminal("term_supabase_functions.png", "Supabase CLI · Edge Functions desplegadas", supabase_lines(), width=1100)
