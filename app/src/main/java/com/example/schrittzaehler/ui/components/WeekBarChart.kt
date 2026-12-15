package com.example.schrittzaehler.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.schrittzaehler.R
import com.example.schrittzaehler.core.DayBar
import com.example.schrittzaehler.ui.theme.StepColors
import java.text.NumberFormat
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.max

/**
 * Säulendiagramm der letzten Tage mit gestrichelter Ziellinie.
 * Farbe codiert zusätzlich zur Beschriftung: heute = Verlauf, Ziel erreicht = Akzent, sonst gedämpft.
 */
@Composable
fun WeekBarChart(
    days: List<DayBar>,
    goal: Int,
    modifier: Modifier = Modifier,
) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val reveal by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing),
        label = "barsReveal",
    )

    val context = LocalContext.current
    val todayLabel = stringResource(R.string.today_short)
    val numberFormat = remember { NumberFormat.getIntegerInstance() }
    val labels = remember(days, todayLabel) {
        days.map { if (it.isToday) todayLabel else it.date.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.getDefault()) }
    }
    val description = remember(days, labels) {
        days.indices.joinToString(". ") { i ->
            context.getString(R.string.chart_day_description, labels[i], numberFormat.format(days[i].steps))
        }
    }

    Column(modifier.clearAndSetSemantics { contentDescription = description }) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(150.dp),
        ) {
            if (days.isEmpty()) return@Canvas
            val slot = size.width / days.size
            val barWidth = slot * 0.46f
            val chartHeight = size.height
            val minBar = 4.dp.toPx()
            val scaleMax = max(goal, days.maxOf { it.steps }).coerceAtLeast(1) * 1.08f

            val goalY = chartHeight - (goal / scaleMax) * chartHeight
            drawLine(
                color = StepColors.Outline,
                start = Offset(0f, goalY),
                end = Offset(size.width, goalY),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)),
            )

            days.forEachIndexed { index, day ->
                val h = max(day.steps / scaleMax * chartHeight, minBar) * reveal
                val top = chartHeight - h
                val brush = when {
                    day.isToday -> Brush.verticalGradient(
                        colors = listOf(StepColors.AccentAlt, StepColors.Accent),
                        startY = top,
                        endY = chartHeight,
                    )
                    day.goalReached -> Brush.verticalGradient(
                        colors = listOf(StepColors.Accent, StepColors.Accent),
                        startY = top,
                        endY = chartHeight,
                    )
                    else -> Brush.verticalGradient(
                        colors = listOf(StepColors.Muted, StepColors.Muted),
                        startY = top,
                        endY = chartHeight,
                    )
                }
                drawRoundRect(
                    brush = brush,
                    topLeft = Offset(slot * index + (slot - barWidth) / 2f, top),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(barWidth / 2.5f),
                )
            }
        }

        Row(Modifier.fillMaxWidth()) {
            days.forEachIndexed { index, day ->
                Text(
                    text = labels[index],
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 8.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                    color = if (day.isToday) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
