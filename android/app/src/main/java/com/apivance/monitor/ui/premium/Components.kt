package com.apivance.monitor.ui.premium

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.apivance.monitor.Apivance
import com.apivance.monitor.TabularNumbers
import com.apivance.monitor.history.Metric
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val EsLocale: Locale = Locale.forLanguageTag("es-PE")
val Metric.color: Color get() = Color(colorHex)

private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", EsLocale).withZone(ZoneId.systemDefault())
private val dateTimeFmt = DateTimeFormatter.ofPattern("d MMM, HH:mm", EsLocale).withZone(ZoneId.systemDefault())
private val fullFmt = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm:ss", EsLocale).withZone(ZoneId.systemDefault())
private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", EsLocale).withZone(ZoneId.systemDefault())

fun Instant.hm(): String = timeFmt.format(this)
fun Instant.dateTime(): String = dateTimeFmt.format(this)
fun Instant.full(): String = fullFmt.format(this)
fun Instant.day(): String = dayFmt.format(this).replaceFirstChar { it.uppercase(EsLocale) }

fun relative(from: Instant?, now: Instant = Instant.now()): String {
    if (from == null) return "nunca"
    val s = Duration.between(from, now).seconds
    return when {
        s < 5 -> "ahora mismo"
        s < 60 -> "hace $s s"
        s < 3600 -> "hace ${s / 60} min"
        s < 86_400 -> "hace ${s / 3600} h"
        else -> "hace ${s / 86_400} d"
    }
}

/** Tarjeta base: superficie con borde sutil y degradado opcional. */
@Composable
fun PremiumCard(
    modifier: Modifier = Modifier,
    brush: Brush? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    Surface(
        modifier = modifier.fillMaxWidth().then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = if (brush == null) MaterialTheme.colorScheme.surface else Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp,
    ) {
        Column(
            Modifier.then(if (brush != null) Modifier.background(brush) else Modifier).padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun SectionHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier, action: (@Composable RowScope.() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null) Row(verticalAlignment = Alignment.CenterVertically, content = action)
    }
}

@Composable
fun Overline(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text.uppercase(EsLocale), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
}

/** Punto de estado con pulso suave cuando está activo. */
@Composable
fun StatusDot(color: Color, pulsing: Boolean = false, size: Dp = 9.dp) {
    val alpha = if (pulsing) {
        val t = rememberInfiniteTransition(label = "pulse")
        val a by t.animateFloat(1f, 0.35f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse), label = "a")
        a
    } else 1f
    Box(Modifier.size(size + 8.dp), contentAlignment = Alignment.Center) {
        if (pulsing) Box(Modifier.size(size + 8.dp).graphicsLayer { this.alpha = (1f - alpha) * 0.6f }.background(color.copy(alpha = 0.35f), CircleShape))
        Box(Modifier.size(size).graphicsLayer { this.alpha = alpha.coerceAtLeast(0.6f) }.background(color, CircleShape))
    }
}

@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier, pulsing: Boolean = false) {
    Surface(modifier, shape = RoundedCornerShape(999.dp), color = color.copy(alpha = 0.14f), border = BorderStroke(1.dp, color.copy(alpha = 0.28f))) {
        Row(Modifier.padding(start = 4.dp, end = 10.dp, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusDot(color, pulsing, 7.dp)
            Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
        }
    }
}

/** Valor numérico con transición al cambiar (anuncia cambios a lectores de pantalla). */
@Composable
fun AnimatedValue(text: String, style: androidx.compose.ui.text.TextStyle, color: Color = MaterialTheme.colorScheme.onSurface, modifier: Modifier = Modifier) {
    AnimatedContent(text, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "value",
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }) { t ->
        Text(t, style = style.copy(fontFeatureSettings = TabularNumbers), color = color, maxLines = 1, overflow = TextOverflow.Clip)
    }
}

/** Bloque de carga con brillo animado. */
@Composable
fun Shimmer(modifier: Modifier = Modifier, height: Dp = 18.dp) {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-1f, 2f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "x")
    val base = MaterialTheme.colorScheme.surfaceVariant
    val brush = Brush.linearGradient(
        listOf(base, MaterialTheme.colorScheme.surfaceContainerHighest, base),
        start = androidx.compose.ui.geometry.Offset(x * 600f, 0f), end = androidx.compose.ui.geometry.Offset(x * 600f + 600f, 0f),
    )
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(10.dp)).background(brush))
}

@Composable
fun LoadingCard(lines: Int = 3) {
    PremiumCard {
        Shimmer(Modifier.width(140.dp), 14.dp)
        repeat(lines) { Shimmer(height = if (it == 0) 120.dp else 16.dp) }
    }
}

@Composable
fun ErrorCard(message: String, onRetry: (() -> Unit)?) {
    PremiumCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(Apivance.status.critical)
            Spacer(Modifier.width(6.dp))
            Text("No se pudo cargar", style = MaterialTheme.typography.titleMedium)
        }
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onRetry != null) OutlinedButton(onClick = onRetry) { Text("Reintentar") }
    }
}

@Composable
fun EmptyCard(title: String, detail: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    PremiumCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (actionLabel != null && onAction != null) Button(onClick = onAction) { Text(actionLabel) }
    }
}

/** Fila etiqueta-valor para fichas de detalle. */
@Composable
fun DetailRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.42f))
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TabularNumbers), fontWeight = FontWeight.SemiBold, color = valueColor,
            modifier = Modifier.weight(0.58f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

/** Icono de color en un círculo tenue. */
@Composable
fun IconBadge(painter: androidx.compose.ui.graphics.painter.Painter, tint: Color, size: Dp = 36.dp) {
    Box(Modifier.size(size).background(tint.copy(alpha = 0.14f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        androidx.compose.material3.Icon(painter, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.55f))
    }
}
