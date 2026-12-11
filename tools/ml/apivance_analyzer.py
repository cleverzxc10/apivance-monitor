#!/usr/bin/env python3
"""
APIVANCE Bioacoustic CLI Analyzer
Herramienta de análisis espectral y diagnóstico apícola para archivos WAV de audio de colmena.
"""

import sys
import wave
import struct
import argparse
from typing import List

from .bioacoustic_dsp import analyze_bioacoustic_signal, BioacousticReport


def read_wav_file(file_path: str) -> tuple[List[float], int]:
    """Lee un archivo WAV PCM y devuelve la lista de muestras flotantes normalizadas y la tasa de muestreo."""
    with wave.open(file_path, "rb") as wf:
        n_channels = wf.getnchannels()
        sampwidth = wf.getsampwidth()
        framerate = wf.getframerate()
        n_frames = wf.getnframes()
        raw_data = wf.readframes(n_frames)

    samples: List[float] = []
    if sampwidth == 2:  # 16-bit PCM
        total_samples = n_frames * n_channels
        integers = struct.unpack(f"<{total_samples}h", raw_data)
        # Si es estéreo, promediar canal 0 y canal 1 o tomar canal 0 (cría)
        if n_channels == 1:
            samples = [val / 32768.0 for val in integers]
        else:
            samples = [integers[i * 2] / 32768.0 for i in range(n_frames)]
    elif sampwidth == 1:  # 8-bit PCM
        samples = [(b - 128) / 128.0 for b in raw_data]
    else:
        raise ValueError(f"Formato WAV con ancho de muestra no soportado: {sampwidth} bytes")

    return samples, framerate


def print_report(report: BioacousticReport, file_path: str):
    print("=" * 65)
    print("      APIVANCE BIOACOUSTICS · INFORME DE DIAGNÓSTICO ESPECTRAL")
    print("=" * 65)
    print(f" Archivo:            {file_path}")
    print(f" Duración:           {report.duration_sec:.2f} s")
    print(f" Muestreo:           {report.sample_rate} Hz (PCM)")
    print(f" Nivel RMS:          {report.rms_energy:.4f}")
    print(f" Swarm Ratio (SSR):  {report.swarm_spectral_ratio:.3f}")
    print(f" Estrés Acústico:    {report.stress_index} / 100")
    print(f" Banda Dominante:    {report.dominant_band}")

    if report.queen_piping_detected:
        print(f" Estado de Reina:    REINA DETECTADA (Picos a {report.queen_peak_hz:.1f} Hz)")
    else:
        print(" Estado de Reina:    ZUMBIDO BASAL ESTABLE")

    # Alerta de Enjambrazón
    if report.swarm_spectral_ratio >= 0.45:
        print("\n [!] ALERTA CRÍTICA: RIESGO DE ENJAMBRAZÓN INMINENTE (SSR >= 0.45)")
    elif report.swarm_spectral_ratio >= 0.30:
        print("\n [!] ADVERTENCIA: ACTIVIDAD BIOACÚSTICA PRE-ENJAMBRE (SSR >= 0.30)")

    print("\n--- DISTRIBUCIÓN ESPECTRAL POR BANDAS BIOLÓGICAS ---")
    for band_name, pct in report.band_energies.items():
        bar_len = int(pct / 2.5)
        bar = "█" * bar_len + "░" * (40 - bar_len)
        print(f" {band_name:<34} {pct:>5.1f}% [{bar}]")

    print("=" * 65)


def main():
    parser = argparse.ArgumentParser(description="APIVANCE Bioacoustic Audio Analyzer")
    parser.add_argument("wav_file", help="Ruta al archivo WAV PCM grabado de la colmena")
    parser.add_argument("--json", action="store_true", help="Salida en formato JSON para APIs o pipelines")

    args = parser.parse_args()

    try:
        samples, rate = read_wav_file(args.wav_file)
        report = analyze_bioacoustic_signal(samples, rate)
        if args.json:
            import json
            print(json.dumps(report.to_dict(), indent=2))
        else:
            print_report(report, args.wav_file)
    except Exception as e:
        print(f"Error procesando archivo de audio: {e}", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
