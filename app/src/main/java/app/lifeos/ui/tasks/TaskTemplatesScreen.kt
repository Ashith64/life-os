package app.lifeos.ui.tasks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import app.lifeos.core.db.entity.TaskTemplateEntity
import app.lifeos.core.tasks.TaskRecurrence
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskTemplatesScreen(
    uiState: TaskTemplatesUiState,
    onCreateTemplate: (title: String, recurrence: String, activeTo: String?) -> Unit,
    onUpdateTemplate: (TaskTemplateEntity, String, String, String?) -> Unit,
    onSetArchived: (TaskTemplateEntity, Boolean) -> Unit,
    onMoveTemplate: (Long, Boolean) -> Unit,
    onToggleShowArchived: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<TaskTemplateEntity?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Task Templates",
                        style = MaterialTheme.typography.headlineSmall
                    )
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
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add task template"
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = LifeOsDimens.ScreenHorizontalPadding,
                end = LifeOsDimens.ScreenHorizontalPadding,
                top = 8.dp,
                bottom = 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
        ) {
            item(key = "hdr_active") {
                Text(
                    text = "ACTIVE DAILY TEMPLATES (${uiState.activeTemplates.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp, bottom = 8.dp, start = 4.dp)
                )
            }

            if (uiState.activeTemplates.isEmpty()) {
                item(key = "empty_active") {
                    Surface(
                        shape = LifeOsGroupedShapes.SingleItem,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No recurring task templates yet. Tap + to add daily or weekday defaults.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding)
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = uiState.activeTemplates,
                    key = { _, item -> item.id }
                ) { index, template ->
                    TemplateRowCard(
                        template = template,
                        shape = groupedShapeFor(index, uiState.activeTemplates.size),
                        canMoveUp = index > 0,
                        canMoveDown = index < uiState.activeTemplates.lastIndex,
                        onClick = { editingTemplate = template },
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
                            .padding(top = 14.dp, bottom = 4.dp, start = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "ARCHIVED (${uiState.archivedTemplates.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(onClick = { onToggleShowArchived(!uiState.showArchived) }) {
                            Text(if (uiState.showArchived) "Hide" else "Show")
                        }
                    }
                }

                if (uiState.showArchived) {
                    itemsIndexed(
                        items = uiState.archivedTemplates,
                        key = { _, item -> item.id }
                    ) { index, template ->
                        TemplateRowCard(
                            template = template,
                            shape = groupedShapeFor(index, uiState.archivedTemplates.size),
                            canMoveUp = false,
                            canMoveDown = false,
                            onClick = { editingTemplate = template },
                            onMoveUp = {},
                            onMoveDown = {},
                            onToggleArchive = { onSetArchived(template, false) }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        TemplateEditorDialog(
            dialogTitle = "New Task Template",
            initialTitle = "",
            initialRecurrence = TaskRecurrence.DAILY,
            initialActiveTo = "",
            onDismiss = { showCreateDialog = false },
            onSave = { title, recurrence, activeTo ->
                onCreateTemplate(title, recurrence, activeTo)
                showCreateDialog = false
            }
        )
    }

    val currentEdit = editingTemplate
    if (currentEdit != null) {
        TemplateEditorDialog(
            dialogTitle = "Edit Task Template",
            initialTitle = currentEdit.title,
            initialRecurrence = currentEdit.recurrence,
            initialActiveTo = currentEdit.activeTo.orEmpty(),
            onDismiss = { editingTemplate = null },
            onSave = { title, recurrence, activeTo ->
                onUpdateTemplate(currentEdit, title, recurrence, activeTo)
                editingTemplate = null
            }
        )
    }
}

@Composable
private fun TemplateRowCard(
    template: TaskTemplateEntity,
    shape: Shape,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleArchive: () -> Unit
) {
    val recurrenceLabel = when (template.recurrence) {
        TaskRecurrence.WEEKDAYS -> "Weekdays (Mon–Fri)"
        else -> "Daily"
    }
    val windowSuffix = template.activeTo?.let { " • until $it" }.orEmpty()

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                vertical = LifeOsDimens.ListTileVerticalPadding
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = template.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$recurrenceLabel • from ${template.activeFrom}$windowSuffix",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!template.archived) {
                IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = "Move up"
                    )
                }
                IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = "Move down"
                    )
                }
            }

            IconButton(onClick = onToggleArchive) {
                Icon(
                    imageVector = if (template.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                    contentDescription = if (template.archived) "Unarchive" else "Archive"
                )
            }
        }
    }
}

@Composable
private fun TemplateEditorDialog(
    dialogTitle: String,
    initialTitle: String,
    initialRecurrence: String,
    initialActiveTo: String,
    onDismiss: () -> Unit,
    onSave: (title: String, recurrence: String, activeTo: String?) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var recurrence by remember { mutableStateOf(initialRecurrence) }
    var activeTo by remember { mutableStateOf(initialActiveTo) }

    val activeToValid = activeTo.isBlank() || DATE_REGEX.matches(activeTo.trim())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Recurrence",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = recurrence == TaskRecurrence.DAILY,
                        onClick = { recurrence = TaskRecurrence.DAILY },
                        label = { Text("Daily") }
                    )
                    FilterChip(
                        selected = recurrence == TaskRecurrence.WEEKDAYS,
                        onClick = { recurrence = TaskRecurrence.WEEKDAYS },
                        label = { Text("Weekdays") }
                    )
                }

                OutlinedTextField(
                    value = activeTo,
                    onValueChange = { activeTo = it },
                    label = { Text("End date (optional, yyyy-MM-dd)") },
                    singleLine = true,
                    isError = !activeToValid,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(title.trim(), recurrence, activeTo.trim().ifEmpty { null }) },
                enabled = title.isNotBlank() && activeToValid
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun groupedShapeFor(index: Int, total: Int): Shape = when {
    total <= 1 -> LifeOsGroupedShapes.SingleItem
    index == 0 -> LifeOsGroupedShapes.VerticalTop
    index == total - 1 -> LifeOsGroupedShapes.VerticalBottom
    else -> LifeOsGroupedShapes.VerticalMiddle
}

private val DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
