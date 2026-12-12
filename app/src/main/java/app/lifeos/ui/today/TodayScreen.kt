package app.lifeos.ui.today

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mood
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifeos.R
import app.lifeos.core.checkins.CheckInRecord
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.motivation.MotivationEngine
import app.lifeos.core.tasks.TaskStatus
import app.lifeos.ui.components.CapsuleProgressBar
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

@OptIn(ExperimentalMaterial3Api::class)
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
    val slogan = remember(motivationTags) { MotivationEngine.sloganForDay(motivationTags) }
    val stepFormatter = remember { NumberFormat.getIntegerInstance(Locale.US) }

    val sleepProgress = remember(glance.sleepDurationFormatted) {
        parseSleepProgressFraction(glance.sleepDurationFormatted)
    }
    val sleepGoalPct = remember(sleepProgress) {
        (sleepProgress * 100f).toInt().coerceIn(0, 100)
    }
    val tasksProgress = remember(glance.tasksDoneCount, glance.tasksTotalCount) {
        if (glance.tasksTotalCount > 0) {
            (glance.tasksDoneCount.toFloat() / glance.tasksTotalCount.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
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
    val reversedCheckIns = remember(uiState.todayCheckIns) { uiState.todayCheckIns.asReversed() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LifeOsColors.Canvas)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Compact Utility Top Row (Logo + Date left | Drive + Trends right)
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
                                .size(34.dp)
                                .clip(CircleShape)
                                .border(1.dp, LifeOsColors.HairlineBorder, CircleShape)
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
                                text = uiState.todayDate.ifEmpty { "TODAY" },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = LifeOsColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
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
                            color = LifeOsColors.SurfaceCard,
                            border = BorderStroke(1.dp, LifeOsColors.Cyan.copy(alpha = 0.35f)),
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
                                    color = LifeOsColors.TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // 2. Full-Width Unobstructed Greeting + Slogan (zero truncation/overlap)
            item(key = "greeting_hero", contentType = "greeting") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(18.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(LifeOsColors.Indigo, LifeOsColors.Cyan)
                                        )
                                    )
                            )
                            Text(
                                text = slogan,
                                style = MaterialTheme.typography.bodySmall,
                                color = LifeOsColors.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 3. Asymmetric Bento Hero: Left = Sleep Arc Gauge, Right = Screen Time + Steps
            item(key = "bento_hero", contentType = "bento_hero") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier
                            .weight(0.50f)
                            .fillMaxHeight()
                            .pressScaleClickable(onClick = onOpenSleep)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.NightsStay,
                                        contentDescription = null,
                                        tint = LifeOsColors.Cyan,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "SLEEP",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LifeOsColors.TextSecondary
                                    )
                                }
                                Text(
                                    text = if (glance.sleepVerified) "Verified" else "Est",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (glance.sleepVerified) {
                                        LifeOsColors.Emerald
                                    } else {
                                        LifeOsColors.Cyan
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            SleepArcGauge(
                                progress = sleepProgress,
                                size = 122.dp,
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
                                        text = if (sleepGoalPct > 0) "$sleepGoalPct% goal" else "No log",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = LifeOsColors.TextSecondary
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

                    Column(
                        modifier = Modifier
                            .weight(0.50f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = LifeOsColors.SurfaceCard,
                            border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressScaleClickable(onClick = onOpenScreenTime)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PhoneAndroid,
                                        contentDescription = null,
                                        tint = LifeOsColors.Amber,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "SCREEN TIME",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LifeOsColors.TextSecondary
                                    )
                                }

                                Text(
                                    text = glance.screenTimeFormatted,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = LifeOsColors.TextPrimary,
                                    maxLines = 1
                                )

                                if (screenSparklinePoints.size >= 2) {
                                    ObsidianSplineChart(
                                        days = screenSparklinePoints,
                                        selectedDate = uiState.todayDate,
                                        lineStartColor = LifeOsColors.Amber,
                                        lineEndColor = LifeOsColors.AmberLight,
                                        onSelectDate = { onOpenScreenTime() },
                                        chartHeight = 42.dp,
                                        showAxisTicks = false,
                                        showDayLabels = false
                                    )
                                } else {
                                    Text(
                                        text = uiState.weeklyTrendsPreview.screenTime.deltaText ?: "Tap for app breakdown",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LifeOsColors.Amber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = LifeOsColors.SurfaceCard,
                            border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.DirectionsWalk,
                                        contentDescription = null,
                                        tint = LifeOsColors.Emerald,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "STEPS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LifeOsColors.TextSecondary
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

            // 4. Quick Check-In Launcher Row
            item(key = "checkin_launcher", contentType = "checkin_launcher") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressScaleClickable { showCheckInSheet = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(LifeOsColors.Cyan.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mood,
                                    contentDescription = null,
                                    tint = LifeOsColors.Cyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Quick Check-In",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = LifeOsColors.TextPrimary
                                )
                                Text(
                                    text = if (glance.checkInCount > 0) {
                                        "${glance.checkInCount} today • ${glance.moodEnergySummary}"
                                    } else {
                                        "Log mood, energy & stress in 3 taps"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = LifeOsColors.TextSecondary
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = LifeOsColors.Cyan.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "Log",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = LifeOsColors.Cyan,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // 5. Missed Yesterday Callout
            if (uiState.missedYesterdayTasks.isNotEmpty()) {
                item(key = "missed_yesterday", contentType = "missed_yesterday") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = LifeOsColors.Coral.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, LifeOsColors.Coral.copy(alpha = 0.35f)),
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
                                text = "${uiState.missedYesterdayTasks.size} carried over from ${uiState.yesterdayDate}",
                                style = MaterialTheme.typography.bodySmall,
                                color = LifeOsColors.Coral
                            )
                        }
                    }
                }
            }

            // 6. Tasks Card Header + Capsule Completion Bar
            item(key = "tasks_header", contentType = "tasks_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TODAY'S TASKS",
                            style = MaterialTheme.typography.labelMedium,
                            color = LifeOsColors.TextSecondary
                        )
                        Text(
                            text = "${glance.tasksDoneCount}/${glance.tasksTotalCount}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = LifeOsColors.Emerald
                        )
                    }
                    CapsuleProgressBar(
                        progress = tasksProgress,
                        startColor = LifeOsColors.Emerald,
                        endColor = LifeOsColors.EmeraldLight,
                        height = 6.dp
                    )
                }
            }

            // 7. Flat 120fps LazyColumn Task Items
            if (uiState.todayTasks.isEmpty()) {
                item(key = "tasks_empty", contentType = "tasks_empty") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No tasks scheduled yet. Add a quick focus task below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LifeOsColors.TextSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = uiState.todayTasks,
                    key = { _, item -> item.id },
                    contentType = { _, _ -> "task_row" }
                ) { _, task ->
                    ObsidianTaskRow(
                        task = task,
                        onToggle = { onToggleTask(task) },
                        onDelete = { onDeleteExtraTask(task.id) }
                    )
                }
            }

            // 8. Inline Quick-Add Task Row
            item(key = "add_extra_task", contentType = "add_task") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BasicTextField(
                            value = extraTaskInput,
                            onValueChange = { extraTaskInput = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = LifeOsColors.TextPrimary
                            ),
                            cursorBrush = SolidColor(LifeOsColors.Emerald),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    val trimmed = extraTaskInput.trim()
                                    if (trimmed.isNotEmpty()) {
                                        onAddExtraTask(trimmed)
                                        extraTaskInput = ""
                                    }
                                }
                            ),
                            decorationBox = { innerTextField ->
                                if (extraTaskInput.isEmpty()) {
                                    Text(
                                        text = "Add a priority task for today...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LifeOsColors.TextSecondary
                                    )
                                }
                                innerTextField()
                            },
                            modifier = Modifier.weight(1f)
                        )

                        val canAdd = extraTaskInput.isNotBlank()
                        Surface(
                            shape = CircleShape,
                            color = if (canAdd) LifeOsColors.Emerald else LifeOsColors.TrackSurface,
                            modifier = Modifier
                                .size(34.dp)
                                .pressScaleClickable(enabled = canAdd) {
                                    val trimmed = extraTaskInput.trim()
                                    if (trimmed.isNotEmpty()) {
                                        onAddExtraTask(trimmed)
                                        extraTaskInput = ""
                                    }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Add task",
                                    tint = if (canAdd) Color.Black else LifeOsColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 9. Recent Check-ins strip
            if (reversedCheckIns.isNotEmpty()) {
                item(key = "hdr_checkins", contentType = "header") {
                    Text(
                        text = "RECENT CHECK-INS",
                        style = MaterialTheme.typography.labelMedium,
                        color = LifeOsColors.TextSecondary,
                        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                    )
                }
                itemsIndexed(
                    items = reversedCheckIns.take(4),
                    key = { _, item -> "checkin_${item.id}" },
                    contentType = { _, _ -> "checkin_row" }
                ) { _, record ->
                    CheckInCompactRow(record = record)
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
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
private fun ObsidianTaskRow(
    task: TaskInstanceEntity,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val isDone = task.status == TaskStatus.DONE || task.status == TaskStatus.DONE_LATE
    val isMissed = task.status == TaskStatus.MISSED || (task.status == TaskStatus.OPEN && task.daysOverdue > 0)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = LifeOsColors.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (isMissed && !isDone) LifeOsColors.Coral.copy(alpha = 0.32f) else LifeOsColors.HairlineBorder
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
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (task.daysOverdue > 0 && !isDone) {
                    Text(
                        text = "${task.daysOverdue}d overdue",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = LifeOsColors.Coral
                    )
                }
            }

            if (task.isExtra) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete extra task",
                        tint = LifeOsColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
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
            .format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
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
            text = "Quick Check-In",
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
            shape = RoundedCornerShape(16.dp),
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
    val trimmed = formatted.trim()
    if (trimmed.isEmpty() || trimmed == "—") return 0f
    val hourMatch = Regex("(\\d+)h").find(trimmed)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
    val minMatch = Regex("(\\d+)m").find(trimmed)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
    val totalHours = hourMatch + (minMatch / 60f)
    return (totalHours / 8f).coerceIn(0f, 1f)
}
