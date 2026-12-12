package app.lifeos.ui.journal

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.lifeos.core.db.entity.AttachmentEntity
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.io.File
import java.util.Locale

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

    fun stopAndReleaseRecorder(save: Boolean) {
        val recorder = activeRecorder
        val audioFile = activeRecordingFile
        activeRecorder = null
        activeRecordingFile = null
        isRecordingAudio = false
        recordingSeconds = 0
        runCatching {
            recorder?.stop()
        }
        runCatching {
            recorder?.release()
        }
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

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = "Journal",
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            actions = {
                if (!uiState.isToday && uiState.todayDate.isNotEmpty()) {
                    TextButton(onClick = onSelectToday) {
                        Text("Today")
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
            // 1. Date selector card
            item(key = "date_selector") {
                Surface(
                    shape = LifeOsGroupedShapes.SingleItem,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = onPreviousDay) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Previous day",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Text(
                            text = uiState.selectedDate.ifEmpty { "Loading..." },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        IconButton(
                            onClick = onNextDay,
                            enabled = !uiState.isToday
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Next day",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            // 2. Daily Prompts
            item(key = "hdr_prompts") {
                SectionHeader("DAILY PROMPTS")
            }

            if (uiState.activeQuestions.isEmpty()) {
                item(key = "empty_prompts") {
                    Surface(
                        shape = LifeOsGroupedShapes.SingleItem,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No active journal questions yet. Add your default prompts in More -> Journal Questions.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding)
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = uiState.activeQuestions,
                    key = { _, q -> "prompt_${q.id}" }
                ) { index, question ->
                    val shape = groupedShapeFor(index, uiState.activeQuestions.size)
                    Surface(
                        shape = shape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = question.text,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            OutlinedTextField(
                                value = uiState.draftAnswers[question.id].orEmpty(),
                                onValueChange = { onAnswerChanged(question.id, it) },
                                placeholder = { Text("Write your answer...") },
                                minLines = 2,
                                maxLines = 6,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // 3. Previously answered deactivated prompts (read-only snapshot)
            if (uiState.historicalAnswers.isNotEmpty()) {
                item(key = "hdr_historical") {
                    SectionHeader("ARCHIVED PROMPT ANSWERS")
                }
                itemsIndexed(
                    items = uiState.historicalAnswers,
                    key = { _, item -> "hist_${item.questionId}" }
                ) { index, item ->
                    Surface(
                        shape = groupedShapeFor(index, uiState.historicalAnswers.size),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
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
                    }
                }
            }

            // 4. Free-Text Reflection & Mood
            item(key = "hdr_reflection") {
                SectionHeader("REFLECTION & MOOD")
            }

            item(key = "free_text_card") {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalTop,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Free Text",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedTextField(
                            value = uiState.freeText,
                            onValueChange = onFreeTextChanged,
                            placeholder = { Text("Thoughts, highlights, or notes for the day...") },
                            minLines = 4,
                            maxLines = 10,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item(key = "mood_and_save_card") {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalBottom,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Overall Day Mood (optional)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            (1..5).forEach { value ->
                                FilterChip(
                                    selected = uiState.mood == value,
                                    onClick = { onSelectMood(value) },
                                    label = { Text(value.toString()) }
                                )
                            }
                        }

                        Button(
                            onClick = onSave,
                            enabled = !uiState.isSaving && uiState.selectedDate.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (uiState.isSaving) "Saving..." else "Save Journal Entry")
                        }

                        if (!uiState.statusMessage.isNullOrBlank()) {
                            Text(
                                text = uiState.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // 5. Attachments section
            item(key = "hdr_attachments") {
                SectionHeader("ATTACHMENTS (${uiState.attachments.size})")
            }

            item(key = "attachment_actions") {
                val shape = if (uiState.attachments.isEmpty()) {
                    LifeOsGroupedShapes.SingleItem
                } else {
                    LifeOsGroupedShapes.VerticalTop
                }
                Surface(
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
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
                                enabled = uiState.selectedDate.isNotEmpty()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CameraAlt,
                                    contentDescription = null,
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                                Text("Camera")
                            }

                            OutlinedButton(
                                onClick = {
                                    visualMediaLauncher.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                        )
                                    )
                                },
                                enabled = uiState.selectedDate.isNotEmpty()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                                Text("Gallery")
                            }

                            OutlinedButton(
                                onClick = {
                                    if (isRecordingAudio) {
                                        stopAndReleaseRecorder(save = true)
                                    } else {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            startAudioRecording()
                                        } else {
                                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                },
                                enabled = uiState.selectedDate.isNotEmpty()
                            ) {
                                Icon(
                                    imageVector = if (isRecordingAudio) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                    contentDescription = null,
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                                Text(if (isRecordingAudio) "Stop Audio" else "Audio")
                            }

                            OutlinedButton(
                                onClick = { documentLauncher.launch(arrayOf("*/*")) },
                                enabled = uiState.selectedDate.isNotEmpty()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AttachFile,
                                    contentDescription = null,
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                                Text("File")
                            }
                        }

                        if (isRecordingAudio) {
                            val mins = recordingSeconds / 60
                            val secs = recordingSeconds % 60
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = String.format(Locale.US, "Recording voice note • %02d:%02d", mins, secs),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { stopAndReleaseRecorder(save = false) }) {
                                        Text("Cancel")
                                    }
                                    Button(onClick = { stopAndReleaseRecorder(save = true) }) {
                                        Text("Save")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            itemsIndexed(
                items = uiState.attachments,
                key = { _, item -> "att_${item.id}" }
            ) { index, attachment ->
                val shape = if (index == uiState.attachments.lastIndex) {
                    LifeOsGroupedShapes.VerticalBottom
                } else {
                    LifeOsGroupedShapes.VerticalMiddle
                }
                AttachmentRowCard(
                    attachment = attachment,
                    previewFile = uiState.previewFiles[attachment.id],
                    shape = shape,
                    onClick = {
                        val preview = uiState.previewFiles[attachment.id]
                        if (attachment.mime.startsWith("audio/") && preview != null && preview.exists()) {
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
                    },
                    onDeleteClick = { pendingDeleteAttachment = attachment }
                )
            }
        }
    }

    val toDelete = pendingDeleteAttachment
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteAttachment = null },
            title = { Text("Delete attachment?") },
            text = {
                Text(
                    "This permanently removes ${toDelete.relativePath.substringAfterLast('/')} from your journal entry."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteAttachment(toDelete)
                        pendingDeleteAttachment = null
                    }
                ) {
                    Text("Delete")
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
private fun AttachmentRowCard(
    attachment: AttachmentEntity,
    previewFile: File?,
    shape: Shape,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val fileName = attachment.relativePath.substringAfterLast('/')
    val isImage = attachment.mime.startsWith("image/")
    val isVideo = attachment.mime.startsWith("video/")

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
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if ((isImage || isVideo) && previewFile != null) {
                val context = LocalContext.current
                val imageRequest = remember(previewFile.absolutePath) {
                    ImageRequest.Builder(context)
                        .data(previewFile)
                        .size(192)
                        .crossfade(false)
                        .build()
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(14.dp))
                ) {
                    if (isImage) {
                        AsyncImage(
                            model = imageRequest,
                            contentDescription = fileName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                AsyncImage(
                                    model = imageRequest,
                                    contentDescription = fileName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Icon(
                                    imageVector = Icons.Rounded.PlayCircleOutline,
                                    contentDescription = "Play video",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isVideo) {
                                Icons.Rounded.PlayCircleOutline
                            } else {
                                Icons.AutoMirrored.Rounded.InsertDriveFile
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = fileName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = "${attachment.mime} • ${formatFileSize(attachment.size)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete attachment",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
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
