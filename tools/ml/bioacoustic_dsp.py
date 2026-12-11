"""
APIVANCE Bioacoustic DSP Engine (Python)
Algoritmos de Procesamiento Digital de Señales para Bioacústica de Apis mellifera.
"""

import math
from typing import Dict, List, Tuple, Optional


class ApisBioacousticBands:
    """Bandas de frecuencia biológicas documentadas en literatura apícola."""
    WORKER_FLIGHT = (100.0, 250.0)      # Vuelo, pecoreo diurno y ventilación
    BROOD_HEATING = (200.0, 300.0)      # Calefacción isométrica de músculos torácicos
    QUEEN_PIPING = (330.0, 500.0)       # Canto de reina virgen / estímulo reproductor
    SWARM_FEVER = (400.0, 600.0)        # Fiebre de enjambrazón pre-partida
    ALARM_DISTRESS = (800.0, 4000.0)    # Alarma por pillaje, intrusión o defensividad


class BioacousticReport:
    def __init__(
        self,
        sample_rate: int,
        duration_sec: float,
        rms_energy: float,
        swarm_spectral_ratio: float,
        stress_index: int,
        dominant_band: str,
        queen_piping_detected: bool,
        queen_peak_hz: Optional[float],
        band_energies: Dict[str, float]
    ):
        self.sample_rate = sample_rate
        self.duration_sec = duration_sec
        self.rms_energy = rms_energy
        self.swarm_spectral_ratio = swarm_spectral_ratio
        self.stress_index = stress_index
        self.dominant_band = dominant_band
        self.queen_piping_detected = queen_piping_detected
        self.queen_peak_hz = queen_peak_hz
        self.band_energies = band_energies

    def to_dict(self) -> Dict:
        return {
            "sample_rate_hz": self.sample_rate,
            "duration_sec": round(self.duration_sec, 2),
            "rms_energy": round(self.rms_energy, 1),
            "swarm_spectral_ratio": round(self.swarm_spectral_ratio, 3),
            "stress_index": self.stress_index,
            "dominant_band": self.dominant_band,
            "queen_piping_detected": self.queen_piping_detected,
            "queen_peak_hz": round(self.queen_peak_hz, 1) if self.queen_peak_hz else None,
            "band_energies_pct": {k: round(v, 1) for k, v in self.band_energies.items()}
        }


def compute_rms(samples: List[float]) -> float:
    """Calcula el Root Mean Square (RMS) puro sin offset DC."""
    if not samples:
        return 0.0
    mean_val = sum(samples) / len(samples)
    var = sum((s - mean_val) ** 2 for s in samples) / len(samples)
    return math.sqrt(var)


def dft_spectrum(samples: List[float], sample_rate: int) -> Tuple[List[float], List[float]]:
    """
    Calcula el espectro de potencia de la señal.
    Utiliza una aproximación de DFT ponderada con ventana Hanning para mitigar fuga espectral.
    """
    n = len(samples)
    if n == 0:
        return [], []
    
    # Restar componente continua (DC removal)
    mean_val = sum(samples) / n
    windowed = []
    for i, s in enumerate(samples):
        # Ventana Hanning: w(i) = 0.5 * (1 - cos(2*pi*i / (n-1)))
        w = 0.5 * (1.0 - math.cos(2.0 * math.pi * i / max(1, n - 1)))
        windowed.append((s - mean_val) * w)

    # Evaluación en malla de frecuencias de 20 Hz a min(sample_rate/2, 4000 Hz) con paso de 10 Hz
    max_freq = min(sample_rate / 2.0, 4000.0)
    freqs = []
    powers = []
    
    freq_step = 10.0
    current_f = 20.0
    while current_f <= max_freq:
        freqs.append(current_f)
        # Transformada de Fourier discreta por convolución trigonométrica
        omega = 2.0 * math.pi * current_f / sample_rate
        re = sum(s * math.cos(omega * i) for i, s in enumerate(windowed))
        im = sum(-s * math.sin(omega * i) for i, s in enumerate(windowed))
        powers.append(re * re + im * im)
        current_f += freq_step

    return freqs, powers


def analyze_bioacoustic_signal(samples: List[float], sample_rate: int) -> BioacousticReport:
    """
    Analiza una señal de audio de colmena y extrae el reporte biológico completo.
    """
    rms = compute_rms(samples)
    duration = len(samples) / float(sample_rate) if sample_rate > 0 else 0.0

    if len(samples) < 64:
        return BioacousticReport(
            sample_rate=sample_rate,
            duration_sec=duration,
            rms_energy=rms,
            swarm_spectral_ratio=0.0,
            stress_index=0,
            dominant_band="Sin muestras suficientes",
            queen_piping_detected=False,
            queen_peak_hz=None,
            band_energies={}
        )

    # Submuestrear o limitar ventana para eficiencia analítica si la señal es muy larga
    max_samples = 2048
    if len(samples) > max_samples:
        step = len(samples) // max_samples
        analyzed_samples = samples[::step][:max_samples]
        eff_rate = sample_rate // step
    else:
        analyzed_samples = samples
        eff_rate = sample_rate

    freqs, powers = dft_spectrum(analyzed_samples, eff_rate)

    # Integración por bandas biofísicas
    bands = {
        "Vuelo & Ventilación (100-250 Hz)": ApisBioacousticBands.WORKER_FLIGHT,
        "Nido & Calefacción (200-300 Hz)": ApisBioacousticBands.BROOD_HEATING,
        "Piping Reina (330-500 Hz)": ApisBioacousticBands.QUEEN_PIPING,
        "Fiebre Enjambre (400-600 Hz)": ApisBioacousticBands.SWARM_FEVER,
        "Alarma / Pillaje (>800 Hz)": ApisBioacousticBands.ALARM_DISTRESS
    }

    band_energies = {}
    for name, (f_min, f_max) in bands.items():
        energy = 0.0
        for f, p in zip(freqs, powers):
            if f_min <= f <= f_max:
                energy += p
        band_energies[name] = energy

    total_energy = sum(band_energies.values()) or 1.0
    band_pct = {k: (v / total_energy) * 100.0 for k, v in band_energies.items()}

    # Swarm Spectral Ratio: Energía (400-600) / Energía (100-300)
    e_swarm = band_energies["Fiebre Enjambre (400-600 Hz)"]
    e_basal = band_energies["Vuelo & Ventilación (100-250 Hz)"] + band_energies["Nido & Calefacción (200-300 Hz)"]
    ssr = e_swarm / (e_basal + 1e-6)

    # Detección de Reina por armónico en banda 330-500 Hz
    queen_detected = False
    queen_peak_hz = None
    max_queen_p = 0.0
    for f, p in zip(freqs, powers):
        if 330.0 <= f <= 500.0:
            if p > max_queen_p:
                max_queen_p = p
                queen_peak_hz = f

    if band_pct["Piping Reina (330-500 Hz)"] > 18.0 and max_queen_p > (total_energy * 0.12):
        queen_detected = True

    # Índice de Estrés Acústico (0 - 100)
    alarm_pct = band_pct["Alarma / Pillaje (>800 Hz)"]
    stress = int(min(100.0, (alarm_pct * 1.5) + (ssr * 40.0)))

    dominant_band = max(band_pct.items(), key=lambda x: x[1])[0]

    return BioacousticReport(
        sample_rate=sample_rate,
        duration_sec=duration,
        rms_energy=rms,
        swarm_spectral_ratio=ssr,
        stress_index=stress,
        dominant_band=dominant_band,
        queen_piping_detected=queen_detected,
        queen_peak_hz=queen_peak_hz if queen_detected else None,
        band_energies=band_pct
    )
