package com.apivance.monitor.export

import com.apivance.monitor.history.HistoryRow
import com.apivance.monitor.history.Metric
import com.apivance.monitor.history.Sensor
import java.io.OutputStream
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Exporta registros históricos reales a CSV (UTF-8, `;`) o a Excel (.xlsx, SpreadsheetML mínimo). */
object Exporter {
    private val localFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    private val metricColumns = listOf(
        Metric.BROOD_TEMP, Metric.BROOD_RH, Metric.UPPER_TEMP, Metric.UPPER_RH, Metric.THERMAL_DELTA,
        Metric.WEIGHT, Metric.ACCEL, Metric.AUDIO_BROOD, Metric.AUDIO_ENTRANCE, Metric.RSSI,
    )

    fun headers(): List<String> = listOf("Fecha y hora local", "Fecha UTC (ISO 8601)", "Dispositivo", "Arranque", "Secuencia") +
        metricColumns.map { "${it.label} (${it.unit})" } +
        listOf("Aceleración X (m/s²)", "Aceleración Y (m/s²)", "Aceleración Z (m/s²)",
            "Estado SHT31 cría", "Estado SHT31 alza", "Estado HX711", "Estado ADXL345", "Estado INMP441")

    /** Celdas: String o Double (null = vacío). */
    fun cells(row: HistoryRow, device: String, zone: ZoneId): List<Any?> =
        listOf<Any?>(localFormat.format(row.sampledAt.atZone(zone)), row.sampledAt.toString(), device, row.bootId, row.sequence.toDouble()) +
            metricColumns.map { row.values[it] } +
            listOf(row.accelX, row.accelY, row.accelZ,
                row.statuses[Sensor.BROOD_CLIMATE], row.statuses[Sensor.UPPER_CLIMATE], row.statuses[Sensor.SCALE],
                row.statuses[Sensor.ACCELEROMETER], row.statuses[Sensor.MIC_BROOD])

    fun writeCsv(out: OutputStream, rows: List<HistoryRow>, device: String, zone: ZoneId = ZoneId.systemDefault()) {
        val w = out.bufferedWriter(Charsets.UTF_8)
        w.write(0xFEFF) // BOM UTF-8: Excel detecta la codificación
        w.write(headers().joinToString(";") { csv(it) }); w.write("\r\n")
        rows.forEach { r ->
            w.write(cells(r, device, zone).joinToString(";") { c ->
                when (c) {
                    null -> ""
                    is Double -> if (c % 1.0 == 0.0 && abs(c) < 1e15) c.toLong().toString() else String.format(Locale.ROOT, "%.4f", c).trimEnd('0').trimEnd('.')
                    else -> csv(c.toString())
                }
            })
            w.write("\r\n")
        }
        w.flush()
    }

    private fun abs(v: Double) = kotlin.math.abs(v)

    private fun csv(s: String) = if (s.any { it == ';' || it == '"' || it == '\n' || it == ',' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun writeXlsx(out: OutputStream, rows: List<HistoryRow>, device: String, zone: ZoneId = ZoneId.systemDefault()) {
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name)); zip.write(content.toByteArray(Charsets.UTF_8)); zip.closeEntry()
            }
            entry("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>""")
            entry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            entry("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Historial" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            entry("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            entry("xl/styles.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border/></borders><cellStyleXfs count="1"><xf/></cellStyleXfs><cellXfs count="2"><xf fontId="0"/><xf fontId="1" applyFont="1"/></cellXfs></styleSheet>""")
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            val w = zip.bufferedWriter(Charsets.UTF_8)
            w.write("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><sheetData>""")
            fun row(index: Int, values: List<Any?>, bold: Boolean) {
                w.write("<row r=\"$index\">")
                values.forEachIndexed { col, v ->
                    val ref = column(col) + index
                    val style = if (bold) " s=\"1\"" else ""
                    when (v) {
                        null -> Unit
                        is Double -> w.write("<c r=\"$ref\"$style><v>${if (v.isFinite()) v.toString() else ""}</v></c>")
                        else -> w.write("<c r=\"$ref\" t=\"inlineStr\"$style><is><t>${xml(v.toString())}</t></is></c>")
                    }
                }
                w.write("</row>")
            }
            row(1, headers(), bold = true)
            rows.forEachIndexed { i, r -> row(i + 2, cells(r, device, zone), bold = false) }
            w.write("</sheetData></worksheet>")
            w.flush()
            zip.closeEntry()
        }
    }

    fun column(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) { val r = (n - 1) % 26; sb.insert(0, 'A' + r); n = (n - 1) / 26 }
        return sb.toString()
    }

    private fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
