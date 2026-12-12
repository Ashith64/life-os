package app.lifeos.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.lifeos.ui.screen.WeeklyBarDayItem
import app.lifeos.ui.theme.LifeOsColors
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Horseshoe open-bottom gradient arc gauge for Sleep & Recovery hero cards.
 */
@Composable
fun SleepArcGauge(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 124.dp,
    strokeWidth: Dp = 10.dp,
    startColor: Color = LifeOsColors.Indigo,
    endColor: Color = LifeOsColors.Cyan,
    trackColor: Color = LifeOsColors.TrackSurface,
    centerContent: @Composable BoxScope.() -> Unit = {}
) {
    val clamped = progress.coerceIn(0f, 1f)
    var animatedTarget by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(clamped) {
        animatedTarget = clamped
    }

    val sweepFraction by animateFloatAsState(
        targetValue = animatedTarget,
        animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing),
        label = "sleepArcSweep"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f + 2.dp.toPx()
            val diameter = this.size.minDimension - inset * 2f
            val arcSize = Size(diameter, diameter)
            val topLeft = Offset((this.size.width - diameter) / 2f, (this.size.height - diameter) / 2f)
            val startAngle = 145f
            val fullSweep = 250f

            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = fullSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            if (sweepFraction > 0.005f) {
                val activeSweep = fullSweep * sweepFraction
                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to startColor,
                        0.55f to endColor,
                        1.0f to endColor
                    ),
                    startAngle = startAngle,
                    sweepAngle = activeSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )

                val endAngleRad = Math.toRadians((startAngle + activeSweep).toDouble())
                val radius = diameter / 2f
                val cx = topLeft.x + radius
                val cy = topLeft.y + radius
                val dotCenter = Offset(
                    x = (cx + radius * cos(endAngleRad)).toFloat(),
                    y = (cy + radius * sin(endAngleRad)).toFloat()
                )
                drawCircle(
                    color = endColor.copy(alpha = 0.28f),
                    radius = strokePx * 0.95f,
                    center = dotCenter
                )
                drawCircle(
                    color = Color.White,
                    radius = strokePx * 0.34f,
                    center = dotCenter
                )
            }
        }
        centerContent()
    }
}

/**
 * Smooth cubic-bezier spline & area chart with interactive point selection and 120Hz reveal.
 */
@Composable
fun ObsidianSplineChart(
    days: List<WeeklyBarDayItem>,
    selectedDate: String,
    lineStartColor: Color,
    lineEndColor: Color,
    onSelectDate: (String) -> Unit,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 156.dp,
    targetDurationMs: Long? = null,
    targetLabel: String? = null,
    showAxisTicks: Boolean = true,
    showDayLabels: Boolean = true
) {
    if (days.isEmpty()) return

    val maxMs = remember(days, targetDurationMs) {
        val peak = max(days.maxOf { it.durationMs }, targetDurationMs ?: 0L)
        computeSplineCeilingMs(peak)
    }

    val reveal = remember(days.size) { Animatable(0f) }
    LaunchedEffect(days.size, days.firstOrNull()?.localDate) {
        reveal.snapTo(0f)
        reveal.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
        )
    }

    val selectedIndex = remember(days, selectedDate) {
        days.indexOfFirst { it.localDate == selectedDate }.takeIf { it >= 0 } ?: (days.size - 1)
    }

    val dashedEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }
    val gridColor = LifeOsColors.HairlineBorder

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(chartHeight)
                    .pointerInput(days) {
                        detectTapGestures { offset ->
                            if (days.size <= 1) {
                                days.firstOrNull()?.let { onSelectDate(it.localDate) }
                                return@detectTapGestures
                            }
                            val padX = 12.dp.toPx()
                            val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
                            val relX = ((offset.x - padX) / usableW).coerceIn(0f, 1f)
                            val idx = (relX * (days.size - 1) + 0.5f).toInt().coerceIn(0, days.lastIndex)
                            onSelectDate(days[idx].localDate)
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val padX = 12.dp.toPx()
                    val padTop = 12.dp.toPx()
                    val padBottom = 10.dp.toPx()
                    val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
                    val usableH = (size.height - padTop - padBottom).coerceAtLeast(1f)

                    // Midline guide
                    val midY = padTop + usableH * 0.5f
                    drawLine(
                        color = gridColor.copy(alpha = 0.7f),
                        start = Offset(padX, midY),
                        end = Offset(size.width - padX, midY),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dashedEffect
                    )

                    // Optional goal guide line
                    if (targetDurationMs != null && targetDurationMs > 0L && maxMs > 0L) {
                        val goalFraction = (targetDurationMs.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
                        val goalY = padTop + usableH * (1f - goalFraction)
                        drawLine(
                            color = lineStartColor.copy(alpha = 0.45f),
                            start = Offset(padX, goalY),
                            end = Offset(size.width - padX, goalY),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dashedEffect
                        )
                    }

                    val points = days.mapIndexed { index, item ->
                        val x = if (days.size == 1) {
                            padX + usableW / 2f
                        } else {
                            padX + (index.toFloat() / (days.size - 1).toFloat()) * usableW
                        }
                        val fraction = if (maxMs > 0L) {
                            (item.durationMs.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val y = padTop + usableH * (1f - fraction)
                        Offset(x, y)
                    }

                    val strokePath = Path()
                    val fillPath = Path()

                    if (points.isNotEmpty()) {
                        strokePath.moveTo(points.first().x, points.first().y)
                        fillPath.moveTo(points.first().x, padTop + usableH)
                        fillPath.lineTo(points.first().x, points.first().y)

                        for (i in 0 until points.lastIndex) {
                            val p0 = points[i]
                            val p1 = points[i + 1]
                            val controlX = (p0.x + p1.x) / 2f
                            strokePath.cubicTo(controlX, p0.y, controlX, p1.y, p1.x, p1.y)
                            fillPath.cubicTo(controlX, p0.y, controlX, p1.y, p1.x, p1.y)
                        }
                        fillPath.lineTo(points.last().x, padTop + usableH)
                        fillPath.close()
                    }

                    val clipRight = size.width * reveal.value.coerceIn(0f, 1f)
                    clipRect(right = clipRight) {
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    lineEndColor.copy(alpha = 0.28f),
                                    lineStartColor.copy(alpha = 0.08f),
                                    Color.Transparent
                                ),
                                startY = padTop,
                                endY = padTop + usableH
                            )
                        )
                        drawPath(
                            path = strokePath,
                            brush = Brush.horizontalGradient(listOf(lineStartColor, lineEndColor)),
                            style = Stroke(
                                width = 2.6.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    // Active point indicator
                    if (points.isNotEmpty() && reveal.value > 0.85f) {
                        val selectedPt = points[selectedIndex]
                        drawLine(
                            color = lineEndColor.copy(alpha = 0.35f),
                            start = Offset(selectedPt.x, padTop),
                            end = Offset(selectedPt.x, padTop + usableH),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dashedEffect
                        )
                        drawCircle(
                            color = lineEndColor.copy(alpha = 0.24f),
                            radius = 9.dp.toPx(),
                            center = selectedPt
                        )
                        drawCircle(
                            color = lineEndColor,
                            radius = 4.5.dp.toPx(),
                            center = selectedPt
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 2.dp.toPx(),
                            center = selectedPt
                        )
                    }
                }

                if (!targetLabel.isNullOrBlank()) {
                    Text(
                        text = targetLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = lineEndColor.copy(alpha = 0.85f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 12.dp, top = 2.dp)
                    )
                }
            }

            if (showAxisTicks) {
                Column(
                    modifier = Modifier
                        .height(chartHeight)
                        .padding(start = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = formatSplineAxisLabel(maxMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = LifeOsColors.TextSecondary,
                        maxLines = 1
                    )
                    Text(
                        text = formatSplineAxisLabel(maxMs / 2L),
                        style = MaterialTheme.typography.labelSmall,
                        color = LifeOsColors.TextSecondary,
                        maxLines = 1
                    )
                    Text(
                        text = "0",
                        style = MaterialTheme.typography.labelSmall,
                        color = LifeOsColors.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        if (showDayLabels) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, end = if (showAxisTicks) 28.dp else 0.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val showEvery = if (days.size > 9) 2 else 1
                days.forEachIndexed { index, item ->
                    val isSelected = index == selectedIndex
                    val showText = isSelected || index == 0 || index == days.lastIndex || index % showEvery == 0
                    Text(
                        text = if (showText) item.shortLabel else "",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) lineEndColor else LifeOsColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * Capsule horizontal progress gauge matching the Obsidian Pulse card spec.
 */
@Composable
fun CapsuleProgressBar(
    progress: Float,
    startColor: Color,
    endColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    trackColor: Color = LifeOsColors.TrackSurface
) {
    val clamped = progress.coerceIn(0f, 1f)
    var animatedTarget by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(clamped) {
        animatedTarget = clamped
    }
    val fraction by animateFloatAsState(
        targetValue = animatedTarget,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "capsuleFill"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
    ) {
        if (fraction > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(height)
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(startColor, endColor)))
            )
        }
    }
}

/**
 * Animated Sleep Window timeline bar showing Bed -> Wake span matching Stitch Sleep & Recovery.
 */
@Composable
fun SleepWindowTimeline(
    bedLabel: String,
    wakeLabel: String,
    durationMs: Long,
    modifier: Modifier = Modifier,
    targetMs: Long = 8L * 60L * 60L * 1_000L
) {
    val progress = (durationMs.toFloat() / targetMs.toFloat()).coerceIn(0.08f, 1f)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Bed $bedLabel",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = LifeOsColors.TextPrimary
            )
            Text(
                text = "->",
                style = MaterialTheme.typography.labelSmall,
                color = LifeOsColors.TextSecondary
            )
            Text(
                text = "Wake $wakeLabel",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = LifeOsColors.TextPrimary
            )
        }
        CapsuleProgressBar(
            progress = progress,
            startColor = LifeOsColors.Indigo,
            endColor = LifeOsColors.Cyan,
            height = 8.dp
        )
    }
}

private fun computeSplineCeilingMs(maxDurationMs: Long): Long {
    val oneHourMs = 60L * 60L * 1_000L
    if (maxDurationMs <= 0L) return oneHourMs
    val hours = ceil(maxDurationMs.toDouble() / oneHourMs.toDouble()).toLong().coerceAtLeast(1L)
    return hours * oneHourMs
}

private fun formatSplineAxisLabel(durationMs: Long): String {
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
