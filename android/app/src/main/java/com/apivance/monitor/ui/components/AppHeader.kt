package com.apivance.monitor.ui.components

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
fun AppHeader(
    reading: TelemetryReading?,
    state: BeeUiState,
    fresh: Boolean,
    elapsedSinceMessageMs: Long,
    reconnect: () -> Unit,
    onToggleTheme: () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isNarrow = maxWidth < 440.dp
        val isSmallPhone = maxWidth < 380.dp
        val headerPadding = if (isSmallPhone) 11.dp else if (isNarrow) 14.dp else 20.dp
        val logoSize = if (isSmallPhone) 36.dp else if (isNarrow) 42.dp else 54.dp
        val titleSize = if (isSmallPhone) 19.sp else if (isNarrow) 22.sp else 30.sp

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Column(Modifier.padding(headerPadding), verticalArrangement = Arrangement.spacedBy(if (isNarrow) 10.dp else 16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Título e Identidad Corporativa Apple-Style
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        horizontalArrangement = Arrangement.spacedBy(if (isSmallPhone) 8.dp else if (isNarrow) 10.dp else 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Transparent,
                            modifier = Modifier.size(logoSize)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_apivance_hd),
                                contentDescription = "Logo Apivance",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(
                                    "Apivance",
                                    fontSize = titleSize,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.5).sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                // Chip estilo Apple Intelligence con gradiente iridiscente
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = Color(0xFF6366F1).copy(alpha = 0.15f),
                                    border = BorderStroke(0.8.dp, Color(0xFF818CF8).copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_sparkle_ai),
                                            contentDescription = null,
                                            tint = Color(0xFFA855F7),
                                            modifier = Modifier.size(9.dp)
                                        )
                                        Text(
                                            "AI PRO",
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.3.sp,
                                            color = Color(0xFFA855F7)
                                        )
                                    }
                                }
                            }
                            Text(
                                reading?.deviceName ?: "Colmena 01 · Apiario Central",
                                style = if (isSmallPhone) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(Modifier.width(6.dp))

                    // Dynamic Capsule estilo Apple (Estado de conexión + Alternador Claro/Oscuro)
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (isSmallPhone) 4.dp else 6.dp, vertical = if (isSmallPhone) 3.dp else 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (isSmallPhone) 4.dp else 6.dp)
                        ) {
                            ConnectionBadge(state, fresh, elapsedSinceMessageMs, reconnect)

                            // Botón alternador de tema iOS con micro-interacción Emil Kowalski
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .size(if (isSmallPhone) 30.dp else 34.dp)
                                    .emilPressable(pressedScale = 0.92f, onClick = onToggleTheme)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(if (state.isDarkTheme) R.drawable.ic_sun else R.drawable.ic_moon),
                                        contentDescription = "Alternar Modo Claro / Oscuro",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(if (isSmallPhone) 15.dp else 17.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Pie informativo sutil y limpio estilo Apple
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val ageText = reading?.let {
                        val age = it.receptionAgeMs(elapsedSinceMessageMs) / 1000
                        "Sincronizado: ${clockFormat.format(it.receivedAt)} (${age}s)"
                    } ?: "Esperando paquete de inicio…"

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (fresh) Color(0xFF34C759) else Color(0xFFFF9500))
                        )
                        Text(
                            ageText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val rssiText = reading?.rssi?.let { "${it.toInt()} dBm Wi-Fi" } ?: "Wi-Fi —"
                    Text(
                        rssiText,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun ConnectionBadge(
    state: BeeUiState,
    fresh: Boolean,
    elapsedSinceMessageMs: Long,
    reconnect: () -> Unit
) {
    val (bgColor, textColor, label) = when {
        fresh -> Triple(Color(0xFF34C759).copy(alpha = 0.15f), Color(0xFF34C759), "EN VIVO")
        state.connecting -> Triple(Color(0xFFFF9500).copy(alpha = 0.15f), Color(0xFFFF9500), "Conectando…")
        !state.connected -> Triple(Color(0xFFFF3B30).copy(alpha = 0.15f), Color(0xFFFF3B30), "Desconectado")
        else -> Triple(Color(0xFF8E8E93).copy(alpha = 0.15f), Color(0xFF8E8E93), "Datos antiguos")
    }

    // Animación de pulso radar sutil
    val infiniteTransition = rememberInfiniteTransition(label = "pulse_radar")
    val radarScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 2.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_scale"
    )
    val radarAlpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_alpha"
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        modifier = Modifier.emilPressable(
            enabled = !fresh,
            pressedScale = 0.95f,
            onClick = reconnect
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (fresh) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(8.dp * radarScale)
                            .clip(CircleShape)
                            .background(textColor.copy(alpha = radarAlpha))
                    )
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(textColor)
                    )
                }
            }
            Text(
                label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.3.sp,
                color = textColor
            )
        }
    }
}
