package com.apivance.monitor

import com.apivance.monitor.analytics.Analytics
import com.apivance.monitor.analytics.Direction
import com.apivance.monitor.analytics.Threshold
import com.apivance.monitor.export.Exporter
import com.apivance.monitor.history.Agg
import com.apivance.monitor.history.Gap
import com.apivance.monitor.history.HistoryRow
import com.apivance.monitor.history.HistoryStats
import com.apivance.monitor.history.Metric
import com.apivance.monitor.history.MetricStats
import com.apivance.monitor.history.Sensor
import com.apivance.monitor.history.SeriesPoint
import com.apivance.monitor.history.TimeRange
import java.io.ByteArrayOutputStream
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyticsTest {
    private val t0 = Instant.parse("2026-11-24T00:00:00Z")
    private val range = TimeRange(t0, t0.plus(Duration.ofHours(24)))

    private fun series(values: List<Double?>, metric: Metric = Metric.BROOD_TEMP, step: Long = 3600) =
        values.mapIndexed { i, v -> SeriesPoint(t0.plusSeconds(i * step), 30, mapOf(metric to Agg(v, v?.minus(0.2), v?.plus(0.2)))) }

    private fun stats(n: Int, avg: Double?, interval: Int = 120, first: Instant? = t0, last: Instant? = t0.plus(Duration.ofHours(24)).minusSeconds(120)) =
        HistoryStats(n, first, last, mapOf(Metric.BROOD_TEMP to MetricStats(n, avg, avg?.minus(1), avg?.plus(1), 0.5)), n * 5, n * 5, interval)

    @Test fun linearTrendIsDetectedOnlyWhenItExplainsTheData() {
        val rising = series((0 until 24).map { 33.0 + it * 0.1 })
        val t = Analytics.trend(rising, Metric.BROOD_TEMP, range)!!
        assertEquals(Direction.UP, t.direction)
        assertEquals(2.4, t.change, 0.05)
        assertTrue(t.r2 > 0.99)

        val noisy = series((0 until 24).map { 34.0 + if (it % 2 == 0) 0.3 else -0.3 })
        assertEquals(Direction.FLAT, Analytics.trend(noisy, Metric.BROOD_TEMP, range)!!.direction)
        assertNull(Analytics.trend(series(listOf(34.0, 34.1)), Metric.BROOD_TEMP, range))
    }

    @Test fun robustAnomaliesFlagOnlyOutliers() {
        val values = (0 until 24).map { 34.0 + (it % 3) * 0.1 }.toMutableList<Double?>()
        values[10] = 41.0
        val a = Analytics.anomalies(series(values), Metric.BROOD_TEMP)
        assertEquals(1, a.size)
        assertEquals(41.0, a[0].value, 1e-9)
    }

    @Test fun percentChangeIsNotReportedForRelativeScales() {
        assertEquals(10.0, Analytics.changePct(33.0, 30.0, Metric.BROOD_TEMP)!!, 1e-9)
        assertNull(Analytics.changePct(-60.0, -70.0, Metric.RSSI))
        assertNull(Analytics.changePct(2.0, 1.0, Metric.THERMAL_DELTA))
        assertNull(Analytics.changePct(1.0, null, Metric.BROOD_TEMP))
    }

    @Test fun availabilityCountsFromFirstRecordAndGaps() {
        val now = t0.plus(Duration.ofHours(24))
        // 12 h de registro a 120 s = 361 esperadas; 300 recibidas y un corte de 1 h.
        val s = stats(300, 34.0, first = t0.plus(Duration.ofHours(12)), last = now.minusSeconds(60))
        val gap = Gap(t0.plus(Duration.ofHours(15)), t0.plus(Duration.ofHours(16)), 3600)
        val a = Analytics.availability(s, listOf(gap), range, now)
        assertEquals(361, a.expected)
        assertEquals(300 * 100.0 / 361, a.percent!!, 0.01)
        assertEquals(Duration.ofHours(1), a.downtime)
        assertEquals(Duration.ofHours(11), a.uptime)
    }

    @Test fun insightsDeclareInsufficientDataInsteadOfInventingTrends() {
        val s = stats(4, 34.0)
        val k = Analytics.kpi(Metric.BROOD_TEMP, s, null, series(listOf(34.0, 34.2, 34.4, 34.6)), range, null, null)
        assertNull(k.trend)
        val insights = Analytics.insights(s, listOf(k), Analytics.availability(s, emptyList(), range), emptyMap(), emptyList())
        assertTrue(insights.any { it.title.contains("insuficientes") })
        val empty = Analytics.insights(stats(0, null, first = null, last = null), emptyList(),
            Analytics.availability(stats(0, null, first = null, last = null), emptyList(), range), emptyMap(), emptyList())
        assertEquals(1, empty.size)
        assertTrue(empty[0].title.contains("Sin registros"))
    }

    @Test fun thresholdViolationsAreCountedPerBucket() {
        val th = Threshold(Metric.BROOD_TEMP, true, 32.0, 36.0)
        val pts = series(listOf(34.0, 35.9, 36.5, 31.0, 34.0))
        val k = Analytics.kpi(Metric.BROOD_TEMP, stats(150, 34.3), null, pts, range, 34.1, th)
        // 35.9 ± 0.2 roza 36.1 > 36 → también cuenta; 36.5 y 31.0 cuentan.
        assertEquals(3, k.bucketsOutside)
        assertEquals(5, k.bucketsTotal)
        assertTrue(k.currentIsLive)
        assertEquals(34.1, k.current!!, 1e-9)
    }

    private fun row(i: Int) = HistoryRow(
        t0.plusSeconds(i * 120L), t0.plusSeconds(i * 120L + 3), "abcdef0123456789", i.toLong(),
        Sensor.entries.associateWith { "ok" },
        mapOf(Metric.BROOD_TEMP to 34.5 + i, Metric.BROOD_RH to null, Metric.RSSI to -61.0),
        0.1, 9.8, 1.2,
    )

    @Test fun csvExportHasHeaderAndOneLinePerRow() {
        val out = ByteArrayOutputStream()
        Exporter.writeCsv(out, listOf(row(0), row(1)), "Colmena 01", ZoneId.of("UTC"))
        val lines = out.toString(Charsets.UTF_8).trimEnd().lines()
        assertEquals(3, lines.size)
        assertTrue(lines[0].contains("Temperatura de cría (°C)"))
        assertTrue(lines[1].startsWith("2026-11-24 00:00:00;2026-11-24T00:00:00Z;Colmena 01"))
        assertTrue(lines[2].contains(";35.5;"))
    }

    @Test fun xlsxExportIsAValidZipWithSheet() {
        val out = ByteArrayOutputStream()
        Exporter.writeXlsx(out, listOf(row(0)), "Colmena <01>", ZoneId.of("UTC"))
        val names = mutableListOf<String>(); var sheet = ""
        ZipInputStream(out.toByteArray().inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                names += e.name
                if (e.name == "xl/worksheets/sheet1.xml") sheet = z.readBytes().toString(Charsets.UTF_8)
            }
        }
        assertTrue(names.containsAll(listOf("[Content_Types].xml", "xl/workbook.xml", "xl/worksheets/sheet1.xml")))
        assertTrue(sheet.contains("Colmena &lt;01&gt;"))
        assertTrue(sheet.contains("<v>34.5</v>"))
        assertEquals("AA", Exporter.column(26))
        assertNotNull(sheet)
    }
}
