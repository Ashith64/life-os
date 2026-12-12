package app.lifeos.ui.tasks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.DragHandle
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.lifeos.core.db.entity.TaskTemplateEntity
import app.lifeos.core.tasks.TaskRecurrence
import app.lifeos.ui.components.DraggableOrderColumn
import app.lifeos.ui.components.SlidingTimePickerDialog
import app.lifeos.ui.components.format24hAndAmPm
import app.lifeos.ui.theme.LifeOsColors

private val RitualBg = LifeOsColors.Canvas
private val RitualCard = LifeOsColors.SurfaceCard
private val RitualCardBorder = LifeOsColors.HairlineBorder
private val RitualMint = LifeOsColors.Emerald
private val RitualBlue = LifeOsColors.Cyan
private val RitualTextPrimary = LifeOsColors.TextPrimary
private val RitualTextSecondary = LifeOsColors.TextSecondary
private val RitualTextMuted = Color(0xFF6B7280)

@Composable
fun TaskTemplatesScreen(
    uiState: TaskTemplatesUiState,
    onCreateTemplate: (String, String, Boolean, Int, Int) -> Unit,
    onUpdateTemplate: (TaskTemplateEntity, String, String, Boolean, Int, Int) -> Unit,
    onSetTemplateReminder: (TaskTemplateEntity, Boolean, Int, Int) -> Unit,
    onSetArchived: (TaskTemplateEntity, Boolean) -> Unit,
    onReorderTemplates: (List<Long>) -> Unit,
    onToggleShowArchived: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<TaskTemplateEntity?>(null) }
    var reminderPickerTemplate by remember { mutableStateOf<TaskTemplateEntity?>(null) }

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
                        text = "Drag handle to reorder • Per-task alarms",
                        color = RitualTextMuted,
                        fontSize = 12.sp
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = RitualBlue.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, RitualBlue.copy(alpha = 0.35f)),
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
                        tint = RitualBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "New",
                        color = RitualBlue,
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
            item(key = "hdr_active") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 2.dp),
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
                        color = RitualBlue,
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
                                text = "Tap + New to create recurring tasks with custom reminder times.",
                                color = RitualTextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            } else {
                item(key = "active_draggable_list") {
                    DraggableOrderColumn(
                        items = uiState.activeTemplates,
                        itemKey = { it.id },
                        onReorder = onReorderTemplates,
                        spacing = 10.dp
                    ) { template, isDragging, dragHandleModifier ->
                        RitualTemplateRowCard(
                            template = template,
                            isDragging = isDragging,
                            dragHandleModifier = dragHandleModifier,
                            onEdit = { editingTemplate = template },
                            onClickReminder = { reminderPickerTemplate = template },
                            onToggleArchive = { onSetArchived(template, true) }
                        )
                    }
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
                            isDragging = false,
                            dragHandleModifier = Modifier,
                            onEdit = { editingTemplate = template },
                            onClickReminder = {},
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
            initialReminderEnabled = true,
            initialReminderHour = 8,
            initialReminderMinute = 0,
            onDismiss = { showCreateDialog = false },
            onSave = { title, recurrence, remEnabled, remHour, remMin ->
                onCreateTemplate(title, recurrence, remEnabled, remHour, remMin)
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
            initialReminderEnabled = currentEdit.reminderEnabled,
            initialReminderHour = currentEdit.reminderHour,
            initialReminderMinute = currentEdit.reminderMinute,
            onDismiss = { editingTemplate = null },
            onSave = { title, recurrence, remEnabled, remHour, remMin ->
                onUpdateTemplate(currentEdit, title, recurrence, remEnabled, remHour, remMin)
                editingTemplate = null
            }
        )
    }

    val pickerTarget = reminderPickerTemplate
    if (pickerTarget != null) {
        SlidingTimePickerDialog(
            title = pickerTarget.title,
            accentColor = RitualBlue,
            initialHour = pickerTarget.reminderHour,
            initialMinute = pickerTarget.reminderMinute,
            showEnableSwitch = true,
            initialEnabled = pickerTarget.reminderEnabled,
            onDismiss = { reminderPickerTemplate = null },
            onConfirm = { enabled, hour, minute ->
                onSetTemplateReminder(pickerTarget, enabled, hour, minute)
                reminderPickerTemplate = null
            }
        )
    }
}

@Composable
private fun RitualTemplateRowCard(
    template: TaskTemplateEntity,
    isDragging: Boolean,
    dragHandleModifier: Modifier,
    onEdit: () -> Unit,
    onClickReminder: () -> Unit,
    onToggleArchive: () -> Unit
) {
    val isDaily = template.recurrence == TaskRecurrence.DAILY
    val accent = if (isDaily) RitualMint else RitualBlue
    val timeLabel = format24hAndAmPm(template.reminderHour, template.reminderMinute).first

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDragging) Color(0xFF101521) else RitualCard,
        border = BorderStroke(
            width = if (isDragging) 1.5.dp else 1.dp,
            color = if (isDragging) RitualBlue else RitualCardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onEdit)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!template.archived) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = dragHandleModifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = "Drag to reorder",
                        tint = if (isDragging) RitualBlue else RitualTextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }

            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(28.dp)
                    .background(
                        color = if (template.archived) RitualTextMuted else accent,
                        shape = CircleShape
                    )
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = template.title,
                    color = if (template.archived) RitualTextMuted else RitualTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isDaily) "Daily" else "Weekdays",
                    color = if (template.archived) RitualTextMuted else accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (!template.archived) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (template.reminderEnabled) {
                        RitualBlue.copy(alpha = 0.14f)
                    } else {
                        Color(0xFF121621)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (template.reminderEnabled) {
                            RitualBlue.copy(alpha = 0.42f)
                        } else {
                            RitualCardBorder
                        }
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onClickReminder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (template.reminderEnabled) {
                                Icons.Rounded.NotificationsActive
                            } else {
                                Icons.Rounded.NotificationsOff
                            },
                            contentDescription = "Set task reminder",
                            tint = if (template.reminderEnabled) RitualBlue else RitualTextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (template.reminderEnabled) timeLabel else "Off",
                            color = if (template.reminderEnabled) RitualBlue else RitualTextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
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
    initialReminderEnabled: Boolean,
    initialReminderHour: Int,
    initialReminderMinute: Int,
    onDismiss: () -> Unit,
    onSave: (String, String, Boolean, Int, Int) -> Unit
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var recurrence by remember(initialRecurrence) { mutableStateOf(initialRecurrence) }
    var reminderEnabled by remember(initialReminderEnabled) { mutableStateOf(initialReminderEnabled) }
    var reminderHour by remember(initialReminderHour) { mutableIntStateOf(initialReminderHour) }
    var reminderMinute by remember(initialReminderMinute) { mutableIntStateOf(initialReminderMinute) }
    var showInnerTimePicker by remember { mutableStateOf(false) }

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
                        focusedBorderColor = RitualBlue,
                        unfocusedBorderColor = RitualCardBorder,
                        cursorColor = RitualBlue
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

                // Per-task Reminder Row inside Editor
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF0E131D),
                    border = BorderStroke(1.dp, RitualCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { showInnerTimePicker = true },
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Reminder",
                                color = RitualTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = if (reminderEnabled) RitualBlue else RitualTextMuted,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (reminderEnabled) {
                                        format24hAndAmPm(reminderHour, reminderMinute).first
                                    } else {
                                        "Tap to set time"
                                    },
                                    color = if (reminderEnabled) RitualBlue else RitualTextMuted,
                                    fontSize = 12.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        }

                        Switch(
                            checked = reminderEnabled,
                            onCheckedChange = { reminderEnabled = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = RitualBlue,
                                uncheckedThumbColor = RitualTextSecondary,
                                uncheckedTrackColor = Color(0xFF161B26),
                                uncheckedBorderColor = RitualCardBorder
                            )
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
                        onClick = {
                            onSave(title, recurrence, reminderEnabled, reminderHour, reminderMinute)
                        },
                        enabled = title.trim().isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RitualBlue,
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

    if (showInnerTimePicker) {
        SlidingTimePickerDialog(
            title = "Ritual Reminder",
            accentColor = RitualBlue,
            initialHour = reminderHour,
            initialMinute = reminderMinute,
            showEnableSwitch = false,
            initialEnabled = true,
            onDismiss = { showInnerTimePicker = false },
            onConfirm = { _, h, m ->
                reminderEnabled = true
                reminderHour = h
                reminderMinute = m
                showInnerTimePicker = false
            }
        )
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
