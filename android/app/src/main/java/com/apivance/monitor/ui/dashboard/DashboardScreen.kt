package com.apivance.monitor.ui.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apivance.monitor.Apivance
import com.apivance.monitor.BeeUiState
import com.apivance.monitor.R
import com.apivance.monitor.analytics.AlertSeverity
import com.apivance.monitor.analytics.Analytics
import com.apivance.monitor.analytics.InsightLevel
import com.apivance.monitor.analytics.LiveAlert
import com.apivance.monitor.analytics.LiveAlertEngine
import com.apivance.monitor.analytics.MetricKpi
import com.apivance.monitor.analytics.metricValues
import com.apivance.monitor.analytics.sensorStatuses
import com.apivance.monitor.history.ChartType
import com.apivance.monitor.history.DashboardSummary
import com.apivance.monitor.history.HistoryConfig
import com.apivance.monitor.history.Load
import com.apivance.monitor.history.Metric
import com.apivance.monitor.history.valueOrNull
import com.apivance.monitor.ui.charts.ChartPoint
import com.apivance.monitor.ui.charts.ChartSeries
import com.apivance.monitor.ui.charts.RadialGauge
import com.apivance.monitor.ui.charts.Sparkline
import com.apivance.monitor.ui.charts.TimeSeriesChart
import com.apivance.monitor.ui.premium.AnimatedValue
import com.apivance.monitor.ui.premium.DetailRow
import com.apivance.monitor.ui.premium.ErrorCard
import com.apivance.monitor.ui.premium.IconBadge
import com.apivance.monitor.ui.premium.LoadingCard
import com.apivance.monitor.ui.premium.Overline
import com.apivance.monitor.ui.premium.PremiumCard
import com.apivance.monitor.ui.premium.SectionHeader
import com.apivance.monitor.ui.premium.StatusDot
import com.apivance.monitor.ui.premium.StatusPill
import com.apivance.monitor.ui.premium.color
import com.apivance.monitor.ui.premium.dateTime
import com.apivance.monitor.ui.premium.full
import com.apivance.monitor.ui.premium.hm
import com.apivance.monitor.ui.premium.relative
import java.time.Duration
import java.time.Instant

private val TileMetrics = listOf(
    Metric.BROOD_TEMP, Metric.BROOD_RH, Metric.UPPER_TEMP, Metric.UPPER_RH,
    Metric.WEIGHT, Metric.ACCEL, Metric.AUDIO_BROOD, Metric.AUDIO_ENTRANCE,
)

fun metricIcon(m: Metric): Int = when (m) {
    Metric.BROOD_TEMP, Metric.UPPER_TEMP, Metric.THERMAL_DELTA -> R.drawable.ic_thermometer_smart
    Metric.BROOD_RH, Metric.UPPER_RH -> R.drawable.ic_droplet
    Metric.WEIGHT -> R.drawable.ic_scale_weight
    Metric.ACCEL -> R.drawable.ic_vibration_sensor
    Metric.AUDIO_BROOD, Metric.AUDIO_ENTRANCE -> R.drawable.ic_wave_sound
    Metric.RSSI -> R.drawable.ic_sensors_grid
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    live: BeeUiState,
    fresh: Boolean,
    alerts: List<LiveAlert>,
    summary: Load<DashboardSummary>,
    config: Load<HistoryConfig>,
    contentPadding: PaddingValues,
    onToggleTheme: () -> Unit,
    onReconnect: () -> Unit,
    onRefresh: () -> Unit,
    onOpenHistory: (Metric) -> Unit,
    onOpenHive: () -> Unit,
) {
    var detailMetric by remember { mutableStateOf<Metric?>(null) }
    var detailAlert by remember { mutableStateOf<LiveAlert?>(null) }
    val reading = live.reading
    val values = reading?.metricValues().orEmpty()
    val sum = summary.valueOrNull

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        val columns = if (wide) 4 else 2
        LazyColumn(
            state = androidx.compose.foundation.lazy.rememberLazyListState(com.apivance.monitor.ui.LocalCaptureOptions.current.scroll),
            contentPadding = PaddingValues(
                start = if (wide) 28.dp else 16.dp, end = if (wide) 28.dp else 16.dp,
                top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { DashboardHeader(reading?.deviceName ?: config.valueOrNull?.deviceName ?: "Colmena", live.isDarkTheme, onToggleTheme) }
            item { HeroStatus(live, fresh, alerts, sum, onReconnect) }
            item { ConnectionPanel(live, fresh, config, wide) }
            if (alerts.isNotEmpty()) item { AlertsCard(alerts) { detailAlert = it } }
            item {
                SectionHeader("Últimas 24 horas", subtitle = sum?.let { "Datos de la base · actualizado ${relative(it.loadedAt)}" } ?: "Datos históricos de la base") {
                    TextButton(onClick = onRefresh) { Text("Actualizar") }
                }
            }
            item {
                when (summary) {
                    is Load.Error -> ErrorCard(summary.message, onRefresh)
                    Load.Idle, Load.Loading -> LoadingCard(2)
                    is Load.Ready -> KpiStrip(summary.value, wide)
                }
            }
            item { SectionHeader("Sensores en tiempo real", subtitle = if (fresh) "Lectura en vivo del ESP32-S3 · toca un sensor para ver su detalle" else "Sin lectura reciente: se muestran los últimos valores conocidos") }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), maxItemsInEachRow = columns) {
                    TileMetrics.forEach { m ->
                        SensorTile(
                            metric = m, value = values[m], fresh = fresh, kpi = sum?.kpis?.get(m),
                            spark = sum?.series?.map { it.avg(m) }.orEmpty(),
                            modifier = Modifier.weight(1f),
                            onClick = { detailMetric = m },
                        )
                    }
                }
            }
            sum?.let { s ->
                item { TemperatureOverview(s) }
                if (s.insights.isNotEmpty()) item { InsightsPreview(s, onOpenHistory) }
            }
            item {
                PremiumCard(onClick = onOpenHive) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(painterResource(R.drawable.ic_headphones), MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Estetoscopio y diagnóstico", style = MaterialTheme.typography.titleMedium)
                            Text("Audio en vivo, YAMNet y datos técnicos", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("Abrir", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }

    detailMetric?.let { m ->
        ModalBottomSheet(onDismissRequest = { detailMetric = null }) {
            SensorDetail(m, values[m], fresh, reading?.sampledAt, sum, onOpenHistory = { detailMetric = null; onOpenHistory(m) })
        }
    }
    detailAlert?.let { a ->
        ModalBottomSheet(onDismissRequest = { detailAlert = null }) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusPill(severityLabel(a.severity), severityColor(a.severity))
                Text(a.title, style = MaterialTheme.typography.headlineSmall)
                Text(a.detail, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                a.metric?.let { m -> FilledTonalButton(onClick = { detailAlert = null; onOpenHistory(m) }) { Text("Ver historial de ${m.shortLabel}") } }
            }
        }
    }
}

@Composable
private fun DashboardHeader(device: String, dark: Boolean, onToggleTheme: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_apivance), contentDescription = null, modifier = Modifier.size(42.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("ApiVance Monitor", style = MaterialTheme.typography.headlineSmall)
            Text("$device · Supervisión de colmena", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onToggleTheme, modifier = Modifier.semantics { contentDescription = if (dark) "Cambiar a tema claro" else "Cambiar a tema oscuro" }) {
            androidx.compose.material3.Icon(painterResource(if (dark) R.drawable.ic_sun else R.drawable.ic_moon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun severityColor(s: AlertSeverity): Color = when (s) {
    AlertSeverity.CRITICAL -> Apivance.status.critical
    AlertSeverity.WARNING -> Apivance.status.warning
    AlertSeverity.INFO -> Apivance.status.info
}

fun severityLabel(s: AlertSeverity) = when (s) {
    AlertSeverity.CRITICAL -> "Crítica"
    AlertSeverity.WARNING -> "Advertencia"
    AlertSeverity.INFO -> "Información"
}

@Composable
private fun HeroStatus(live: BeeUiState, fresh: Boolean, alerts: List<LiveAlert>, sum: DashboardSummary?, onReconnect: () -> Unit) {
    val reading = live.reading
    val critical = alerts.count { it.severity == AlertSeverity.CRITICAL }
    val warnings = alerts.count { it.severity == AlertSeverity.WARNING }
    val (title, color) = when {
        reading == null && !live.connected -> "Sin conexión" to Apivance.status.offline
        reading == null -> "Esperando al ESP32-S3" to Apivance.status.info
        !fresh -> "Datos desactualizados" to Apivance.status.critical
        critical > 0 -> "Atención requerida" to Apivance.status.critical
        warnings > 0 -> "Operativo con avisos" to Apivance.status.warning
        else -> "Sistema operativo" to Apivance.status.ok
    }
    val statuses = reading?.sensorStatuses().orEmpty()
    val okSensors = statuses.count { it.second == "ok" }
    PremiumCard(brush = Apivance.extras.heroGradient, contentPadding = PaddingValues(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(color, pulsing = fresh, size = 12.dp)
            Spacer(Modifier.width(6.dp))
            Overline("Estado general")
            Spacer(Modifier.weight(1f))
            if (live.operationMode != com.apivance.monitor.OperationMode.LIVE) StatusPill("Simulación activa", Apivance.status.warning)
        }
        Text(title, style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
        Text(
            when {
                reading != null -> "Última lectura ${relative(reading.receivedAt)} · ${reading.sampledAt.full()}"
                else -> live.message
            },
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HeroStat("Sensores OK", if (statuses.isEmpty()) "—" else "$okSensors/${statuses.size}", Modifier.weight(1f))
            HeroStat("Alertas", "${critical + warnings}", Modifier.weight(1f))
            HeroStat("Disponible 24 h", sum?.availability?.percent?.let { Analytics.fmt(it, 0) + " %" } ?: "—", Modifier.weight(1f))
        }
        if (!live.connected && !live.connecting) FilledTonalButton(onClick = onReconnect) { Text("Reintentar conexión") }
    }
}

@Composable
private fun HeroStat(label: String, value: String, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            AnimatedValue(value, MaterialTheme.typography.titleLarge)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectionPanel(live: BeeUiState, fresh: Boolean, config: Load<HistoryConfig>, wide: Boolean) {
    val reading = live.reading
    val cfg = config.valueOrNull
    val ok = Apivance.status.ok; val bad = Apivance.status.critical; val off = Apivance.status.offline; val warn = Apivance.status.warning
    val rssi = reading?.rssi
    val items = listOf(
        ConnItem("ESP32-S3", if (reading == null) "Sin datos" else if (fresh) "En línea · encendido ${Analytics.duration(Duration.ofMillis(reading.uptimeMs))}" else "Sin datos recientes",
            if (reading == null) off else if (fresh) ok else bad, R.drawable.ic_tech_chip),
        ConnItem("Wi-Fi", rssi?.let { "${it.toInt()} dBm · ${signalText(it)}" } ?: "—",
            when { rssi == null -> off; rssi >= -67 -> ok; rssi >= -78 -> warn; else -> bad }, R.drawable.ic_sensors_grid),
        ConnItem("Nube (WSS)", when { live.connected -> "Conectada"; live.connecting -> "Conectando…"; else -> "Desconectada" },
            when { live.connected -> ok; live.connecting -> warn; else -> bad }, R.drawable.ic_shield_check),
        ConnItem("Registro histórico", cfg?.let { c ->
            val last = c.lastRecordAt
            val late = last == null || Duration.between(last, Instant.now()).seconds > c.intervalSeconds * 2.5
            "Cada ${Analytics.duration(Duration.ofSeconds(c.intervalSeconds.toLong()))} · último ${relative(last)}" + if (late && last != null) " (atrasado)" else ""
        } ?: "Consultando…",
            cfg?.let { c -> val last = c.lastRecordAt; if (last != null && Duration.between(last, Instant.now()).seconds <= c.intervalSeconds * 2.5) ok else warn } ?: off,
            R.drawable.ic_history_event),
    )
    PremiumCard(contentPadding = PaddingValues(14.dp)) {
        Overline("Conexiones")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = if (wide) 4 else 2) {
            items.forEach { ConnectionChip(it, Modifier.weight(1f)) }
        }
    }
}

private data class ConnItem(val title: String, val detail: String, val color: Color, val icon: Int)

private fun signalText(rssi: Double) = when {
    rssi >= -60 -> "excelente"; rssi >= -67 -> "buena"; rssi >= -75 -> "aceptable"; rssi >= -82 -> "débil"; else -> "muy débil"
}

@Composable
private fun ConnectionChip(item: ConnItem, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box { IconBadge(painterResource(item.icon), item.color, 34.dp) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.weight(1f, false))
                    StatusDot(item.color, size = 7.dp)
                }
                Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
        }
    }
}

@Composable
private fun AlertsCard(alerts: List<LiveAlert>, onOpen: (LiveAlert) -> Unit) {
    PremiumCard(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Overline("Alertas activas (${alerts.size})")
        }
        alerts.take(5).forEach { a ->
            val c = severityColor(a.severity)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.09f)).clickable { onOpen(a) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(4.dp).height(34.dp).background(c, RoundedCornerShape(2.dp)))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(a.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                }
            }
        }
        if (alerts.size > 5) Text("y ${alerts.size - 5} más", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KpiStrip(s: DashboardSummary, wide: Boolean) {
    if (s.stats.count == 0) {
        PremiumCard {
            Text("Aún no hay registros en las últimas 24 h", style = MaterialTheme.typography.titleMedium)
            Text("El ESP32-S3 guarda una muestra cada ${s.stats.intervalSeconds} s. Los indicadores aparecerán con los primeros registros.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val k = s.kpis
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), maxItemsInEachRow = if (wide) 4 else 2) {
        KpiTile("T° cría media", k[Metric.BROOD_TEMP], Modifier.weight(1f))
        KpiTile("HR cría media", k[Metric.BROOD_RH], Modifier.weight(1f))
        KpiTile("ΔT cría − alza", k[Metric.THERMAL_DELTA], Modifier.weight(1f))
        PremiumCard(Modifier.weight(1f), contentPadding = PaddingValues(14.dp)) {
            Overline("Registros 24 h")
            AnimatedValue("${s.stats.count}", MaterialTheme.typography.headlineMedium)
            Text("${s.availability.percent?.let { Analytics.fmt(it, 1) + " % disponible" } ?: "—"} · desconexión ${Analytics.duration(s.availability.downtime)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun KpiTile(label: String, kpi: MetricKpi?, modifier: Modifier) {
    val m = kpi?.metric
    PremiumCard(modifier, contentPadding = PaddingValues(14.dp)) {
        Overline(label)
        AnimatedValue(if (m == null) "—" else Analytics.fmt(kpi.avg, m.decimals, m.unit), MaterialTheme.typography.headlineMedium)
        val delta = kpi?.changeAbs
        val text = when {
            kpi == null || kpi.count == 0 -> "Sin datos"
            delta == null -> "Sin periodo anterior para comparar"
            else -> {
                val sign = if (delta > 0) "+" else ""
                "$sign${Analytics.fmt(delta, m!!.decimals)} ${m.unit} vs 24 h previas" + (kpi.changePct?.let { " (${if (it > 0) "+" else ""}${Analytics.fmt(it, 1)} %)" } ?: "")
            }
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        if (kpi != null && kpi.min != null) Text("mín ${Analytics.fmt(kpi.min, m!!.decimals)} · máx ${Analytics.fmt(kpi.max, m.decimals)}",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SensorTile(metric: Metric, value: Double?, fresh: Boolean, kpi: MetricKpi?, spark: List<Double?>, modifier: Modifier, onClick: () -> Unit) {
    PremiumCard(modifier, contentPadding = PaddingValues(14.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(painterResource(metricIcon(metric)), metric.color, 30.dp)
            Spacer(Modifier.width(8.dp))
            Text(metric.shortLabel, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 1)
            StatusDot(if (value == null) Apivance.status.offline else if (fresh) Apivance.status.ok else Apivance.status.warning, size = 7.dp)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            AnimatedValue(Analytics.fmt(value, metric.decimals), MaterialTheme.typography.headlineMedium, color = if (value == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(4.dp))
            Text(metric.unit, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
        }
        if (spark.count { it != null } >= 2) Sparkline(spark, metric.color)
        else Text(if (value == null) sensorHint(metric) else "Sin historial de 24 h", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        if (kpi?.min != null) Text("24 h: ${Analytics.fmt(kpi.min, metric.decimals)} – ${Analytics.fmt(kpi.max, metric.decimals)}",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun sensorHint(m: Metric) = when (m) {
    Metric.WEIGHT -> "HX711 sin lectura calibrada"
    else -> "Sin lectura válida"
}

@Composable
private fun SensorDetail(m: Metric, value: Double?, fresh: Boolean, sampledAt: Instant?, sum: DashboardSummary?, onOpenHistory: () -> Unit) {
    val k = sum?.kpis?.get(m)
    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(painterResource(metricIcon(m)), m.color, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(m.label, style = MaterialTheme.typography.titleLarge)
                Text(m.sensor.model, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                AnimatedValue(Analytics.fmt(value, m.decimals, m.unit), MaterialTheme.typography.displaySmall)
                Text(if (value == null) "Sin lectura válida" else if (fresh) "En vivo · ${sampledAt?.hm()}" else "Último valor conocido · ${sampledAt?.dateTime()}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            gaugeRange(m)?.let { (lo, hi) -> RadialGauge(value, lo, hi, m.color) }
        }
        if (sum != null && sum.series.any { it.avg(m) != null }) {
            TimeSeriesChart(
                series = listOf(ChartSeries(m.shortLabel, m.color, sum.series.map { ChartPoint(it.bucket.epochSecond, it.avg(m), it.values[m]?.min, it.values[m]?.max, it.count) })),
                type = ChartType.AREA, unit = m.unit, decimals = m.decimals, bucketSeconds = 900,
                xLabel = { it.hm() }, tooltipTime = { it.dateTime() }, height = 180.dp,
            )
        }
        if (k != null && k.count > 0) {
            DetailRow("Promedio 24 h", Analytics.fmt(k.avg, m.decimals, m.unit))
            DetailRow("Mínimo / máximo", "${Analytics.fmt(k.min, m.decimals)} / ${Analytics.fmt(k.max, m.decimals, m.unit)}")
            DetailRow("Mediciones válidas", "${k.count}")
            k.trend?.let { DetailRow("Tendencia lineal", "${if (it.change > 0) "+" else ""}${Analytics.fmt(it.change, m.decimals, m.unit)} (R² ${Analytics.fmt(it.r2, 2)})") }
        } else {
            Text("Sin mediciones válidas en las últimas 24 h.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalButton(onClick = onOpenHistory, modifier = Modifier.fillMaxWidth()) { Text("Abrir en Historial y análisis") }
    }
}

/** Rangos de visualización del medidor (escala del indicador, no límites de alerta). */
fun gaugeRange(m: Metric): Pair<Double, Double>? = when (m) {
    Metric.BROOD_TEMP, Metric.UPPER_TEMP -> 0.0 to 45.0
    Metric.BROOD_RH, Metric.UPPER_RH -> 0.0 to 100.0
    Metric.RSSI -> -100.0 to -30.0
    else -> null
}

@Composable
private fun TemperatureOverview(s: DashboardSummary) {
    val series = listOf(
        ChartSeries("Cría", Metric.BROOD_TEMP.color, s.series.map { ChartPoint(it.bucket.epochSecond, it.avg(Metric.BROOD_TEMP), it.values[Metric.BROOD_TEMP]?.min, it.values[Metric.BROOD_TEMP]?.max, it.count) }),
        ChartSeries("Alza", Metric.UPPER_TEMP.color, s.series.map { ChartPoint(it.bucket.epochSecond, it.avg(Metric.UPPER_TEMP), it.values[Metric.UPPER_TEMP]?.min, it.values[Metric.UPPER_TEMP]?.max, it.count) }, showBand = false),
    )
    PremiumCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Overline("Comportamiento térmico · 24 h")
                Text("Temperatura de cría y alza (promedio cada 15 min, banda mín–máx)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { Legend("Cría", Metric.BROOD_TEMP.color); Legend("Alza", Metric.UPPER_TEMP.color) }
        TimeSeriesChart(series, ChartType.LINE, "°C", 1, 900, xLabel = { it.hm() }, tooltipTime = { it.dateTime() }, height = 200.dp,
            xFrom = s.range.from, xTo = s.range.to)
    }
}

@Composable
fun Legend(label: String, color: Color, dashed: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(14.dp).height(if (dashed) 2.dp else 4.dp).background(color.copy(alpha = if (dashed) 0.7f else 1f), RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InsightsPreview(s: DashboardSummary, onOpenHistory: (Metric) -> Unit) {
    PremiumCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(painterResource(R.drawable.ic_sparkle_ai), MaterialTheme.colorScheme.primary, 30.dp)
            Spacer(Modifier.width(8.dp))
            Text("Interpretación automática", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { onOpenHistory(Metric.BROOD_TEMP) }) { Text("Análisis") }
        }
        s.insights.sortedByDescending { it.level.ordinal }.take(3).forEach { InsightRow(it) }
        Text("Reglas explícitas sobre datos registrados; no son diagnósticos apícolas.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun InsightRow(i: com.apivance.monitor.analytics.Insight) {
    val c = when (i.level) {
        InsightLevel.CRITICAL -> Apivance.status.critical
        InsightLevel.WARNING -> Apivance.status.warning
        InsightLevel.POSITIVE -> Apivance.status.ok
        InsightLevel.INFO -> Apivance.status.info
    }
    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).background(c, RoundedCornerShape(4.dp)))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(i.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(i.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
