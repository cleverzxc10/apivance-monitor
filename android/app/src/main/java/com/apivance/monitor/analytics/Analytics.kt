package com.apivance.monitor.analytics

import com.apivance.monitor.history.Gap
import com.apivance.monitor.history.HistoryStats
import com.apivance.monitor.history.Metric
import com.apivance.monitor.history.SeriesPoint
import com.apivance.monitor.history.TimeRange
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/** Límite configurable por el usuario para una variable. */
data class Threshold(val metric: Metric, val enabled: Boolean, val min: Double?, val max: Double?) {
    fun violated(value: Double?): Boolean =
        enabled && value != null && ((min != null && value < min) || (max != null && value > max))
}

enum class Direction { UP, DOWN, FLAT, UNKNOWN }

data class Trend(
    /** Cambio ajustado por regresión lineal a lo largo del periodo, en la unidad de la variable. */
    val change: Double,
    val perDay: Double,
    val r2: Double,
    val direction: Direction,
)

data class Anomaly(val at: Instant, val value: Double, val robustZ: Double)

data class MetricKpi(
    val metric: Metric,
    val current: Double?,
    val currentIsLive: Boolean,
    val avg: Double?,
    val min: Double?,
    val max: Double?,
    val count: Int,
    val previousAvg: Double?,
    /** Variación porcentual del promedio frente al periodo anterior (null si no es interpretable). */
    val changePct: Double?,
    val changeAbs: Double?,
    val trend: Trend?,
    val anomalies: List<Anomaly>,
    /** Intervalos de la serie con algún valor fuera de los límites configurados. */
    val bucketsOutside: Int,
    val bucketsTotal: Int,
)

data class Availability(
    val expected: Long,
    val recorded: Int,
    val percent: Double?,
    val downtime: Duration,
    val uptime: Duration,
    val longestGap: Gap?,
)

enum class InsightLevel { INFO, POSITIVE, WARNING, CRITICAL }

data class Insight(val level: InsightLevel, val title: String, val detail: String)

object Analytics {
    const val MIN_RECORDS_FOR_TRENDS = 10
    private val es = Locale.forLanguageTag("es-PE")

    fun fmt(value: Double?, decimals: Int, unit: String = ""): String =
        value?.takeIf { it.isFinite() }?.let { String.format(es, "%.${decimals}f", it) + if (unit.isNotEmpty()) " $unit" else "" } ?: "—"

    /** Regresión lineal por mínimos cuadrados sobre los promedios de cada intervalo. */
    fun trend(points: List<SeriesPoint>, metric: Metric, range: TimeRange): Trend? {
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>()
        points.forEach { p -> p.avg(metric)?.let { xs += p.bucket.epochSecond / 86_400.0; ys += it } }
        if (xs.size < 4) return null
        val mx = xs.average(); val my = ys.average()
        var sxy = 0.0; var sxx = 0.0; var syy = 0.0
        for (i in xs.indices) { val dx = xs[i] - mx; val dy = ys[i] - my; sxy += dx * dy; sxx += dx * dx; syy += dy * dy }
        if (sxx == 0.0) return null
        val slope = sxy / sxx
        val r2 = if (syy == 0.0) 0.0 else (sxy * sxy) / (sxx * syy)
        val spanDays = range.span.seconds / 86_400.0
        val change = slope * spanDays
        val sd = sqrt(syy / (ys.size - 1).coerceAtLeast(1))
        // Solo se declara tendencia si explica parte de la variación y el cambio supera la resolución.
        val resolution = when (metric.decimals) { 0 -> 1.0; 1 -> 0.1; else -> 0.01 }
        val direction = when {
            r2 < 0.3 || abs(change) < maxOf(resolution, 0.25 * sd) -> Direction.FLAT
            change > 0 -> Direction.UP
            else -> Direction.DOWN
        }
        return Trend(change, slope, r2, direction)
    }

    /** Puntos con |z robusto| > 3,5 (mediana y MAD), sobre los promedios por intervalo. */
    fun anomalies(points: List<SeriesPoint>, metric: Metric): List<Anomaly> {
        val values = points.mapNotNull { p -> p.avg(metric)?.let { p.bucket to it } }
        if (values.size < 8) return emptyList()
        val median = median(values.map { it.second })
        val mad = median(values.map { abs(it.second - median) })
        if (mad == 0.0) return emptyList()
        return values.mapNotNull { (t, v) ->
            val z = 0.6745 * (v - median) / mad
            if (abs(z) > 3.5) Anomaly(t, v, z) else null
        }
    }

    fun median(values: List<Double>): Double {
        if (values.isEmpty()) return Double.NaN
        val s = values.sorted(); val m = s.size / 2
        return if (s.size % 2 == 0) (s[m - 1] + s[m]) / 2 else s[m]
    }

    fun changePct(current: Double?, previous: Double?, metric: Metric): Double? {
        if (current == null || previous == null) return null
        // Escalas con cero arbitrario o valores negativos: el porcentaje no es interpretable.
        if (metric == Metric.RSSI || metric == Metric.THERMAL_DELTA || abs(previous) < 1e-9) return null
        return (current - previous) / abs(previous) * 100
    }

    fun kpi(
        metric: Metric,
        stats: HistoryStats,
        previous: HistoryStats?,
        points: List<SeriesPoint>,
        range: TimeRange,
        live: Double?,
        threshold: Threshold?,
    ): MetricKpi {
        val s = stats.of(metric)
        val prev = previous?.of(metric)
        val lastRecorded = points.lastOrNull { it.avg(metric) != null }?.avg(metric)
        val withValues = points.filter { it.values[metric]?.avg != null }
        val outside = if (threshold == null) 0 else withValues.count { p ->
            val a = p.values[metric]!!
            threshold.violated(a.min) || threshold.violated(a.max)
        }
        return MetricKpi(
            metric = metric,
            current = live ?: lastRecorded,
            currentIsLive = live != null,
            avg = s.avg, min = s.min, max = s.max, count = s.count,
            previousAvg = prev?.avg,
            changePct = changePct(s.avg, prev?.avg, metric),
            changeAbs = if (s.avg != null && prev?.avg != null) s.avg - prev.avg else null,
            trend = if (s.count >= MIN_RECORDS_FOR_TRENDS) trend(points, metric, range) else null,
            anomalies = if (s.count >= MIN_RECORDS_FOR_TRENDS) anomalies(points, metric) else emptyList(),
            bucketsOutside = outside,
            bucketsTotal = withValues.size,
        )
    }

    /**
     * Disponibilidad del registro: muestras recibidas frente a las esperadas según el intervalo, desde el
     * primer registro conocido (no penaliza el tiempo anterior a la puesta en marcha del registro).
     */
    fun availability(stats: HistoryStats, gaps: List<Gap>, range: TimeRange, now: Instant = Instant.now()): Availability {
        val start = maxOf(range.from, stats.firstAt ?: range.to)
        val end = minOf(range.to, now)
        val span = if (end.isAfter(start)) Duration.between(start, end) else Duration.ZERO
        val interval = stats.intervalSeconds.coerceAtLeast(1)
        val expected = if (stats.count == 0) 0 else (span.seconds / interval + 1)
        val gapTime = gaps.fold(Duration.ZERO) { acc, g -> acc + Duration.ofSeconds(g.seconds) }
        val trailing = stats.lastAt?.let { Duration.between(it, end) }?.takeIf { it.seconds > interval * 2.5 } ?: Duration.ZERO
        val downtime = gapTime + trailing
        return Availability(
            expected = expected,
            recorded = stats.count,
            percent = if (expected > 0) (stats.count * 100.0 / expected).coerceAtMost(100.0) else null,
            downtime = downtime,
            uptime = (span - downtime).let { if (it.isNegative) Duration.ZERO else it },
            longestGap = gaps.maxByOrNull { it.seconds },
        )
    }

    /** Interpretaciones automáticas basadas en reglas explícitas y en los datos del periodo. */
    fun insights(
        stats: HistoryStats,
        kpis: List<MetricKpi>,
        availability: Availability,
        thresholds: Map<Metric, Threshold>,
        points: List<SeriesPoint>,
    ): List<Insight> {
        val out = mutableListOf<Insight>()
        if (stats.count == 0) {
            out += Insight(InsightLevel.INFO, "Sin registros en este periodo",
                "No hay mediciones almacenadas entre las fechas elegidas. El registro automático guarda una muestra cada ${stats.intervalSeconds} s.")
            return out
        }
        if (stats.count < MIN_RECORDS_FOR_TRENDS) {
            out += Insight(InsightLevel.INFO, "Datos insuficientes para tendencias",
                "Hay ${stats.count} registros; se necesitan al menos $MIN_RECORDS_FOR_TRENDS para estimar tendencias y anomalías.")
        }
        availability.percent?.let { pct ->
            val level = when { pct >= 95 -> InsightLevel.POSITIVE; pct >= 80 -> InsightLevel.INFO; pct >= 50 -> InsightLevel.WARNING; else -> InsightLevel.CRITICAL }
            val gapText = availability.longestGap?.let { " El corte más largo duró ${duration(Duration.ofSeconds(it.seconds))}." } ?: ""
            out += Insight(level, "Disponibilidad del registro: ${fmt(pct, 1)} %",
                "${availability.recorded} de ${availability.expected} muestras esperadas desde el primer registro del periodo.$gapText")
        }
        kpis.forEach { k ->
            val m = k.metric
            val t = k.trend
            if (t != null && t.direction != Direction.FLAT && t.direction != Direction.UNKNOWN) {
                val verb = if (t.direction == Direction.UP) "subió" else "bajó"
                out += Insight(InsightLevel.INFO, "${m.label}: $verb ${fmt(abs(t.change), m.decimals, m.unit)}",
                    "Tendencia lineal del periodo (R² = ${fmt(t.r2, 2)}), calculada sobre los promedios por intervalo.")
            }
            if (k.anomalies.isNotEmpty()) {
                val worst = k.anomalies.maxByOrNull { abs(it.robustZ) }!!
                out += Insight(InsightLevel.WARNING, "${m.label}: ${k.anomalies.size} valor(es) inusual(es)",
                    "El más alejado fue ${fmt(worst.value, m.decimals, m.unit)} (z robusto ${fmt(worst.robustZ, 1)}), muy lejos de la mediana del periodo.")
            }
            if (k.bucketsOutside > 0 && k.bucketsTotal > 0) {
                val th = thresholds[m]
                val limits = listOfNotNull(th?.min?.let { "mín. ${fmt(it, m.decimals, m.unit)}" }, th?.max?.let { "máx. ${fmt(it, m.decimals, m.unit)}" }).joinToString(" / ")
                out += Insight(if (k.bucketsOutside * 4 >= k.bucketsTotal) InsightLevel.CRITICAL else InsightLevel.WARNING,
                    "${m.label} fuera de límites",
                    "${k.bucketsOutside} de ${k.bucketsTotal} intervalos tuvieron valores fuera del límite configurado ($limits).")
            }
        }
        // Referencia de trabajo del proyecto (README): hipótesis, no regla diagnóstica.
        val brood = points.mapNotNull { it.avg(Metric.BROOD_TEMP) }
        if (brood.size >= MIN_RECORDS_FOR_TRENDS) {
            val inside = brood.count { it in 34.5..35.5 } * 100.0 / brood.size
            out += Insight(InsightLevel.INFO, "Cría en 34,5–35,5 °C: ${fmt(inside, 0)} % de los intervalos",
                "Referencia de trabajo del proyecto para la termorregulación de cría; es una hipótesis, no una regla diagnóstica validada.")
        }
        if (stats.of(Metric.WEIGHT).count == 0) {
            out += Insight(InsightLevel.WARNING, "Sin datos de peso",
                "El HX711 no entregó lecturas calibradas en este periodo. Revisa CALIBRACION.md y el cableado del puente de celdas.")
        }
        stats.of(Metric.RSSI).avg?.let { rssi ->
            if (rssi < -75) out += Insight(InsightLevel.WARNING, "Señal Wi-Fi débil (${fmt(rssi, 0, "dBm")} de media)",
                "Con señales por debajo de −75 dBm aumentan los reintentos y los cortes. Acerca el punto de acceso o reorienta la antena.")
        }
        if (stats.sensorsTotal > 0) {
            val ok = stats.sensorsOk * 100.0 / stats.sensorsTotal
            if (ok < 90) out += Insight(InsightLevel.WARNING, "Sensores con lecturas fallidas: ${fmt(100 - ok, 0)} %",
                "Proporción de lecturas de sensores con estado distinto de «ok» en los registros del periodo.")
        }
        return out
    }

    fun duration(d: Duration): String {
        val s = d.seconds
        return when {
            s < 60 -> "$s s"
            s < 3600 -> "${s / 60} min"
            s < 86_400 -> "${s / 3600} h ${(s % 3600) / 60} min"
            else -> "${s / 86_400} d ${(s % 86_400) / 3600} h"
        }
    }
}
