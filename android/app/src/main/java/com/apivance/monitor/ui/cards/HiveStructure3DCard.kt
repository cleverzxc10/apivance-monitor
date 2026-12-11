package com.apivance.monitor.ui.cards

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
import androidx.compose.ui.text.style.TextOverflow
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
fun HiveStructure3DCard(reading: TelemetryReading?, diagnosis: HiveAiDiagnosis) {
    var expandedLayer by remember { mutableIntStateOf(2) } // Por defecto cámara de cría seleccionada

    ModernAiCard(
        title = "Arquitectura de la Colmena",
        subtitle = "Corte transversal con distribución de sensores y zonas biológicas",
        tag = "4 Niveles",
        tagColor = MaterialTheme.colorScheme.primary,
        iconRes = R.drawable.ic_hive_3d
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Nivel 1: Techo y Alza Melaria
            HiveLayerTile(
                title = "Alza Melífera Superior",
                sensors = "SHT31 B (0x45) · Alza",
                metric1 = "Temp: ${value(reading?.upper?.temperature, 1)} °C",
                metric2 = "Rocío: ${String.format(locale, "%.1f", diagnosis.dewPointC ?: 0.0)} °C",
                accentColor = Color(0xFFFF9500),
                selected = expandedLayer == 1,
                onClick = { expandedLayer = if (expandedLayer == 1) 0 else 1 }
            )

            // Nivel 2: Rejilla Excluidora
            Surface(
                modifier = Modifier.fillMaxWidth().height(18.dp),
                shape = RoundedCornerShape(9.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        "Rejilla Excluidora de Reina (Paso exclusivo para obreras)",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Nivel 3: Cámara de Cría
            HiveLayerTile(
                title = "Cámara de Cría",
                sensors = "SHT31 A (0x44) · Mic A (I2S)",
                metric1 = "Cría: ${value(reading?.brood?.temperature, 1)} °C",
                metric2 = diagnosis.queenState.label,
                accentColor = Color(diagnosis.queenState.badgeColorHex),
                selected = expandedLayer == 2,
                onClick = { expandedLayer = if (expandedLayer == 2) 0 else 2 }
            )

            // Nivel 4: Piquera y Báscula
            HiveLayerTile(
                title = "Piquera y Báscula",
                sensors = "HX711 · Mic B · ADXL345",
                metric1 = "Masa: ${value(reading?.weight?.kilograms, 2)} kg",
                metric2 = "${value(reading?.acceleration?.magnitude, 2)} m/s²",
                accentColor = Color(0xFF34C759),
                selected = expandedLayer == 3,
                onClick = { expandedLayer = if (expandedLayer == 3) 0 else 3 }
            )
        }
    }
}

@Composable
fun HiveLayerTile(
    title: String,
    sensors: String,
    metric1: String,
    metric2: String,
    accentColor: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) accentColor.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = if (selected) BorderStroke(1.dp, accentColor.copy(alpha = 0.6f)) else BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                Text(metric1, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = accentColor, fontSize = 12.sp, maxLines = 1)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    sensors,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    metric2,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
