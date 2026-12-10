package app.lifeos.ui.today

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lifeos.core.checkins.CheckInRecord
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.rollups.WeeklyTrendsReport
import app.lifeos.core.tasks.TaskStatus
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TodayScreen(
    uiState: TodayUiState,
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
    onOpenWebsites: () -> Unit = {},
    onOpenSleep: () -> Unit = {},
    onOpenScreenTime: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var extraTaskInput by rememberSaveable { mutableStateOf("") }

    val glance = uiState.glance
    val pendingTasksCount = (glance.tasksTotalCount - glance.tasksDoneCount).coerceAtLeast(0)
    val overdueCount = uiState.todayTasks.count {
        it.status == TaskStatus.OPEN && it.daysOverdue > 0
    }
    val tasksSubtitle = when {
        glance.tasksTotalCount == 0 -> "No tasks today"
        overdueCount > 0 -> "$pendingTasksCount open • $overdueCount overdue"
        pendingTasksCount == 0 -> "All tasks done"
        else -> "$pendingTasksCount pending"
    }
    val hasDriveStrip = !uiState.driveSyncStatusText.isNullOrBlank()

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = "Today",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    if (uiState.todayDate.isNotEmpty()) {
                        Text(
                            text = uiState.todayDate,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
            // 1. 2x2 Mindful grouped glance grid (backed by daily_rollups only)
            item(key = "glance_row_top") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
                ) {
                    Surface(
                        shape = LifeOsGroupedShapes.GridTopLeft,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .weight(1f)
                            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                            .clickable(onClick = onOpenSleep)
                    ) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = glance.sleepDurationFormatted,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Sleep • ${glance.sleepSubtitle}",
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
                        modifier = Modifier
                            .weight(1f)
                            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                            .clickable(onClick = onOpenScreenTime)
                    ) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = glance.screenTimeFormatted,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Screen • ${glance.screenSubtitle}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            item(key = "glance_row_bottom") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
                ) {
                    Surface(
                        shape = LifeOsGroupedShapes.GridBottomLeft,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "${glance.tasksDoneCount} / ${glance.tasksTotalCount}",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tasksSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (overdueCount > 0) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = LifeOsGroupedShapes.GridBottomRight,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = glance.moodEnergySummary,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Check-ins (${glance.checkInCount})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 1a. Compact Activity & Extras card (Steps, Notifications, Websites)
            item(key = "activity_extras_card") {
                ActivityExtrasCard(
                    stepCount = glance.stepCount,
                    notificationCount = glance.notificationCount,
                    webVisitCount = glance.webVisitCount,
                    onOpenWebsites = onOpenWebsites,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            // 1b. Compact Weekly Trends card
            item(key = "weekly_trends_preview_card") {
                WeeklyTrendsPreviewCard(
                    report = uiState.weeklyTrendsPreview,
                    shape = if (hasDriveStrip) {
                        LifeOsGroupedShapes.VerticalTop
                    } else {
                        LifeOsGroupedShapes.SingleItem
                    },
                    onClick = onOpenWeeklyTrends,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            // 1c. Compact Drive Backup status strip
            if (hasDriveStrip) {
                item(key = "drive_sync_status_strip") {
                    DriveSyncStatusStrip(
                        statusText = uiState.driveSyncStatusText.orEmpty(),
                        hasError = uiState.driveSyncHasError,
                        onClick = onOpenDriveBackup
                    )
                }
            }

            // 2. Read-only Missed Yesterday strip (only when yesterday has missed recurring defaults)
            if (uiState.missedYesterdayTasks.isNotEmpty()) {
                item(key = "missed_yesterday_strip") {
                    Surface(
                        shape = LifeOsGroupedShapes.SingleItem,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "MISSED YESTERDAY (${uiState.yesterdayDate})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                uiState.missedYesterdayTasks.forEach { missed ->
                                    Surface(
                                        shape = LifeOsGroupedShapes.VerticalMiddle,
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                                    ) {
                                        Text(
                                            text = missed.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Today's Tasks section
            item(key = "hdr_tasks") {
                SectionHeader("TODAY'S TASKS")
            }

            if (uiState.todayTasks.isEmpty()) {
                item(key = "empty_tasks") {
                    Surface(
                        shape = LifeOsGroupedShapes.VerticalTop,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No tasks for today yet. Add an extra task below or configure daily templates in More.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding)
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = uiState.todayTasks,
                    key = { _, item -> "task_${item.id}" }
                ) { index, task ->
                    val shape = if (index == 0) {
                        LifeOsGroupedShapes.VerticalTop
                    } else {
                        LifeOsGroupedShapes.VerticalMiddle
                    }
                    TaskRowCard(
                        task = task,
                        shape = shape,
                        onToggle = { onToggleTask(task) },
                        onDelete = if (task.isExtra) {
                            { onDeleteExtraTask(task.id) }
                        } else {
                            null
                        }
                    )
                }
            }

            // Quick-add extra task bar (bottom of Tasks group)
            item(key = "quick_add_extra") {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalBottom,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = LifeOsDimens.ListTileHorizontalPadding,
                            vertical = 10.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = extraTaskInput,
                            onValueChange = { extraTaskInput = it },
                            placeholder = { Text("Quick-add extra task...") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (extraTaskInput.isNotBlank()) {
                                        onAddExtraTask(extraTaskInput)
                                        extraTaskInput = ""
                                    }
                                }
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalIconButton(
                            onClick = {
                                if (extraTaskInput.isNotBlank()) {
                                    onAddExtraTask(extraTaskInput)
                                    extraTaskInput = ""
                                }
                            },
                            enabled = extraTaskInput.isNotBlank()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Add extra task"
                            )
                        }
                    }
                }
            }

            // 4. One-Tap Check-In section
            item(key = "hdr_checkin") {
                SectionHeader("QUICK CHECK-IN")
            }

            item(key = "checkin_card") {
                val cardShape = if (uiState.todayCheckIns.isEmpty()) {
                    LifeOsGroupedShapes.SingleItem
                } else {
                    LifeOsGroupedShapes.VerticalTop
                }
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RatingScaleRow(
                            label = "Mood",
                            selected = uiState.selectedMood,
                            onSelect = onSelectMood
                        )
                        RatingScaleRow(
                            label = "Energy",
                            selected = uiState.selectedEnergy,
                            onSelect = onSelectEnergy
                        )
                        RatingScaleRow(
                            label = "Stress",
                            selected = uiState.selectedStress,
                            onSelect = onSelectStress
                        )

                        Text(
                            text = "Context tags (optional)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            uiState.availableTags.forEach { tag ->
                                FilterChip(
                                    selected = tag in uiState.selectedTags,
                                    onClick = { onToggleTag(tag) },
                                    label = { Text(tag) }
                                )
                            }
                        }

                        Button(
                            onClick = onSubmitCheckIn,
                            enabled = uiState.canSubmitCheckIn,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Log Check-In")
                        }
                    }
                }
            }

            // Recent check-ins today
            if (uiState.todayCheckIns.isNotEmpty()) {
                val reversed = uiState.todayCheckIns.asReversed()
                itemsIndexed(
                    items = reversed,
                    key = { _, item -> "checkin_${item.id}" }
                ) { index, checkIn ->
                    val shape = if (index == reversed.lastIndex) {
                        LifeOsGroupedShapes.VerticalBottom
                    } else {
                        LifeOsGroupedShapes.VerticalMiddle
                    }
                    CheckInHistoryRow(record = checkIn, shape = shape)
                }
            }
        }
    }
}

@Composable
private fun ActivityExtrasCard(
    stepCount: Int,
    notificationCount: Int,
    webVisitCount: Int,
    onOpenWebsites: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = LifeOsGroupedShapes.SingleItem,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                vertical = LifeOsDimens.ListTileVerticalPadding
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "ACTIVITY & EXTRAS",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActivityExtraStatCell(
                    icon = Icons.AutoMirrored.Rounded.DirectionsWalk,
                    value = String.format(Locale.US, "%,d", stepCount),
                    label = "Steps",
                    onClick = null,
                    modifier = Modifier.weight(1f)
                )
                ActivityExtraStatCell(
                    icon = Icons.Rounded.NotificationsNone,
                    value = notificationCount.toString(),
                    label = "Notifs",
                    onClick = null,
                    modifier = Modifier.weight(1f)
                )
                ActivityExtraStatCell(
                    icon = Icons.Rounded.Language,
                    value = "$webVisitCount ${if (webVisitCount == 1) "visit" else "visits"}",
                    label = "Websites",
                    onClick = onOpenWebsites,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ActivityExtraStatCell(
    icon: ImageVector,
    value: String,
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val cellModifier = if (onClick != null) {
        modifier.clickable(onClick = onClick)
    } else {
        modifier
    }

    Column(
        modifier = cellModifier.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WeeklyTrendsPreviewCard(
    report: WeeklyTrendsReport,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val summaryParts = buildList {
        if (report.sleepDuration.hasEnoughData) {
            add("Sleep ${report.sleepDuration.formattedValue}")
        }
        if (report.screenTime.hasEnoughData) {
            add("Screen ${report.screenTime.formattedValue}")
        }
        if (report.taskCompletion.hasEnoughData) {
            add("Tasks ${report.taskCompletion.formattedValue}")
        }
    }
    val subtitle = if (summaryParts.isNotEmpty()) {
        summaryParts.joinToString(" • ")
    } else {
        "7-day averages: not enough data yet"
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                vertical = LifeOsDimens.ListTileVerticalPadding
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Weekly Trends",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DriveSyncStatusStrip(
    statusText: String,
    hasError: Boolean,
    onClick: () -> Unit
) {
    val containerColor = if (hasError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val contentColor = if (hasError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = LifeOsGroupedShapes.VerticalBottom,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                vertical = 10.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (hasError) Icons.Rounded.WarningAmber else Icons.Rounded.CloudDone,
                contentDescription = null,
                tint = contentColor
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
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

@Composable
private fun TaskRowCard(
    task: TaskInstanceEntity,
    shape: Shape,
    onToggle: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val isDone = task.status == TaskStatus.DONE || task.status == TaskStatus.DONE_LATE
    val isLate = task.status == TaskStatus.DONE_LATE

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                vertical = LifeOsDimens.ListTileVerticalPadding
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (isDone) "Completed" else "Open",
                tint = if (isDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (isDone) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )

                val subtitleParts = buildList {
                    if (task.daysOverdue > 0) {
                        add("+${task.daysOverdue}d overdue (from ${task.originDate})")
                    }
                    if (isLate) {
                        add("Done late")
                    } else if (task.isExtra) {
                        add("Extra")
                    }
                }
                if (subtitleParts.isNotEmpty()) {
                    Text(
                        text = subtitleParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (task.daysOverdue > 0 && !isDone) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete extra task",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RatingScaleRow(
    label: String,
    selected: Int?,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (1..5).forEach { value ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text(value.toString()) }
                )
            }
        }
    }
}

@Composable
private fun CheckInHistoryRow(
    record: CheckInRecord,
    shape: Shape
) {
    val timeText = Instant.ofEpochMilli(record.tsUtc)
        .atOffset(ZoneOffset.ofTotalSeconds(record.tzOffsetMin * 60))
        .format(TIME_FORMATTER)

    val metrics = buildList {
        record.mood?.let { add("M:$it") }
        record.energy?.let { add("E:$it") }
        record.stress?.let { add("S:$it") }
    }.joinToString("  ")

    val tagsText = if (record.tags.isNotEmpty()) {
        " • ${record.tags.joinToString(", ")}"
    } else {
        ""
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                vertical = 10.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "$metrics$tagsText",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = timeText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private val TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.US)
