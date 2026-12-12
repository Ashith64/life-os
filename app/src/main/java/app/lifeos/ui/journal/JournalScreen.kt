package app.lifeos.ui.journal

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import app.lifeos.core.db.entity.AttachmentEntity
import app.lifeos.ui.components.LifeOsFormatters
import app.lifeos.ui.theme.LifeOsColors
import app.lifeos.ui.theme.pressScaleClickable
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val MediaThumbShape = RoundedCornerShape(14.dp)
private const val SLIDING_DAYS_COUNT = 30

@Composable
fun JournalScreen(
    uiState: JournalUiState,
    onSelectDate: (String) -> Unit,
    onAnswerChanged: (Long, String) -> Unit,
    onFreeTextChanged: (String) -> Unit,
    onSelectMood: (Int) -> Unit,
    onMediaPicked: (uri: Uri, mimeType: String?) -> Unit,
    onFilePicked: (uri: Uri, displayName: String?, mimeType: String?) -> Unit,
    onOpenAttachment: (AttachmentEntity, (Uri, String) -> Unit) -> Unit,
    onDeleteAttachment: (AttachmentEntity) -> Unit,
    modifier: Modifier = Modifier,
    onResolvePreviewFile: suspend (AttachmentEntity) -> File? = { uiState.previewFiles[it.id] },
    onSaveReminder: (Boolean, Int, Int) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    val uiScope = rememberCoroutineScope()
    var pendingDeleteAttachment by remember { mutableStateOf<AttachmentEntity?>(null) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var isRecordingAudio by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var activeRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var activeRecordingFile by remember { mutableStateOf<File?>(null) }
    var playingAttachmentId by remember { mutableStateOf<Long?>(null) }
    var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var audioProgress by remember { mutableFloatStateOf(0f) }
    var activePhotoPreview by remember { mutableStateOf<File?>(null) }
    var activeVideoPreview by remember { mutableStateOf<File?>(null) }

    var selectedTabId by rememberSaveable { mutableStateOf(-1L) }
    val questions = uiState.activeQuestions
    LaunchedEffect(questions) {
        if (selectedTabId != -1L && questions.none { it.id == selectedTabId }) {
            selectedTabId = questions.firstOrNull()?.id ?: -1L
        }
        if (selectedTabId == -1L && questions.isNotEmpty()) {
            selectedTabId = questions.first().id
        }
    }

    val slidingDays = remember(uiState.todayDate) {
        buildSlidingDays(anchorIso = uiState.todayDate, count = SLIDING_DAYS_COUNT)
    }
    val ribbonListState = rememberLazyListState()
    LaunchedEffect(uiState.selectedDate, slidingDays.size) {
        val targetIdx = slidingDays.indexOfFirst { it.isoDate == uiState.selectedDate }
        if (targetIdx >= 0) {
            ribbonListState.animateScrollToItem((targetIdx - 3).coerceAtLeast(0))
        }
    }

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
        if (playingAttachmentId == attachment.id) {
            runCatching { activePlayer?.stop() }
            runCatching { activePlayer?.release() }
            activePlayer = null
            playingAttachmentId = null
            audioProgress = 0f
            return
        }
        uiScope.launch {
            val preview = uiState.previewFiles[attachment.id]?.takeIf { it.exists() }
                ?: onResolvePreviewFile(attachment)?.takeIf { it.exists() }
                ?: return@launch

            runCatching { activePlayer?.stop() }
            runCatching { activePlayer?.release() }
            activePlayer = null
            audioProgress = 0f

            runCatching {
                MediaPlayer().apply {
                    setDataSource(preview.absolutePath)
                    prepare()
                    setOnCompletionListener {
                        playingAttachmentId = null
                        audioProgress = 0f
                        runCatching { release() }
                        activePlayer = null
                    }
                    start()
                }
            }.onSuccess { player ->
                activePlayer = player
                playingAttachmentId = attachment.id
            }
        }
    }

    fun openVisualInApp(attachment: AttachmentEntity) {
        uiScope.launch {
            val preview = uiState.previewFiles[attachment.id]?.takeIf { it.exists() }
                ?: onResolvePreviewFile(attachment)?.takeIf { it.exists() }
                ?: return@launch
            if (attachment.mime.startsWith("video/")) {
                activeVideoPreview = preview
            } else {
                activePhotoPreview = preview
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

    LaunchedEffect(playingAttachmentId) {
        while (playingAttachmentId != null) {
            val player = activePlayer
            val dur = runCatching { player?.duration ?: 0 }.getOrDefault(0)
            val pos = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)
            if (dur > 0) {
                audioProgress = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            }
            delay(80L)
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
        if (success && uri != null) onMediaPicked(uri, "image/jpeg")
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && !isRecordingAudio) startAudioRecording()
    }

    val visualMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) onMediaPicked(uri, context.contentResolver.getType(uri))
    }

    val documentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            onFilePicked(uri, queryDisplayName(context, uri), context.contentResolver.getType(uri))
        }
    }

    val canInteract = uiState.selectedDate.isNotEmpty()
    val totalWordCount = remember(uiState.draftAnswers, uiState.freeText) {
        val promptWords = uiState.draftAnswers.values.sumOf { countWords(it) }
        promptWords + countWords(uiState.freeText)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LifeOsColors.Canvas)
            .statusBarsPadding()
            .padding(bottom = 70.dp)
    ) {
        // 1. Minimal MM/dd/yyyy Date + Prominent Writing Streak (Silent Auto-Save)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Journal",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = LifeOsColors.TextPrimary
                )
                Text(
                    text = LifeOsFormatters.formatDisplayDate(uiState.selectedDate),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = LifeOsColors.TextSecondary
                )
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = if (uiState.reminderEnabled) {
                    LifeOsColors.Cyan.copy(alpha = 0.14f)
                } else {
                    LifeOsColors.SurfaceCard
                },
                border = BorderStroke(
                    1.dp,
                    if (uiState.reminderEnabled) {
                        LifeOsColors.Cyan.copy(alpha = 0.4f)
                    } else {
                        LifeOsColors.HairlineBorder
                    }
                ),
                modifier = Modifier.pressScaleClickable { showReminderDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (uiState.reminderEnabled) {
                            Icons.Rounded.NotificationsActive
                        } else {
                            Icons.Rounded.NotificationsOff
                        },
                        contentDescription = "Journal reminder",
                        tint = if (uiState.reminderEnabled) LifeOsColors.Cyan else LifeOsColors.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (uiState.reminderEnabled) {
                            app.lifeos.ui.components.format24hAndAmPm(
                                uiState.reminderHour,
                                uiState.reminderMinute
                            ).first
                        } else {
                            "Reminder"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = if (uiState.reminderEnabled) LifeOsColors.Cyan else LifeOsColors.TextSecondary
                    )
                }
            }
        }

        // 2. Smooth Horizontal Sliding 30-Day Calendar Ribbon
        LazyRow(
            state = ribbonListState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            items(
                items = slidingDays,
                key = { it.isoDate }
            ) { day ->
                val selected = day.isoDate == uiState.selectedDate
                val hasEntry = day.isoDate in uiState.loggedDates
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (selected) LifeOsColors.Cyan else LifeOsColors.SurfaceCard,
                    border = BorderStroke(
                        1.dp,
                        if (selected) LifeOsColors.Cyan else LifeOsColors.HairlineBorder
                    ),
                    modifier = Modifier
                        .width(48.dp)
                        .pressScaleClickable { onSelectDate(day.isoDate) }
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        Text(
                            text = day.dayShort,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = if (selected) Color.Black else LifeOsColors.TextSecondary
                        )
                        Text(
                            text = day.dayNumber,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            fontWeight = FontWeight.Bold,
                            color = if (selected) Color.Black else LifeOsColors.TextPrimary
                        )
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        hasEntry && selected -> Color.Black
                                        hasEntry -> LifeOsColors.Cyan
                                        else -> Color.Transparent
                                    }
                                )
                        )
                    }
                }
            }
        }

        // 3. Taller Mood Pulse Capsule Bar + State Label
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "MOOD PULSE",
                    style = MaterialTheme.typography.labelSmall,
                    color = LifeOsColors.TextSecondary
                )
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (1..5).forEach { value ->
                        val active = uiState.mood == value
                        val filled = uiState.mood != null && value <= uiState.mood
                        val segmentColor = moodColorFor(uiState.mood ?: value)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(22.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    when {
                                        active -> segmentColor
                                        filled -> segmentColor.copy(alpha = 0.40f)
                                        else -> LifeOsColors.TrackSurface
                                    }
                                )
                                .pressScaleClickable(enabled = canInteract) { onSelectMood(value) }
                        ) {
                            Text(
                                text = value.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum",
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (active || filled) Color.Black else LifeOsColors.TextSecondary
                            )
                        }
                    }
                }
            }

            val moodTone = uiState.mood?.let { moodColorFor(it) } ?: LifeOsColors.TextSecondary
            Text(
                text = uiState.mood?.let { moodLabelFor(it) } ?: "Mood",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = moodTone,
                modifier = Modifier.padding(start = 10.dp)
            )
        }

        // 4. Prompt Pill Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            questions.forEach { q ->
                val selected = selectedTabId == q.id
                val hasText = !uiState.draftAnswers[q.id].isNullOrBlank()
                PromptPillChip(
                    label = q.text,
                    selected = selected,
                    hasContent = hasText,
                    onClick = { selectedTabId = q.id }
                )
            }
            PromptPillChip(
                label = "Note",
                selected = selectedTabId == -1L,
                hasContent = uiState.freeText.isNotBlank(),
                onClick = { selectedTabId = -1L }
            )
        }

        // 5. Card-less Distraction-Free Editorial Canvas + Word Count + Media Cards
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AnimatedContent(
                targetState = selectedTabId,
                transitionSpec = {
                    fadeIn(tween(180, easing = FastOutSlowInEasing))
                        .togetherWith(fadeOut(tween(130)))
                },
                label = "journalCanvasTab"
            ) { tabId ->
                val activeQuestion = questions.firstOrNull { it.id == tabId }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = activeQuestion?.text ?: "Daily note",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = LifeOsColors.TextPrimary
                    )

                    val fieldValue = if (activeQuestion != null) {
                        uiState.draftAnswers[activeQuestion.id].orEmpty()
                    } else {
                        uiState.freeText
                    }

                    BasicTextField(
                        value = fieldValue,
                        onValueChange = { updated ->
                            if (activeQuestion != null) {
                                onAnswerChanged(activeQuestion.id, updated)
                            } else {
                                onFreeTextChanged(updated)
                            }
                        },
                        enabled = canInteract,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = LifeOsColors.TextPrimary,
                            lineHeight = 26.sp
                        ),
                        cursorBrush = SolidColor(LifeOsColors.Cyan),
                        decorationBox = { innerTextField ->
                            if (fieldValue.isEmpty()) {
                                Text(
                                    text = "Write...",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = LifeOsColors.TextSecondary.copy(alpha = 0.55f)
                                )
                            }
                            innerTextField()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 170.dp)
                    )
                }
            }

            Text(
                text = "$totalWordCount words",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = LifeOsColors.TextSecondary
            )

            // Visual Media Strip
            if (visualAttachments.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(items = visualAttachments, key = { it.id }) { attachment ->
                        val previewFile = uiState.previewFiles[attachment.id]
                        val isVideo = attachment.mime.startsWith("video/")
                        Box(
                            modifier = Modifier
                                .size(92.dp)
                                .clip(MediaThumbShape)
                                .background(LifeOsColors.SurfaceCard)
                                .border(1.dp, LifeOsColors.HairlineBorder, MediaThumbShape)
                                .pressScaleClickable { openVisualInApp(attachment) }
                        ) {
                            if (previewFile != null && previewFile.exists()) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(previewFile)
                                        .size(280)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = "Attachment",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    Icon(
                                        imageVector = Icons.Rounded.VideoFile,
                                        contentDescription = null,
                                        tint = LifeOsColors.Cyan
                                    )
                                }
                            }
                            if (isVideo) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Play video",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.72f))
                                    .pressScaleClickable { pendingDeleteAttachment = attachment }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Delete",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Embedded Voice Waveform Player Cards (with parsed duration + timestamp metadata!)
            audioAttachments.forEach { audio ->
                val isPlaying = playingAttachmentId == audio.id
                val metaLabel = remember(audio.relativePath, audio.size) {
                    formatVoiceMetadata(audio.relativePath, audio.size)
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(
                        1.dp,
                        if (isPlaying) LifeOsColors.Cyan.copy(alpha = 0.55f) else LifeOsColors.HairlineBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressScaleClickable { toggleAudioPlayback(audio) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(LifeOsColors.Cyan),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isPlaying) "Playing voice note" else "Voice reflection",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LifeOsColors.TextPrimary
                                )
                                Text(
                                    text = metaLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = LifeOsColors.Cyan
                                )
                            }
                            StaticWaveformBars(
                                seed = audio.id,
                                activeColor = if (isPlaying) LifeOsColors.Cyan else LifeOsColors.Cyan.copy(alpha = 0.55f),
                                progressFraction = if (isPlaying) audioProgress else 0.54f,
                                isPlaying = isPlaying
                            )
                        }

                        IconButton(
                            onClick = { pendingDeleteAttachment = audio },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Delete",
                                tint = LifeOsColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            fileAttachments.forEach { fileAtt ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressScaleClickable { openExternalAttachment(fileAtt) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = LifeOsColors.Amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = fileAtt.relativePath.substringAfterLast('/'),
                            style = MaterialTheme.typography.bodySmall,
                            color = LifeOsColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { pendingDeleteAttachment = fileAtt },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Delete",
                                tint = LifeOsColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // 6. Floating Capture Dock above Navigation Pill
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = Color(0xFF0E131D),
                border = BorderStroke(1.dp, LifeOsColors.HairlineBorder)
            ) {
                if (!isRecordingAudio) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = LifeOsColors.Cyan,
                            modifier = Modifier.pressScaleClickable(enabled = canInteract) {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) startAudioRecording() else audioPermissionLauncher.launch(
                                    Manifest.permission.RECORD_AUDIO
                                )
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Record Voice",
                                    tint = Color.Black,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = "Voice",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.Black
                                )
                            }
                        }

                        IconButton(
                            enabled = canInteract,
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
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = "Camera",
                                tint = LifeOsColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            enabled = canInteract,
                            onClick = {
                                visualMediaLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = "Gallery",
                                tint = LifeOsColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            enabled = canInteract,
                            onClick = { documentLauncher.launch(arrayOf("*/*")) }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AttachFile,
                                contentDescription = "Documents",
                                tint = LifeOsColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                } else {
                    val mins = recordingSeconds / 60
                    val secs = recordingSeconds % 60
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RecordingPulseDot(color = LifeOsColors.Coral)
                        RecordingEqualizerBars(color = LifeOsColors.Cyan)
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", mins, secs),
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = LifeOsColors.TextPrimary
                        )
                        TextButton(onClick = { stopAndReleaseRecorder(save = false) }) {
                            Text("Cancel", color = LifeOsColors.TextSecondary)
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = LifeOsColors.Coral,
                            modifier = Modifier.pressScaleClickable { stopAndReleaseRecorder(save = true) }
                        ) {
                            Text(
                                text = "Attach",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    val toDelete = pendingDeleteAttachment
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteAttachment = null },
            containerColor = LifeOsColors.SurfaceCard,
            title = { Text("Delete attachment?", color = LifeOsColors.TextPrimary) },
            text = {
                Text(
                    "Remove ${toDelete.relativePath.substringAfterLast('/')} permanently from this journal entry?",
                    color = LifeOsColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteAttachment(toDelete)
                        pendingDeleteAttachment = null
                    }
                ) {
                    Text("Delete", color = LifeOsColors.Coral)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAttachment = null }) {
                    Text("Cancel", color = LifeOsColors.TextSecondary)
                }
            }
        )
    }

    val photoPreview = activePhotoPreview
    if (photoPreview != null) {
        InAppPhotoViewerDialog(
            file = photoPreview,
            onDismiss = { activePhotoPreview = null }
        )
    }

    val videoPreview = activeVideoPreview
    if (videoPreview != null) {
        InAppVideoPlayerDialog(
            file = videoPreview,
            onDismiss = { activeVideoPreview = null }
        )
    }

    if (showReminderDialog) {
        app.lifeos.ui.components.SlidingTimePickerDialog(
            title = "Daily Journal Reminder",
            accentColor = LifeOsColors.Cyan,
            initialHour = uiState.reminderHour,
            initialMinute = uiState.reminderMinute,
            showEnableSwitch = true,
            initialEnabled = uiState.reminderEnabled,
            onDismiss = { showReminderDialog = false },
            onConfirm = { enabled, hour, minute ->
                onSaveReminder(enabled, hour, minute)
                showReminderDialog = false
            }
        )
    }
}

@Composable
private fun InAppPhotoViewerDialog(
    file: File,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(file)
                    .crossfade(true)
                    .build(),
                contentDescription = "Photo preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            offset = if (newScale > 1f) {
                                Offset(offset.x + pan.x, offset.y + pan.y)
                            } else {
                                Offset.Zero
                            }
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
            Surface(
                shape = CircleShape,
                color = Color(0xCC111622),
                border = BorderStroke(1.dp, Color(0xFF283245)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close photo",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun InAppVideoPlayerDialog(
    file: File,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        val controller = MediaController(ctx)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setVideoURI(Uri.fromFile(file))
                        setOnPreparedListener { mp ->
                            mp.isLooping = false
                            start()
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            Surface(
                shape = CircleShape,
                color = Color(0xCC111622),
                border = BorderStroke(1.dp, Color(0xFF283245)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close video",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StaticWaveformBars(
    seed: Long,
    activeColor: Color,
    progressFraction: Float = 0.54f,
    isPlaying: Boolean = false
) {
    val heights = remember(seed) {
        List(26) { i ->
            val h = ((seed * 31L + i * 17L) % 100L).toInt().coerceIn(22, 100)
            h / 100f
        }
    }
    val wavePhase = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "voicePlayWave")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * kotlin.math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavePhase"
        )
        phase
    } else {
        0f
    }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
    ) {
        val count = heights.size
        val step = size.width / count.toFloat()
        val barWidth = (step * 0.56f).coerceAtLeast(2.dp.toPx())
        val activeCutoff = (progressFraction.coerceIn(0f, 1f) * count).toInt().coerceAtLeast(1)
        heights.forEachIndexed { idx, baseFrac ->
            val animatedFrac = if (isPlaying) {
                val wave = 0.72f + 0.28f * kotlin.math.sin(wavePhase + idx * 0.55f)
                (baseFrac * wave).coerceIn(0.18f, 1f)
            } else {
                baseFrac
            }
            val barH = size.height * animatedFrac
            val top = (size.height - barH) / 2f
            drawRoundRect(
                color = if (idx < activeCutoff) activeColor else LifeOsColors.TrackSurface,
                topLeft = Offset(idx * step, top),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
private fun RecordingEqualizerBars(color: Color) {
    val transition = rememberInfiniteTransition(label = "voiceEq")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * kotlin.math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "eqPhase"
    )
    Canvas(
        modifier = Modifier
            .width(46.dp)
            .height(20.dp)
    ) {
        val barCount = 9
        val step = size.width / barCount.toFloat()
        val barWidth = (step * 0.52f).coerceAtLeast(2.dp.toPx())
        for (i in 0 until barCount) {
            val amp = 0.25f + 0.75f * ((kotlin.math.sin(phase + i * 0.85f) + 1f) * 0.5f)
            val barH = size.height * amp
            val top = (size.height - barH) / 2f
            drawRoundRect(
                color = color,
                topLeft = Offset(i * step, top),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
private fun PromptPillChip(
    label: String,
    selected: Boolean,
    hasContent: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) LifeOsColors.Cyan.copy(alpha = 0.14f) else LifeOsColors.SurfaceCard,
        border = BorderStroke(
            1.dp,
            when {
                selected -> LifeOsColors.Cyan
                hasContent -> LifeOsColors.Emerald.copy(alpha = 0.45f)
                else -> LifeOsColors.HairlineBorder
            }
        ),
        modifier = Modifier.pressScaleClickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (hasContent && !selected) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(LifeOsColors.Emerald)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) LifeOsColors.Cyan else LifeOsColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecordingPulseDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "recordingPulse")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )
    Box(
        modifier = Modifier
            .size(10.dp)
            .graphicsLayer { alpha = pulse }
            .clip(CircleShape)
            .background(color)
    )
}

private data class SlidingDayItem(
    val isoDate: String,
    val dayShort: String,
    val dayNumber: String
)

private fun buildSlidingDays(anchorIso: String, count: Int): List<SlidingDayItem> {
    val today = runCatching { LocalDate.parse(anchorIso) }.getOrNull() ?: LocalDate.now()
    return List(count) { idx ->
        val d = today.minusDays((count - 1 - idx).toLong())
        SlidingDayItem(
            isoDate = d.format(DateTimeFormatter.ISO_LOCAL_DATE),
            dayShort = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US),
            dayNumber = d.dayOfMonth.toString()
        )
    }
}

private fun formatVoiceMetadata(relativePath: String, sizeBytes: Long): String {
    val name = relativePath.substringAfterLast('/')
    val secMatch = Regex("""voice_(\d+)s_""").find(name)?.groupValues?.get(1)?.toLongOrNull()
    val durStr = if (secMatch != null) {
        String.format(Locale.US, "%02d:%02d", secMatch / 60L, secMatch % 60L)
    } else {
        "${(sizeBytes / 1024L).coerceAtLeast(1L)} KB"
    }
    return durStr
}

private fun countWords(text: String): Int =
    text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }

private fun moodColorFor(value: Int): Color = when (value) {
    1 -> LifeOsColors.Coral
    2 -> LifeOsColors.Amber
    3 -> LifeOsColors.Gold
    4 -> LifeOsColors.Cyan
    else -> LifeOsColors.Emerald
}

private fun moodLabelFor(value: Int): String = when (value) {
    1 -> "Restless"
    2 -> "Low"
    3 -> "Steady"
    4 -> "Focused"
    else -> "Peak"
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
