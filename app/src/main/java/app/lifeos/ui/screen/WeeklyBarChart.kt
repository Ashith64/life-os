package app.lifeos.ui.screen

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

data class WeeklyBarDayItem(
    val localDate: String,
    val shortLabel: String,
    val durationMs: Long
)

@Composable
fun WeeklyBarChart(
    days: List<WeeklyBarDayItem>,
    selectedDate: String,
    onSelectDate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxDurationMs = days.maxOfOrNull { it.durationMs } ?: 0L
    val scaleMaxMs = computeChartCeilingMs(maxDurationMs)

    val surfaceContainer = MaterialTheme.colorScheme.surfaceContainer
    val secondaryContainer = MaterialTheme.colorScheme.secondaryContainer
    val primaryColor = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    val animatedFractions = days.map { day ->
        val normalizedPercent = (day.durationMs.toFloat() / (scaleMaxMs + 1L).toFloat())
            .coerceIn(0f, 1f)
        val animated by animateFloatAsState(
            targetValue = normalizedPercent,
            animationSpec = tween(
                durationMillis = 700,
                easing = FastOutSlowInEasing
            ),
            label = "bar_fraction_${day.localDate}"
        )
        animated
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(232.dp)
            .padding(vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val gridLineCount = 4
                    val dashPx = 8.dp.toPx()
                    val strokePx = 0.5.dp.toPx()
                    val pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashPx, dashPx), 0f)

                    for (i in 0..gridLineCount) {
                        val y = size.height * (i.toFloat() / gridLineCount.toFloat())
                        drawLine(
                            color = secondaryContainer,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = strokePx,
                            pathEffect = pathEffect
                        )
                    }

                    if (days.isNotEmpty()) {
                        val slotWidth = size.width / days.size.toFloat()
                        val barWidthPx = minOf(26.dp.toPx(), slotWidth * 0.65f)
                        val cornerPx = 8.dp.toPx()
                        val minVisibleBarPx = 4.dp.toPx()

                        days.forEachIndexed { index, day ->
                            val fraction = animatedFractions[index]
                            val rawHeight = size.height * fraction
                            val barHeight = if (day.durationMs > 0L) {
                                maxOf(rawHeight, minVisibleBarPx)
                            } else {
                                minVisibleBarPx
                            }
                            val left = (index * slotWidth) + (slotWidth - barWidthPx) / 2f
                            val top = (size.height - barHeight).coerceAtLeast(0f)
                            val isSelected = day.localDate == selectedDate

                            val brush = if (isSelected) {
                                Brush.verticalGradient(
                                    colors = listOf(primaryColor, secondaryContainer),
                                    startY = top,
                                    endY = size.height
                                )
                            } else {
                                Brush.verticalGradient(
                                    colors = listOf(secondaryContainer, surfaceContainer),
                                    startY = top,
                                    endY = size.height
                                )
                            }

                            drawRoundRect(
                                brush = brush,
                                topLeft = Offset(left, top),
                                size = Size(barWidthPx, barHeight),
                                cornerRadius = CornerRadius(cornerPx, cornerPx)
                            )
                        }
                    }
                }

                // Transparent equal-width touch targets for tap-to-select day
                Row(modifier = Modifier.fillMaxSize()) {
                    days.forEach { day ->
                        val interactionSource = remember(day.localDate) {
                            MutableInteractionSource()
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    onClick = { onSelectDate(day.localDate) }
                                )
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                days.forEach { day ->
                    val isSelected = day.localDate == selectedDate
                    Text(
                        text = day.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) onSurface else onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = { onSelectDate(day.localDate) })
                    )
                }
            }
        }

        // Right-side Y-axis labels (32.dp reserved width)
        Column(
            modifier = Modifier
                .width(32.dp)
                .fillMaxHeight()
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = formatAxisLabel(scaleMaxMs),
                style = MaterialTheme.typography.labelSmall,
                color = onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = formatAxisLabel(scaleMaxMs / 2L),
                style = MaterialTheme.typography.labelSmall,
                color = onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = "0",
                style = MaterialTheme.typography.labelSmall,
                color = onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

private fun computeChartCeilingMs(maxDurationMs: Long): Long {
    val oneHourMs = 60L * 60L * 1_000L
    if (maxDurationMs <= 0L) return oneHourMs
    val hours = ceil(maxDurationMs.toDouble() / oneHourMs.toDouble()).toLong().coerceAtLeast(1L)
    return hours * oneHourMs
}

private fun formatAxisLabel(durationMs: Long): String {
    val totalMinutes = durationMs / 60_000L
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours > 0L && mins == 0L -> "${hours}h"
        hours > 0L -> "${hours}.5h"
        totalMinutes > 0L -> "${totalMinutes}m"
        else -> "0"
    }
}
