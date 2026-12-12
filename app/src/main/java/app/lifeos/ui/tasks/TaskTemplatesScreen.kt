package app.lifeos.ui.tasks

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.lifeos.core.db.entity.TaskTemplateEntity
import app.lifeos.core.tasks.TaskRecurrence
import java.util.Locale

private val RitualBg = Color(0xFF000000)
private val RitualCard = Color(0xFF0A0C10)
private val RitualCardBorder = Color(0xFF191E29)
private val RitualMint = Color(0xFF10B981)
private val RitualBlue = Color(0xFF38BDF8)
private val RitualTextPrimary = Color(0xFFF3F4F6)
private val RitualTextSecondary = Color(0xFF9CA3AF)
private val RitualTextMuted = Color(0xFF6B7280)

@Composable
fun TaskTemplatesScreen(
    uiState: TaskTemplatesUiState,
    onCreateTemplate: (String, String) -> Unit,
    onUpdateTemplate: (TaskTemplateEntity, String, String) -> Unit,
    onSetArchived: (TaskTemplateEntity, Boolean) -> Unit,
    onMoveTemplate: (Long, Boolean) -> Unit,
    onToggleShowArchived: (Boolean) -> Unit,
    onToggleReminder: (Boolean) -> Unit,
    onSelectReminderTime: (Int, Int) -> Unit,
    onBack: () -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<TaskTemplateEntity?>(null) }
    var showTimeDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RitualBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Executive Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = RitualCard,
                    border = BorderStroke(1.dp, RitualCardBorder),
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = RitualTextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = "Task Rituals",
                        color = RitualTextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Daily & weekday recurring focus",
                        color = RitualTextMuted,
                        fontSize = 12.sp
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = RitualMint.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, RitualMint.copy(alpha = 0.35f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { showCreateDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "New ritual",
                        tint = RitualMint,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "New",
                        color = RitualMint,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Daily Reminder Hero Card
            item(key = "daily_reminder_schedule") {
                DailyReminderScheduleCard(
                    enabled = uiState.taskReminderEnabled,
                    hour = uiState.taskReminderHour,
                    minute = uiState.taskReminderMinute,
                    onToggle = onToggleReminder,
                    onOpenTimePicker = { showTimeDialog = true }
                )
            }

            item(key = "hdr_active") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "ACTIVE RITUALS",
                        color = RitualTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.9.sp
                    )
                    Text(
                        text = "${uiState.activeTemplates.size}",
                        color = RitualMint,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }

            if (uiState.activeTemplates.isEmpty()) {
                item(key = "empty_active") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = RitualCard,
                        border = BorderStroke(1.dp, RitualCardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "No daily rituals yet",
                                color = RitualTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Tap + New to create habits that automatically appear each morning.",
                                color = RitualTextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = uiState.activeTemplates,
                    key = { _, item -> item.id }
                ) { index, template ->
                    RitualTemplateRowCard(
                        template = template,
                        canMoveUp = index > 0,
                        canMoveDown = index < uiState.activeTemplates.lastIndex,
                        onEdit = { editingTemplate = template },
                        onMoveUp = { onMoveTemplate(template.id, true) },
                        onMoveDown = { onMoveTemplate(template.id, false) },
                        onToggleArchive = { onSetArchived(template, true) }
                    )
                }
            }

            if (uiState.archivedTemplates.isNotEmpty()) {
                item(key = "hdr_archived") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "ARCHIVED (${uiState.archivedTemplates.size})",
                            color = RitualTextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.9.sp
                        )
                        TextButton(onClick = { onToggleShowArchived(!uiState.showArchived) }) {
                            Text(
                                text = if (uiState.showArchived) "Hide" else "Show",
                                color = RitualBlue,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                if (uiState.showArchived) {
                    itemsIndexed(
                        items = uiState.archivedTemplates,
                        key = { _, item -> item.id }
                    ) { _, template ->
                        RitualTemplateRowCard(
                            template = template,
                            canMoveUp = false,
                            canMoveDown = false,
                            onEdit = { editingTemplate = template },
                            onMoveUp = {},
                            onMoveDown = {},
                            onToggleArchive = { onSetArchived(template, false) }
                        )
                    }
                }
            }

            item(key = "bottom_pad") {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showCreateDialog) {
        RitualEditorDialog(
            dialogTitle = "New Daily Ritual",
            initialTitle = "",
            initialRecurrence = TaskRecurrence.DAILY,
            onDismiss = { showCreateDialog = false },
            onSave = { title, recurrence ->
                onCreateTemplate(title, recurrence)
                showCreateDialog = false
            }
        )
    }

    val currentEdit = editingTemplate
    if (currentEdit != null) {
        RitualEditorDialog(
            dialogTitle = "Edit Ritual",
            initialTitle = currentEdit.title,
            initialRecurrence = currentEdit.recurrence,
            onDismiss = { editingTemplate = null },
            onSave = { title, recurrence ->
                onUpdateTemplate(currentEdit, title, recurrence)
                editingTemplate = null
            }
        )
    }

    if (showTimeDialog) {
        ReminderTimePickerDialog(
            initialHour = uiState.taskReminderHour,
            initialMinute = uiState.taskReminderMinute,
            onDismiss = { showTimeDialog = false },
            onConfirm = { h, m ->
                onSelectReminderTime(h, m)
                showTimeDialog = false
            }
        )
    }
}

@Composable
private fun DailyReminderScheduleCard(
    enabled: Boolean,
    hour: Int,
    minute: Int,
    onToggle: (Boolean) -> Unit,
    onOpenTimePicker: () -> Unit
) {
    val formattedTime = formatTimeAmPm(hour, minute)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = RitualCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) RitualMint.copy(alpha = 0.28f) else RitualCardBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (enabled) RitualMint.copy(alpha = 0.14f) else Color(0xFF141822),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (enabled) {
                                    Icons.Rounded.NotificationsActive
                                } else {
                                    Icons.Rounded.NotificationsOff
                                },
                                contentDescription = null,
                                tint = if (enabled) RitualMint else RitualTextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Daily Reminder",
                            color = RitualTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (enabled) {
                                "$formattedTime daily ritual nudge"
                            } else {
                                "Notifications paused"
                            },
                            color = if (enabled) RitualTextSecondary else RitualTextMuted,
                            fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }

                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = RitualMint,
                        uncheckedThumbColor = RitualTextSecondary,
                        uncheckedTrackColor = Color(0xFF161B26),
                        uncheckedBorderColor = RitualCardBorder
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Trigger time",
                    color = RitualTextSecondary,
                    fontSize = 13.sp
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF111622),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (enabled) RitualMint.copy(alpha = 0.35f) else RitualCardBorder
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenTimePicker)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "Choose reminder time",
                            tint = if (enabled) RitualMint else RitualTextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = formattedTime,
                            color = if (enabled) RitualMint else RitualTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RitualTemplateRowCard(
    template: TaskTemplateEntity,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleArchive: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "ritual_card_scale"
    )
    val isDaily = template.recurrence == TaskRecurrence.DAILY
    val accent = if (isDaily) RitualMint else RitualBlue

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = RitualCard,
        border = BorderStroke(1.dp, RitualCardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onEdit
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(26.dp)
                    .background(
                        color = if (template.archived) RitualTextMuted else accent,
                        shape = CircleShape
                    )
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = template.title,
                    color = if (template.archived) RitualTextMuted else RitualTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (isDaily) "Daily" else "Weekdays",
                    color = if (template.archived) RitualTextMuted else accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (!template.archived) {
                IconButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "Move up",
                        tint = if (canMoveUp) RitualTextSecondary else Color(0xFF2B3140),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Move down",
                        tint = if (canMoveDown) RitualTextSecondary else Color(0xFF2B3140),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            IconButton(
                onClick = onEdit,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Edit",
                    tint = RitualTextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }

            IconButton(
                onClick = onToggleArchive,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = if (template.archived) {
                        Icons.Rounded.Unarchive
                    } else {
                        Icons.Rounded.Archive
                    },
                    contentDescription = if (template.archived) "Restore" else "Archive",
                    tint = RitualTextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun RitualEditorDialog(
    dialogTitle: String,
    initialTitle: String,
    initialRecurrence: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var recurrence by remember(initialRecurrence) { mutableStateOf(initialRecurrence) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = RitualCard,
            border = BorderStroke(1.dp, RitualCardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = dialogTitle,
                    color = RitualTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = {
                        Text(
                            text = "e.g. Morning deep work block",
                            color = RitualTextMuted
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = RitualTextPrimary,
                        unfocusedTextColor = RitualTextPrimary,
                        focusedContainerColor = Color(0xFF0E131D),
                        unfocusedContainerColor = Color(0xFF0E131D),
                        focusedBorderColor = RitualMint,
                        unfocusedBorderColor = RitualCardBorder,
                        cursorColor = RitualMint
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "CADENCE",
                        color = RitualTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RecurrenceOptionPill(
                            label = "Daily",
                            selected = recurrence == TaskRecurrence.DAILY,
                            accent = RitualMint,
                            modifier = Modifier.weight(1f),
                            onClick = { recurrence = TaskRecurrence.DAILY }
                        )
                        RecurrenceOptionPill(
                            label = "Weekdays",
                            selected = recurrence == TaskRecurrence.WEEKDAYS,
                            accent = RitualBlue,
                            modifier = Modifier.weight(1f),
                            onClick = { recurrence = TaskRecurrence.WEEKDAYS }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = RitualTextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(title, recurrence) },
                        enabled = title.trim().isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RitualMint,
                            contentColor = Color.Black,
                            disabledContainerColor = Color(0xFF1A2230),
                            disabledContentColor = RitualTextMuted
                        )
                    ) {
                        Text(
                            text = "Save Ritual",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecurrenceOptionPill(
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else Color(0xFF0E131D),
        border = BorderStroke(1.dp, if (selected) accent.copy(alpha = 0.6f) else RitualCardBorder),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) accent else RitualTextSecondary,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}

@Composable
private fun ReminderTimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    var hour24 by remember(initialHour) { mutableIntStateOf(initialHour.coerceIn(0, 23)) }
    var minute by remember(initialMinute) { mutableIntStateOf(initialMinute.coerceIn(0, 59)) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = RitualCard,
            border = BorderStroke(1.dp, RitualCardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Reminder Time",
                    color = RitualTextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Text(
                    text = formatTimeAmPm(hour24, minute),
                    color = RitualMint,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TimeStepColumn(
                        label = "Hour",
                        modifier = Modifier.weight(1f),
                        onMinus = { hour24 = (hour24 + 23) % 24 },
                        onPlus = { hour24 = (hour24 + 1) % 24 }
                    )
                    TimeStepColumn(
                        label = "Minute",
                        modifier = Modifier.weight(1f),
                        onMinus = { minute = (minute + 55) % 60 },
                        onPlus = { minute = (minute + 5) % 60 }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(7 to 30, 8 to 0, 9 to 0, 21 to 0).forEach { (presetH, presetM) ->
                        val active = hour24 == presetH && minute == presetM
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) RitualMint.copy(alpha = 0.16f) else Color(0xFF0E131D),
                            border = BorderStroke(1.dp, if (active) RitualMint else RitualCardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    hour24 = presetH
                                    minute = presetM
                                }
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = formatTimeAmPm(presetH, presetM).replace(":00", ""),
                                    color = if (active) RitualMint else RitualTextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = RitualTextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(hour24, minute) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RitualMint,
                            contentColor = Color.Black
                        )
                    ) {
                        Text("Set Time", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeStepColumn(
    label: String,
    modifier: Modifier = Modifier,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0E131D),
        border = BorderStroke(1.dp, RitualCardBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(label, color = RitualTextMuted, fontSize = 11.sp)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = RitualCard,
                    border = BorderStroke(1.dp, RitualCardBorder),
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onMinus)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("-", color = RitualTextPrimary, fontSize = 18.sp)
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = RitualCard,
                    border = BorderStroke(1.dp, RitualCardBorder),
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onPlus)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("+", color = RitualTextPrimary, fontSize = 18.sp)
                    }
                }
            }
        }
    }
}

private fun formatTimeAmPm(hour24: Int, minute: Int): String {
    val cleanH = hour24.coerceIn(0, 23)
    val cleanM = minute.coerceIn(0, 59)
    val amPm = if (cleanH < 12) "AM" else "PM"
    val hour12 = when (val mod = cleanH % 12) {
        0 -> 12
        else -> mod
    }
    return String.format(Locale.US, "%d:%02d %s", hour12, cleanM, amPm)
}
