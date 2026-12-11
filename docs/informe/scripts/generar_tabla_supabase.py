#!/usr/bin/env python3
"""Imagen con los últimos registros REALES de bee_reading_history (consulta del 24/11/2026 vía CLI de Supabase)."""
import os
import sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from generar_evidencias import terminal  # noqa: E402

ROWS = [  # copia literal del resultado de la consulta (hora de Lima)
    ("11:44:00", 266, 23.49, 28.15, 25.12, 34.27, "9.98", 519.6, -80, "ok"),
    ("11:42:00", 206, 23.11, 28.16, 24.99, 34.30, "9.94", 4685.5, -83, "ok"),
    ("11:40:00", 146, 23.09, 30.30, 24.92, 34.38, "9.94", 978.3, -89, "ok"),
    ("11:38:00", 86, 23.02, 28.70, 24.92, 34.34, "10.41", 7321.2, -66, "ok"),
    ("11:36:01", 27, 23.84, 30.72, 24.84, 34.21, "9.94", 1180.5, -72, "ok"),
    ("11:35:09", 1, 22.98, 30.19, 24.81, 34.09, "9.93", 2570.3, -63, "ok"),
    ("11:34:00", 890, 23.08, 29.04, 24.80, 34.17, "9.97", 1727.6, -79, "ok"),
    ("11:32:00", 830, 23.62, 30.47, 24.84, 33.75, "9.98", 1457.4, -68, "saturated"),
]
lines = [
    "$ supabase db query --remote \"select ... from bee_reading_history order by sampled_at desc limit 8\"",
    "registros=25 · primero 24/11 10:58 · último 24/11 11:44",
    "",
    f"{'hora':<9}{'seq':>5} {'T cría':>7}{'HR cría':>8}{'T alza':>7}{'HR alza':>8}{'accel':>7}{'RMS0':>8}{'RSSI':>6}  peso",
]
for r in ROWS:
    lines.append(f"{r[0]:<9}{r[1]:>5} {r[2]:>7.2f}{r[3]:>8.2f}{r[4]:>7.2f}{r[5]:>8.2f}{r[6]:>7}{r[7]:>8.1f}{r[8]:>6}  {r[9]}")
terminal("term_supabase_registros.png", "Supabase · tabla bee_reading_history (registros cada 120 s)", lines, width=1500, size=21)
