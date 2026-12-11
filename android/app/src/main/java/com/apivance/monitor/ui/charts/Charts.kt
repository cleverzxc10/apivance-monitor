package com.apivance.monitor.ui.charts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apivance.monitor.TabularNumbers
import com.apivance.monitor.history.ChartType
import java.time.Instant
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class ChartPoint(val t: Long, val value: Double?, val min: Double? = null, val max: Double? = null, val count: Int = 0)

data class ChartSeries(
    val label: String,
    val color: Color,
    val points: List<ChartPoint>,
    val dashed: Boolean = false,
    val showBand: Boolean = true,
)

/** Escala "bonita": ticks en múltiplos de 1, 2, 2,5 o 5 × 10ⁿ. */
fun niceTicks(lo: Double, hi: Double, count: Int = 5): List<Double> {
    if (!lo.isFinite() || !hi.isFinite()) return emptyList()
    var a = lo; var b = hi
    if (b - a < 1e-9) { a -= 1; b += 1 }
    val raw = (b - a) / (count - 1)
    val mag = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { it >= raw }
    val start = floor(a / step) * step
    val end = ceil(b / step) * step
    val ticks = ArrayList<Double>()
    var v = start
    while (v <= end + step / 2) { ticks += v; v += step }
    return ticks
}

private fun fmt(v: Double, decimals: Int) = String.format(java.util.Locale.forLanguageTag("es-PE"), "%.${decimals}f", v)

/**
 * Gráfico de serie temporal interactivo. Tocar o arrastrar muestra el detalle del punto más cercano.
 * Los huecos de datos (intervalos sin registros) cortan la línea en lugar de interpolar.
 */
@Composable
fun TimeSeriesChart(
    series: List<ChartSeries>,
    type: ChartType,
    unit: String,
    decimals: Int,
    bucketSeconds: Long,
    xLabel: (Instant) -> String,
    tooltipTime: (Instant) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 240.dp,
    xFrom: Instant? = null,
    xTo: Instant? = null,
    onSelect: ((Int?) -> Unit)? = null,
) {
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    var selected by remember(series) { mutableStateOf<Int?>(null) }
    val reveal = remember(series) { Animatable(0f) }
    LaunchedEffect(series) { reveal.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val primary = series.firstOrNull()?.points.orEmpty()
    val description = series.joinToString("; ") { s ->
        val vals = s.points.mapNotNull { it.value }
        if (vals.isEmpty()) "${s.label}: sin datos" else "${s.label}: ${vals.size} puntos, de ${fmt(vals.min(), decimals)} a ${fmt(vals.max(), decimals)} $unit"
    }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = "Gráfico. $description" }
            .pointerInput(series) {
                detectTapGestures { pos -> selected = nearest(primary, pos.x, 44.dp.toPx(), size.width - 8.dp.toPx(), xFrom, xTo).also { onSelect?.invoke(it) } }
            }
            .pointerInput(series) {
                detectHorizontalDragGestures(
                    onDragEnd = { },
                    onHorizontalDrag = { change, _ -> selected = nearest(primary, change.position.x, 44.dp.toPx(), size.width - 8.dp.toPx(), xFrom, xTo).also { onSelect?.invoke(it) } },
                )
            },
    ) {
        val labelStyle = TextStyle(fontSize = 10.sp, color = scheme.onSurfaceVariant, fontFeatureSettings = TabularNumbers)
        val left = 44.dp.toPx(); val bottom = 22.dp.toPx(); val top = 8.dp.toPx(); val right = 8.dp.toPx()
        val w = size.width - left - right; val h = size.height - top - bottom
        val all = series.flatMap { s -> s.points.flatMap { p -> listOfNotNull(p.value, if (s.showBand) p.min else null, if (s.showBand) p.max else null) } }
        val ts = series.flatMap { s -> s.points.map { it.t } }
        if (all.isEmpty() || ts.isEmpty()) {
            drawText(measurer, "Sin datos en este periodo", Offset(left + w / 2 - 60.dp.toPx(), top + h / 2), labelStyle)
            return@Canvas
        }
        val ticks = niceTicks(all.min(), all.max())
        val yMin = ticks.first(); val yMax = ticks.last()
        val tMin = xFrom?.epochSecond ?: ts.min(); val tMax = max(xTo?.epochSecond ?: ts.max(), tMin + 1)
        val barSlot = if (type == ChartType.BAR) bucketSeconds / 2 else 0
        fun x(t: Long) = left + ((t - tMin + barSlot).toFloat() / (tMax - tMin + 2 * barSlot).toFloat()) * w
        fun y(v: Double) = top + h - ((v - yMin) / (yMax - yMin)).toFloat() * h

        // Rejilla y eje Y
        ticks.forEach { v ->
            val yy = y(v)
            drawLine(scheme.outlineVariant, Offset(left, yy), Offset(left + w, yy), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            val label = measurer.measure(fmt(v, if (abs(yMax - yMin) < 5) max(decimals, 1) else decimals), labelStyle)
            drawText(label, topLeft = Offset(left - label.size.width - 6.dp.toPx(), yy - label.size.height / 2))
        }
        // Eje X: ~4 etiquetas
        val xCount = 4
        for (i in 0..xCount) {
            val t = tMin + (tMax - tMin) * i / xCount
            val label = measurer.measure(xLabel(Instant.ofEpochSecond(t)), labelStyle)
            val xx = (x(t) - label.size.width / 2).coerceIn(left, size.width - label.size.width)
            drawText(label, topLeft = Offset(xx, top + h + 6.dp.toPx()))
        }

        val gapLimit = (bucketSeconds * 1.6).toLong()
        clipRectReveal(left, top, w * reveal.value, h) {
            series.forEachIndexed { si, s ->
                val pts = s.points.filter { it.value != null }
                if (type == ChartType.BAR) {
                    val n = series.size
                    val slotPx = (bucketSeconds.toFloat() / (tMax - tMin + 2 * barSlot).toFloat()) * w
                    val barW = (slotPx * 0.72f / n).coerceIn(2f, 28.dp.toPx())
                    pts.forEach { p ->
                        val cx = x(p.t) - (n * barW) / 2 + si * barW
                        val yy = y(p.value!!); val y0 = y(max(yMin, min(0.0, yMax)).coerceAtLeast(yMin))
                        val topY = min(yy, y0); val hh = abs(y0 - yy).coerceAtLeast(2f)
                        drawRoundRect(s.color.copy(alpha = if (s.dashed) 0.45f else 0.9f), Offset(cx, topY), Size(barW * 0.9f, hh), CornerRadius(4f, 4f))
                    }
                    return@forEachIndexed
                }
                // Segmentos continuos (corte en huecos)
                val segments = mutableListOf<MutableList<ChartPoint>>()
                pts.forEach { p ->
                    if (segments.isEmpty() || p.t - segments.last().last().t > gapLimit) segments += mutableListOf(p) else segments.last() += p
                }
                segments.forEach { seg ->
                    if (s.showBand && !s.dashed && seg.size > 1 && seg.any { it.min != null && it.max != null }) {
                        val band = Path()
                        seg.forEachIndexed { i, p -> val yy = y(p.max ?: p.value!!); if (i == 0) band.moveTo(x(p.t), yy) else band.lineTo(x(p.t), yy) }
                        seg.asReversed().forEach { p -> band.lineTo(x(p.t), y(p.min ?: p.value!!)) }
                        band.close()
                        drawPath(band, s.color.copy(alpha = 0.12f))
                    }
                    val line = Path()
                    seg.forEachIndexed { i, p -> val xx = x(p.t); val yy = y(p.value!!); if (i == 0) line.moveTo(xx, yy) else line.lineTo(xx, yy) }
                    if (type == ChartType.AREA && !s.dashed && seg.size > 1) {
                        val area = Path().apply { addPath(line); lineTo(x(seg.last().t), top + h); lineTo(x(seg.first().t), top + h); close() }
                        drawPath(area, Brush.verticalGradient(listOf(s.color.copy(alpha = 0.32f), s.color.copy(alpha = 0.02f)), top, top + h))
                    }
                    if (seg.size == 1) drawCircle(s.color, 3.dp.toPx(), Offset(x(seg[0].t), y(seg[0].value!!)))
                    drawPath(line, s.color.copy(alpha = if (s.dashed) 0.7f else 1f), style = Stroke(
                        width = if (s.dashed) 1.6.dp.toPx() else 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round,
                        pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null,
                    ))
                }
            }
        }

        // Selección y tooltip
        selected?.let { idx ->
            val p = primary.getOrNull(idx) ?: return@let
            val xx = x(p.t)
            drawLine(scheme.onSurface.copy(alpha = 0.35f), Offset(xx, top), Offset(xx, top + h), 1.5f)
            val lines = mutableListOf(tooltipTime(Instant.ofEpochSecond(p.t)))
            series.forEach { s ->
                val q = s.points.minByOrNull { abs(it.t - p.t) }?.takeIf { abs(it.t - p.t) <= bucketSeconds / 2 }
                val v = q?.value
                if (v != null) {
                    drawCircle(scheme.surface, 5.dp.toPx(), Offset(xx, y(v)))
                    drawCircle(s.color, 3.5.dp.toPx(), Offset(xx, y(v)))
                }
                val band = if (q?.min != null && q.max != null && s.showBand) "  (${fmt(q.min, decimals)}–${fmt(q.max, decimals)})" else ""
                lines += "${s.label}: ${v?.let { fmt(it, decimals) + " " + unit } ?: "sin dato"}$band"
            }
            if (p.count > 0) lines += "${p.count} registro(s)"
            drawTooltip(measurer, lines, xx, top, left, left + w, scheme.inverseSurface, scheme.inverseOnSurface)
        }
    }
}

private fun nearest(points: List<ChartPoint>, px: Float, left: Float, right: Float, xFrom: Instant?, xTo: Instant?): Int? {
    if (points.isEmpty()) return null
    val ts = points.map { it.t }
    val tMin = xFrom?.epochSecond ?: ts.min(); val tMax = max(xTo?.epochSecond ?: ts.max(), tMin + 1)
    val frac = ((px - left) / (right - left)).coerceIn(0f, 1f)
    val target = tMin + ((tMax - tMin) * frac).toLong()
    return points.indices.minByOrNull { abs(points[it].t - target) }
}

private inline fun DrawScope.clipRectReveal(l: Float, t: Float, w: Float, h: Float, block: DrawScope.() -> Unit) {
    drawContext.canvas.save()
    drawContext.canvas.clipRect(l - 4f, t - 4f, l + w + 4f, t + h + 4f)
    block()
    drawContext.canvas.restore()
}

private fun DrawScope.drawTooltip(measurer: TextMeasurer, lines: List<String>, x: Float, top: Float, minX: Float, maxX: Float, bg: Color, fg: Color) {
    val style = TextStyle(fontSize = 11.sp, color = fg, fontFeatureSettings = TabularNumbers)
    val layouts = lines.mapIndexed { i, s -> measurer.measure(s, if (i == 0) style.copy(fontWeight = FontWeight.Bold) else style) }
    val pad = 8.dp.toPx()
    val boxW = layouts.maxOf { it.size.width } + pad * 2
    val boxH = layouts.sumOf { it.size.height } + pad * 2
    val bx = (x + 10.dp.toPx()).let { if (it + boxW > maxX) x - boxW - 10.dp.toPx() else it }.coerceIn(minX, maxX - boxW)
    drawRoundRect(bg.copy(alpha = 0.94f), Offset(bx, top), Size(boxW, boxH), CornerRadius(10.dp.toPx()))
    var yy = top + pad
    layouts.forEach { drawText(it, topLeft = Offset(bx + pad, yy)); yy += it.size.height }
}

/** Barras agrupadas por categoría (p. ej. periodo actual vs anterior). */
@Composable
fun GroupedBarChart(
    categories: List<String>,
    groups: List<Pair<String, Color>>,
    values: List<List<Double?>>, // values[categoría][grupo]
    unit: String,
    decimals: Int,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
) {
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    var selected by remember(values) { mutableStateOf<Int?>(null) }
    val grow by animateFloatAsState(1f, tween(600), label = "grow")
    Canvas(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = "Gráfico de barras comparativo de ${categories.size} categorías" }
            .pointerInput(values) {
                detectTapGestures { pos ->
                    val left = 44.dp.toPx(); val slot = (size.width - left) / categories.size.coerceAtLeast(1)
                    selected = ((pos.x - left) / slot).toInt().takeIf { it in categories.indices }
                }
            },
    ) {
        val style = TextStyle(fontSize = 10.sp, color = scheme.onSurfaceVariant, fontFeatureSettings = TabularNumbers)
        val left = 44.dp.toPx(); val bottom = 22.dp.toPx(); val top = 8.dp.toPx()
        val w = size.width - left; val h = size.height - top - bottom
        val flat = values.flatten().filterNotNull()
        if (flat.isEmpty()) { drawText(measurer, "Sin datos", Offset(left + w / 2 - 20.dp.toPx(), top + h / 2), style); return@Canvas }
        val ticks = niceTicks(min(0.0, flat.min()), max(0.0, flat.max()))
        val lo = ticks.first(); val hi = ticks.last()
        fun y(v: Double) = top + h - ((v - lo) / (hi - lo)).toFloat() * h
        ticks.forEach { v ->
            drawLine(scheme.outlineVariant, Offset(left, y(v)), Offset(size.width, y(v)), 1f)
            val l = measurer.measure(fmt(v, decimals), style); drawText(l, topLeft = Offset(left - l.size.width - 6.dp.toPx(), y(v) - l.size.height / 2))
        }
        val slot = w / categories.size
        val barW = (slot * 0.7f / groups.size).coerceAtMost(26.dp.toPx())
        categories.forEachIndexed { ci, cat ->
            val cx = left + slot * ci + slot / 2
            groups.forEachIndexed { gi, (_, color) ->
                val v = values.getOrNull(ci)?.getOrNull(gi) ?: return@forEachIndexed
                val x0 = cx - groups.size * barW / 2 + gi * barW
                val y0 = y(max(lo, 0.0)); val yy = y0 + (y(v) - y0) * grow
                drawRoundRect(color.copy(alpha = if (selected == null || selected == ci) 0.92f else 0.35f), Offset(x0, min(yy, y0)), Size(barW * 0.88f, abs(y0 - yy).coerceAtLeast(2f)), CornerRadius(5f, 5f))
            }
            val l = measurer.measure(cat, style)
            drawText(l, topLeft = Offset(cx - l.size.width / 2, top + h + 6.dp.toPx()))
        }
        selected?.let { ci ->
            val lines = listOf(categories[ci]) + groups.mapIndexed { gi, (name, _) ->
                "$name: ${values.getOrNull(ci)?.getOrNull(gi)?.let { fmt(it, decimals) + " " + unit } ?: "sin dato"}"
            }
            drawTooltip(measurer, lines, left + slot * ci + slot / 2, top, left, size.width, scheme.inverseSurface, scheme.inverseOnSurface)
        }
    }
}

/** Medidor circular de 240° para el valor actual dentro de un rango de referencia. */
@Composable
fun RadialGauge(value: Double?, min: Double, max: Double, color: Color, modifier: Modifier = Modifier, size: Dp = 92.dp, thickness: Dp = 9.dp) {
    val target = value?.let { ((it - min) / (max - min)).toFloat().coerceIn(0f, 1f) } ?: 0f
    val sweep by animateFloatAsState(target, tween(800, easing = FastOutSlowInEasing), label = "gauge")
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.size(size)) {
        val stroke = thickness.toPx()
        val inset = stroke / 2
        val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
        drawArc(track, 150f, 240f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        if (value != null) drawArc(
            Brush.sweepGradient(listOf(color.copy(alpha = 0.5f), color, color.copy(alpha = 0.5f))),
            150f, 240f * sweep, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

/** Mini-gráfico de tendencia sin ejes. */
@Composable
fun Sparkline(values: List<Double?>, color: Color, modifier: Modifier = Modifier, height: Dp = 36.dp) {
    Box(modifier.fillMaxWidth().height(height)) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val v = values.mapIndexedNotNull { i, d -> d?.let { i to it } }
            if (v.size < 2) return@Canvas
            val lo = v.minOf { it.second }; val hi = v.maxOf { it.second }.let { if (it - lo < 1e-9) lo + 1 else it }
            val n = (values.size - 1).coerceAtLeast(1)
            fun x(i: Int) = i.toFloat() / n * size.width
            fun y(d: Double) = size.height - ((d - lo) / (hi - lo)).toFloat() * (size.height - 4f) - 2f
            val path = Path(); v.forEachIndexed { k, (i, d) -> if (k == 0) path.moveTo(x(i), y(d)) else path.lineTo(x(i), y(d)) }
            val area = Path().apply { addPath(path); lineTo(x(v.last().first), size.height); lineTo(x(v.first().first), size.height); close() }
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent)))
            drawPath(path, color, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(color, 2.6.dp.toPx(), Offset(x(v.last().first), y(v.last().second)))
        }
    }
}
