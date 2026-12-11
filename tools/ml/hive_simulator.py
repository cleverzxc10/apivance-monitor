#!/usr/bin/env python3
"""
APIVANCE Hive Telemetry & Bioacoustic Simulator
Generador de señales realistas y telemetría multi-sensor para pruebas de estrés y validación de algoritmos.
"""

import time
import math
import random
from typing import Dict, Any


class HivePhysicalSimulator:
    """Simula el comportamiento físico-biológico de una colmena a lo largo del ciclo circadiano."""

    def __init__(self, device_id: str = "35b7926b-95fb-4e6f-8c83-1d95ebedd4c8"):
        self.device_id = device_id
        self.sequence = 1
        self.base_weight_kg = 24.500
        self.tare_counts = -46289
        self.cal_factor = -373342.469
        self.start_time = time.time()

    def generate_reading(self, scenario: str = "NORMAL") -> Dict[str, Any]:
        """
        Genera un paquete de telemetría acorde al estándar de APIVANCE v1.
        Escenarios soportados: 'NORMAL', 'SWARM', 'ROBBING', 'QUEENLESS', 'HONEY_FLOW'.
        """
        elapsed = time.time() - self.start_time

        # Simulación de temperatura y microclima
        if scenario == "QUEENLESS":
            brood_temp = 31.5 + 0.3 * math.sin(elapsed / 10.0)
            brood_hum = 72.0 + random.uniform(-1, 1)
        else:
            brood_temp = 34.8 + 0.2 * math.sin(elapsed / 20.0)  # Homeostasis estricta
            brood_hum = 64.0 + random.uniform(-0.5, 0.5)

        upper_temp = 20.0 + 3.0 * math.sin(elapsed / 60.0) + random.uniform(-0.2, 0.2)
        upper_hum = 68.0 + random.uniform(-1, 1)

        # Simulación de peso
        if scenario == "SWARM":
            weight_kg = self.base_weight_kg - 2.100 + random.uniform(-0.01, 0.01)
        elif scenario == "HONEY_FLOW":
            weight_kg = self.base_weight_kg + (elapsed / 3600.0) * 0.150  # +150 g/h
        else:
            weight_kg = self.base_weight_kg + random.uniform(-0.005, 0.005)

        raw_hx711 = int(self.tare_counts + weight_kg * self.cal_factor)

        # Simulación de vibración (ADXL345)
        if scenario in ("SWARM", "ROBBING"):
            vib_x = random.uniform(-2.5, 2.5)
            vib_y = -9.81 + random.uniform(-3.0, 3.0)
            vib_z = random.uniform(-2.0, 2.0)
        else:
            vib_x = random.uniform(-0.2, 0.2)
            vib_y = -9.81 + random.uniform(-0.15, 0.15)
            vib_z = random.uniform(-0.2, 0.2)

        # Simulación de audio RMS (INMP441 dual)
        if scenario == "ROBBING":
            rms_brood = int(2400 + random.uniform(-200, 200))
            rms_entrance = int(6800 + random.uniform(-500, 500))  # Piquera fuertemente dominante
        elif scenario == "SWARM":
            rms_brood = int(4500 + random.uniform(-300, 300))
            rms_entrance = int(5200 + random.uniform(-400, 400))
        else:
            rms_brood = int(2200 + random.uniform(-150, 150))
            rms_entrance = int(950 + random.uniform(-100, 100))

        now_ms = int(time.time() * 1000)
        packet = {
            "schema_version": "1",
            "device_id": self.device_id,
            "device_name": "Colmena 01 · Apiario Central",
            "boot_id": "sim_boot_001",
            "sequence": self.sequence,
            "sampled_at": now_ms,
            "uptime_ms": int(elapsed * 1000),
            "interval_ms": 2000,
            "rssi": -55.0 + random.uniform(-2, 2),
            "brood": {
                "temperature": round(brood_temp, 2),
                "humidity": round(brood_hum, 2),
                "status": "ok"
            },
            "upper": {
                "temperature": round(upper_temp, 2),
                "humidity": round(upper_hum, 2),
                "status": "ok"
            },
            "weight": {
                "raw": raw_hx711,
                "minimum": raw_hx711 - 100,
                "maximum": raw_hx711 + 100,
                "range": 200,
                "tare": self.tare_counts,
                "factor": self.cal_factor,
                "reference": 0.511,
                "gain": 128,
                "profile_version": 1,
                "profile_checksum": "sim_ok",
                "kilograms": round(weight_kg, 3),
                "status": "ok",
                "provisional": False,
                "calibrated": True
            },
            "acceleration": {
                "x": round(vib_x, 3),
                "y": round(vib_y, 3),
                "z": round(vib_z, 3),
                "magnitude": round(math.sqrt(vib_x**2 + vib_y**2 + vib_z**2), 3),
                "rate": 100,
                "status": "ok"
            },
            "audio": {
                "channel0": rms_brood,
                "channel1": rms_entrance,
                "rate": 16000,
                "words": 512,
                "status": "ok"
            }
        }

        self.sequence += 1
        return packet


if __name__ == "__main__":
    import json
    sim = HivePhysicalSimulator()
    print("Simulando lectura normal:")
    print(json.dumps(sim.generate_reading("NORMAL"), indent=2))
    print("\nSimulando escenario de pillaje:")
    print(json.dumps(sim.generate_reading("ROBBING"), indent=2))
