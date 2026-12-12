package app.lifeos.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifeos.ui.screen.WeeklyBarDayItem
import app.lifeos.ui.theme.LifeOsColors
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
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

    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val latestDays by rememberUpdatedState(days)
    val latestOnSelectDate by rememberUpdatedState(onSelectDate)
    var isScrubbing by remember { mutableStateOf(false) }
    var chartSizePx by remember { mutableStateOf(IntSize.Zero) }
    var tooltipSizePx by remember { mutableStateOf(IntSize.Zero) }

    val animIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat().coerceIn(0f, (days.size - 1).coerceAtLeast(0).toFloat()),
        animationSpec = tween(
            durationMillis = if (isScrubbing) 55 else 170,
            easing = FastOutSlowInEasing
        ),
        label = "splineScrubIndex"
    )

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
                    .onSizeChanged { chartSizePx = it }
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val currentDays = latestDays
                            if (currentDays.isEmpty()) return@detectTapGestures
                            val idx = resolveSplineIndexForX(
                                xPx = offset.x,
                                widthPx = size.width,
                                count = currentDays.size,
                                padXPx = 12.dp.toPx()
                            )
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnSelectDate(currentDays[idx].localDate)
                        }
                    }
                    .pointerInput(Unit) {
                        var lastIdx = -1
                        detectHorizontalDragGestures(
                            onDragStart = { startOffset ->
                                val currentDays = latestDays
                                if (currentDays.isEmpty()) return@detectHorizontalDragGestures
                                isScrubbing = true
                                val idx = resolveSplineIndexForX(
                                    xPx = startOffset.x,
                                    widthPx = size.width,
                                    count = currentDays.size,
                                    padXPx = 12.dp.toPx()
                                )
                                lastIdx = idx
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                latestOnSelectDate(currentDays[idx].localDate)
                            },
                            onHorizontalDrag = { change, _ ->
                                val currentDays = latestDays
                                if (currentDays.isEmpty()) return@detectHorizontalDragGestures
                                change.consume()
                                val idx = resolveSplineIndexForX(
                                    xPx = change.position.x,
                                    widthPx = size.width,
                                    count = currentDays.size,
                                    padXPx = 12.dp.toPx()
                                )
                                if (idx != lastIdx) {
                                    lastIdx = idx
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestOnSelectDate(currentDays[idx].localDate)
                                }
                            },
                            onDragEnd = {
                                isScrubbing = false
                                lastIdx = -1
                            },
                            onDragCancel = {
                                isScrubbing = false
                                lastIdx = -1
                            }
                        )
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

                    // Active point indicator interpolated directly along the cubic Bezier curve
                    if (points.isNotEmpty() && (reveal.value > 0.85f || isScrubbing)) {
                        val clampedIdx = animIndex.coerceIn(0f, points.lastIndex.toFloat())
                        val baseIdx = floor(clampedIdx).toInt().coerceIn(0, points.lastIndex)
                        val nextIdx = (baseIdx + 1).coerceAtMost(points.lastIndex)
                        val t = (clampedIdx - baseIdx).coerceIn(0f, 1f)
                        val selectedPt = if (baseIdx == nextIdx || t <= 0.0001f) {
                            points[baseIdx]
                        } else {
                            val p0 = points[baseIdx]
                            val p1 = points[nextIdx]
                            val controlX = (p0.x + p1.x) / 2f
                            val u = 1f - t
                            val u2 = u * u
                            val t2 = t * t
                            val bx = u2 * u * p0.x + 3f * u2 * t * controlX + 3f * u * t2 * controlX + t2 * t * p1.x
                            val by = u2 * u * p0.y + 3f * u2 * t * p0.y + 3f * u * t2 * p1.y + t2 * t * p1.y
                            Offset(bx, by)
                        }
                        drawLine(
                            color = lineEndColor.copy(alpha = if (isScrubbing) 0.58f else 0.35f),
                            start = Offset(selectedPt.x, padTop),
                            end = Offset(selectedPt.x, padTop + usableH),
                            strokeWidth = if (isScrubbing) 1.5.dp.toPx() else 1.dp.toPx(),
                            pathEffect = if (isScrubbing) null else dashedEffect
                        )
                        drawCircle(
                            color = lineEndColor.copy(alpha = if (isScrubbing) 0.32f else 0.24f),
                            radius = (if (isScrubbing) 12.dp else 9.dp).toPx(),
                            center = selectedPt
                        )
                        drawCircle(
                            color = lineEndColor,
                            radius = (if (isScrubbing) 5.5.dp else 4.5.dp).toPx(),
                            center = selectedPt
                        )
                        drawCircle(
                            color = Color.White,
                            radius = (if (isScrubbing) 2.5.dp else 2.dp).toPx(),
                            center = selectedPt
                        )
                    }
                }

                if (!targetLabel.isNullOrBlank() && !isScrubbing) {
                    Text(
                        text = targetLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = lineEndColor.copy(alpha = 0.85f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 12.dp, top = 2.dp)
                    )
                }

                if (showDayLabels) {
                    val activeItem = days.getOrNull(selectedIndex)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isScrubbing && activeItem != null && chartSizePx.width > 0,
                        enter = fadeIn(tween(90)),
                        exit = fadeOut(tween(140)),
                        modifier = Modifier.align(Alignment.TopStart)
                    ) {
                        if (activeItem != null) {
                            val padXPx = with(density) { 12.dp.toPx() }
                            val usableW = (chartSizePx.width - padXPx * 2f).coerceAtLeast(1f)
                            val clampedIdx = animIndex.coerceIn(0f, (days.size - 1).coerceAtLeast(0).toFloat())
                            val anchorX = if (days.size <= 1) {
                                padXPx + usableW / 2f
                            } else {
                                padXPx + (clampedIdx / (days.size - 1).toFloat()) * usableW
                            }
                            val maxOffset = (chartSizePx.width - tooltipSizePx.width - 8).coerceAtLeast(8)
                            val pillX = (anchorX - tooltipSizePx.width / 2f).roundToInt().coerceIn(8, maxOffset)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = LifeOsColors.SurfaceElevated.copy(alpha = 0.96f),
                                border = BorderStroke(1.dp, lineEndColor.copy(alpha = 0.65f)),
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .onSizeChanged { tooltipSizePx = it }
                                    .offset { IntOffset(x = pillX, y = 2) }
                            ) {
                                Text(
                                    text = "${formatSplineTooltipDate(activeItem.localDate)}  ·  ${formatSplineTooltipDuration(activeItem.durationMs)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFeatureSettings = "tnum",
                                        fontSize = 11.sp
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    color = LifeOsColors.TextPrimary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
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

private fun resolveSplineIndexForX(
    xPx: Float,
    widthPx: Int,
    count: Int,
    padXPx: Float
): Int {
    if (count <= 1) return 0
    val usableW = (widthPx - padXPx * 2f).coerceAtLeast(1f)
    val relX = ((xPx - padXPx) / usableW).coerceIn(0f, 1f)
    return (relX * (count - 1) + 0.5f).toInt().coerceIn(0, count - 1)
}

private val SPLINE_DAY_TOOLTIP_FMT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MM/dd", Locale.US)

private val SPLINE_MONTH_TOOLTIP_FMT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM ''yy", Locale.US)

private fun formatSplineTooltipDate(localDate: String): String {
    return runCatching {
        if (localDate.length == 7) {
            YearMonth.parse(localDate).format(SPLINE_MONTH_TOOLTIP_FMT)
        } else {
            LocalDate.parse(localDate).format(SPLINE_DAY_TOOLTIP_FMT)
        }
    }.getOrDefault(localDate)
}

private fun formatSplineTooltipDuration(durationMs: Long): String {
    val totalMinutes = (durationMs / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours > 0L && mins > 0L -> "${hours}h ${mins}m"
        hours > 0L -> "${hours}h 00m"
        else -> "${mins}m"
    }
}
