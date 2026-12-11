package com.apivance.monitor
import com.apivance.monitor.ui.components.*
import com.apivance.monitor.ui.cards.*
import com.apivance.monitor.ui.tabs.*
import com.apivance.monitor.ui.audio.*


import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun BeeDashboard(
    state: BeeUiState,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(),
    reconnect: () -> Unit,
    onToggleTheme: () -> Unit = {},
    onSelectMode: (OperationMode) -> Unit = {},
    onToggleAudioPlay: () -> Unit = {},
    onSelectAudioChannel: (Int) -> Unit = {},
    onSetAudioFilter: (AudioFilterMode) -> Unit = {},
    onSetAudioVolume: (Float) -> Unit = {},
    onSetAudioGain: (Float) -> Unit = {},
    onToggleNoiseReduction: (Boolean) -> Unit = {},
    onStartRecording: () -> Unit = {},
    onStopRecording: () -> Unit = {},
    onSetStationIp: (String) -> Unit = {},
    onTogglePlaySavedRecording: (File) -> Unit = {},
    onDeleteSavedRecording: (File) -> Unit = {}
) {
    var nowElapsedMs by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    val capture = com.apivance.monitor.ui.LocalCaptureOptions.current
    var selectedTab by remember { mutableIntStateOf(capture.tab) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                nowElapsedMs = SystemClock.elapsedRealtime()
                delay(1000)
            }
        }
    }

    val reading = state.reading
    val elapsedSinceMessageMs = state.receivedElapsedMs?.let { (nowElapsedMs - it).coerceAtLeast(0) } ?: Long.MAX_VALUE
    val fresh = reading?.isFresh(elapsedSinceMessageMs) == true && state.connected
    val diagnosis = state.aiDiagnosis

    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(contentPadding)) {
            val wide = maxWidth >= 720.dp && LocalDensity.current.fontScale < 1.6f
            val isSmallPhone = maxWidth < 380.dp
            val gutter = when {
                wide -> 24.dp
                isSmallPhone -> 12.dp
                else -> 16.dp
            }
            val cardSpacing = if (wide) 16.dp else 12.dp

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState(capture.scroll * 100))
                    .padding(gutter),
                verticalArrangement = Arrangement.spacedBy(cardSpacing),
            ) {
                // Header principal con Logo Apivance, Selector Claro/Oscuro y Estado de Enlace
                AppHeader(
                    reading = reading,
                    state = state,
                    fresh = fresh,
                    elapsedSinceMessageMs = elapsedSinceMessageMs,
                    reconnect = reconnect,
                    onToggleTheme = onToggleTheme
                )

                // Selector de Modos de Operación / Simulación de Escenarios Biológicos
                OperationModeSelector(
                    activeMode = state.operationMode,
                    onSelectMode = onSelectMode
                )

                // Barra de navegación entre módulos con iconos vectoriales (Siempre visible arriba)
                DashboardTabs(selectedTab = selectedTab, onTabSelected = { selectedTab = it })

                // Contenido dinámico según pestaña activa con animaciones fluidas
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        if (targetState > initialState) {
                            (slideInHorizontally(tween(300)) { width -> width / 4 } + fadeIn(tween(300)))
                                .togetherWith(slideOutHorizontally(tween(300)) { width -> -width / 4 } + fadeOut(tween(200)))
                        } else {
                            (slideInHorizontally(tween(300)) { width -> -width / 4 } + fadeIn(tween(300)))
                                .togetherWith(slideOutHorizontally(tween(300)) { width -> width / 4 } + fadeOut(tween(200)))
                        }
                    },
                    label = "tab_content_transition"
                ) { tab ->
                    when (tab) {
                        0 -> Column(verticalArrangement = Arrangement.spacedBy(cardSpacing)) {
                            // Estetoscopio Digital e Inferencia Neuronal en Vivo
                            HiveAcousticListeningCard(
                                playerState = state.audioPlayerState,
                                recordingsState = state.recordingsState,
                                onTogglePlay = onToggleAudioPlay,
                                onSelectChannel = onSelectAudioChannel,
                                onSetFilter = onSetAudioFilter,
                                onSetVolume = onSetAudioVolume,
                                onSetGain = onSetAudioGain,
                                onToggleNoiseReduction = onToggleNoiseReduction,
                                onStartRecording = onStartRecording,
                                onStopRecording = onStopRecording,
                                onTogglePlaySaved = onTogglePlaySavedRecording,
                                onDeleteSaved = onDeleteSavedRecording
                            )
                            AiDiagnosisTab(diagnosis, reading, state.history, wide, state.neuralInference)
                        }
                        1 -> LiveSensorsTab(reading, state.history, wide)
                        2 -> TechnicalTab(reading, state, wide)
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    "Apivance · Monitoreo Inteligente de Colmenas · Algoritmos de Inferencia Bioacústica y Termodinámica",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
