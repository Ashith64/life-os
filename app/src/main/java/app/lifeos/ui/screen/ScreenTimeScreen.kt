package app.lifeos.ui.screen

import android.util.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lifeos.ui.components.LifeOsFormatters
import app.lifeos.ui.components.ObsidianSplineChart
import app.lifeos.ui.theme.LifeOsColors
import app.lifeos.ui.theme.pressScaleClickable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private data class ScreenWindowTab(val days: Int, val label: String)
private val SCREEN_TABS = listOf(
    ScreenWindowTab(7, "7D"),
    ScreenWindowTab(30, "Monthly"),
    ScreenWindowTab(365, "Yearly")
)

private object AppIconMemoryCache {
    private val cache = LruCache<String, ImageBitmap>(120)

    fun get(packageName: String): ImageBitmap? = synchronized(cache) {
        cache.get(packageName)
    }

    fun put(packageName: String, bitmap: ImageBitmap) = synchronized(cache) {
        cache.put(packageName, bitmap)
    }
}

@Composable
fun ScreenTimeScreen(
    uiState: ScreenTimeUiState,
    onSelectDate: (String) -> Unit,
    onSelectWindowDays: (Int) -> Unit,
    onRefreshNow: () -> Unit,
    onResumeCheck: () -> Unit,
    onOpenSetupHealth: () -> Unit,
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

    val displayedTotalMs = maxOf(uiState.totalScreenOnMs, uiState.totalAppForegroundMs)
    val topApp = uiState.topApps.firstOrNull()
    val ribbonDays = remember(uiState.todayDate) {
        val anchor = runCatching { LocalDate.parse(uiState.todayDate) }.getOrNull() ?: LocalDate.now()
        List(7) { idx ->
            val d = anchor.minusDays((6 - idx).toLong())
            d.format(DateTimeFormatter.ISO_LOCAL_DATE) to d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
        }
    }

    val avgDurationMs = remember(uiState.weeklyBars) {
        val nonZero = uiState.weeklyBars.map { it.durationMs }.filter { it > 0L }
        if (nonZero.isNotEmpty()) nonZero.average().toLong() else 0L
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LifeOsColors.Canvas)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 82.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Minimal Editorial Header with Logged Streak Pill
            item(key = "screen_header", contentType = "header") {
                val screenStreak = remember(uiState.weeklyBars) {
                    uiState.weeklyBars.asReversed()
                        .dropWhile { it.durationMs <= 0L }
                        .takeWhile { it.durationMs > 0L }
                        .size
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "ATTENTION • ${LifeOsFormatters.formatDisplayDate(uiState.selectedDate.ifEmpty { uiState.todayDate })}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = LifeOsColors.Amber
                        )
                        Text(
                            text = "Screen Time",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = LifeOsColors.TextPrimary
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (screenStreak > 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = LifeOsColors.Gold.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, LifeOsColors.Gold.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "${screenStreak}d streak",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = LifeOsColors.Gold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = LifeOsColors.SurfaceCard,
                            border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                            modifier = Modifier.size(38.dp)
                        ) {
                            IconButton(onClick = onRefreshNow) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh screen time",
                                    tint = LifeOsColors.Amber,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. 7-Day Circular Pill Ribbon
            item(key = "screen_day_ribbon", contentType = "ribbon") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ribbonDays.forEach { (dateIso, dayShort) ->
                        val selected = dateIso == uiState.selectedDate
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) LifeOsColors.Amber else LifeOsColors.SurfaceCard
                                )
                                .border(
                                    1.dp,
                                    if (selected) LifeOsColors.Amber else LifeOsColors.HairlineBorder,
                                    CircleShape
                                )
                                .pressScaleClickable { onSelectDate(dateIso) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = dayShort.take(3),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.Black else LifeOsColors.TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 3. Permission Prompt if Usage Access is off
            if (!uiState.hasUsageAccess) {
                item(key = "usage_access_banner", contentType = "banner") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = LifeOsColors.Coral.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, LifeOsColors.Coral.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = LifeOsColors.Coral
                                )
                                Text(
                                    text = "Usage Access Needed",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = LifeOsColors.Coral
                                )
                            }
                            Text(
                                text = "Grant Usage Access so Life OS can track per-app foreground time locally.",
                                style = MaterialTheme.typography.bodySmall,
                                color = LifeOsColors.TextSecondary
                            )
                            OutlinedButton(
                                onClick = onOpenSetupHealth,
                                border = BorderStroke(1.dp, LifeOsColors.Coral.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = LifeOsColors.Coral)
                            ) {
                                Text("Enable in Setup")
                            }
                        }
                    }
                }
            }

            // 4. Calm OLED Hero + [7D | Monthly | Yearly] Spline Card
            item(key = "screen_hero_spline", contentType = "chart") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(LifeOsColors.SurfaceCard)
                        .border(
                            1.dp,
                            LifeOsColors.HairlineBorder,
                            RoundedCornerShape(22.dp)
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = LifeOsFormatters.formatDisplayDate(uiState.selectedDate.ifEmpty { "Daily Screen" }),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = LifeOsColors.TextSecondary
                                )
                                Text(
                                    text = "Period avg: ${formatDuration(avgDurationMs)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = LifeOsColors.AmberLight
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .background(LifeOsColors.SurfaceElevated, RoundedCornerShape(50))
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                SCREEN_TABS.forEach { tab ->
                                    val selected = uiState.windowDays == tab.days
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = if (selected) LifeOsColors.Amber else Color.Transparent,
                                        modifier = Modifier.pressScaleClickable { onSelectWindowDays(tab.days) }
                                    ) {
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) Color.Black else LifeOsColors.TextSecondary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            AnimatedContent(
                                targetState = formatDuration(displayedTotalMs),
                                transitionSpec = {
                                    fadeIn(tween(200, easing = FastOutSlowInEasing))
                                        .togetherWith(fadeOut(tween(140)))
                                },
                                label = "screenTotal"
                            ) { totalText ->
                                Text(
                                    text = totalText,
                                    fontSize = 36.sp,
                                    lineHeight = 40.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = LifeOsColors.TextPrimary,
                                    style = MaterialTheme.typography.displaySmall.copy(
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }

                            if (topApp != null) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = LifeOsColors.Amber.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, LifeOsColors.Amber.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = "#1 ${topApp.displayLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LifeOsColors.Amber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (uiState.weeklyBars.isNotEmpty()) {
                            ObsidianSplineChart(
                                days = uiState.weeklyBars,
                                selectedDate = uiState.selectedDate,
                                lineStartColor = LifeOsColors.Amber,
                                lineEndColor = LifeOsColors.AmberLight,
                                onSelectDate = onSelectDate,
                                chartHeight = 148.dp
                            )
                        }
                    }
                }
            }

            // 5. App Breakdown Header
            item(key = "hdr_apps", contentType = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "TOP APPLICATIONS",
                        style = MaterialTheme.typography.labelMedium,
                        color = LifeOsColors.TextSecondary
                    )
                    Text(
                        text = "${uiState.topApps.size} apps",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = LifeOsColors.TextSecondary
                    )
                }
            }

            if (uiState.topApps.isEmpty()) {
                item(key = "apps_empty", contentType = "empty") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No app usage sessions recorded for this day yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LifeOsColors.TextSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(
                    items = uiState.topApps,
                    key = { it.packageName },
                    contentType = { "app_usage_row" }
                ) { appItem ->
                    ObsidianAppUsageRow(item = appItem)
                }
            }
        }
    }
}

@Composable
private fun ObsidianAppUsageRow(item: AppUsageDisplayItem) {
    val context = LocalContext.current
    var iconBitmap by remember(item.packageName) {
        mutableStateOf(AppIconMemoryCache.get(item.packageName))
    }
    LaunchedEffect(item.packageName) {
        if (iconBitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    context.packageManager
                        .getApplicationIcon(item.packageName)
                        .toBitmap(width = 96, height = 96)
                        .asImageBitmap()
                }.getOrNull()
            }
            if (loaded != null) {
                AppIconMemoryCache.put(item.packageName, loaded)
                iconBitmap = loaded
            }
        }
    }

    val clampedFraction = item.shareFraction.coerceIn(0f, 1f)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LifeOsColors.SurfaceCard,
        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val loadedIcon = iconBitmap
            if (loadedIcon != null) {
                Image(
                    bitmap = loadedIcon,
                    contentDescription = item.displayLabel,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(LifeOsColors.Amber.copy(alpha = 0.14f))
                ) {
                    Text(
                        text = item.displayLabel.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = LifeOsColors.Amber
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = item.displayLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = LifeOsColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp)
                    )
                    Text(
                        text = formatDuration(item.durationMs),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = LifeOsColors.Amber
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(LifeOsColors.TrackSurface)
                ) {
                    if (clampedFraction > 0.005f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(clampedFraction)
                                .height(5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(LifeOsColors.Amber, LifeOsColors.AmberLight)
                                    )
                                )
                        )
                    }
                }
            }
        }
    }
}

internal fun formatDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "0m"
    val totalMinutes = durationMs / 60_000L
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours > 0L -> "${hours}h ${mins}m"
        totalMinutes > 0L -> "${totalMinutes}m"
        else -> "<1m"
    }
}
