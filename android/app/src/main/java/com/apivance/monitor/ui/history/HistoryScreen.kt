package com.apivance.monitor.ui.history

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.apivance.monitor.Apivance
import com.apivance.monitor.TabularNumbers
import com.apivance.monitor.analytics.Analytics
import com.apivance.monitor.analytics.Direction
import com.apivance.monitor.analytics.MetricKpi
import com.apivance.monitor.history.Analysis
import com.apivance.monitor.history.ChartType
import com.apivance.monitor.history.Filters
import com.apivance.monitor.history.Granularity
import com.apivance.monitor.history.HistoryRow
import com.apivance.monitor.history.HistoryViewModel
import com.apivance.monitor.history.Load
import com.apivance.monitor.history.Metric
import com.apivance.monitor.history.MetricPair
import com.apivance.monitor.history.PeriodPreset
import com.apivance.monitor.history.SeriesPoint
import com.apivance.monitor.history.Summaries
import com.apivance.monitor.history.TablePage
import com.apivance.monitor.history.TimeRange
import com.apivance.monitor.history.valueOrNull
import com.apivance.monitor.ui.charts.ChartPoint
import com.apivance.monitor.ui.charts.ChartSeries
import com.apivance.monitor.ui.charts.GroupedBarChart
import com.apivance.monitor.ui.charts.TimeSeriesChart
import com.apivance.monitor.ui.dashboard.InsightRow
import com.apivance.monitor.ui.dashboard.Legend
import com.apivance.monitor.ui.premium.AnimatedValue
import com.apivance.monitor.ui.premium.DetailRow
import com.apivance.monitor.ui.premium.EmptyCard
import com.apivance.monitor.ui.premium.ErrorCard
import com.apivance.monitor.ui.premium.EsLocale
import com.apivance.monitor.ui.premium.LoadingCard
import com.apivance.monitor.ui.premium.Overline
import com.apivance.monitor.ui.premium.PremiumCard
import com.apivance.monitor.ui.premium.SectionHeader
import com.apivance.monitor.ui.premium.StatusPill
import com.apivance.monitor.ui.premium.color
import com.apivance.monitor.ui.premium.dateTime
import com.apivance.monitor.ui.premium.day
import com.apivance.monitor.ui.premium.full
import com.apivance.monitor.ui.premium.hm
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val monthFmt = DateTimeFormatter.ofPattern("MMM yyyy", EsLocale).withZone(ZoneId.systemDefault())
private val shortDay = DateTimeFormatter.ofPattern("d MMM", EsLocale).withZone(ZoneId.systemDefault())

private fun xLabelFor(g: Granularity): (Instant) -> String = when (g) {
    Granularity.MIN5, Granularity.MIN15, Granularity.HOUR -> { t -> t.hm() }
    Granularity.DAY, Granularity.WEEK -> { t -> shortDay.format(t) }
    Granularity.MONTH -> { t -> monthFmt.format(t) }
}

private fun tooltipFor(g: Granularity): (Instant) -> String = when (g) {
    Granularity.MIN5, Granularity.MIN15, Granularity.HOUR -> { t -> t.dateTime() }
    Granularity.DAY -> { t -> t.day() }
    Granularity.WEEK -> { t -> "Semana del ${shortDay.format(t)}" }
    Granularity.MONTH -> { t -> monthFmt.format(t) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(vm: HistoryViewModel, contentPadding: PaddingValues, snackbar: SnackbarHostState) {
    val filters by vm.filters.collectAsState()
    val analysis by vm.analysis.collectAsState()
    val summaries by vm.summaries.collectAsState()
    val table by vm.table.collectAsState()
    val config by vm.config.collectAsState()
    val export by vm.export.collectAsState()
    var showDatePicker by remember { mutableStateOf(false) }
    var rowDetail by remember { mutableStateOf<HistoryRow?>(null) }
    var pendingExcel by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { if (analysis is Load.Idle) vm.reload() }
    LaunchedEffect(export.message) {
        val msg = export.message
        if (msg != null && !export.running) { snackbar.showSnackbar(msg); vm.clearExportMessage() }
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> uri?.let { vm.export(it, excel = false) } }
    val xlsxLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri -> uri?.let { vm.export(it, excel = true) } }

    val a = analysis.valueOrNull
    val metric = filters.metric

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        LazyColumn(
            state = androidx.compose.foundation.lazy.rememberLazyListState(com.apivance.monitor.ui.LocalCaptureOptions.current.scroll),
            contentPadding = PaddingValues(
                start = if (wide) 28.dp else 16.dp, end = if (wide) 28.dp else 16.dp,
                top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column {
                    Text("Historial y análisis", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        config.valueOrNull?.let { "${it.deviceName} · ESP32-S3 · ${it.totalRecords} registros · uno cada ${Analytics.duration(Duration.ofSeconds(it.intervalSeconds.toLong()))}" }
                            ?: "Datos almacenados en la base de datos",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item { FiltersCard(vm, filters, a, config.valueOrNull?.deviceName, onCustom = { showDatePicker = true }) }

            when (val st = analysis) {
                Load.Idle, Load.Loading -> { item { LoadingCard(3) }; item { LoadingCard(2) } }
                is Load.Error -> item { ErrorCard(st.message) { vm.reload() } }
                is Load.Ready -> {
                    val an = st.value
                    if (st.refreshing) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    if (an.stats.count == 0) {
                        item {
                            EmptyCard("Sin registros en este periodo",
                                "No hay mediciones guardadas entre ${an.range.from.full()} y ${an.range.to.full()}. El registro automático empezó el 24 de noviembre de 2026; prueba con otro rango.")
                        }
                    } else {
                        item { MainChartCard(an, filters, wide) }
                        item { KpiPanel(an, metric, wide) }
                        item { PeriodComparison(an, metric) }
                        item {
                            PremiumCard {
                                Overline("Interpretación automática")
                                an.insights.sortedByDescending { it.level.ordinal }.forEach { InsightRow(it) }
                                Text("Reglas explícitas sobre los registros reales del periodo. No sustituyen la inspección apícola.",
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        item { SensorReport(an) }
                        if (an.gaps.isNotEmpty()) item { GapsCard(an) }
                    }
                }
            }
            item { SummariesCard(summaries, metric) }
            item {
                SectionHeader("Registros", subtitle = "Mediciones individuales del periodo, de la más reciente a la más antigua") {
                    TextButton(enabled = !export.running, onClick = { csvLauncher.launch("apivance_historial_${LocalDate.now()}.csv") }) { Text("CSV") }
                    TextButton(enabled = !export.running, onClick = { xlsxLauncher.launch("apivance_historial_${LocalDate.now()}.xlsx") }) { Text("Excel") }
                }
            }
            if (export.running) item {
                PremiumCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(export.message ?: "Exportando…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item { RecordsTable(table, wide, onPrev = vm::previousPage, onNext = vm::nextPage, onRetry = { vm.loadTable(reset = true) }, onOpen = { rowDetail = it }) }
        }
    }

    if (showDatePicker) {
        val state = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(enabled = state.selectedStartDateMillis != null, onClick = {
                    val zone = ZoneId.systemDefault()
                    val start = Instant.ofEpochMilli(state.selectedStartDateMillis!!).atZone(ZoneOffset.UTC).toLocalDate()
                    val end = (state.selectedEndDateMillis ?: state.selectedStartDateMillis!!).let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    val range = TimeRange(start.atStartOfDay(zone).toInstant(), minOf(end.plusDays(1).atStartOfDay(zone).toInstant(), Instant.now()))
                    showDatePicker = false
                    vm.updateFilters { it.copy(preset = PeriodPreset.CUSTOM, custom = range) }
                }) { Text("Aplicar") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancelar") } },
        ) {
            DateRangePicker(state, modifier = Modifier.height(480.dp), title = { Text("Rango de fechas", Modifier.padding(start = 24.dp, top = 16.dp)) })
        }
    }

    rowDetail?.let { r ->
        ModalBottomSheet(onDismissRequest = { rowDetail = null }) { RowDetail(r, config.valueOrNull?.deviceName ?: "ESP32-S3") }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun FiltersCard(vm: HistoryViewModel, f: Filters, a: Analysis?, device: String?, onCustom: () -> Unit) {
    val range = a?.range ?: vm.currentRange(f)
    var expanded by remember { mutableStateOf(false) }
    PremiumCard(contentPadding = PaddingValues(14.dp)) {
        Overline("Periodo")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PeriodPreset.entries.forEach { p ->
                FilterChip(
                    selected = f.preset == p,
                    onClick = { if (p == PeriodPreset.CUSTOM) onCustom() else vm.updateFilters { it.copy(preset = p) } },
                    label = { Text(p.label) },
                )
            }
        }
        Text("${range.from.full()} → ${range.to.full()}", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TabularNumbers), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Overline("Variable")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric.entries.forEach { m ->
                FilterChip(
                    selected = f.metric == m && f.pair == null,
                    onClick = { vm.updateFilters { it.copy(metric = m, pair = null) } },
                    label = { Text(m.shortLabel) },
                    leadingIcon = { Box(Modifier.size(8.dp).background(m.color, RoundedCornerShape(4.dp))) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = m.color.copy(alpha = 0.18f)),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${device ?: "Colmena"} · ESP32-S3 · ${a?.granularity?.label ?: "auto"} · ${f.chartType.label}" + if (f.pair != null) " · ${f.pair.label}" else "",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 2,
            )
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Menos filtros" else "Más filtros") }
        }
        AnimatedVisibility(expanded) { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Overline("Dispositivo")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Solo existe un dispositivo registrado en la base (ESP32-S3); no se inventan otros.
            FilterChip(selected = true, onClick = {}, label = { Text("${device ?: "Colmena"} · ESP32-S3") })
        }
        Overline("Agrupar por")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = f.granularity == null, onClick = { vm.updateFilters { it.copy(granularity = null) } },
                label = { Text("Auto" + if (f.granularity == null && a != null) " (${a.granularity.label})" else "") })
            Granularity.entries.forEach { g ->
                val allowed = Granularity.maxBuckets(range.span, g) <= 2000 && g.seconds <= range.span.seconds
                FilterChip(selected = f.granularity == g, enabled = allowed, onClick = { vm.updateFilters { it.copy(granularity = g) } }, label = { Text(g.label) })
            }
        }
        Overline("Comparar sensores")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPair.entries.forEach { p ->
                FilterChip(selected = f.pair == p, onClick = { vm.updateFilters { it.copy(pair = if (it.pair == p) null else p, metric = p.first) } }, label = { Text(p.label) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                ChartType.entries.forEachIndexed { i, t ->
                    SegmentedButton(selected = f.chartType == t, onClick = { vm.updateFilters { it.copy(chartType = t) } },
                        shape = SegmentedButtonDefaults.itemShape(i, ChartType.entries.size)) { Text(t.label, maxLines = 1) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Superponer periodo anterior", style = MaterialTheme.typography.titleSmall)
                Text("Misma duración inmediatamente antes (línea discontinua)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = f.comparePrevious, enabled = f.pair == null, onCheckedChange = { c -> vm.updateFilters { it.copy(comparePrevious = c) } })
        }
        } }
    }
}

private fun points(series: List<SeriesPoint>, m: Metric, shiftSeconds: Long = 0) =
    series.map { ChartPoint(it.bucket.epochSecond + shiftSeconds, it.avg(m), it.values[m]?.min, it.values[m]?.max, it.count) }

@Composable
private fun MainChartCard(a: Analysis, f: Filters, wide: Boolean) {
    val m = f.metric
    val series = buildList {
        if (f.pair != null) {
            add(ChartSeries(f.pair.first.shortLabel, f.pair.first.color, points(a.series, f.pair.first)))
            add(ChartSeries(f.pair.second.shortLabel, f.pair.second.color, points(a.series, f.pair.second), showBand = false))
        } else {
            add(ChartSeries("Actual", m.color, points(a.series, m)))
            if (f.comparePrevious && a.previousSeries.any { it.avg(m) != null }) {
                add(ChartSeries("Anterior", m.color, points(a.previousSeries, m, a.range.span.seconds), dashed = true, showBand = false))
            }
        }
    }
    val titleMetric = f.pair?.first ?: m
    PremiumCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.pair?.label ?: m.label, style = MaterialTheme.typography.titleMedium)
                Text("${titleMetric.sensor.model} · promedio por ${a.granularity.label.lowercase(EsLocale)} · banda = mín–máx", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { series.forEach { Legend(it.label, it.color, it.dashed) } }
        if (series.all { s -> s.points.none { it.value != null } }) {
            Text("La variable no tiene valores válidos en este periodo (por ejemplo, peso sin calibrar).", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            TimeSeriesChart(series, f.chartType, titleMetric.unit, titleMetric.decimals, a.granularity.seconds,
                xLabel = xLabelFor(a.granularity), tooltipTime = tooltipFor(a.granularity), height = if (wide) 320.dp else 250.dp,
                xFrom = a.range.from, xTo = a.range.to)
            Text("Toca o desliza sobre el gráfico para ver cada medición.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KpiPanel(a: Analysis, m: Metric, wide: Boolean) {
    val k = a.kpis[m] ?: return
    val av = a.availability
    PremiumCard {
        Overline("Indicadores clave · ${m.label}")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = if (wide) 4 else 2) {
            Kpi("Actual", Analytics.fmt(k.current, m.decimals, m.unit), if (k.current == null) "sin dato" else if (k.currentIsLive) "en vivo" else "último registro", Modifier.weight(1f))
            Kpi("Promedio", Analytics.fmt(k.avg, m.decimals, m.unit), "${k.count} mediciones", Modifier.weight(1f))
            Kpi("Mínimo", Analytics.fmt(k.min, m.decimals, m.unit), "del periodo", Modifier.weight(1f))
            Kpi("Máximo", Analytics.fmt(k.max, m.decimals, m.unit), "del periodo", Modifier.weight(1f))
            Kpi("Variación", k.changePct?.let { (if (it > 0) "+" else "") + Analytics.fmt(it, 1) + " %" } ?: k.changeAbs?.let { (if (it > 0) "+" else "") + Analytics.fmt(it, m.decimals, m.unit) } ?: "—",
                "promedio vs periodo anterior", Modifier.weight(1f), trendColor(k))
            Kpi("Tendencia", trendText(k), k.trend?.let { "R² ${Analytics.fmt(it.r2, 2)}" } ?: "requiere ≥ ${Analytics.MIN_RECORDS_FOR_TRENDS} registros", Modifier.weight(1f))
            Kpi("Valores inusuales", "${k.anomalies.size}", "z robusto > 3,5", Modifier.weight(1f))
            Kpi("Fuera de límites", if (k.bucketsTotal == 0) "—" else "${k.bucketsOutside}/${k.bucketsTotal}", "intervalos (límites en Ajustes)", Modifier.weight(1f))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Overline("Disponibilidad del dispositivo")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = if (wide) 4 else 2) {
            Kpi("Disponibilidad", av.percent?.let { Analytics.fmt(it, 1) + " %" } ?: "—", "${av.recorded} de ${av.expected} esperadas", Modifier.weight(1f))
            Kpi("Tiempo activo", Analytics.duration(av.uptime), "desde el primer registro", Modifier.weight(1f))
            Kpi("Desconexión", Analytics.duration(av.downtime), "${a.gaps.size} corte(s)", Modifier.weight(1f))
            Kpi("Sensores OK", if (a.stats.sensorsTotal == 0) "—" else Analytics.fmt(a.stats.sensorsOk * 100.0 / a.stats.sensorsTotal, 0) + " %", "lecturas con estado «ok»", Modifier.weight(1f))
        }
    }
}

@Composable
private fun trendColor(k: MetricKpi): Color = MaterialTheme.colorScheme.onSurface

private fun trendText(k: MetricKpi): String {
    val t = k.trend ?: return "—"
    val m = k.metric
    return when (t.direction) {
        Direction.UP -> "↗ +${Analytics.fmt(t.change, m.decimals, m.unit)}"
        Direction.DOWN -> "↘ ${Analytics.fmt(t.change, m.decimals, m.unit)}"
        else -> "→ estable"
    }
}

@Composable
private fun Kpi(label: String, value: String, caption: String, modifier: Modifier, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).padding(12.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AnimatedValue(value, MaterialTheme.typography.titleLarge, valueColor)
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PeriodComparison(a: Analysis, m: Metric) {
    val cur = a.stats.of(m); val prev = a.previousStats.of(m)
    PremiumCard {
        Overline("Comparación con el periodo anterior")
        Text("${a.range.previous().from.dateTime()} – ${a.range.previous().to.dateTime()} frente al periodo elegido", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (prev.count == 0) {
            Text("No hay registros en el periodo anterior para comparar.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@PremiumCard
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { Legend("Anterior", m.color.copy(alpha = 0.45f)); Legend("Actual", m.color) }
        GroupedBarChart(
            categories = listOf("Mínimo", "Promedio", "Máximo"),
            groups = listOf("Anterior" to m.color.copy(alpha = 0.45f), "Actual" to m.color),
            values = listOf(listOf(prev.min, cur.min), listOf(prev.avg, cur.avg), listOf(prev.max, cur.max)),
            unit = m.unit, decimals = m.decimals,
        )
        DetailRow("Mediciones", "${prev.count} → ${cur.count}")
    }
}

@Composable
private fun SensorReport(a: Analysis) {
    PremiumCard {
        Overline("Informe estadístico por sensor")
        Row(Modifier.fillMaxWidth()) {
            listOf("Variable" to 1.6f, "Prom." to 1f, "Mín." to 1f, "Máx." to 1f, "σ" to 0.9f, "n" to 0.8f).forEach { (h, w) ->
                Text(h, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(w))
            }
        }
        Metric.entries.forEach { m ->
            val s = a.stats.of(m)
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1.6f), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(m.color, RoundedCornerShape(4.dp)))
                    Spacer(Modifier.width(6.dp))
                    Text("${m.shortLabel} (${m.unit})", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                listOf(s.avg to 1f, s.min to 1f, s.max to 1f, s.sd to 0.9f).forEach { (v, w) ->
                    Text(Analytics.fmt(v, m.decimals), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TabularNumbers), modifier = Modifier.weight(w))
                }
                Text("${s.count}", style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TabularNumbers), modifier = Modifier.weight(0.8f))
            }
        }
    }
}

@Composable
private fun GapsCard(a: Analysis) {
    PremiumCard {
        Overline("Desconexiones detectadas (${a.gaps.size})")
        Text("Huecos entre registros consecutivos mayores que 2,5 intervalos.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        a.gaps.sortedByDescending { it.seconds }.take(8).forEach { g ->
            DetailRow("${g.start.dateTime()} → ${g.end.hm()}", Analytics.duration(Duration.ofSeconds(g.seconds)), Apivance.status.warning)
        }
    }
}

@Composable
private fun SummariesCard(load: Load<Summaries>, m: Metric) {
    var weekly by remember { mutableStateOf(false) }
    PremiumCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Overline("Resúmenes · ${m.shortLabel}")
                Text(if (weekly) "Últimas 8 semanas" else "Últimos 7 días", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SingleChoiceSegmentedButtonRow {
                SegmentedButton(!weekly, { weekly = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Diario") }
                SegmentedButton(weekly, { weekly = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Semanal") }
            }
        }
        when (load) {
            Load.Idle, Load.Loading -> com.apivance.monitor.ui.premium.Shimmer(height = 120.dp)
            is Load.Error -> Text(load.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            is Load.Ready -> {
                val rows = if (weekly) load.value.weekly else load.value.daily
                if (rows.isEmpty()) {
                    Text("Aún no hay suficientes días registrados para este resumen.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val chrono = rows.reversed()
                    GroupedBarChart(
                        categories = chrono.map { shortDay.format(it.bucket) },
                        groups = listOf("Promedio" to m.color),
                        values = chrono.map { listOf(it.avg(m)) },
                        unit = m.unit, decimals = m.decimals, height = 160.dp,
                    )
                    Row(Modifier.fillMaxWidth()) {
                        listOf((if (weekly) "Semana" else "Día") to 1.6f, "Prom." to 1f, "Mín." to 1f, "Máx." to 1f, "n" to 0.8f).forEach { (h, w) ->
                            Text(h, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(w))
                        }
                    }
                    rows.forEach { p ->
                        val v = p.values[m]
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(if (weekly) "Sem. ${shortDay.format(p.bucket)}" else p.bucket.day(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1.6f), maxLines = 1)
                            listOf(v?.avg, v?.min, v?.max).forEach { x ->
                                Text(Analytics.fmt(x, m.decimals), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TabularNumbers), modifier = Modifier.weight(1f))
                            }
                            Text("${p.count}", style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TabularNumbers), modifier = Modifier.weight(0.8f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordsTable(load: Load<TablePage>, wide: Boolean, onPrev: () -> Unit, onNext: () -> Unit, onRetry: () -> Unit, onOpen: (HistoryRow) -> Unit) {
    PremiumCard(contentPadding = PaddingValues(14.dp)) {
        val cols = if (wide) listOf(Metric.BROOD_TEMP, Metric.BROOD_RH, Metric.UPPER_TEMP, Metric.UPPER_RH, Metric.WEIGHT, Metric.ACCEL, Metric.AUDIO_BROOD, Metric.RSSI)
        else listOf(Metric.BROOD_TEMP, Metric.BROOD_RH, Metric.UPPER_TEMP, Metric.UPPER_RH)
        Row(Modifier.fillMaxWidth()) {
            Text("Fecha y hora", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1.7f))
            cols.forEach { Text("${it.shortLabel}", style = MaterialTheme.typography.labelMedium, color = it.color, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        when (load) {
            Load.Idle, Load.Loading -> repeat(6) { com.apivance.monitor.ui.premium.Shimmer(height = 16.dp) }
            is Load.Error -> { Text(load.message, color = MaterialTheme.colorScheme.error); OutlinedButton(onClick = onRetry) { Text("Reintentar") } }
            is Load.Ready -> {
                val page = load.value
                if (page.rows.isEmpty()) Text("Sin registros en este periodo.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                page.rows.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().background(Color.Transparent).padding(vertical = 5.dp)
                            .clickable { onOpen(r) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(r.sampledAt.dateTime(), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TabularNumbers), modifier = Modifier.weight(1.7f), maxLines = 1)
                        cols.forEach { m -> Text(Analytics.fmt(r.values[m], m.decimals), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TabularNumbers), modifier = Modifier.weight(1f)) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onPrev, enabled = page.pageIndex > 0) { Text("Anterior") }
                    Text("Página ${page.pageIndex + 1}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    OutlinedButton(onClick = onNext, enabled = page.hasNext) { Text("Siguiente") }
                }
                Text("Toca un registro para ver todos sus valores y estados.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RowDetail(r: HistoryRow, device: String) {
    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Registro del ${r.sampledAt.full()}", style = MaterialTheme.typography.titleLarge)
        Text("$device · arranque ${r.bootId} · secuencia ${r.sequence} · recibido ${r.receivedAt.full()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Metric.entries.forEach { m -> DetailRow("${m.label}", Analytics.fmt(r.values[m], m.decimals, m.unit)) }
        DetailRow("Aceleración X / Y / Z", "${Analytics.fmt(r.accelX, 2)} / ${Analytics.fmt(r.accelY, 2)} / ${Analytics.fmt(r.accelZ, 2)} m/s²")
        Spacer(Modifier.height(8.dp))
        Overline("Estado de los sensores")
        r.statuses.entries.distinctBy { it.value to it.key.model.substringBefore(' ') }.forEach { (s, st) ->
            DetailRow(s.model, if (st == "ok") "ok" else com.apivance.monitor.analytics.LiveAlertEngine.statusText(st),
                if (st == "ok") Apivance.status.ok else Apivance.status.warning)
        }
    }
}
