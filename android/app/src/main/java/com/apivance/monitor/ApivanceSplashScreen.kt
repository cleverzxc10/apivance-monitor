package com.apivance.monitor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pantalla de carga y bienvenida Apivance.
 * Diseño minimalista y elegante inspirado en Apple / Emil Kowalski:
 * - Fondo negro OLED puro (#000000) con halo respirante de luz ámbar.
 * - Monograma icónico con anillo orbital de precisión micro-métrica.
 * - Tipografía con tracking óptico generoso (estilo SF Pro Display).
 * - Barra de progreso hairline ultra-delgada y feedback continuo sin saturación.
 * - Transición de salida suave e instantáneamente táctil.
 */
@Composable
fun ApivanceSplashScreen(
    onFinished: () -> Unit
) {
    var progress by remember { mutableFloatStateOf(0f) }
    var statusText by remember { mutableStateOf("Sincronizando colmena...") }
    var isExiting by remember { mutableStateOf(false) }

    // Animación de entrada del emblema
    val entranceScale = remember { Animatable(0.92f) }
    val entranceAlpha = remember { Animatable(0f) }

    // Salida fluida estilo Apple (Zoom-fade hacia el Dashboard)
    val exitScale by animateFloatAsState(
        targetValue = if (isExiting) 1.08f else 1f,
        animationSpec = tween(280, easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)),
        label = "splash_exit_scale"
    )
    val exitAlpha by animateFloatAsState(
        targetValue = if (isExiting) 0f else 1f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "splash_exit_alpha"
    )

    fun triggerFinish() {
        if (!isExiting) {
            isExiting = true
        }
    }

    LaunchedEffect(isExiting) {
        if (isExiting) {
            delay(260)
            onFinished()
        }
    }

    // Entrada suave inicial
    LaunchedEffect(Unit) {
        launch {
            entranceAlpha.animateTo(1f, tween(400, easing = FastOutSlowInEasing))
        }
        launch {
            entranceScale.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 280f))
        }
    }

    // Secuencia de inicialización elegante y rápida (1.4 s total)
    LaunchedEffect(Unit) {
        val totalTime = 1350L
        val interval = 20L
        var elapsed = 0L

        while (elapsed < totalTime && !isExiting) {
            delay(interval)
            elapsed += interval
            val p = (elapsed.toFloat() / totalTime).coerceIn(0f, 1f)
            // Curva de desaceleración suave
            progress = 1f - (1f - p) * (1f - p)

            statusText = when {
                progress < 0.35f -> "Sincronizando colmena..."
                progress < 0.70f -> "Calibrando bioacústica YAMNet..."
                progress < 0.95f -> "Conexión establecida"
                else -> "Listo"
            }
        }
        if (!isExiting) {
            progress = 1f
            statusText = "Listo"
            delay(120)
            triggerFinish()
        }
    }

    // Respiración lumínica orgánica del halo
    val infiniteTransition = rememberInfiniteTransition(label = "ambient_breath")

    val breathScale by infiniteTransition.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.015f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath_scale"
    )

    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.14f,
        targetValue = 0.26f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_alpha"
    )

    // Órbita circular continua de luz
    val orbitAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit_angle"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .scale(exitScale)
            .alpha(exitAlpha)
            .background(Color(0xFF030508))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { triggerFinish() }
            ),
        contentAlignment = Alignment.Center
    ) {
        // LIENZO DE LUZ & GEOMETRÍA MINIMALISTA
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f - 30.dp.toPx()
            val orbitRadius = 68.dp.toPx()

            // 1. Halo difuso de luz cálida ámbar detrás del emblema
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFF59E0B).copy(alpha = glowAlpha * entranceAlpha.value),
                        Color(0xFFD97706).copy(alpha = (glowAlpha * 0.45f) * entranceAlpha.value),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = orbitRadius * 2.5f
                ),
                radius = orbitRadius * 2.5f,
                center = Offset(cx, cy)
            )

            // 2. Anillo de precisión hairline (0.8 dp)
            drawCircle(
                color = Color(0xFFF59E0B).copy(alpha = 0.12f * entranceAlpha.value),
                radius = orbitRadius,
                center = Offset(cx, cy),
                style = Stroke(width = 0.8.dp.toPx())
            )

            // 3. Filamento de luz orbital viajante (arco de 45 grados)
            drawArc(
                brush = Brush.sweepGradient(
                    0.0f to Color.Transparent,
                    0.80f to Color(0xFFF59E0B).copy(alpha = 0.15f * entranceAlpha.value),
                    1.0f to Color(0xFFFDE68A).copy(alpha = 0.85f * entranceAlpha.value),
                    center = Offset(cx, cy)
                ),
                startAngle = orbitAngle - 45f,
                sweepAngle = 45f,
                useCenter = false,
                topLeft = Offset(cx - orbitRadius, cy - orbitRadius),
                size = Size(orbitRadius * 2, orbitRadius * 2),
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
            )

            // 4. Fotón guía brillante en la punta del filamento
            val tipRad = orbitAngle * (PI / 180.0)
            val tipX = cx + orbitRadius * cos(tipRad).toFloat()
            val tipY = cy + orbitRadius * sin(tipRad).toFloat()

            drawCircle(
                color = Color(0xFFFFFBEB).copy(alpha = entranceAlpha.value),
                radius = 2.2.dp.toPx(),
                center = Offset(tipX, tipY)
            )
            drawCircle(
                color = Color(0xFFF59E0B).copy(alpha = 0.35f * entranceAlpha.value),
                radius = 5.5.dp.toPx(),
                center = Offset(tipX, tipY)
            )
        }

        // CONTENIDO CENTRAL: ICONO, TIPOGRAFÍA Y PROGRESO HAIRLINE
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .alpha(entranceAlpha.value)
        ) {
            // Emblema Central con respiración sutil
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .scale(entranceScale.value * breathScale),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_apivance_hd),
                    contentDescription = "Apivance Logo",
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                )
            }

            Spacer(Modifier.height(28.dp))

            // Tipografía Apple Style con amplio espaciado óptico
            Text(
                text = "APIVANCE",
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 6.sp,
                color = Color(0xFFF8F9FA)
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = "PRECISIÓN BIOACÚSTICA",
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 3.sp,
                color = Color(0xFF8E8E93)
            )

            Spacer(Modifier.height(36.dp))

            // Barra de progreso Hairline Minimalista (140 dp x 2 dp)
            Box(
                modifier = Modifier
                    .width(140.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(Color(0xFF27272A))
            ) {
                Box(
                    modifier = Modifier
                        .width((140 * progress).dp)
                        .height(2.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xFFD97706),
                                    Color(0xFFFBBF24),
                                    Color(0xFFF59E0B)
                                )
                            )
                        )
                )
            }

            Spacer(Modifier.height(14.dp))

            // Micro-texto de estado con transición suave
            AnimatedContent(
                targetState = statusText,
                transitionSpec = {
                    fadeIn(animationSpec = tween(200)) togetherWith
                    fadeOut(animationSpec = tween(150))
                },
                label = "status_crossfade"
            ) { text ->
                Text(
                    text = text,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.4.sp,
                    color = Color(0xFFA1A1AA),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
