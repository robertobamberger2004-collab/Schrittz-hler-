package com.example.schrittzaehler.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object StepColors {
    val Background = Color(0xFF0B0F14)
    val Surface = Color(0xFF121821)
    val SurfaceHigh = Color(0xFF1A232F)
    val Outline = Color(0xFF2A3544)
    val TextPrimary = Color(0xFFE8EEF5)
    val TextSecondary = Color(0xFF93A1B3)
    val Accent = Color(0xFF2DD4BF)
    val AccentAlt = Color(0xFF38BDF8)
    val Muted = Color(0xFF3B4A5E)
    val Warning = Color(0xFFFBBF24)
    val Error = Color(0xFFF87171)
}

private val DarkColors = darkColorScheme(
    primary = StepColors.Accent,
    onPrimary = Color(0xFF00201C),
    secondary = StepColors.AccentAlt,
    onSecondary = Color(0xFF00212E),
    background = StepColors.Background,
    onBackground = StepColors.TextPrimary,
    surface = StepColors.Surface,
    onSurface = StepColors.TextPrimary,
    surfaceVariant = StepColors.SurfaceHigh,
    onSurfaceVariant = StepColors.TextSecondary,
    surfaceContainerLowest = StepColors.Background,
    surfaceContainerLow = StepColors.Surface,
    surfaceContainer = StepColors.Surface,
    surfaceContainerHigh = StepColors.SurfaceHigh,
    surfaceContainerHighest = StepColors.SurfaceHigh,
    outline = StepColors.Outline,
    outlineVariant = StepColors.Outline,
    error = StepColors.Error,
)

private val Base = Typography()

private val StepTypography = Typography(
    displayLarge = Base.displayLarge.copy(
        fontSize = 48.sp,
        lineHeight = 52.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-1).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.Bold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
)

/** Das Dashboard ist bewusst ausschließlich dunkel gestaltet. */
@Composable
fun StepTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = StepTypography,
        content = content,
    )
}
