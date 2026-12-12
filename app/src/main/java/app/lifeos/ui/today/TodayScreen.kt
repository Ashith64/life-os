package app.lifeos.ui.today

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import app.lifeos.R
import app.lifeos.core.checkins.CheckInRecord
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.motivation.MotivationEngine
import app.lifeos.core.tasks.TaskStatus
import app.lifeos.ui.components.CapsuleProgressBar
import app.lifeos.ui.components.LifeOsFormatters
import app.lifeos.ui.components.ObsidianSplineChart
import app.lifeos.ui.components.SleepArcGauge
import app.lifeos.ui.screen.WeeklyBarDayItem
import app.lifeos.ui.theme.LifeOsColors
import app.lifeos.ui.theme.pressScaleClickable
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val DAILY_STEP_GOAL = 8_000f

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TodayScreen(
    uiState: TodayUiState,
    userName: String = "",
    motivationTags: Set<String> = emptySet(),
    onToggleTask: (TaskInstanceEntity) -> Unit,
    onAddExtraTask: (String) -> Unit,
    onDeleteExtraTask: (Long) -> Unit,
    onSelectMood: (Int) -> Unit,
    onSelectEnergy: (Int) -> Unit,
    onSelectStress: (Int) -> Unit,
    onToggleTag: (String) -> Unit,
    onSubmitCheckIn: () -> Unit,
    onOpenWeeklyTrends: () -> Unit = {},
    onOpenDriveBackup: () -> Unit = {},
    onOpenSleep: () -> Unit = {},
    onOpenScreenTime: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var extraTaskInput by rememberSaveable { mutableStateOf("") }
    var showCheckInSheet by rememberSaveable { mutableStateOf(false) }

    val glance = uiState.glance
    val greeting = remember(userName) { MotivationEngine.greetingNow(userName) }
    val stepFormatter = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val formattedToday = remember(uiState.todayDate) {
        LifeOsFormatters.formatDisplayDate(uiState.todayDate).ifEmpty { "TODAY" }
    }

    val sleepProgress = remember(glance.sleepDurationFormatted) {
        parseSleepProgressFraction(glance.sleepDurationFormatted)
    }
    val tasksProgress = remember(glance.tasksDoneCount, glance.tasksTotalCount) {
        if (glance.tasksTotalCount > 0) {
            (glance.tasksDoneCount.toFloat() / glance.tasksTotalCount.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    }
    val tasksPct = remember(glance.tasksDoneCount, glance.tasksTotalCount) {
        if (glance.tasksTotalCount > 0) {
            ((glance.tasksDoneCount.toFloat() / glance.tasksTotalCount.toFloat()) * 100f).toInt()
        } else {
            0
        }
    }
    val screenSparklinePoints = remember(uiState.weeklyTrendsPreview.dailyPoints) {
        uiState.weeklyTrendsPreview.dailyPoints.map { point ->
            WeeklyBarDayItem(
                localDate = point.localDate,
                shortLabel = point.localDate.takeLast(2),
                durationMs = point.screenMinutes.toLong() * 60_000L
            )
        }
    }
    val latestCheckIn = uiState.todayCheckIns.lastOrNull()
    val reversedCheckIns = remember(uiState.todayCheckIns) { uiState.todayCheckIns.asReversed() }
    val currentHour = remember { java.time.LocalTime.now().hour }
    val parsedScreenHours = remember(glance.screenTimeFormatted) {
        parseDurationHours(glance.screenTimeFormatted)
    }
    val parsedSleepHours = remember(glance.sleepDurationFormatted) {
        parseDurationHours(glance.sleepDurationFormatted).takeIf { it > 0f }
    }
    val slogan = remember(
        userName,
        motivationTags,
        currentHour,
        uiState.todayDate,
        parsedSleepHours,
        glance.sleepDurationFormatted,
        glance.tasksDoneCount,
        glance.tasksTotalCount,
        glance.stepCount,
        parsedScreenHours,
        glance.screenTimeFormatted,
        latestCheckIn
    ) {
        MotivationEngine.personalizedDashboardQuote(
            MotivationEngine.DashboardMotivationContext(
                userName = userName,
                tags = motivationTags,
                hour = currentHour,
                sleepHours = parsedSleepHours,
                sleepLabel = glance.sleepDurationFormatted,
                tasksDone = glance.tasksDoneCount,
                tasksTotal = glance.tasksTotalCount,
                stepCount = glance.stepCount,
                screenHours = parsedScreenHours,
                screenLabel = glance.screenTimeFormatted,
                mood = latestCheckIn?.mood,
                energy = latestCheckIn?.energy,
                stress = latestCheckIn?.stress
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LifeOsColors.Canvas)
            .imePadding()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = 82.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Minimal OLED Brand Utility Bar (MM/dd/yyyy + Drive + Trends)
            item(key = "header_utility", contentType = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .border(
                                    width = 1.5.dp,
                                    brush = Brush.linearGradient(
                                        listOf(LifeOsColors.Cyan, LifeOsColors.Indigo)
                                    ),
                                    shape = CircleShape
                                )
                                .background(LifeOsColors.SurfaceCard),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.life_os_logo),
                                contentDescription = "Life OS",
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = LifeOsColors.SurfaceCard,
                            border = BorderStroke(1.dp, LifeOsColors.HairlineBorder)
                        ) {
                            Text(
                                text = formattedToday,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = LifeOsColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!uiState.driveSyncStatusText.isNullOrBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = if (uiState.driveSyncHasError) {
                                    LifeOsColors.Coral.copy(alpha = 0.14f)
                                } else {
                                    LifeOsColors.SurfaceCard
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (uiState.driveSyncHasError) {
                                        LifeOsColors.Coral.copy(alpha = 0.45f)
                                    } else {
                                        LifeOsColors.HairlineBorder
                                    }
                                ),
                                modifier = Modifier
                                    .size(34.dp)
                                    .pressScaleClickable(onClick = onOpenDriveBackup)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (uiState.driveSyncHasError) {
                                            Icons.Rounded.CloudOff
                                        } else {
                                            Icons.Rounded.CloudDone
                                        },
                                        contentDescription = uiState.driveSyncStatusText,
                                        tint = if (uiState.driveSyncHasError) {
                                            LifeOsColors.Coral
                                        } else {
                                            LifeOsColors.Emerald
                                        },
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = LifeOsColors.Cyan.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, LifeOsColors.Cyan.copy(alpha = 0.45f)),
                            modifier = Modifier.pressScaleClickable(onClick = onOpenWeeklyTrends)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                                    contentDescription = null,
                                    tint = LifeOsColors.Cyan,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Trends",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LifeOsColors.Cyan
                                )
                            }
                        }
                    }
                }
            }

            // 2. Full-Width Unobstructed Greeting + Personalized Daily Quote
            item(key = "greeting_hero", contentType = "greeting") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = LifeOsColors.TextPrimary,
                        maxLines = 2
                    )

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(22.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(LifeOsColors.Cyan)
                            )
                            Text(
                                text = slogan,
                                style = MaterialTheme.typography.bodySmall,
                                color = LifeOsColors.TextPrimary.copy(alpha = 0.88f),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 3. Calm OLED Bento Hero (Neutral Obsidian #0A0C10 + 1dp #191E29 Hairline Borders)
            item(key = "bento_hero", contentType = "bento_hero") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Left Sleep Arc Card
                    Box(
                        modifier = Modifier
                            .weight(0.50f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(22.dp))
                            .background(LifeOsColors.SurfaceCard)
                            .border(
                                1.dp,
                                LifeOsColors.HairlineBorder,
                                RoundedCornerShape(22.dp)
                            )
                            .pressScaleClickable(onClick = onOpenSleep)
                            .padding(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "SLEEP",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LifeOsColors.TextSecondary
                                )
                                Icon(
                                    imageVector = Icons.Rounded.NightsStay,
                                    contentDescription = null,
                                    tint = LifeOsColors.Cyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            SleepArcGauge(
                                progress = sleepProgress,
                                size = 120.dp,
                                strokeWidth = 10.dp,
                                startColor = LifeOsColors.Indigo,
                                endColor = LifeOsColors.Cyan
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = glance.sleepDurationFormatted,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        color = LifeOsColors.TextPrimary,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = if (glance.sleepVerified) "Verified" else "Estimate",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (glance.sleepVerified) {
                                            LifeOsColors.Emerald
                                        } else {
                                            LifeOsColors.Cyan
                                        }
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = glance.sleepSubtitle,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = LifeOsColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Right Stacked Screen Time & Steps
                    Column(
                        modifier = Modifier
                            .weight(0.50f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(LifeOsColors.SurfaceCard)
                                .border(
                                    1.dp,
                                    LifeOsColors.HairlineBorder,
                                    RoundedCornerShape(20.dp)
                                )
                                .pressScaleClickable(onClick = onOpenScreenTime)
                                .padding(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "SCREEN",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LifeOsColors.TextSecondary
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.PhoneAndroid,
                                        contentDescription = null,
                                        tint = LifeOsColors.Amber,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }

                                Text(
                                    text = glance.screenTimeFormatted,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = LifeOsColors.Amber,
                                    maxLines = 1
                                )

                                if (screenSparklinePoints.size >= 2) {
                                    ObsidianSplineChart(
                                        days = screenSparklinePoints,
                                        selectedDate = uiState.todayDate,
                                        lineStartColor = LifeOsColors.Amber,
                                        lineEndColor = LifeOsColors.AmberLight,
                                        onSelectDate = { onOpenScreenTime() },
                                        chartHeight = 40.dp,
                                        showAxisTicks = false,
                                        showDayLabels = false
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(LifeOsColors.SurfaceCard)
                                .border(
                                    1.dp,
                                    LifeOsColors.HairlineBorder,
                                    RoundedCornerShape(20.dp)
                                )
                                .padding(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "STEPS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LifeOsColors.TextSecondary
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.DirectionsWalk,
                                        contentDescription = null,
                                        tint = LifeOsColors.Emerald,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = stepFormatter.format(glance.stepCount),
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        color = LifeOsColors.TextPrimary,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "/ 8k",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = LifeOsColors.TextSecondary,
                                        modifier = Modifier.padding(bottom = 3.dp)
                                    )
                                }

                                CapsuleProgressBar(
                                    progress = (glance.stepCount / DAILY_STEP_GOAL).coerceIn(0f, 1f),
                                    startColor = LifeOsColors.Emerald,
                                    endColor = LifeOsColors.EmeraldLight,
                                    height = 7.dp
                                )
                            }
                        }
                    }
                }
            }

            // 4. Redesigned Interactive Daily Check-in Neon Strip (Mood / Energy / Stress pills)
            item(key = "checkin_pulse_strip", contentType = "checkin_launcher") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Daily Check-in",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = LifeOsColors.TextPrimary
                        )
                        Text(
                            text = if (glance.checkInCount > 0) "${glance.checkInCount} logged • Update" else "Tap to log",
                            style = MaterialTheme.typography.labelMedium,
                            color = LifeOsColors.Cyan,
                            modifier = Modifier.pressScaleClickable { showCheckInSheet = true }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CheckInMetricPill(
                            label = "Mood",
                            valueText = latestCheckIn?.mood?.let { "$it/5" },
                            dotColor = LifeOsColors.Cyan,
                            onClick = { showCheckInSheet = true },
                            modifier = Modifier.weight(1f)
                        )
                        CheckInMetricPill(
                            label = "Energy",
                            valueText = latestCheckIn?.energy?.let { "$it/5" },
                            dotColor = LifeOsColors.Emerald,
                            onClick = { showCheckInSheet = true },
                            modifier = Modifier.weight(1f)
                        )
                        CheckInMetricPill(
                            label = "Stress",
                            valueText = latestCheckIn?.stress?.let { "$it/5" },
                            dotColor = LifeOsColors.Amber,
                            onClick = { showCheckInSheet = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 5. Missed Yesterday Callout
            if (uiState.missedYesterdayTasks.isNotEmpty()) {
                item(key = "missed_yesterday", contentType = "missed_yesterday") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = LifeOsColors.Coral.copy(alpha = 0.09f),
                        border = BorderStroke(1.dp, LifeOsColors.Coral.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = LifeOsColors.Coral,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "${uiState.missedYesterdayTasks.size} carried over from ${LifeOsFormatters.formatDisplayDate(uiState.yesterdayDate)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = LifeOsColors.Coral
                            )
                        }
                    }
                }
            }

            // 6. Sleek Tasks Header + Inline Quick-Add Capsule
            item(key = "tasks_header", contentType = "tasks_header") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Tasks",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = LifeOsColors.TextPrimary
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = LifeOsColors.Emerald.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, LifeOsColors.Emerald.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "$tasksPct% done",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = LifeOsColors.Emerald,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = "${glance.tasksDoneCount}/${glance.tasksTotalCount}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = LifeOsColors.TextSecondary
                        )
                    }

                    CapsuleProgressBar(
                        progress = tasksProgress,
                        startColor = LifeOsColors.Emerald,
                        endColor = LifeOsColors.EmeraldLight,
                        height = 5.dp
                    )

                    // Keyboard-safe inline focus task bar
                    val taskFocusRequester = remember { FocusRequester() }
                    val bringIntoViewRequester = remember { BringIntoViewRequester() }
                    val taskInputScope = rememberCoroutineScope()
                    var isTaskFieldFocused by remember { mutableStateOf(false) }

                    val submitInlineTask = {
                        val trimmed = extraTaskInput.trim()
                        if (trimmed.isNotEmpty()) {
                            onAddExtraTask(trimmed)
                            extraTaskInput = ""
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF0C1018),
                        border = BorderStroke(
                            1.dp,
                            when {
                                extraTaskInput.isNotBlank() -> LifeOsColors.Cyan.copy(alpha = 0.7f)
                                isTaskFieldFocused -> LifeOsColors.Indigo.copy(alpha = 0.65f)
                                else -> LifeOsColors.HairlineBorder
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewRequester(bringIntoViewRequester)
                            .clickable { taskFocusRequester.requestFocus() }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Add task",
                                tint = if (extraTaskInput.isNotBlank() || isTaskFieldFocused) {
                                    LifeOsColors.Cyan
                                } else {
                                    LifeOsColors.TextSecondary
                                },
                                modifier = Modifier.size(19.dp)
                            )
                            BasicTextField(
                                value = extraTaskInput,
                                onValueChange = { extraTaskInput = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = LifeOsColors.TextPrimary,
                                    fontSize = 15.sp
                                ),
                                cursorBrush = SolidColor(LifeOsColors.Cyan),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = { submitInlineTask() }),
                                decorationBox = { innerField ->
                                    if (extraTaskInput.isEmpty()) {
                                        Text(
                                            text = "Add a focus task...",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                            color = LifeOsColors.TextSecondary
                                        )
                                    }
                                    innerField()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(taskFocusRequester)
                                    .onFocusChanged { focusState ->
                                        isTaskFieldFocused = focusState.isFocused
                                        if (focusState.isFocused) {
                                            taskInputScope.launch {
                                                bringIntoViewRequester.bringIntoView()
                                            }
                                        }
                                    }
                            )
                            if (extraTaskInput.isNotEmpty()) {
                                IconButton(
                                    onClick = { extraTaskInput = "" },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear",
                                        tint = LifeOsColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            if (extraTaskInput.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = LifeOsColors.Cyan,
                                    modifier = Modifier.pressScaleClickable { submitInlineTask() }
                                ) {
                                    Text(
                                        text = "Add",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.Black,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 7. Sleek Executive Task Rows
            if (uiState.todayTasks.isEmpty()) {
                item(key = "tasks_empty", contentType = "tasks_empty") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No tasks for today.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LifeOsColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = uiState.todayTasks,
                    key = { _, item -> item.id },
                    contentType = { _, _ -> "task_row" }
                ) { _, task ->
                    ObsidianCapsuleTaskRow(
                        task = task,
                        onToggle = { onToggleTask(task) },
                        onDelete = { onDeleteExtraTask(task.id) }
                    )
                }
            }

            // 8. Recent Check-ins compact log
            if (reversedCheckIns.isNotEmpty()) {
                item(key = "hdr_checkins", contentType = "header") {
                    Text(
                        text = "RECENT CHECK-INS",
                        style = MaterialTheme.typography.labelSmall,
                        color = LifeOsColors.TextSecondary,
                        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                    )
                }
                itemsIndexed(
                    items = reversedCheckIns.take(3),
                    key = { _, item -> "checkin_${item.id}" },
                    contentType = { _, _ -> "checkin_row" }
                ) { _, record ->
                    CheckInCompactRow(record = record)
                }
            }
        }
    }

    if (showCheckInSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCheckInSheet = false },
            sheetState = sheetState,
            containerColor = LifeOsColors.SurfaceCard,
            contentColor = LifeOsColors.TextPrimary
        ) {
            CheckInBottomSheetContent(
                uiState = uiState,
                onSelectMood = onSelectMood,
                onSelectEnergy = onSelectEnergy,
                onSelectStress = onSelectStress,
                onToggleTag = onToggleTag,
                onSubmit = {
                    onSubmitCheckIn()
                    showCheckInSheet = false
                }
            )
        }
    }
}

@Composable
private fun CheckInMetricPill(
    label: String,
    valueText: String?,
    dotColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = LifeOsColors.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (valueText != null) dotColor.copy(alpha = 0.45f) else LifeOsColors.HairlineBorder
        ),
        modifier = modifier.pressScaleClickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = valueText?.let { "$label $it" } ?: label,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = LifeOsColors.TextPrimary,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}

@Composable
private fun ObsidianCapsuleTaskRow(
    task: TaskInstanceEntity,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val isDone = task.status == TaskStatus.DONE || task.status == TaskStatus.DONE_LATE
    val isMissed = task.status == TaskStatus.MISSED || (task.status == TaskStatus.OPEN && task.daysOverdue > 0)
    val completedLabel = remember(task.completedTs) {
        task.completedTs?.let { LifeOsFormatters.formatAmPmTime(it) }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = LifeOsColors.SurfaceCard,
        border = BorderStroke(
            1.dp,
            when {
                isDone -> LifeOsColors.Emerald.copy(alpha = 0.25f)
                isMissed -> LifeOsColors.Coral.copy(alpha = 0.35f)
                else -> LifeOsColors.HairlineBorder
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (isDone) LifeOsColors.Emerald else Color.Transparent)
                    .border(
                        width = 1.5.dp,
                        color = when {
                            isDone -> LifeOsColors.Emerald
                            isMissed -> LifeOsColors.Coral
                            else -> LifeOsColors.TextSecondary
                        },
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isDone) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isDone) LifeOsColors.TextSecondary else LifeOsColors.TextPrimary,
                    textDecoration = if (isDone) TextDecoration.LineThrough else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (completedLabel != null && isDone) {
                Text(
                    text = completedLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = LifeOsColors.Emerald
                )
            } else if (task.daysOverdue > 0 && !isDone) {
                Text(
                    text = "${task.daysOverdue}d late",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = LifeOsColors.Coral
                )
            }

            if (task.isExtra) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete extra task",
                        tint = LifeOsColors.TextSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CheckInCompactRow(record: CheckInRecord) {
    val timeLabel = remember(record.tsUtc) {
        Instant.ofEpochMilli(record.tsUtc)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = LifeOsColors.SurfaceCard,
        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = listOfNotNull(
                    record.mood?.let { "Mood $it/5" },
                    record.energy?.let { "Energy $it/5" },
                    record.stress?.let { "Stress $it/5" }
                ).joinToString(" • ").ifEmpty { "Check-in" },
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = LifeOsColors.TextPrimary
            )
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = LifeOsColors.TextSecondary
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckInBottomSheetContent(
    uiState: TodayUiState,
    onSelectMood: (Int) -> Unit,
    onSelectEnergy: (Int) -> Unit,
    onSelectStress: (Int) -> Unit,
    onToggleTag: (String) -> Unit,
    onSubmit: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Daily Check-In",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = LifeOsColors.TextPrimary
        )

        ScaleSelectorRow(
            label = "Mood",
            selectedValue = uiState.selectedMood,
            accent = LifeOsColors.Cyan,
            onSelect = onSelectMood
        )
        ScaleSelectorRow(
            label = "Energy",
            selectedValue = uiState.selectedEnergy,
            accent = LifeOsColors.Emerald,
            onSelect = onSelectEnergy
        )
        ScaleSelectorRow(
            label = "Stress",
            selectedValue = uiState.selectedStress,
            accent = LifeOsColors.Amber,
            onSelect = onSelectStress
        )

        if (uiState.availableTags.isNotEmpty()) {
            HorizontalDivider(thickness = 1.dp, color = LifeOsColors.Divider)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                uiState.availableTags.forEach { tag ->
                    val selected = tag in uiState.selectedTags
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) LifeOsColors.Cyan.copy(alpha = 0.16f) else LifeOsColors.SurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (selected) LifeOsColors.Cyan else LifeOsColors.HairlineBorder
                        ),
                        modifier = Modifier.pressScaleClickable { onToggleTag(tag) }
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) LifeOsColors.Cyan else LifeOsColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        Button(
            onClick = onSubmit,
            enabled = uiState.canSubmitCheckIn,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = LifeOsColors.Cyan,
                contentColor = Color.Black,
                disabledContainerColor = LifeOsColors.TrackSurface,
                disabledContentColor = LifeOsColors.TextSecondary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Save Check-In",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
private fun ScaleSelectorRow(
    label: String,
    selectedValue: Int?,
    accent: Color,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = LifeOsColors.TextPrimary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..5).forEach { value ->
                val active = selectedValue == value
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (active) accent else LifeOsColors.SurfaceElevated)
                        .border(
                            1.dp,
                            if (active) accent else LifeOsColors.HairlineBorder,
                            CircleShape
                        )
                        .pressScaleClickable { onSelect(value) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = value.toString(),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) Color.Black else LifeOsColors.TextSecondary
                    )
                }
            }
        }
    }
}

private fun parseSleepProgressFraction(formatted: String): Float {
    val totalHours = parseDurationHours(formatted)
    return (totalHours / 8f).coerceIn(0f, 1f)
}

private fun parseDurationHours(formatted: String): Float {
    val trimmed = formatted.trim()
    if (trimmed.isEmpty() || trimmed == "—") return 0f
    val hourMatch = Regex("(\\d+)h").find(trimmed)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
    val minMatch = Regex("(\\d+)m").find(trimmed)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
    return hourMatch + (minMatch / 60f)
}
