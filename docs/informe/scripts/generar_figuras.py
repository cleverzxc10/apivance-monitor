#!/usr/bin/env python3
"""Genera las figuras del informe a partir de recursos reales del proyecto Apivance.

- Recorta las fotografías de campo (quita las barras negras laterales de los cuadros de video).
- Recorta el logotipo de la UNAJ con el mismo encuadre de la portada de template.docx.
- Prepara las capturas reales de la aplicación Android.
- Simula la respuesta en frecuencia de la cadena de acondicionamiento de audio (mismos coeficientes que la app).
- Calcula el espectro del audio real recibido por Internet desde el ESP32-S3.
- Ejecuta el simulador de colmena del repositorio (tools/ml/hive_simulator.py).
- Grafica la serie histórica real almacenada en Supabase (si se dispone de credenciales).

Uso: python generar_figuras.py  (desde docs/informe/scripts)
"""
import glob
import json
import math
import os
import sys
import urllib.parse
import urllib.request
import wave
from datetime import datetime, timedelta, timezone

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
import matplotlib.dates as mdates
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
DOC = os.path.dirname(HERE)
ROOT = os.path.dirname(os.path.dirname(DOC))  # raíz del repositorio
FIG = os.path.join(DOC, "figuras")
os.makedirs(FIG, exist_ok=True)

plt.rcParams.update({
    "font.family": "serif", "font.serif": ["Times New Roman", "DejaVu Serif"],
    "font.size": 10, "axes.grid": True, "grid.alpha": 0.3, "figure.dpi": 150,
    "axes.spines.top": False, "axes.spines.right": False,
})


def photos():
    files = sorted(glob.glob(os.path.join(DOC, "imagenes", "*.jpeg")), key=lambda f: (len(f), f))
    for i, f in enumerate(files):
        im = Image.open(f).convert("RGB")
        a = np.asarray(im.convert("L"))
        cols = np.where(a.mean(0) > 12)[0]
        left = int(cols.min())
        # Ancho fijo de contenido (1280 px) para excluir superposiciones de la interfaz del teléfono.
        im.crop((left, 0, min(left + 1280, im.width), im.height)).save(os.path.join(FIG, f"campo_{i:02d}.jpg"), quality=92)
    print(f"fotos: {len(files)}")


def logo():
    # La portada original recorta el logotipo: 25,039 % arriba y 36,878 % abajo (a:srcRect de template.docx).
    src = os.path.join(DOC, "recursos", "logo_unaj_original.png")
    im = Image.open(src).convert("RGBA")
    h = im.height
    im.crop((0, int(h * 0.25039), im.width, int(h * (1 - 0.36878)))).save(os.path.join(FIG, "logo_unaj.png"))
    Image.open(os.path.join(ROOT, "docs", "img", "apivance-logo.png")).convert("RGB").save(os.path.join(FIG, "logo_apivance.jpg"), quality=92)


def screenshots():
    shots = {
        "app_panel.png": "shot_dash.png", "app_historial.png": "shot_h3.png",
        "app_colmena.png": "shot_HIVE.png", "app_ajustes.png": "s_b.png",
        "app_historial_grafico.png": "shot_HISTORY.png",
    }
    for dst, src in shots.items():
        p = os.path.join(DOC, "recursos", "capturas", src)
        if not os.path.exists(p):
            continue
        im = Image.open(p).convert("RGB")
        # Se retira la barra de estado del sistema (130 px) y la barra de gestos (60 px).
        im.crop((0, 130, im.width, im.height - 60)).save(os.path.join(FIG, dst))
    print("capturas listas")


def rbj(kind, f, q, fs=16000.0):
    w = 2 * math.pi * f / fs
    c, al = math.cos(w), math.sin(w) / (2 * q)
    if kind == "hp":
        b = [(1 + c) / 2, -(1 + c), (1 + c) / 2]
    elif kind == "lp":
        b = [(1 - c) / 2, 1 - c, (1 - c) / 2]
    else:  # notch
        b = [1, -2 * c, 1]
    a = [1 + al, -2 * c, 1 - al]
    return np.array(b) / a[0], np.array(a) / a[0]


def filter_response():
    from scipy.signal import freqz
    fs = 16000
    freqs = np.linspace(10, 8000, 6000)
    stages = [rbj("hp", 60, 0.7071), rbj("lp", 3600, 0.5412), rbj("lp", 3600, 1.3066)]
    h = np.ones_like(freqs, dtype=complex)
    for b, a in stages:
        h *= freqz(b, a, worN=freqs, fs=fs)[1]
    hn = h.copy()
    for k in range(1, 520 // 60 + 1):
        b, a = rbj("notch", 60 * k, 35)
        hn *= freqz(b, a, worN=freqs, fs=fs)[1]
    fig, ax = plt.subplots(figsize=(6.6, 3.0))
    ax.semilogx(freqs, 20 * np.log10(np.abs(h) + 1e-12), label="Pasaaltos 60 Hz + pasabajos 3,6 kHz (4.º orden)", color="#C77700")
    ax.semilogx(freqs, 20 * np.log10(np.abs(hn) + 1e-12), label="Con muescas de red activas (60 Hz y armónicos)", color="#0E8C7E", lw=0.8)
    ax.axvspan(100, 700, color="#F5A524", alpha=0.12, label="Banda principal de la colmena (100–700 Hz)")
    ax.set_xlim(20, 8000); ax.set_ylim(-60, 5)
    ax.set_xlabel("Frecuencia (Hz)"); ax.set_ylabel("Magnitud (dB)")
    ax.legend(fontsize=7.5, loc="lower center")
    fig.tight_layout(); fig.savefig(os.path.join(FIG, "sim_filtros.pdf")); plt.close(fig)
    print("respuesta de filtros")


def adpcm_sim():
    step = [7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767]
    idx_t = [-1, -1, -1, -1, 2, 4, 6, 8] * 2
    fs = 16000
    t = np.arange(fs) / fs
    x = (6000 * np.sin(2 * np.pi * 230 * t) + 2000 * np.sin(2 * np.pi * 460 * t)).astype(int)
    pred, idx, y = 0, 0, []
    for s in x:
        st = step[idx]; diff = s - pred; code = 0
        if diff < 0: code, diff = 8, -diff
        d = st >> 3
        if diff >= st: code |= 4; diff -= st; d += st
        st >>= 1
        if diff >= st: code |= 2; diff -= st; d += st
        st >>= 1
        if diff >= st: code |= 1; d += st
        pred = max(-32768, min(32767, pred - d if code & 8 else pred + d))
        idx = max(0, min(88, idx + idx_t[code]))
        y.append(pred)
    y = np.array(y)
    snr = 10 * np.log10(np.sum(x[400:] ** 2) / np.sum((x[400:] - y[400:]) ** 2))
    fig, ax = plt.subplots(figsize=(6.6, 2.6))
    n = slice(2000, 2320)
    ax.plot(t[n] * 1000, x[n], label="Señal original (230 Hz + 460 Hz)", color="#334155")
    ax.plot(t[n] * 1000, y[n], "--", label=f"Reconstruida tras IMA-ADPCM 4 bits (SNR = {snr:.1f} dB)", color="#C77700")
    ax.set_xlabel("Tiempo (ms)"); ax.set_ylabel("Amplitud (cuentas)"); ax.legend(fontsize=7.5)
    fig.tight_layout(); fig.savefig(os.path.join(FIG, "sim_adpcm.pdf")); plt.close(fig)
    print(f"ADPCM SNR {snr:.1f} dB")
    return snr


def spectrum(wav_path):
    if not os.path.exists(wav_path):
        print("sin captura de audio"); return None
    w = wave.open(wav_path)
    x = np.frombuffer(w.readframes(w.getnframes()), np.int16).reshape(-1, w.getnchannels()).astype(float)
    fs = w.getframerate()
    fig, ax = plt.subplots(figsize=(6.6, 2.8))
    for c, (name, col) in enumerate([("Canal 0 · cría", "#C77700"), ("Canal 1 · piquera", "#0E8C7E")]):
        s = x[:, c] - x[:, c].mean()
        n = 4096
        segs = [s[i:i + n] * np.hanning(n) for i in range(0, len(s) - n, n // 2)]
        p = np.mean([np.abs(np.fft.rfft(g)) ** 2 for g in segs], axis=0)
        f = np.fft.rfftfreq(n, 1 / fs)
        ax.semilogx(f[1:], 10 * np.log10(p[1:] + 1e-9), label=name, color=col, lw=0.9)
    ax.set_xlim(20, 8000); ax.set_xlabel("Frecuencia (Hz)"); ax.set_ylabel("Densidad espectral (dB)")
    ax.legend(fontsize=8)
    fig.tight_layout(); fig.savefig(os.path.join(FIG, "res_espectro_remoto.pdf")); plt.close(fig)
    print(f"espectro: {len(x) / fs:.1f} s")
    return len(x) / fs


def hive_sim():
    sys.path.insert(0, os.path.join(ROOT, "tools", "ml"))
    import random
    import time as _time
    import hive_simulator as hs
    random.seed(7)
    fig, axes = plt.subplots(1, 3, figsize=(6.8, 2.5))
    for scen, col in [("NORMAL", "#0E8C7E"), ("SWARM", "#D6334F"), ("QUEENLESS", "#6D4AE0")]:
        sim = hs.HivePhysicalSimulator()
        t0 = sim.start_time
        ts, temp, w, rms = [], [], [], []
        for k in range(0, 300):
            hs.time.time = lambda k=k: t0 + k * 2.0  # avance simulado de 2 s por muestra
            r = sim.generate_reading(scen)
            ts.append(k * 2 / 60); temp.append(r["brood"]["temperature"]); w.append(r["weight"]["kilograms"]); rms.append(r["audio"]["channel0"])
        hs.time.time = _time.time
        axes[0].plot(ts, temp, color=col, lw=0.9, label=scen)
        axes[1].plot(ts, w, color=col, lw=0.9)
        axes[2].plot(ts, rms, color=col, lw=0.6)
    axes[0].set_title("T° cría (°C)", fontsize=9); axes[1].set_title("Peso (kg)", fontsize=9); axes[2].set_title("RMS audio cría", fontsize=9)
    for a in axes: a.set_xlabel("min", fontsize=8); a.tick_params(labelsize=7)
    axes[0].legend(fontsize=6.5)
    fig.tight_layout(); fig.savefig(os.path.join(FIG, "sim_colmena.pdf")); plt.close(fig)
    print("simulador de colmena")


def history_plot():
    cfg_path = os.path.join(ROOT, ".secrets", "bee.local.json")
    if not os.path.exists(cfg_path):
        print("sin credenciales: se omite la serie histórica"); return None
    c = json.load(open(cfg_path, encoding="utf-8"))
    base = c["supabase_url"] + "/functions/v1/bee-history?device_id=" + c["device_id"]
    now = datetime.now(timezone.utc)
    frm = (now - timedelta(hours=6)).isoformat()
    q = f"&action=rows&limit=500&from={urllib.parse.quote(frm)}&to={urllib.parse.quote(now.isoformat())}"
    req = urllib.request.Request(base + q, headers={"apikey": c["publishable_key"], "X-Bee-Token": c["viewer_token"]})
    rows = json.load(urllib.request.urlopen(req))["rows"][::-1]
    if not rows:
        print("sin registros"); return None
    lima = timezone(timedelta(hours=-5))
    t = [datetime.fromisoformat(r["sampled_at"].replace("Z", "+00:00")).astimezone(lima) for r in rows]
    fig, (a1, a2) = plt.subplots(2, 1, figsize=(6.6, 3.8), sharex=True)
    a1.plot(t, [r["brood_temp_c"] for r in rows], "o-", ms=2.5, color="#C77700", label="SHT31 cría")
    a1.plot(t, [r["upper_temp_c"] for r in rows], "o-", ms=2.5, color="#E0A800", label="SHT31 alza")
    a1.set_ylabel("Temperatura (°C)"); a1.legend(fontsize=7.5)
    a2.plot(t, [r["brood_rh"] for r in rows], "o-", ms=2.5, color="#2563EB", label="HR cría")
    a2.plot(t, [r["upper_rh"] for r in rows], "o-", ms=2.5, color="#0E8C7E", label="HR alza")
    a2.set_ylabel("Humedad (%)"); a2.legend(fontsize=7.5)
    a2.xaxis.set_major_formatter(mdates.DateFormatter("%H:%M", tz=lima))
    a2.set_xlabel("Hora local (24/11/2026)")
    fig.tight_layout(); fig.savefig(os.path.join(FIG, "res_historial.pdf")); plt.close(fig)
    gaps = [(t[i] - t[i - 1]).total_seconds() for i in range(1, len(t))]
    print(f"historial: {len(rows)} registros, de {t[0]:%H:%M:%S} a {t[-1]:%H:%M:%S}, intervalo mediano {np.median(gaps):.0f} s")
    return len(rows)


if __name__ == "__main__":
    photos(); logo(); screenshots(); filter_response(); adpcm_sim()
    spectrum(sys.argv[1] if len(sys.argv) > 1 else os.path.join(DOC, "recursos", "captura_audio_remoto.wav"))
    hive_sim(); history_plot()
