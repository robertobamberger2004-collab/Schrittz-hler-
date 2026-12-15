package com.example.schrittzaehler.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.schrittzaehler.ui.theme.StepColors

/**
 * Ringförmiger Fortschrittsbalken mit Verlauf. [progress] > 1 wird bei 100 % gekappt.
 * Der Inhalt wird mittig im Ring platziert; für Screenreader gilt nur [description].
 */
@Composable
fun ProgressRing(
    progress: Float,
    description: String,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 20.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "ringProgress",
    )

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = strokeWidth.toPx()
            val arcSize = Size(size.width - sw, size.height - sw)
            val topLeft = Offset(sw / 2f, sw / 2f)

            drawArc(
                color = StepColors.SurfaceHigh,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = sw),
            )

            if (animated > 0f) {
                val brush = Brush.sweepGradient(
                    0f to StepColors.Accent,
                    animated.coerceAtLeast(0.02f) to StepColors.AccentAlt,
                    1f to StepColors.AccentAlt,
                    center = center,
                )
                // Sweep-Gradient und Bogen beginnen bei 3 Uhr; um 90° gegen den Uhrzeigersinn auf 12 Uhr drehen.
                rotate(degrees = -90f) {
                    drawArc(
                        brush = brush,
                        startAngle = 0f,
                        sweepAngle = 360f * animated,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = sw, cap = StrokeCap.Round),
                    )
                }
            }
        }
        content()
    }
}
