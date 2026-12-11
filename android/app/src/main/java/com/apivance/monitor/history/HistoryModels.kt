package com.apivance.monitor.history

import java.time.Duration
import java.time.Instant

/** Sensor físico que origina cada variable. */
enum class Sensor(val label: String, val model: String) {
    BROOD_CLIMATE("Clima de cría", "SHT31 · cría"),
    UPPER_CLIMATE("Clima del alza", "SHT31 · alza"),
    SCALE("Báscula", "HX711 + 4 celdas"),
    ACCELEROMETER("Vibración", "ADXL345"),
    MIC_BROOD("Micrófono de cría", "INMP441 · canal 0"),
    MIC_ENTRANCE("Micrófono de piquera", "INMP441 · canal 1"),
    WIFI("Enlace Wi-Fi", "ESP32-S3"),
}

/**
 * Variables reales registradas en `bee_reading_history`. [key] coincide con los prefijos de columnas
 * de las funciones `bee_history_series` / `bee_history_stats`.
 */
enum class Metric(
    val key: String,
    val label: String,
    val shortLabel: String,
    val unit: String,
    val decimals: Int,
    val sensor: Sensor,
    val colorHex: Long,
) {
    BROOD_TEMP("brood_temp", "Temperatura de cría", "T° cría", "°C", 1, Sensor.BROOD_CLIMATE, 0xFFFF8A3D),
    UPPER_TEMP("upper_temp", "Temperatura del alza", "T° alza", "°C", 1, Sensor.UPPER_CLIMATE, 0xFFFFC53D),
    THERMAL_DELTA("delta", "Diferencia térmica cría − alza", "ΔT", "°C", 2, Sensor.BROOD_CLIMATE, 0xFFE0567A),
    BROOD_RH("brood_rh", "Humedad de cría", "HR cría", "%", 0, Sensor.BROOD_CLIMATE, 0xFF3DB8FF),
    UPPER_RH("upper_rh", "Humedad del alza", "HR alza", "%", 0, Sensor.UPPER_CLIMATE, 0xFF5EEAD4),
    WEIGHT("weight", "Peso de la colmena", "Peso", "kg", 2, Sensor.SCALE, 0xFFF5B83D),
    ACCEL("accel", "Aceleración (magnitud)", "Vibración", "m/s²", 2, Sensor.ACCELEROMETER, 0xFFA78BFA),
    AUDIO_BROOD("rms0", "Nivel acústico de cría", "Audio cría", "RMS", 0, Sensor.MIC_BROOD, 0xFFFB7185),
    AUDIO_ENTRANCE("rms1", "Nivel acústico de piquera", "Audio piquera", "RMS", 0, Sensor.MIC_ENTRANCE, 0xFF34D399),
    RSSI("rssi", "Señal Wi-Fi del ESP32", "Wi-Fi", "dBm", 0, Sensor.WIFI, 0xFF94A3B8);

    companion object {
        fun byKey(key: String) = entries.firstOrNull { it.key == key }
    }
}

/** Pares de variables con la misma unidad que tiene sentido superponer. */
enum class MetricPair(val label: String, val first: Metric, val second: Metric) {
    TEMPERATURE("Temperatura cría vs alza", Metric.BROOD_TEMP, Metric.UPPER_TEMP),
    HUMIDITY("Humedad cría vs alza", Metric.BROOD_RH, Metric.UPPER_RH),
    AUDIO("Audio cría vs piquera", Metric.AUDIO_BROOD, Metric.AUDIO_ENTRANCE),
}

enum class Granularity(val apiUnit: String, val label: String, val seconds: Long) {
    MIN5("5min", "5 min", 300),
    MIN15("15min", "15 min", 900),
    HOUR("hour", "Hora", 3600),
    DAY("day", "Día", 86_400),
    WEEK("week", "Semana", 604_800),
    MONTH("month", "Mes", 2_678_400);

    companion object {
        /** Unidad automática: ~30–300 puntos por gráfico. */
        fun auto(span: Duration): Granularity = when {
            span <= Duration.ofHours(6) -> MIN5
            span <= Duration.ofDays(2) -> MIN15
            span <= Duration.ofDays(14) -> HOUR
            span <= Duration.ofDays(150) -> DAY
            else -> WEEK
        }
        fun maxBuckets(span: Duration, g: Granularity) = span.seconds / g.seconds
    }
}

enum class PeriodPreset(val label: String, val duration: Duration?) {
    HOUR("1 h", Duration.ofHours(1)),
    DAY("24 h", Duration.ofDays(1)),
    WEEK("7 días", Duration.ofDays(7)),
    MONTH("30 días", Duration.ofDays(30)),
    CUSTOM("Personalizado", null),
}

data class TimeRange(val from: Instant, val to: Instant) {
    val span: Duration get() = Duration.between(from, to)
    fun previous() = TimeRange(from.minus(span), from)
}

data class Agg(val avg: Double?, val min: Double?, val max: Double?)

data class SeriesPoint(val bucket: Instant, val count: Int, val values: Map<Metric, Agg>) {
    fun avg(m: Metric) = values[m]?.avg
}

data class MetricStats(val count: Int, val avg: Double?, val min: Double?, val max: Double?, val sd: Double?)

data class HistoryStats(
    val count: Int,
    val firstAt: Instant?,
    val lastAt: Instant?,
    val metrics: Map<Metric, MetricStats>,
    val sensorsOk: Int,
    val sensorsTotal: Int,
    val intervalSeconds: Int,
) {
    fun of(m: Metric) = metrics[m] ?: MetricStats(0, null, null, null, null)
}

data class Gap(val start: Instant, val end: Instant, val seconds: Long)

data class HistoryRow(
    val sampledAt: Instant,
    val receivedAt: Instant,
    val bootId: String,
    val sequence: Long,
    val statuses: Map<Sensor, String>,
    val values: Map<Metric, Double?>,
    val accelX: Double?,
    val accelY: Double?,
    val accelZ: Double?,
)

data class RowsPage(val rows: List<HistoryRow>, val nextBefore: Instant?)

data class HistoryConfig(
    val deviceId: String,
    val deviceName: String,
    val intervalSeconds: Int,
    val lastRecordAt: Instant?,
    val totalRecords: Long,
    val serverTime: Instant,
)
