package app.lifeos.ui.journal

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
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import app.lifeos.core.db.entity.JournalQuestionEntity
import app.lifeos.ui.components.DraggableOrderColumn
import app.lifeos.ui.theme.LifeOsColors

@Composable
fun JournalQuestionsScreen(
    uiState: JournalQuestionsUiState,
    onCreateQuestion: (String) -> Unit,
    onUpdateQuestion: (JournalQuestionEntity, String) -> Unit,
    onSetActive: (JournalQuestionEntity, Boolean) -> Unit,
    onReorderQuestions: (List<Long>) -> Unit,
    onToggleShowInactive: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingQuestion by remember { mutableStateOf<JournalQuestionEntity?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LifeOsColors.Canvas)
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
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = LifeOsColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = "Journal Prompts",
                        color = LifeOsColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Drag handle to reorder",
                        color = LifeOsColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = LifeOsColors.Cyan.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, LifeOsColors.Cyan.copy(alpha = 0.35f)),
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
                        contentDescription = "New prompt",
                        tint = LifeOsColors.Cyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "New",
                        color = LifeOsColors.Cyan,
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
                        text = "ACTIVE PROMPTS",
                        color = LifeOsColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.9.sp
                    )
                    Text(
                        text = "${uiState.activeQuestions.size}",
                        color = LifeOsColors.Cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }

            if (uiState.activeQuestions.isEmpty()) {
                item(key = "empty_active") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No active prompts yet. Tap + New to add a daily reflection cue.",
                            color = LifeOsColors.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                item(key = "active_draggable_questions") {
                    DraggableOrderColumn(
                        items = uiState.activeQuestions,
                        itemKey = { it.id },
                        onReorder = onReorderQuestions,
                        spacing = 10.dp
                    ) { question, isDragging, dragHandleModifier ->
                        QuestionRowCard(
                            question = question,
                            isDragging = isDragging,
                            dragHandleModifier = dragHandleModifier,
                            onClick = { editingQuestion = question },
                            onToggleActive = { onSetActive(question, false) }
                        )
                    }
                }
            }

            if (uiState.inactiveQuestions.isNotEmpty()) {
                item(key = "hdr_inactive") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "INACTIVE (${uiState.inactiveQuestions.size})",
                            color = LifeOsColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.9.sp
                        )
                        TextButton(onClick = { onToggleShowInactive(!uiState.showInactive) }) {
                            Text(
                                text = if (uiState.showInactive) "Hide" else "Show",
                                color = LifeOsColors.Cyan,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                if (uiState.showInactive) {
                    itemsIndexed(
                        items = uiState.inactiveQuestions,
                        key = { _, item -> item.id }
                    ) { _, question ->
                        QuestionRowCard(
                            question = question,
                            isDragging = false,
                            dragHandleModifier = Modifier,
                            onClick = { editingQuestion = question },
                            onToggleActive = { onSetActive(question, true) }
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
        QuestionEditorDialog(
            dialogTitle = "New Journal Prompt",
            initialText = "",
            onDismiss = { showCreateDialog = false },
            onSave = { text ->
                onCreateQuestion(text)
                showCreateDialog = false
            }
        )
    }

    val currentEdit = editingQuestion
    if (currentEdit != null) {
        QuestionEditorDialog(
            dialogTitle = "Edit Journal Prompt",
            initialText = currentEdit.text,
            onDismiss = { editingQuestion = null },
            onSave = { text ->
                onUpdateQuestion(currentEdit, text)
                editingQuestion = null
            }
        )
    }
}

@Composable
private fun QuestionRowCard(
    question: JournalQuestionEntity,
    isDragging: Boolean,
    dragHandleModifier: Modifier,
    onClick: () -> Unit,
    onToggleActive: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDragging) Color(0xFF101521) else LifeOsColors.SurfaceCard,
        border = BorderStroke(
            width = if (isDragging) 1.5.dp else 1.dp,
            color = if (isDragging) LifeOsColors.Cyan else LifeOsColors.HairlineBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (question.active) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = dragHandleModifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = "Drag to reorder",
                        tint = if (isDragging) LifeOsColors.Cyan else LifeOsColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
            }

            Text(
                text = question.text,
                color = if (question.active) LifeOsColors.TextPrimary else LifeOsColors.TextSecondary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = onToggleActive,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = if (question.active) {
                        Icons.Rounded.VisibilityOff
                    } else {
                        Icons.Rounded.Visibility
                    },
                    contentDescription = if (question.active) "Hide" else "Show",
                    tint = LifeOsColors.TextSecondary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun QuestionEditorDialog(
    dialogTitle: String,
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember(initialText) { mutableStateOf(initialText) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = LifeOsColors.SurfaceCard,
            border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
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
                    color = LifeOsColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("Write a reflection prompt...", color = LifeOsColors.TextSecondary) },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = LifeOsColors.TextPrimary,
                        unfocusedTextColor = LifeOsColors.TextPrimary,
                        focusedContainerColor = Color(0xFF0E131D),
                        unfocusedContainerColor = Color(0xFF0E131D),
                        focusedBorderColor = LifeOsColors.Cyan,
                        unfocusedBorderColor = LifeOsColors.HairlineBorder,
                        cursorColor = LifeOsColors.Cyan
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = LifeOsColors.TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(text.trim()) },
                        enabled = text.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LifeOsColors.Cyan,
                            contentColor = Color.Black
                        )
                    ) {
                        Text("Save", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
