package com.apivance.monitor.ui.tabs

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
fun TechnicalTab(reading: TelemetryReading?, state: BeeUiState, wide: Boolean) {
    ModernAiCard(
        title = "Detalles Técnicos del Sistema",
        subtitle = "Microcontrolador ESP32-S3, backend Supabase y memoria NVS",
        tag = "Dispositivo Activo",
        tagColor = MaterialTheme.colorScheme.primary,
        iconRes = R.drawable.ic_tech_chip
    ) {
        if (reading == null) {
            Text("Esperando recepción de datos…", style = MaterialTheme.typography.bodyMedium)
        } else {
            val w = reading.weight
            val interval = "${value(reading.intervalMs / 1000.0, 1)} s"

            val techItems = listOf(
                "ID Dispositivo" to reading.deviceId,
                "Nombre Registrado" to reading.deviceName,
                "ID de Arranque (Boot)" to reading.bootId,
                "Secuencia" to reading.sequence.toString(),
                "Tiempo Activo (Uptime)" to "${reading.uptimeMs / 1000} s (${reading.uptimeMs / 60000} min)",
                "Intervalo Transmisión" to interval,
                "Señal Wi-Fi (RSSI)" to "${reading.rssi?.toInt() ?: "—"} dBm",
                "Hora Captura ESP32" to clockFormat.format(reading.sampledAt),
                "Hora Supabase" to clockFormat.format(reading.receivedAt),
                "HX711 Cuentas Crudas" to "${value(w.raw, 0)} cts",
                "HX711 Rango Bloque" to "${value(w.range, 0)} (${value(w.minimum, 0)} a ${value(w.maximum, 0)})",
                "Tara NVS Báscula" to "${w.tare} cts",
                "Factor Calibración" to "${value(w.factor, 3)} cts/kg",
                "Masa de Referencia" to "${value(w.reference, 3)} kg nom.",
                "HX711 Perfil" to "Ganancia ${w.gain} · v${w.profileVersion}",
                "Checksum NVS" to (w.profileChecksum ?: "—"),
                "Acelerómetro Tasa" to "${reading.acceleration.rate} Hz",
                "Audio Muestreo" to "${reading.audio.rate} Hz (${reading.audio.words} palabras)",
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    techItems.forEachIndexed { idx, (label, value) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                label,
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                value,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        if (idx < techItems.size - 1) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        }
                    }
                }
            }
        }
    }
}
