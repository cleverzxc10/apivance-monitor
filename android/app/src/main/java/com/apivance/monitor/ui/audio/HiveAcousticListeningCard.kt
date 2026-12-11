package com.apivance.monitor.ui.audio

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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import java.util.Locale
import kotlin.math.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

import com.apivance.monitor.*
import com.apivance.monitor.R
import com.apivance.monitor.ui.components.*
import com.apivance.monitor.ui.cards.*
import com.apivance.monitor.ui.tabs.*
import com.apivance.monitor.ui.audio.*


@Composable
fun HiveAcousticListeningCard(
    playerState: AudioPlayerState,
    recordingsState: RecordingsManagerState,
    onTogglePlay: () -> Unit,
    onSelectChannel: (Int) -> Unit,
    onSetFilter: (AudioFilterMode) -> Unit,
    onSetVolume: (Float) -> Unit,
    onSetGain: (Float) -> Unit = {},
    onToggleNoiseReduction: (Boolean) -> Unit = {},
    onStartRecording: () -> Unit = {},
    onStopRecording: () -> Unit = {},
    onTogglePlaySaved: (File) -> Unit = {},
    onDeleteSaved: (File) -> Unit = {}
) {
    val isPlaying = playerState.isPlaying
    val isConnecting = playerState.isConnecting
    val isRecording = playerState.isRecording
    var isAuditecaExpanded by remember { mutableStateOf(false) }

    val activeColor = when (playerState.selectedChannel) {
        0 -> Color(0xFFFF9500)
        1 -> Color(0xFF34C759)
        else -> Color(0xFF007AFF)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isNarrow = maxWidth < 400.dp
        val cardPadding = if (isNarrow) 14.dp else 20.dp

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Column(Modifier.padding(cardPadding), verticalArrangement = Arrangement.spacedBy(if (isNarrow) 12.dp else 16.dp)) {
                // Cabecera Apple-Style con botón de escucha principal (Estable, sin vibración)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 10.dp else 12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = activeColor.copy(alpha = 0.14f),
                            border = BorderStroke(0.8.dp, activeColor.copy(alpha = 0.25f)),
                            modifier = Modifier.size(if (isNarrow) 38.dp else 44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_headphones),
                                    contentDescription = null,
                                    tint = activeColor,
                                    modifier = Modifier.size(if (isNarrow) 20.dp else 24.dp)
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Estetoscopio Digital",
                                    fontSize = if (isNarrow) 16.sp else 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.3).sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isPlaying) Color(0xFF34C759).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        if (isPlaying) "EN VIVO" else if (isConnecting) "CONECTANDO" else "LISTO",
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.3.sp,
                                        color = if (isPlaying) Color(0xFF34C759) else if (isConnecting) Color(0xFFFF9500) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                playerState.connectionStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }

                    // Botón Play/Pause Apple Music Style (Limpio y estable sin vibración ni halo pulsante)
                    Surface(
                        shape = CircleShape,
                        color = if (isPlaying) activeColor else MaterialTheme.colorScheme.surfaceVariant,
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .size(if (isNarrow) 44.dp else 50.dp)
                            .emilPressable(pressedScale = 0.94f, withHaptic = false, onClick = onTogglePlay)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(if (isPlaying) R.drawable.ic_pause_audio else R.drawable.ic_play_audio),
                                contentDescription = if (isPlaying) "Pausar audio" else "Escuchar audio",
                                tint = if (isPlaying) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(if (isNarrow) 20.dp else 24.dp)
                            )
                        }
                    }
                }

            // iOS Segmented Control: Selector de Canales
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val channels = if (isNarrow) {
                        listOf(
                            Triple(0, "Cría", R.drawable.ic_queen_crown),
                            Triple(1, "Piquera", R.drawable.ic_wind),
                            Triple(2, "Estéreo", R.drawable.ic_headphones)
                        )
                    } else {
                        listOf(
                            Triple(0, "Cría (Mic0)", R.drawable.ic_queen_crown),
                            Triple(1, "Piquera (Mic1)", R.drawable.ic_wind),
                            Triple(2, "Estéreo Binaural", R.drawable.ic_headphones)
                        )
                    }

                    channels.forEach { (ch, title, icon) ->
                        val selected = playerState.selectedChannel == ch
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .emilPressable(pressedScale = 0.96f, withHaptic = false) { onSelectChannel(ch) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                            shadowElevation = if (selected) 2.dp else 0.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = if (isNarrow) 7.dp else 9.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(icon),
                                    contentDescription = null,
                                    tint = if (selected) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(if (isNarrow) 13.dp else 15.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    title,
                                    fontSize = if (isNarrow) 11.sp else 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Lienzo Osciloscópico de Laboratorio Apple
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isNarrow) 82.dp else 110.dp),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF000000),
                border = BorderStroke(0.6.dp, activeColor.copy(alpha = 0.3f))
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height

                        // Cuadrícula sutil
                        val gridColor = activeColor.copy(alpha = 0.09f)
                        for (i in 1..4) {
                            val y = h * i / 5
                            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 0.8.dp.toPx())
                        }
                        for (i in 1..6) {
                            val x = w * i / 7
                            drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 0.8.dp.toPx())
                        }

                        // Trazado de la forma de onda
                        val pts = playerState.waveformPoints
                        if (isPlaying && pts.isNotEmpty()) {
                            val path = Path()
                            pts.forEachIndexed { index, amp ->
                                val x = index.toFloat() / (pts.size - 1) * w
                                val y = (h / 2) - (amp * (h * 0.42f))
                                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }

                            // Trazo resplandeciente
                            drawPath(
                                path,
                                color = activeColor.copy(alpha = 0.3f),
                                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                            )
                            drawPath(
                                path,
                                color = activeColor,
                                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                            )
                        } else {
                            drawLine(
                                color = activeColor.copy(alpha = 0.3f),
                                start = Offset(0f, h / 2),
                                end = Offset(w, h / 2),
                                strokeWidth = 1.2.dp.toPx()
                            )
                        }
                    }

                    if (!isPlaying && !isConnecting) {
                        Text(
                            "Toca reproducir para escuchar el audio real de los micrófonos de la colmena",
                            fontSize = 12.sp,
                            color = activeColor.copy(alpha = 0.85f),
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                    } else if (isConnecting) {
                        Text(
                            "Conectando enlace de audio estéreo 16 kHz...",
                            fontSize = 12.sp,
                            color = Color(0xFFFF9500),
                            fontWeight = FontWeight.Medium
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .align(Alignment.BottomCenter),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "RMS Micrófono: ${playerState.liveRms.toInt()}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = activeColor
                            )
                            Text(
                                "16.0 kHz Stereo PCM",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF8E8E93)
                            )
                        }
                    }
                }
            }

            // Analizador Espectral Biológico de 5 Bandas
            if (isPlaying && playerState.realBandEnergies.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "ENERGÍA ESPECTRAL BIOLÓGICA",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val labels = if (isNarrow) {
                                listOf("100Hz", "200Hz", "330Hz", "400Hz", ">800Hz")
                            } else {
                                listOf("100-250 Hz", "200-300 Hz", "330-500 Hz", "400-600 Hz", ">800 Hz")
                            }
                            val barColors = listOf(Color(0xFF007AFF), Color(0xFF34C759), Color(0xFFFF9500), Color(0xFFFF3B30), Color(0xFFAF52DE))
                            playerState.realBandEnergies.forEachIndexed { idx, pct ->
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(if (isNarrow) 22.dp else 26.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(((if (isNarrow) 22f else 26f) * (pct / 100f).coerceIn(0.05f, 1f)).dp)
                                                .background(barColors.getOrElse(idx) { activeColor })
                                        )
                                    }
                                    Text(
                                        labels.getOrElse(idx) { "" },
                                        fontSize = if (isNarrow) 7.5.sp else 8.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Filtros Bioacústicos Pasa-Banda estilo Apple Capsules
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioCleaningRow(playerState, isNarrow, onToggleNoiseReduction)
                Text(
                    "FILTRO BIOACÚSTICO",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AudioFilterMode.entries.forEach { filter ->
                        val selected = playerState.filterMode == filter
                        val filterLabel = if (isNarrow) {
                            when (filter) {
                                AudioFilterMode.FULL_SPECTRUM -> "Directo"
                                AudioFilterMode.BROOD_HEATING -> "Calor (Cría)"
                                AudioFilterMode.QUEEN_PIPING -> "Reina / Enjambre"
                                AudioFilterMode.FANNING -> "Ventilación"
                            }
                        } else {
                            "${filter.label} (${filter.passRange})"
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)) else null,
                            modifier = Modifier.emilPressable(pressedScale = 0.96f, withHaptic = false) { onSetFilter(filter) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = if (isNarrow) 9.dp else 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_equalizer_dial),
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    filterLabel,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Controles de Ganancia y Grabación estilo iOS Control Center
            if (isNarrow) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Ganancia Digital: ${String.format(locale, "%.1f", playerState.softwareGain)}x",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isRecording) Color(0xFFFF3B30) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, if (isRecording) Color(0xFFFF3B30) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                            modifier = Modifier.emilPressable(pressedScale = 0.94f, withHaptic = false) {
                                if (isRecording) onStopRecording() else onStartRecording()
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isRecording) Color.White else Color(0xFFFF3B30))
                                )
                                Text(
                                    if (isRecording) "Detener" else "Grabar WAV",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isRecording) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    Slider(
                        value = playerState.softwareGain,
                        onValueChange = onSetGain,
                        valueRange = 1.0f..8.0f,
                        steps = 14,
                        modifier = Modifier.height(24.dp).fillMaxWidth(),
                        colors = SliderDefaults.colors(
                            thumbColor = activeColor,
                            activeTrackColor = activeColor
                        )
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Ganancia Digital: ${String.format(locale, "%.1f", playerState.softwareGain)}x",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = playerState.softwareGain,
                            onValueChange = onSetGain,
                            valueRange = 1.0f..8.0f,
                            steps = 14,
                            modifier = Modifier.height(28.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = activeColor,
                                activeTrackColor = activeColor
                            )
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isRecording) Color(0xFFFF3B30) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, if (isRecording) Color(0xFFFF3B30) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier.emilPressable(pressedScale = 0.94f, withHaptic = false) {
                            if (isRecording) onStopRecording() else onStartRecording()
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (isRecording) Color.White else Color(0xFFFF3B30))
                            )
                            Text(
                                if (isRecording) "Detener" else "Grabar WAV",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isRecording) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (playerState.lastRecordedFile != null) {
                Text(
                    "Muestra guardada: ${playerState.lastRecordedFile.substringAfterLast('/')}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF34C759)
                )
            }

            // Inferencia neuronal en vivo (YAMNet TFLite sobre audio real)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f),
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (isNarrow) 10.dp else 14.dp, vertical = if (isNarrow) 8.dp else 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_sparkle_ai),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                if (isNarrow) "YAMNET · EN EL DISPOSITIVO" else "YAMNET (AUDIOSET) · CLASIFICACIÓN EN EL DISPOSITIVO",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFFF59E0B).copy(alpha = 0.15f)
                            ) {
                                Text(
                                    if (playerState.neuralResult.active) "${(playerState.neuralResult.beeConfidence * 100).toInt()}% Abeja" else "Sin audio",
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFF59E0B)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    if (playerState.neuralResult.active) "${playerState.neuralResult.latencyMs} ms" else "—",
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.5.dp),
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    val neural = playerState.neuralResult
                    Text(
                        if (neural.active && neural.topClasses.isNotEmpty())
                            neural.topClasses.joinToString("  ·  ") { "${it.label} ${(it.score * 100).toInt()}%" }
                        else neural.topClassLabel,
                        fontSize = if (isNarrow) 11.5.sp else 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2
                    )
                }
            }

            // ==========================================
            // AUDITECA APÍCOLA: INSET GROUPED LIST ESTILO APPLE
            // ==========================================
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(vertical = 2.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .emilPressable(pressedScale = 0.98f, withHaptic = false) {
                            if (recordingsState.recordings.isNotEmpty()) {
                                isAuditecaExpanded = !isAuditecaExpanded
                            }
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFFF9500).copy(alpha = 0.15f),
                            modifier = Modifier.size(26.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_audio_library),
                                    contentDescription = null,
                                    tint = Color(0xFFFF9500),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                "MUESTRAS GUARDADAS",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "WAV 16 kHz en almacenamiento local",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            if (recordingsState.recordings.isEmpty()) "0 archivos" else if (isAuditecaExpanded) "Ocultar" else "Ver (${recordingsState.recordings.size})",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.5.dp),
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = if (recordingsState.recordings.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (isAuditecaExpanded && recordingsState.recordings.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        recordingsState.recordings.forEach { recording ->
                            val isThisPlaying = recording.isPlaying
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isThisPlaying) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                border = BorderStroke(
                                    0.8.dp,
                                    if (isThisPlaying) Color(0xFFFF9500).copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // Botón Reproducir / Pausar
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isThisPlaying) Color(0xFFFF9500) else MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier
                                                .size(38.dp)
                                                .emilPressable(pressedScale = 0.92f, withHaptic = false) { onTogglePlaySaved(recording.file) }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    painter = painterResource(if (isThisPlaying) R.drawable.ic_pause_audio else R.drawable.ic_play_audio),
                                                    contentDescription = if (isThisPlaying) "Pausar" else "Reproducir",
                                                    tint = if (isThisPlaying) Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        // Metadatos de la grabación
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(horizontal = 12.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    recording.dateFormatted,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isThisPlaying) Color(0xFFFF9500) else MaterialTheme.colorScheme.onSurface
                                                )
                                                if (isThisPlaying) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = Color(0xFFFF9500).copy(alpha = 0.2f)
                                                    ) {
                                                        Text(
                                                            "REPRODUCIENDO",
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            letterSpacing = 0.4.sp,
                                                            color = Color(0xFFFF9500)
                                                        )
                                                    }
                                                }
                                            }

                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "${recording.sizeFormatted} · ~${recording.durationSeconds}s",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    recording.name,
                                                    fontSize = 10.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                                    maxLines = 1
                                                )
                                            }
                                        }

                                        // Botón Eliminar Grabación con respuesta limpia y micro-escala
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(0xFFFF3B30).copy(alpha = 0.12f),
                                            modifier = Modifier
                                                .size(36.dp)
                                                .emilPressable(pressedScale = 0.88f, withHaptic = false) { onDeleteSaved(recording.file) }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_trash),
                                                    contentDescription = "Eliminar grabación",
                                                    tint = Color(0xFFFF3B30),
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                        }
                                    }

                                    // Barra de progreso interactiva si está reproduciendo
                                    if (isThisPlaying) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(3.dp))
                                                    .background(Color(0xFF334155))
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(recording.progress)
                                                        .height(6.dp)
                                                        .clip(RoundedCornerShape(3.dp))
                                                        .background(
                                                            Brush.horizontalGradient(
                                                                listOf(Color(0xFFFF9500), Color(0xFF34C759))
                                                            )
                                                        )
                                                )
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                val curMin = recording.currentPositionSeconds / 60
                                                val curSec = recording.currentPositionSeconds % 60
                                                val totMin = recording.durationSeconds / 60
                                                val totSec = recording.durationSeconds % 60
                                                Text(
                                                    String.format(locale, "%02d:%02d", curMin, curSec),
                                                    fontSize = 10.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = Color(0xFFFF9500)
                                                )
                                                Text(
                                                    String.format(locale, "%02d:%02d", totMin, totSec),
                                                    fontSize = 10.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
}

// ==========================================
// ARQUITECTURA 3D DE LA COLMENA
// ==========================================


/** Origen del audio, zumbido eléctrico detectado e interruptor de reducción de ruido. */
@Composable
private fun AudioCleaningRow(playerState: AudioPlayerState, isNarrow: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "REDUCCIÓN DE INTERFERENCIAS",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val details = buildList {
                if (playerState.source != AudioSource.NONE) add(playerState.source.label)
                add(if (playerState.humHz > 0) "Red eléctrica ${playerState.humHz} Hz cancelada" else "Sin zumbido eléctrico")
                add(if (playerState.noiseReduction) "Siseo atenuado > 800 Hz" else "Sin reducción espectral")
            }
            Text(
                details.joinToString(" · "),
                fontSize = if (isNarrow) 10.sp else 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
        }
        Switch(
            checked = playerState.noiseReduction,
            onCheckedChange = onToggle,
            modifier = Modifier.semantics { contentDescription = "Reducción de ruido" }
        )
    }
}
