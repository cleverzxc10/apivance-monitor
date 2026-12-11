package com.apivance.monitor.analytics

import com.apivance.monitor.TelemetryReading
import com.apivance.monitor.history.Metric

enum class AlertSeverity { INFO, WARNING, CRITICAL }

data class LiveAlert(val key: String, val severity: AlertSeverity, val title: String, val detail: String, val metric: Metric? = null)

/** Valores actuales de cada variable en una lectura en vivo (null si el sensor no entregó dato válido). */
fun TelemetryReading.metricValues(): Map<Metric, Double?> = mapOf(
    Metric.BROOD_TEMP to brood.temperature.takeIf { brood.status == "ok" },
    Metric.BROOD_RH to brood.humidity.takeIf { brood.status == "ok" },
    Metric.UPPER_TEMP to upper.temperature.takeIf { upper.status == "ok" },
    Metric.UPPER_RH to upper.humidity.takeIf { upper.status == "ok" },
    Metric.THERMAL_DELTA to if (brood.status == "ok" && upper.status == "ok")
        brood.temperature?.let { b -> upper.temperature?.let { b - it } } else null,
    Metric.WEIGHT to weight.kilograms,
    Metric.ACCEL to acceleration.magnitude.takeIf { acceleration.status == "ok" },
    Metric.AUDIO_BROOD to audio.channel0.takeIf { audio.status == "ok" },
    Metric.AUDIO_ENTRANCE to audio.channel1.takeIf { audio.status == "ok" },
    Metric.RSSI to rssi,
)

/** Estado (`ok`, `timeout`, …) de cada sensor físico en una lectura. */
fun TelemetryReading.sensorStatuses(): List<Pair<String, String>> = listOf(
    "SHT31 cría" to brood.status,
    "SHT31 alza" to upper.status,
    "HX711 peso" to if (weight.status == "ok" && !weight.calibrated) "uncalibrated" else weight.status,
    "ADXL345" to acceleration.status,
    "INMP441" to audio.status,
)

object LiveAlertEngine {
    fun evaluate(reading: TelemetryReading?, fresh: Boolean, connected: Boolean, thresholds: Map<Metric, Threshold>): List<LiveAlert> {
        val out = mutableListOf<LiveAlert>()
        if (!connected) {
            out += LiveAlert("cloud", AlertSeverity.WARNING, "Sin conexión con la nube", "La app no está recibiendo datos de Supabase; reintenta la conexión.")
        }
        if (reading == null) return out
        if (connected && !fresh) {
            out += LiveAlert("stale", AlertSeverity.CRITICAL, "ESP32-S3 sin datos recientes",
                "La última lectura no es reciente: comprueba la alimentación y el Wi-Fi del ESP32-S3.")
        }
        reading.sensorStatuses().forEach { (name, status) ->
            when (status) {
                "ok" -> Unit
                "uncalibrated" -> out += LiveAlert("cal_$name", AlertSeverity.INFO, "$name sin calibrar", "El peso no se muestra hasta completar la calibración (CALIBRACION.md).")
                else -> out += LiveAlert("st_$name", AlertSeverity.WARNING, "$name: ${statusText(status)}", "Revisa el cableado y la alimentación del sensor (CONEXIONES.md).")
            }
        }
        if (fresh) {
            val values = reading.metricValues()
            thresholds.values.filter { it.enabled }.forEach { t ->
                val v = values[t.metric]
                if (t.violated(v)) {
                    val m = t.metric
                    val limit = if (t.min != null && v!! < t.min) "por debajo de ${Analytics.fmt(t.min, m.decimals, m.unit)}"
                    else "por encima de ${Analytics.fmt(t.max, m.decimals, m.unit)}"
                    out += LiveAlert("th_${m.key}", AlertSeverity.CRITICAL, "${m.label} fuera de límite",
                        "${Analytics.fmt(v, m.decimals, m.unit)} — $limit (límite configurado en Ajustes).", m)
                }
            }
        }
        return out.sortedByDescending { it.severity.ordinal }
    }

    fun statusText(status: String) = when (status) {
        "timeout" -> "sin respuesta"
        "saturated" -> "saturación del ADC"
        "stuck_low" -> "señal anclada"
        "invalid" -> "lectura inválida"
        "no_data" -> "sin muestras"
        "unavailable" -> "no disponible"
        else -> status
    }
}
