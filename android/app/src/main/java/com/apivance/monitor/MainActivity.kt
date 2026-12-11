package com.apivance.monitor

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        // Destino inicial opcional (atajos y verificación por adb: --es destination HISTORY).
        val initialDestination = intent?.getStringExtra("destination")
            ?.let { name -> com.apivance.monitor.ui.navigation.Destination.entries.firstOrNull { it.name == name } }
            ?: com.apivance.monitor.ui.navigation.Destination.DASHBOARD
        val capture = com.apivance.monitor.ui.CaptureOptions.from(intent)
        setContent {
            val model: BeeViewModel = viewModel()
            val history: com.apivance.monitor.history.HistoryViewModel = viewModel()
            val store = remember { com.apivance.monitor.settings.SettingsStore(applicationContext) }
            val settings by store.settings.collectAsStateWithLifecycle()
            val rawState by model.state.collectAsStateWithLifecycle()
            val state = rawState.copy(isDarkTheme = settings.darkTheme)
            var isSplashVisible by remember { mutableStateOf(!capture.autoplay) }
            if (capture.autoplay) androidx.compose.runtime.LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(2500)
                model.toggleAudioPlay()
            }

            androidx.compose.runtime.CompositionLocalProvider(com.apivance.monitor.ui.LocalCaptureOptions provides capture) {
            BeeTheme(darkTheme = settings.darkTheme) {
                Box(modifier = Modifier.fillMaxSize()) {
                  com.apivance.monitor.ui.navigation.AppShell(model, history, store, settings, state, initialDestination) { padding ->
                    BeeDashboard(
                        state = state,
                        contentPadding = padding,
                        reconnect = model::reconnect,
                        onToggleTheme = { store.setDarkTheme(!settings.darkTheme) },
                        onSelectMode = model::setOperationMode,
                        onToggleAudioPlay = model::toggleAudioPlay,
                        onSelectAudioChannel = model::selectAudioChannel,
                        onSetAudioFilter = model::setAudioFilter,
                        onSetAudioVolume = model::setAudioVolume,
                        onSetAudioGain = model::setAudioGain,
                        onToggleNoiseReduction = model::setNoiseReduction,
                        onStartRecording = model::startAudioRecording,
                        onStopRecording = { model.stopAudioRecording(this@MainActivity) },
                        onSetStationIp = model::setStationIp,
                        onTogglePlaySavedRecording = model::togglePlaySavedRecording,
                        onDeleteSavedRecording = model::deleteSavedRecording
                    )
                  }

                    AnimatedVisibility(
                        visible = isSplashVisible,
                        enter = fadeIn(),
                        exit = fadeOut(tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                    ) {
                        ApivanceSplashScreen(onFinished = { isSplashVisible = false })
                    }
                }
            }
            }
        }
    }
}
