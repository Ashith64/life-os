package app.lifeos.ui.websites

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes
import kotlin.math.ceil

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebsitesScreen(
    uiState: WebsitesUiState,
    onSelectDate: (String) -> Unit,
    onResumeCheck: () -> Unit,
    onOpenSetupHealth: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onResumeCheck()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val visitsLabel = if (uiState.selectedDate.isEmpty() || uiState.selectedDate == uiState.todayDate) {
        "Visits today"
    } else {
        "Visits"
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = "Websites",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    if (uiState.selectedDate.isNotEmpty()) {
                        Text(
                            text = uiState.selectedDate,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = LifeOsDimens.ScreenHorizontalPadding,
                end = LifeOsDimens.ScreenHorizontalPadding,
                top = 4.dp,
                bottom = 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
        ) {
            if (!uiState.isWebStreamEnabled) {
                item(key = "web_stream_paused_banner") {
                    Surface(
                        shape = LifeOsGroupedShapes.SingleItem,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PauseCircleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Web visits stream paused",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Turn the Websites stream back on in More to resume logging browser domains.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else if (!uiState.isAccessibilityEnabled) {
                item(key = "accessibility_banner") {
                    Surface(
                        shape = LifeOsGroupedShapes.SingleItem,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clickable(onClick = onOpenSetupHealth)
                    ) {
                        Row(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Accessibility URL Reader off",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = "Tap to open Setup & Health and enable Accessibility URL Reader for Chrome and Samsung Internet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // 1. 2-column Mindful glance row
            item(key = "websites_glance_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
                ) {
                    Surface(
                        shape = LifeOsGroupedShapes.GridTopLeft,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = uiState.totalVisits.toString(),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1
                            )
                            Text(
                                text = visitsLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = LifeOsGroupedShapes.GridTopRight,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = uiState.urlUnavailableCount.toString(),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            Text(
                                text = "URL unavailable",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 2. 7-day visit bar chart
            item(key = "hdr_weekly_visits") {
                SectionHeader("LAST 7 DAYS")
            }

            item(key = "weekly_visits_chart") {
                Surface(
                    shape = LifeOsGroupedShapes.SingleItem,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    WeeklyVisitBarChart(
                        days = uiState.weeklyBars,
                        selectedDate = uiState.selectedDate,
                        onSelectDate = onSelectDate,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }

            // 3. Top Domains ranked list
            item(key = "hdr_top_domains") {
                SectionHeader("TOP DOMAINS (${uiState.topDomains.size})")
            }

            if (uiState.topDomains.isEmpty()) {
                item(key = "empty_domains") {
                    Surface(
                        shape = LifeOsGroupedShapes.SingleItem,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No website visits recorded for ${uiState.selectedDate.ifEmpty { "this day" }} yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding)
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = uiState.topDomains,
                    key = { _, item -> "domain_${item.domain}" }
                ) { index, item ->
                    DomainVisitRowCard(
                        item = item,
                        shape = groupedShapeFor(index, uiState.topDomains.size)
                    )
                }
            }
        }
    }
}

@Composable
private fun WeeklyVisitBarChart(
    days: List<WebVisitBarDayItem>,
    selectedDate: String,
    onSelectDate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxVisits = days.maxOfOrNull { it.visitCount } ?: 0
    val scaleMax = computeCountCeiling(maxVisits)

    val surfaceContainer = MaterialTheme.colorScheme.surfaceContainer
    val secondaryContainer = MaterialTheme.colorScheme.secondaryContainer
    val primaryColor = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    val animatedFractions = days.map { day ->
        val normalized = (day.visitCount.toFloat() / scaleMax.toFloat()).coerceIn(0f, 1f)
        val animated by animateFloatAsState(
            targetValue = normalized,
            animationSpec = tween(
                durationMillis = 700,
                easing = FastOutSlowInEasing
            ),
            label = "web_bar_fraction_${day.localDate}"
        )
        animated
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp)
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
                            val barHeight = if (day.visitCount > 0) {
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

        Column(
            modifier = Modifier
                .width(32.dp)
                .fillMaxHeight()
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = scaleMax.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = (scaleMax / 2).toString(),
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

@Composable
private fun DomainVisitRowCard(
    item: DomainDisplayItem,
    shape: Shape
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                vertical = LifeOsDimens.ListTileVerticalPadding
            ),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.domain,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                )
                Text(
                    text = "${item.visitCount} ${if (item.visitCount == 1) "visit" else "visits"}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            LinearProgressIndicator(
                progress = { item.shareFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.secondaryContainer
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp, start = 4.dp)
    )
}

private fun groupedShapeFor(index: Int, total: Int): Shape = when {
    total <= 1 -> LifeOsGroupedShapes.SingleItem
    index == 0 -> LifeOsGroupedShapes.VerticalTop
    index == total - 1 -> LifeOsGroupedShapes.VerticalBottom
    else -> LifeOsGroupedShapes.VerticalMiddle
}

private fun computeCountCeiling(maxVisits: Int): Int {
    if (maxVisits <= 4) return 4
    val step = when {
        maxVisits <= 20 -> 4
        maxVisits <= 100 -> 10
        else -> 25
    }
    return ceil(maxVisits.toDouble() / step.toDouble()).toInt() * step
}
