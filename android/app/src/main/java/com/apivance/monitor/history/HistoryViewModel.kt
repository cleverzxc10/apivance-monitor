package com.apivance.monitor.history

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.apivance.monitor.analytics.Analytics
import com.apivance.monitor.analytics.Availability
import com.apivance.monitor.analytics.Insight
import com.apivance.monitor.analytics.MetricKpi
import com.apivance.monitor.analytics.Threshold
import com.apivance.monitor.export.Exporter
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ChartType(val label: String) { LINE("Línea"), AREA("Área"), BAR("Barras") }

sealed interface Load<out T> {
    data object Idle : Load<Nothing>
    data object Loading : Load<Nothing>
    data class Error(val message: String) : Load<Nothing>
    data class Ready<T>(val value: T, val refreshing: Boolean = false) : Load<T>
}

val <T> Load<T>.valueOrNull: T? get() = (this as? Load.Ready<T>)?.value

data class Filters(
    val preset: PeriodPreset = PeriodPreset.DAY,
    val custom: TimeRange? = null,
    val granularity: Granularity? = null, // null = automática
    val metric: Metric = Metric.BROOD_TEMP,
    val pair: MetricPair? = null,
    val chartType: ChartType = ChartType.AREA,
    val comparePrevious: Boolean = true,
)

data class Analysis(
    val range: TimeRange,
    val granularity: Granularity,
    val series: List<SeriesPoint>,
    val previousSeries: List<SeriesPoint>,
    val stats: HistoryStats,
    val previousStats: HistoryStats,
    val gaps: List<Gap>,
    val kpis: Map<Metric, MetricKpi>,
    val availability: Availability,
    val insights: List<Insight>,
    val loadedAt: Instant,
)

data class Summaries(val daily: List<SeriesPoint>, val weekly: List<SeriesPoint>)

data class DashboardSummary(
    val range: TimeRange,
    val series: List<SeriesPoint>,
    val stats: HistoryStats,
    val previousStats: HistoryStats,
    val availability: Availability,
    val kpis: Map<Metric, MetricKpi>,
    val insights: List<Insight>,
    val loadedAt: Instant,
)

data class TablePage(val rows: List<HistoryRow>, val pageIndex: Int, val hasNext: Boolean)

data class ExportState(val running: Boolean = false, val message: String? = null, val success: Boolean = false)

class HistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val api = HistoryApi()
    private val zone = ZoneId.systemDefault()

    val configured = api.configured

    private val _config = MutableStateFlow<Load<HistoryConfig>>(Load.Idle)
    val config: StateFlow<Load<HistoryConfig>> = _config.asStateFlow()

    private val _filters = MutableStateFlow(Filters())
    val filters: StateFlow<Filters> = _filters.asStateFlow()

    private val _analysis = MutableStateFlow<Load<Analysis>>(Load.Idle)
    val analysis: StateFlow<Load<Analysis>> = _analysis.asStateFlow()

    private val _summaries = MutableStateFlow<Load<Summaries>>(Load.Idle)
    val summaries: StateFlow<Load<Summaries>> = _summaries.asStateFlow()

    private val _dashboard = MutableStateFlow<Load<DashboardSummary>>(Load.Idle)
    val dashboard: StateFlow<Load<DashboardSummary>> = _dashboard.asStateFlow()

    private val _table = MutableStateFlow<Load<TablePage>>(Load.Idle)
    val table: StateFlow<Load<TablePage>> = _table.asStateFlow()

    private val _export = MutableStateFlow(ExportState())
    val export: StateFlow<ExportState> = _export.asStateFlow()

    private val _intervalSaving = MutableStateFlow(false)
    val intervalSaving: StateFlow<Boolean> = _intervalSaving.asStateFlow()

    @Volatile private var thresholds: Map<Metric, Threshold> = emptyMap()
    @Volatile private var liveValues: Map<Metric, Double?> = emptyMap()
    private var analysisJob: Job? = null
    private var tableJob: Job? = null
    private var dashboardLoop: Job? = null
    // Cursores de paginación: cursors[i] = "before" de la página i (null para la primera).
    private val cursors = mutableListOf<Instant?>(null)

    fun setThresholds(map: Map<Metric, Threshold>) {
        if (map == thresholds) return
        thresholds = map
        // Recalcula interpretaciones sin volver a consultar el servidor.
        (_analysis.value as? Load.Ready)?.value?.let { a -> _analysis.value = Load.Ready(recompute(a)) }
    }

    fun setLiveValues(values: Map<Metric, Double?>) { liveValues = values }

    // ---------------------------------------------------------------- Panel principal

    /** Refresca el resumen de 24 h al entrar y luego cada 2 min, mientras el panel está visible. */
    fun startDashboardUpdates() {
        if (dashboardLoop?.isActive == true) return
        dashboardLoop = viewModelScope.launch {
            while (isActive) {
                loadDashboard()
                delay(120_000)
            }
        }
    }

    fun stopDashboardUpdates() { dashboardLoop?.cancel(); dashboardLoop = null }

    fun refreshDashboard() = viewModelScope.launch { loadDashboard() }

    private suspend fun loadDashboard() {
        if (!configured) { _dashboard.value = Load.Error("Esta instalación no está vinculada a una colmena"); return }
        val previous = _dashboard.value.valueOrNull
        _dashboard.value = if (previous != null) Load.Ready(previous, refreshing = true) else Load.Loading
        try {
            val now = Instant.now()
            val range = TimeRange(now.minus(Duration.ofHours(24)), now)
            val result = coroutineScope {
                val series = async { api.series(range, Granularity.MIN15) }
                val stats = async { api.stats(range) }
                val prev = async { api.stats(range.previous()) }
                val gaps = async { api.gaps(range) }
                val cfg = async { api.config() }
                _config.value = Load.Ready(cfg.await())
                val availability = Analytics.availability(stats.await(), gaps.await(), range)
                val kpis = Metric.entries.associateWith { m ->
                    Analytics.kpi(m, stats.await(), prev.await(), series.await(), range, liveValues[m], thresholds[m])
                }
                DashboardSummary(range, series.await(), stats.await(), prev.await(), availability, kpis,
                    Analytics.insights(stats.await(), kpis.values.toList(), availability, thresholds, series.await()), now)
            }
            _dashboard.value = Load.Ready(result)
        } catch (e: Exception) {
            _dashboard.value = previous?.let { Load.Ready(it) } ?: Load.Error(e.message ?: "No se pudo cargar el resumen")
        }
    }

    // ---------------------------------------------------------------- Configuración

    fun loadConfig() = viewModelScope.launch {
        if (!configured) return@launch
        if (_config.value !is Load.Ready) _config.value = Load.Loading
        _config.value = try { Load.Ready(api.config()) } catch (e: Exception) { Load.Error(e.message ?: "Error") }
    }

    fun setInterval(seconds: Int, onResult: (String) -> Unit) = viewModelScope.launch {
        _intervalSaving.value = true
        try {
            val saved = api.setInterval(seconds)
            _config.update { c -> (c as? Load.Ready)?.let { Load.Ready(it.value.copy(intervalSeconds = saved)) } ?: c }
            onResult("Intervalo guardado: ${Analytics.duration(Duration.ofSeconds(saved.toLong()))}. El ESP32-S3 lo aplica en su próximo envío (≈2 s).")
        } catch (e: Exception) {
            onResult("No se pudo guardar el intervalo: ${e.message}")
        } finally {
            _intervalSaving.value = false
        }
    }

    // ---------------------------------------------------------------- Historial y análisis

    fun updateFilters(transform: (Filters) -> Filters) {
        val old = _filters.value
        val new = transform(old)
        _filters.value = new
        val needsReload = old.preset != new.preset || old.custom != new.custom || old.granularity != new.granularity
        if (needsReload) reload()
        else (_analysis.value as? Load.Ready)?.value?.let { _analysis.value = Load.Ready(recompute(it)) }
    }

    fun currentRange(f: Filters = _filters.value): TimeRange {
        val now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        return when (val d = f.preset.duration) {
            null -> f.custom ?: TimeRange(now.minus(Duration.ofDays(1)), now)
            else -> TimeRange(now.minus(d), now)
        }
    }

    fun granularityFor(f: Filters, range: TimeRange): Granularity {
        val chosen = f.granularity ?: Granularity.auto(range.span)
        // Si la unidad elegida genera demasiados puntos, se usa la menor unidad que respete el límite.
        return if (Granularity.maxBuckets(range.span, chosen) <= 2000) chosen
        else Granularity.entries.first { it.ordinal >= chosen.ordinal && Granularity.maxBuckets(range.span, it) <= 2000 }
    }

    fun reload() {
        loadConfig()
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            if (!configured) { _analysis.value = Load.Error("Esta instalación no está vinculada a una colmena"); return@launch }
            val previous = _analysis.value.valueOrNull
            _analysis.value = if (previous != null) Load.Ready(previous, refreshing = true) else Load.Loading
            val f = _filters.value
            val range = currentRange(f)
            val unit = granularityFor(f, range)
            try {
                val a = coroutineScope {
                    val series = async { api.series(range, unit) }
                    val prevSeries = async { api.series(range.previous(), unit) }
                    val stats = async { api.stats(range) }
                    val prevStats = async { api.stats(range.previous()) }
                    val gaps = async { api.gaps(range) }
                    Analysis(range, unit, series.await(), prevSeries.await(), stats.await(), prevStats.await(), gaps.await(),
                        emptyMap(), Analytics.availability(stats.await(), gaps.await(), range), emptyList(), Instant.now())
                }
                _analysis.value = Load.Ready(recompute(a))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _analysis.value = Load.Error(e.message ?: "No se pudo consultar el historial")
            }
            loadTable(reset = true)
        }
        loadSummaries()
    }

    private fun recompute(a: Analysis): Analysis {
        val kpis = Metric.entries.associateWith { m ->
            Analytics.kpi(m, a.stats, a.previousStats, a.series, a.range, liveValues[m], thresholds[m])
        }
        return a.copy(kpis = kpis, insights = Analytics.insights(a.stats, kpis.values.toList(), a.availability, thresholds, a.series))
    }

    private fun loadSummaries() = viewModelScope.launch {
        if (!configured) return@launch
        if (_summaries.value !is Load.Ready) _summaries.value = Load.Loading
        try {
            val today = java.time.LocalDate.now(zone)
            val dayRange = TimeRange(today.minusDays(6).atStartOfDay(zone).toInstant(), Instant.now())
            val weekRange = TimeRange(today.minusWeeks(7).with(java.time.DayOfWeek.MONDAY).atStartOfDay(zone).toInstant(), Instant.now())
            val result = coroutineScope {
                val d = async { api.series(dayRange, Granularity.DAY) }
                val w = async { api.series(weekRange, Granularity.WEEK) }
                Summaries(d.await().reversed(), w.await().reversed())
            }
            _summaries.value = Load.Ready(result)
        } catch (e: Exception) {
            _summaries.value = Load.Error(e.message ?: "No se pudieron cargar los resúmenes")
        }
    }

    // ---------------------------------------------------------------- Tabla paginada

    fun loadTable(reset: Boolean = false, pageIndex: Int = 0) {
        tableJob?.cancel()
        tableJob = viewModelScope.launch {
            if (reset) { cursors.clear(); cursors += null }
            val index = pageIndex.coerceIn(0, cursors.lastIndex)
            _table.value = Load.Loading
            try {
                val page = api.rows(currentRange(), cursors[index], PAGE_SIZE)
                if (index + 1 > cursors.lastIndex && page.nextBefore != null) cursors += page.nextBefore
                _table.value = Load.Ready(TablePage(page.rows, index, page.nextBefore != null))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _table.value = Load.Error(e.message ?: "No se pudieron cargar los registros")
            }
        }
    }

    fun nextPage() { (_table.value as? Load.Ready)?.value?.let { if (it.hasNext) loadTable(pageIndex = it.pageIndex + 1) } }
    fun previousPage() { (_table.value as? Load.Ready)?.value?.let { if (it.pageIndex > 0) loadTable(pageIndex = it.pageIndex - 1) } }

    // ---------------------------------------------------------------- Exportación

    fun export(uri: Uri, excel: Boolean) = viewModelScope.launch {
        _export.value = ExportState(running = true, message = "Descargando registros…")
        try {
            val range = currentRange()
            val rows = ArrayList<HistoryRow>()
            var before: Instant? = null
            do {
                val page = api.rows(range, before, 1000)
                rows += page.rows
                before = page.nextBefore
                _export.value = ExportState(running = true, message = "Descargados ${rows.size} registros…")
            } while (before != null && rows.size < MAX_EXPORT)
            rows.reverse() // orden cronológico
            val device = _config.value.valueOrNull?.deviceName ?: "ESP32-S3"
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                    if (excel) Exporter.writeXlsx(out, rows, device, zone) else Exporter.writeCsv(out, rows, device, zone)
                } ?: throw IllegalStateException("No se pudo abrir el archivo de destino")
            }
            val capped = if (rows.size >= MAX_EXPORT) " (límite de $MAX_EXPORT; acota el rango para el resto)" else ""
            _export.value = ExportState(message = "Exportados ${rows.size} registros a ${if (excel) "Excel" else "CSV"}$capped", success = true)
        } catch (e: Exception) {
            _export.value = ExportState(message = "Error al exportar: ${e.message}")
        }
    }

    fun clearExportMessage() { _export.value = ExportState() }

    companion object {
        const val PAGE_SIZE = 25
        const val MAX_EXPORT = 50_000
    }
}
