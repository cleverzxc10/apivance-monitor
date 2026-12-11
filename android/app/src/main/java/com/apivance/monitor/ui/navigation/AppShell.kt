package com.apivance.monitor.ui.navigation

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.apivance.monitor.BeeDashboard
import com.apivance.monitor.BeeUiState
import com.apivance.monitor.BeeViewModel
import com.apivance.monitor.OperationMode
import com.apivance.monitor.R
import com.apivance.monitor.analytics.AlertNotifier
import com.apivance.monitor.analytics.AlertSeverity
import com.apivance.monitor.analytics.LiveAlertEngine
import com.apivance.monitor.analytics.metricValues
import com.apivance.monitor.history.HistoryViewModel
import com.apivance.monitor.settings.AppSettings
import com.apivance.monitor.settings.SettingsStore
import com.apivance.monitor.ui.dashboard.DashboardScreen
import com.apivance.monitor.ui.history.HistoryScreen
import com.apivance.monitor.ui.settings.SettingsScreen
import kotlinx.coroutines.delay

enum class Destination(val label: String, val icon: Int) {
    DASHBOARD("Panel", R.drawable.ic_sensors_grid),
    HIVE("Colmena", R.drawable.ic_hive_3d),
    HISTORY("Historial", R.drawable.ic_history_event),
    SETTINGS("Ajustes", R.drawable.ic_equalizer_dial),
}

@Composable
fun AppShell(
    model: BeeViewModel,
    history: HistoryViewModel,
    store: SettingsStore,
    settings: AppSettings,
    state: BeeUiState,
    initial: Destination = Destination.DASHBOARD,
    hiveContent: @Composable (PaddingValues) -> Unit,
) {
    var dest by rememberSaveable { mutableStateOf(initial) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val notifier = remember { AlertNotifier(context.applicationContext) }

    // Reloj de 1 s para la frescura de la lectura en vivo.
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { now = SystemClock.elapsedRealtime(); delay(1000) } }
    }
    val live = state.operationMode == OperationMode.LIVE
    val elapsed = state.receivedElapsedMs?.let { (now - it).coerceAtLeast(0) } ?: Long.MAX_VALUE
    val fresh = state.reading?.isFresh(elapsed) == true && state.connected
    // Nunca se generan alertas ni KPIs a partir de escenarios simulados.
    val alerts = if (live) LiveAlertEngine.evaluate(state.reading, fresh, state.connected, settings.thresholds) else emptyList()

    LaunchedEffect(settings.thresholds) { history.setThresholds(settings.thresholds) }
    LaunchedEffect(state.reading, fresh, live) {
        val current = state.reading
        history.setLiveValues(if (live && fresh && current != null) current.metricValues() else emptyMap())
    }
    LaunchedEffect(alerts.map { it.key }, settings.notificationsEnabled) {
        if (settings.notificationsEnabled) notifier.notify(alerts)
    }
    LaunchedEffect(dest, lifecycle) {
        if (dest == Destination.DASHBOARD) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                history.startDashboardUpdates()
                try { kotlinx.coroutines.awaitCancellation() } finally { history.stopDashboardUpdates() }
            }
        }
    }
    BackHandler(enabled = dest != Destination.DASHBOARD) { dest = Destination.DASHBOARD }

    val dashboard by history.dashboard.collectAsState()
    val config by history.config.collectAsState()
    val criticalCount = alerts.count { it.severity == AlertSeverity.CRITICAL }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (!wide) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) {
                    Destination.entries.forEach { d ->
                        NavigationBarItem(
                            selected = dest == d, onClick = { dest = d },
                            icon = { NavIcon(d, if (d == Destination.DASHBOARD) criticalCount else 0) },
                            label = { Text(d.label) },
                        )
                    }
                }
            },
        ) { padding ->
            Row(Modifier.fillMaxSize()) {
                if (wide) NavigationRail(Modifier.fillMaxHeight().padding(top = padding.calculateTopPadding()), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Destination.entries.forEach { d ->
                        NavigationRailItem(selected = dest == d, onClick = { dest = d },
                            icon = { NavIcon(d, if (d == Destination.DASHBOARD) criticalCount else 0) }, label = { Text(d.label) })
                    }
                }
                val dir = LocalLayoutDirection.current
                val inner = PaddingValues(
                    start = if (wide) 0.dp else padding.calculateStartPadding(dir), end = padding.calculateEndPadding(dir),
                    top = 0.dp, bottom = padding.calculateBottomPadding(),
                )
                AnimatedContent(dest, modifier = Modifier.padding(top = padding.calculateTopPadding()), transitionSpec = {
                    (fadeIn(tween(240)) + scaleIn(tween(240), initialScale = 0.985f)) togetherWith fadeOut(tween(140))
                }, label = "destination") { d ->
                    when (d) {
                        Destination.DASHBOARD -> DashboardScreen(
                            live = state, fresh = fresh, alerts = alerts, summary = dashboard, config = config, contentPadding = inner,
                            onToggleTheme = { store.setDarkTheme(!settings.darkTheme) },
                            onReconnect = model::reconnect,
                            onRefresh = { history.refreshDashboard() },
                            onOpenHistory = { m -> history.updateFilters { it.copy(metric = m, pair = null) }; dest = Destination.HISTORY },
                            onOpenHive = { dest = Destination.HIVE },
                        )
                        Destination.HIVE -> hiveContent(inner)
                        Destination.HISTORY -> HistoryScreen(history, inner, snackbar)
                        Destination.SETTINGS -> SettingsScreen(history, store, settings, inner, snackbar)
                    }
                }
            }
        }
    }
}

@Composable
private fun NavIcon(d: Destination, badge: Int) {
    if (badge > 0) BadgedBox(badge = { Badge { Text("$badge") } }) { Icon(painterResource(d.icon), contentDescription = null) }
    else Icon(painterResource(d.icon), contentDescription = null)
}
