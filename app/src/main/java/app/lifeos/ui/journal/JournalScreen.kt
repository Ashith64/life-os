package app.lifeos.ui.journal

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import app.lifeos.core.db.entity.AttachmentEntity
import app.lifeos.ui.theme.AccentBrand
import app.lifeos.ui.theme.AccentBrandContainer
import app.lifeos.ui.theme.AccentHealth
import app.lifeos.ui.theme.AccentJournal
import app.lifeos.ui.theme.AccentJournalContainer
import app.lifeos.ui.theme.AccentScreen
import app.lifeos.ui.theme.AccentSleep
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes
import app.lifeos.ui.theme.OledDivider
import app.lifeos.ui.theme.SemanticError
import app.lifeos.ui.theme.SemanticErrorBorder
import app.lifeos.ui.theme.SemanticErrorContainer
import app.lifeos.ui.theme.SemanticSuccess
import app.lifeos.ui.theme.pressScaleClickable
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

private val MediaThumbShape = RoundedCornerShape(14.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalScreen(
    uiState: JournalUiState,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onSelectToday: () -> Unit,
    onAnswerChanged: (Long, String) -> Unit,
    onFreeTextChanged: (String) -> Unit,
    onSelectMood: (Int) -> Unit,
    onSave: () -> Unit,
    onMediaPicked: (uri: Uri, mimeType: String?) -> Unit,
    onFilePicked: (uri: Uri, displayName: String?, mimeType: String?) -> Unit,
    onOpenAttachment: (AttachmentEntity, (Uri, String) -> Unit) -> Unit,
    onDeleteAttachment: (AttachmentEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pendingDeleteAttachment by remember { mutableStateOf<AttachmentEntity?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var isRecordingAudio by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var activeRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var activeRecordingFile by remember { mutableStateOf<File?>(null) }
    var playingAttachmentId by remember { mutableStateOf<Long?>(null) }
    var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    val visualAttachments = remember(uiState.attachments) {
        uiState.attachments.filter { it.mime.startsWith("image/") || it.mime.startsWith("video/") }
    }
    val audioAttachments = remember(uiState.attachments) {
        uiState.attachments.filter { it.mime.startsWith("audio/") }
    }
    val fileAttachments = remember(uiState.attachments) {
        uiState.attachments.filter {
            !it.mime.startsWith("image/") &&
                !it.mime.startsWith("video/") &&
                !it.mime.startsWith("audio/")
        }
    }

    val cardBorder = BorderStroke(
        width = LifeOsDimens.HairlineBorderWidth,
        color = MaterialTheme.colorScheme.outlineVariant
    )

    fun stopAndReleaseRecorder(save: Boolean) {
        val recorder = activeRecorder
        val audioFile = activeRecordingFile
        activeRecorder = null
        activeRecordingFile = null
        isRecordingAudio = false
        recordingSeconds = 0
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        if (save && audioFile != null && audioFile.exists() && audioFile.length() > 0L) {
            onFilePicked(Uri.fromFile(audioFile), audioFile.name, "audio/mp4")
        } else {
            runCatching { audioFile?.delete() }
        }
    }

    fun startAudioRecording() {
        val tmpDir = File(context.cacheDir, "media_tmp").apply { mkdirs() }
        val outFile = File(tmpDir, "voice_${System.currentTimeMillis()}.m4a")
        val recorder = MediaRecorder(context).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(96_000)
            setAudioSamplingRate(44_100)
            setOutputFile(outFile.absolutePath)
        }
        runCatching {
            recorder.prepare()
            recorder.start()
            activeRecorder = recorder
            activeRecordingFile = outFile
            recordingSeconds = 0
            isRecordingAudio = true
        }.onFailure {
            runCatching { recorder.release() }
            runCatching { outFile.delete() }
        }
    }

    fun toggleAudioPlayback(attachment: AttachmentEntity) {
        val preview = uiState.previewFiles[attachment.id]
        if (preview != null && preview.exists()) {
            if (playingAttachmentId == attachment.id) {
                runCatching { activePlayer?.stop() }
                runCatching { activePlayer?.release() }
                activePlayer = null
                playingAttachmentId = null
            } else {
                runCatching { activePlayer?.release() }
                val player = MediaPlayer().apply {
                    setDataSource(preview.absolutePath)
                    prepare()
                    setOnCompletionListener {
                        playingAttachmentId = null
                        runCatching { release() }
                        activePlayer = null
                    }
                    start()
                }
                activePlayer = player
                playingAttachmentId = attachment.id
            }
        } else {
            onOpenAttachment(attachment) { uri, mime ->
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(viewIntent) }
            }
        }
    }

    fun openExternalAttachment(attachment: AttachmentEntity) {
        onOpenAttachment(attachment) { uri, mime ->
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(viewIntent) }
        }
    }

    LaunchedEffect(isRecordingAudio) {
        while (isRecordingAudio) {
            delay(1_000L)
            recordingSeconds += 1
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { activeRecorder?.release() }
            runCatching { activePlayer?.release() }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            onMediaPicked(uri, "image/jpeg")
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && !isRecordingAudio) {
            startAudioRecording()
        }
    }

    val visualMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri)
            onMediaPicked(uri, mime)
        }
    }

    val documentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri)
            val name = queryDisplayName(context, uri)
            onFilePicked(uri, name, mime)
        }
    }

    val canInteract = uiState.selectedDate.isNotEmpty()
    val saveEnabled = !uiState.isSaving && canInteract

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // 1. Minimal TopAppBar with glowing/tinted Save pill
        TopAppBar(
            title = {
                Text(
                    text = "Journal",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            actions = {
                if (!uiState.isToday && uiState.todayDate.isNotEmpty()) {
                    TextButton(onClick = onSelectToday) {
                        Text(
                            text = "Today",
                            style = MaterialTheme.typography.labelLarge,
                            color = AccentBrand
                        )
                    }
                }
                Surface(
                    shape = LifeOsGroupedShapes.OledPill,
                    color = if (saveEnabled) {
                        AccentBrandContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (saveEnabled) {
                            AccentBrand.copy(alpha = 0.75f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    modifier = Modifier
                        .padding(end = 14.dp)
                        .pressScaleClickable(enabled = saveEnabled, onClick = onSave)
                ) {
                    Text(
                        text = if (uiState.isSaving) "Saving..." else "Save",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (saveEnabled) {
                            AccentBrand
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                scrolledContainerColor = MaterialTheme.colorScheme.surface
            )
        )

        // 2. Minimal borderless < YYYY-MM-DD > date switcher with AnimatedContent (fade + slide)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onPreviousDay) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "Previous day",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedContent(
                targetState = uiState.selectedDate.ifEmpty { "Loading..." },
                transitionSpec = {
                    (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(tween(180, easing = FastOutSlowInEasing)) { it / 8 })
                        .togetherWith(
                            fadeOut(tween(140, easing = FastOutSlowInEasing)) +
                                slideOutHorizontally(tween(140, easing = FastOutSlowInEasing)) { -it / 8 }
                        )
                },
                label = "journalDateSwitch"
            ) { dateLabel ->
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            IconButton(
                onClick = onNextDay,
                enabled = !uiState.isToday
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Next day",
                    tint = if (uiState.isToday) {
                        MaterialTheme.colorScheme.outlineVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }

        AnimatedVisibility(
            visible = !uiState.statusMessage.isNullOrBlank(),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150))
        ) {
            Text(
                text = uiState.statusMessage.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = SemanticSuccess,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LifeOsDimens.ScreenHorizontalPadding, vertical = 4.dp)
            )
        }

        HorizontalDivider(
            thickness = LifeOsDimens.HairlineBorderWidth,
            color = OledDivider
        )

        // 3. Editorial Borderless Writing Canvas + Attachments
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = LifeOsDimens.ScreenHorizontalPadding,
                end = LifeOsDimens.ScreenHorizontalPadding,
                top = 18.dp,
                bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // Daily Prompts — borderless BasicTextField directly on #000000 with 1.dp #1C1C22 dividers
            if (uiState.activeQuestions.isEmpty()) {
                item(key = "empty_prompts", contentType = "empty_prompts") {
                    Text(
                        text = "No daily prompts active. Configure prompts in More → Journal Questions, or write freely below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                }
            } else {
                itemsIndexed(
                    items = uiState.activeQuestions,
                    key = { _, q -> "prompt_${q.id}" },
                    contentType = { _, _ -> "prompt_field" }
                ) { _, question ->
                    EditorialPromptField(
                        promptText = question.text,
                        value = uiState.draftAnswers[question.id].orEmpty(),
                        onValueChange = { onAnswerChanged(question.id, it) }
                    )
                    HorizontalDivider(
                        thickness = LifeOsDimens.HairlineBorderWidth,
                        color = OledDivider,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                }
            }

            // Previously answered deactivated prompts (read-only editorial snapshot)
            if (uiState.historicalAnswers.isNotEmpty()) {
                item(key = "hdr_historical", contentType = "section_header") {
                    Text(
                        text = "ARCHIVED PROMPTS",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
                itemsIndexed(
                    items = uiState.historicalAnswers,
                    key = { _, item -> "hist_${item.questionId}" },
                    contentType = { _, _ -> "hist_row" }
                ) { _, item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = item.questionText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = item.answer,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    HorizontalDivider(
                        thickness = LifeOsDimens.HairlineBorderWidth,
                        color = OledDivider,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                }
            }

            // Open Borderless Free-Text Reflection
            item(key = "free_text_canvas", contentType = "free_text") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "REFLECTION",
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentJournal
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 140.dp)
                    ) {
                        if (uiState.freeText.isEmpty()) {
                            Text(
                                text = "Write freely about your day...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }
                        BasicTextField(
                            value = uiState.freeText,
                            onValueChange = onFreeTextChanged,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(AccentJournal),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 140.dp)
                        )
                    }
                }
            }

            item(key = "divider_after_reflection", contentType = "divider") {
                HorizontalDivider(
                    thickness = LifeOsDimens.HairlineBorderWidth,
                    color = OledDivider,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            }

            // 4. Sleek 1-5 Mood Selector
            item(key = "mood_dots_row", contentType = "mood_row") {
                JournalMoodRow(
                    selectedMood = uiState.mood,
                    onSelectMood = onSelectMood
                )
            }

            // 5a. Visual Media Strip (104.dp rounded squares, Coil .size(320))
            if (visualAttachments.isNotEmpty()) {
                item(key = "hdr_media_strip", contentType = "section_header") {
                    Text(
                        text = "PHOTOS & VIDEOS (${visualAttachments.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 24.dp, bottom = 10.dp)
                    )
                }
                item(key = "visual_media_lazy_row", contentType = "media_strip") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(
                            items = visualAttachments,
                            key = { "vis_${it.id}" },
                            contentType = { "media_thumb" }
                        ) { attachment ->
                            VisualAttachmentTile(
                                attachment = attachment,
                                previewFile = uiState.previewFiles[attachment.id],
                                onOpen = { openExternalAttachment(attachment) },
                                onDelete = { pendingDeleteAttachment = attachment }
                            )
                        }
                    }
                }
            }

            // 5b. Inline Voice Note Play/Pause Pills
            if (audioAttachments.isNotEmpty()) {
                item(key = "hdr_voice_notes", contentType = "section_header") {
                    Text(
                        text = "VOICE NOTES (${audioAttachments.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 22.dp, bottom = 10.dp)
                    )
                }
                itemsIndexed(
                    items = audioAttachments,
                    key = { _, item -> "audio_${item.id}" },
                    contentType = { _, _ -> "audio_row" }
                ) { _, attachment ->
                    VoiceNoteRow(
                        attachment = attachment,
                        isPlaying = playingAttachmentId == attachment.id,
                        border = cardBorder,
                        onTogglePlay = { toggleAudioPlayback(attachment) },
                        onDelete = { pendingDeleteAttachment = attachment },
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }

            // 5c. Compact Single-Line File Rows
            if (fileAttachments.isNotEmpty()) {
                item(key = "hdr_files", contentType = "section_header") {
                    Text(
                        text = "FILES (${fileAttachments.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 22.dp, bottom = 10.dp)
                    )
                }
                itemsIndexed(
                    items = fileAttachments,
                    key = { _, item -> "file_${item.id}" },
                    contentType = { _, _ -> "file_row" }
                ) { _, attachment ->
                    CompactFileAttachmentRow(
                        attachment = attachment,
                        border = cardBorder,
                        onOpen = { openExternalAttachment(attachment) },
                        onDelete = { pendingDeleteAttachment = attachment },
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }

            item(key = "bottom_spacer", contentType = "spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        // 6. Morphing Docked Media Toolbar
        HorizontalDivider(
            thickness = LifeOsDimens.HairlineBorderWidth,
            color = OledDivider
        )
        DockedMediaToolbar(
            isRecordingAudio = isRecordingAudio,
            recordingSeconds = recordingSeconds,
            enabled = canInteract,
            onCameraClick = {
                val tmpDir = File(context.cacheDir, "media_tmp").apply { mkdirs() }
                val photoFile = File(tmpDir, "cam_${System.currentTimeMillis()}.jpg")
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    photoFile
                )
                pendingCameraUri = uri
                takePictureLauncher.launch(uri)
            },
            onGalleryClick = {
                visualMediaLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
            },
            onMicClick = {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    startAudioRecording()
                } else {
                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onFileClick = { documentLauncher.launch(arrayOf("*/*")) },
            onCancelRecording = { stopAndReleaseRecorder(save = false) },
            onSaveRecording = { stopAndReleaseRecorder(save = true) }
        )
    }

    val toDelete = pendingDeleteAttachment
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteAttachment = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Delete attachment?") },
            text = {
                Text(
                    "This permanently removes ${toDelete.relativePath.substringAfterLast('/')} from your journal entry."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (playingAttachmentId == toDelete.id) {
                            runCatching { activePlayer?.stop() }
                            runCatching { activePlayer?.release() }
                            activePlayer = null
                            playingAttachmentId = null
                        }
                        onDeleteAttachment(toDelete)
                        pendingDeleteAttachment = null
                    }
                ) {
                    Text("Delete", color = SemanticError)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAttachment = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun EditorialPromptField(
    promptText: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = promptText,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = "Write your answer...",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(AccentJournal),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
            )
        }
    }
}

@Composable
private fun JournalMoodRow(
    selectedMood: Int?,
    onSelectMood: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "DAY MOOD",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            (1..5).forEach { value ->
                val isSelected = selectedMood == value
                val dotAccent = moodAccentFor(value)
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) dotAccent else MaterialTheme.colorScheme.surfaceContainer,
                    animationSpec = tween(durationMillis = 180),
                    label = "journalMoodBg"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (isSelected) dotAccent else MaterialTheme.colorScheme.outlineVariant,
                    animationSpec = tween(durationMillis = 180),
                    label = "journalMoodBorder"
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(bgColor)
                        .border(
                            width = LifeOsDimens.HairlineBorderWidth,
                            color = borderColor,
                            shape = CircleShape
                        )
                        .pressScaleClickable { onSelectMood(value) }
                ) {
                    Text(
                        text = value.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun VisualAttachmentTile(
    attachment: AttachmentEntity,
    previewFile: File?,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val fileName = attachment.relativePath.substringAfterLast('/')
    val isVideo = attachment.mime.startsWith("video/")
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .size(104.dp)
            .clip(MediaThumbShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(
                width = LifeOsDimens.HairlineBorderWidth,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = MediaThumbShape
            )
            .pressScaleClickable(onClick = onOpen)
    ) {
        if (previewFile != null) {
            val imageRequest = remember(previewFile.absolutePath) {
                ImageRequest.Builder(context)
                    .data(previewFile)
                    .size(320)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = if (isVideo) Icons.Rounded.PlayCircleOutline else Icons.Rounded.PhotoLibrary,
                    contentDescription = fileName,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        if (isVideo) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.62f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play video",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.7f))
                .pressScaleClickable(onClick = onDelete)
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Delete attachment",
                tint = Color.White,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun VoiceNoteRow(
    attachment: AttachmentEntity,
    isPlaying: Boolean,
    border: BorderStroke,
    onTogglePlay: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fileName = attachment.relativePath.substringAfterLast('/')
    val playBg by animateColorAsState(
        targetValue = if (isPlaying) AccentJournal else AccentJournalContainer,
        animationSpec = tween(durationMillis = 180),
        label = "voicePlayBg"
    )

    Surface(
        shape = LifeOsGroupedShapes.OledPill,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = border,
        modifier = modifier
            .fillMaxWidth()
            .pressScaleClickable(onClick = onTogglePlay)
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(playBg)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause voice note" else "Play voice note",
                    tint = if (isPlaying) Color.Black else AccentJournal,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = if (isPlaying) "Playing voice note" else "Voice note",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${formatFileSize(attachment.size)} • $fileName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete voice note",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun CompactFileAttachmentRow(
    attachment: AttachmentEntity,
    border: BorderStroke,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fileName = attachment.relativePath.substringAfterLast('/')

    Surface(
        shape = LifeOsGroupedShapes.OledCard,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = border,
        modifier = modifier
            .fillMaxWidth()
            .pressScaleClickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.InsertDriveFile,
                contentDescription = null,
                tint = AccentBrand,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = fileName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = formatFileSize(attachment.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete file",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun DockedMediaToolbar(
    isRecordingAudio: Boolean,
    recordingSeconds: Int,
    enabled: Boolean,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onMicClick: () -> Unit,
    onFileClick: () -> Unit,
    onCancelRecording: () -> Unit,
    onSaveRecording: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AnimatedVisibility(
                visible = !isRecordingAudio,
                enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(140))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    ToolbarMediaAction(
                        icon = Icons.Rounded.CameraAlt,
                        label = "Camera",
                        tint = AccentSleep,
                        enabled = enabled,
                        onClick = onCameraClick
                    )
                    ToolbarMediaAction(
                        icon = Icons.Rounded.PhotoLibrary,
                        label = "Gallery",
                        tint = AccentHealth,
                        enabled = enabled,
                        onClick = onGalleryClick
                    )
                    ToolbarMediaAction(
                        icon = Icons.Rounded.Mic,
                        label = "Voice",
                        tint = SemanticError,
                        enabled = enabled,
                        onClick = onMicClick
                    )
                    ToolbarMediaAction(
                        icon = Icons.Rounded.AttachFile,
                        label = "File",
                        tint = AccentJournal,
                        enabled = enabled,
                        onClick = onFileClick
                    )
                }
            }

            AnimatedVisibility(
                visible = isRecordingAudio,
                enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(140))
            ) {
                val mins = recordingSeconds / 60
                val secs = recordingSeconds % 60
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SemanticErrorContainer)
                        .border(
                            width = LifeOsDimens.HairlineBorderWidth,
                            color = SemanticErrorBorder
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RecordingPulsingDot(color = SemanticError)
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", mins, secs),
                            style = MaterialTheme.typography.labelLarge,
                            color = SemanticError
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(onClick = onCancelRecording) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = LifeOsGroupedShapes.OledPill,
                            color = SemanticError,
                            modifier = Modifier.pressScaleClickable(onClick = onSaveRecording)
                        ) {
                            Text(
                                text = "Save",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.Black,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordingPulsingDot(
    color: Color,
    size: Dp = 9.dp
) {
    val transition = rememberInfiniteTransition(label = "recordingPulse")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "recordingPulseAlpha"
    )
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                alpha = pulse
                val scale = 0.85f + (pulse * 0.25f)
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun ToolbarMediaAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(LifeOsGroupedShapes.OledPill)
            .pressScaleClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

private fun moodAccentFor(value: Int): Color = when (value) {
    1 -> SemanticError
    2 -> AccentScreen
    3 -> AccentBrand
    4 -> AccentHealth
    else -> AccentJournal
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val colIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (colIndex != -1 && cursor.moveToFirst()) cursor.getString(colIndex) else null
            }
    }.getOrNull()
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}
