package com.apivance.monitor

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Identidad visual Apivance «Miel y Grafito»: grafito profundo, miel como acento principal,
// turquesa para el clima y violeta para la acústica. Contraste AA en texto principal.

private val DarkPalette = darkColorScheme(
    primary = Color(0xFFF5A524),
    onPrimary = Color(0xFF1C1300),
    primaryContainer = Color(0xFF3B2A08),
    onPrimaryContainer = Color(0xFFFFD98A),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF00201C),
    secondaryContainer = Color(0xFF0E3B36),
    onSecondaryContainer = Color(0xFFA7F3E8),
    tertiary = Color(0xFFA78BFA),
    onTertiary = Color(0xFF1D0F45),
    tertiaryContainer = Color(0xFF2E2260),
    onTertiaryContainer = Color(0xFFE4DBFF),
    error = Color(0xFFFB7185),
    onError = Color(0xFF3B0712),
    errorContainer = Color(0xFF4C1020),
    onErrorContainer = Color(0xFFFFD9DF),
    background = Color(0xFF090B0F),
    onBackground = Color(0xFFF1F4F8),
    surface = Color(0xFF11151B),
    onSurface = Color(0xFFF1F4F8),
    surfaceVariant = Color(0xFF1A2029),
    onSurfaceVariant = Color(0xFF98A3B3),
    surfaceContainerLowest = Color(0xFF07090C),
    surfaceContainerLow = Color(0xFF0E1217),
    surfaceContainer = Color(0xFF141920),
    surfaceContainerHigh = Color(0xFF1B212A),
    surfaceContainerHighest = Color(0xFF232B36),
    outline = Color(0xFF3A4554),
    outlineVariant = Color(0xFF242C37),
    inverseSurface = Color(0xFFE8ECF2),
    inverseOnSurface = Color(0xFF151A21),
)

private val LightPalette = lightColorScheme(
    primary = Color(0xFFC77700),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE7BF),
    onPrimaryContainer = Color(0xFF4A2D00),
    secondary = Color(0xFF0E8C7E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCBF4EE),
    onSecondaryContainer = Color(0xFF00332D),
    tertiary = Color(0xFF6D4AE0),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE6DEFF),
    onTertiaryContainer = Color(0xFF22105C),
    error = Color(0xFFD6334F),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDDE2),
    onErrorContainer = Color(0xFF5A0717),
    background = Color(0xFFF4F6F9),
    onBackground = Color(0xFF0F141A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F141A),
    surfaceVariant = Color(0xFFECEFF4),
    onSurfaceVariant = Color(0xFF5B6675),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F9FB),
    surfaceContainer = Color(0xFFF1F3F7),
    surfaceContainerHigh = Color(0xFFEBEEF3),
    surfaceContainerHighest = Color(0xFFE4E8EE),
    outline = Color(0xFFC3CBD6),
    outlineVariant = Color(0xFFE1E6EC),
    inverseSurface = Color(0xFF1B2129),
    inverseOnSurface = Color(0xFFF1F4F8),
)

private val Sans = FontFamily.SansSerif
/** Cifras tabulares para que los valores en vivo no "bailen" al cambiar. */
const val TabularNumbers = "tnum"

private val ApivanceTypography = Typography(
    displaySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.8).sp, fontFeatureSettings = TabularNumbers),
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.1).sp),
    titleSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, lineHeight = 14.sp, letterSpacing = 0.8.sp),
)

private val ApivanceShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Colores semánticos de estado, comunes a todas las pantallas. */
@Immutable
data class StatusColors(val ok: Color, val warning: Color, val critical: Color, val info: Color, val offline: Color)

@Immutable
data class ApivanceExtras(val status: StatusColors, val heroGradient: Brush, val cardGlow: Color, val isDark: Boolean)

private val DarkExtras = ApivanceExtras(
    status = StatusColors(ok = Color(0xFF34D399), warning = Color(0xFFFBBF24), critical = Color(0xFFFB7185), info = Color(0xFF60A5FA), offline = Color(0xFF64748B)),
    heroGradient = Brush.linearGradient(listOf(Color(0xFF2A1D06), Color(0xFF14181F), Color(0xFF0D1F1D))),
    cardGlow = Color(0x33F5A524),
    isDark = true,
)
private val LightExtras = ApivanceExtras(
    status = StatusColors(ok = Color(0xFF059669), warning = Color(0xFFD97706), critical = Color(0xFFDC2647), info = Color(0xFF2563EB), offline = Color(0xFF64748B)),
    heroGradient = Brush.linearGradient(listOf(Color(0xFFFFF1D6), Color(0xFFFFFFFF), Color(0xFFE3F7F3))),
    cardGlow = Color(0x22C77700),
    isDark = false,
)

val LocalApivance = staticCompositionLocalOf { DarkExtras }

object Apivance {
    val extras: ApivanceExtras @Composable get() = LocalApivance.current
    val status: StatusColors @Composable get() = LocalApivance.current.status
}

@Composable
fun BeeTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalApivance provides if (darkTheme) DarkExtras else LightExtras) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkPalette else LightPalette,
            typography = ApivanceTypography,
            shapes = ApivanceShapes,
            content = content,
        )
    }
}
