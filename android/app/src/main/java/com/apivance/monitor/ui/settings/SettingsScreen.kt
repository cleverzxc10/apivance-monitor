package com.apivance.monitor.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.apivance.monitor.BuildConfig
import com.apivance.monitor.analytics.AlertNotifier
import com.apivance.monitor.analytics.Analytics
import com.apivance.monitor.analytics.Threshold
import com.apivance.monitor.history.HistoryViewModel
import com.apivance.monitor.history.Load
import com.apivance.monitor.history.Metric
import com.apivance.monitor.history.valueOrNull
import com.apivance.monitor.settings.AppSettings
import com.apivance.monitor.settings.SettingsStore
import com.apivance.monitor.ui.premium.DetailRow
import com.apivance.monitor.ui.premium.Overline
import com.apivance.monitor.ui.premium.PremiumCard
import com.apivance.monitor.ui.premium.color
import com.apivance.monitor.ui.premium.full
import com.apivance.monitor.ui.premium.relative
import java.time.Duration
import kotlinx.coroutines.launch

private val IntervalChoices = listOf(30, 60, 120, 300, 600, 900, 1800, 3600)

@Composable
fun SettingsScreen(
    vm: HistoryViewModel,
    store: SettingsStore,
    settings: AppSettings,
    contentPadding: PaddingValues,
    snackbar: SnackbarHostState,
) {
    val config by vm.config.collectAsState()
    val saving by vm.intervalSaving.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.loadConfig() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        store.setNotifications(granted)
        scope.launch { snackbar.showSnackbar(if (granted) "Notificaciones de alertas activadas" else "Permiso de notificaciones denegado") }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        state = androidx.compose.foundation.lazy.rememberLazyListState(com.apivance.monitor.ui.LocalCaptureOptions.current.scroll),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Text("Ajustes", style = MaterialTheme.typography.headlineMedium) }
        item {
            PremiumCard {
                Overline("Registro automático en la base de datos")
                val cfg = config.valueOrNull
                Text("El ESP32-S3 guarda una muestra de todos los sensores cada intervalo, alineada al reloj. Si pierde la red, conserva hasta 1440 muestras en memoria y las sube al reconectarse.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                when (config) {
                    is Load.Error -> Text((config as Load.Error).message, color = MaterialTheme.colorScheme.error)
                    else -> Unit
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IntervalChoices.forEach { s ->
                        FilterChip(
                            selected = cfg?.intervalSeconds == s,
                            enabled = cfg != null && !saving,
                            onClick = { vm.setInterval(s) { msg -> scope.launch { snackbar.showSnackbar(msg) } } },
                            label = { Text(Analytics.duration(Duration.ofSeconds(s.toLong())) + if (s == 120) " (pred.)" else "") },
                        )
                    }
                }
                if (saving) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Text("Guardando…")
                }
                cfg?.let {
                    DetailRow("Último registro", it.lastRecordAt?.let { t -> "${relative(t)} · ${t.full()}" } ?: "aún ninguno")
                    DetailRow("Registros almacenados (aprox.)", "${it.totalRecords}")
                }
            }
        }
        item {
            PremiumCard {
                Overline("Notificaciones y apariencia")
                ToggleRow("Notificar alertas críticas", "Mientras la app está abierta o en segundo plano reciente; máximo una vez cada 30 min por alerta.", settings.notificationsEnabled) { on ->
                    if (on && Build.VERSION.SDK_INT >= 33 && !AlertNotifier(context).canNotify()) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else store.setNotifications(on)
                }
                ToggleRow("Tema oscuro", "Paleta Miel y Grafito", settings.darkTheme) { store.setDarkTheme(it) }
            }
        }
        item {
            PremiumCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Overline("Límites de alerta")
                        Text("Se aplican a las lecturas en vivo y al análisis histórico. Los valores iniciales son orientativos: ajústalos a tu colmena.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { store.resetThresholds() }) { Text("Restablecer") }
                }
                Metric.entries.forEach { m ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ThresholdEditor(settings.thresholds.getValue(m)) { store.setThreshold(it) }
                }
            }
        }
        item {
            PremiumCard {
                Overline("Acerca de")
                DetailRow("Aplicación", "Apivance ${BuildConfig.VERSION_NAME}")
                DetailRow("Dispositivo", config.valueOrNull?.let { "${it.deviceName} (ESP32-S3)" } ?: "—")
                DetailRow("Backend", "Supabase · funciones bee-live, bee-history, bee-audio")
                Text("Las mediciones del historial provienen exclusivamente de la base de datos; los escenarios de simulación de la sección Colmena nunca se guardan ni se usan en los análisis.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ThresholdEditor(t: Threshold, onChange: (Threshold) -> Unit) {
    val m = t.metric
    var min by remember(t) { mutableStateOf(t.min?.let { Analytics.fmt(it, m.decimals).replace(',', '.') } ?: "") }
    var max by remember(t) { mutableStateOf(t.max?.let { Analytics.fmt(it, m.decimals).replace(',', '.') } ?: "") }
    fun parse(s: String) = s.replace(',', '.').trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()
    val minErr = min.isNotBlank() && parse(min) == null
    val maxErr = max.isNotBlank() && parse(max) == null
    val orderErr = parse(min) != null && parse(max) != null && parse(min)!! >= parse(max)!!
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(m.color, RoundedCornerShape(5.dp)))
            Spacer(Modifier.width(8.dp))
            Text("${m.label} (${m.unit})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Switch(checked = t.enabled, onCheckedChange = { onChange(t.copy(enabled = it)) })
        }
        if (t.enabled) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(min, { min = it }, Modifier.weight(1f), label = { Text("Mínimo") }, singleLine = true, isError = minErr || orderErr,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(max, { max = it }, Modifier.weight(1f), label = { Text("Máximo") }, singleLine = true, isError = maxErr || orderErr,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Button(enabled = !minErr && !maxErr && !orderErr && (parse(min) != t.min || parse(max) != t.max),
                onClick = { onChange(t.copy(min = parse(min), max = parse(max))) }) { Text("Guardar") }
        }
        if (orderErr) Text("El mínimo debe ser menor que el máximo", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}
