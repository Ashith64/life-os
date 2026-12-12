package app.lifeos.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.annotation.OptIn
import androidx.hilt.work.HiltWorker
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.lifeos.core.db.dao.JournalDao
import app.lifeos.core.db.entity.AttachmentEntity
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.security.StorageCipher
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@HiltWorker
class MediaCompressionWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val journalDao: JournalDao,
    private val storageCipher: StorageCipher,
    private val dayMirrorRegenerator: DayMirrorRegenerator
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val localDate = inputData.getString(KEY_LOCAL_DATE) ?: return Result.failure()
        val entryId = inputData.getLong(KEY_ENTRY_ID, -1L)
        if (entryId <= 0L) return Result.failure()

        val sourceUriString = inputData.getString(KEY_SOURCE_URI) ?: return Result.failure()
        val sourceUri = Uri.parse(sourceUriString)
        val kind = inputData.getString(KEY_KIND) ?: KIND_FILE
        val displayName = inputData.getString(KEY_DISPLAY_NAME).orEmpty()
        val rawMimeType = inputData.getString(KEY_MIME_TYPE)?.ifBlank { null }
            ?: applicationContext.contentResolver.getType(sourceUri)
            ?: "application/octet-stream"

        val tempDir = File(applicationContext.cacheDir, "media_tmp")
        val tempFiles = mutableListOf<File>()

        return try {
            val nowMs = System.currentTimeMillis()
            val shortId = UUID.randomUUID().toString().replace("-", "").take(8)
            val lifeLogRoot = File(applicationContext.filesDir, DayMirrorRegenerator.ROOT_DIR_NAME)

            val processed: ProcessedAttachment = when {
                kind == KIND_PHOTO -> processPhoto(
                    sourceUri = sourceUri,
                    localDate = localDate,
                    nowMs = nowMs,
                    shortId = shortId,
                    lifeLogRoot = lifeLogRoot,
                    tempDir = tempDir,
                    tempFiles = tempFiles
                )

                kind == KIND_VIDEO -> processVideo(
                    sourceUri = sourceUri,
                    localDate = localDate,
                    nowMs = nowMs,
                    shortId = shortId,
                    lifeLogRoot = lifeLogRoot,
                    tempDir = tempDir,
                    tempFiles = tempFiles
                )

                rawMimeType.startsWith("audio/") -> processAudioNote(
                    sourceUri = sourceUri,
                    localDate = localDate,
                    displayName = displayName,
                    mimeType = rawMimeType,
                    nowMs = nowMs,
                    shortId = shortId,
                    lifeLogRoot = lifeLogRoot
                )

                else -> processGenericFile(
                    sourceUri = sourceUri,
                    localDate = localDate,
                    displayName = displayName,
                    mimeType = rawMimeType,
                    nowMs = nowMs,
                    shortId = shortId,
                    lifeLogRoot = lifeLogRoot
                )
            }

            withContext(Dispatchers.IO) {
                journalDao.insertAttachment(
                    AttachmentEntity(
                        entryId = entryId,
                        relativePath = processed.relativePath,
                        mime = processed.mime,
                        size = processed.sizeBytes,
                        sha256 = processed.sha256
                    )
                )
            }

            dayMirrorRegenerator.regenerateDay(localDate)
            Result.success()
        } catch (_: Exception) {
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        } finally {
            tempFiles.forEach { file ->
                runCatching { if (file.exists()) file.delete() }
            }
        }
    }

    private suspend fun processPhoto(
        sourceUri: Uri,
        localDate: String,
        nowMs: Long,
        shortId: String,
        lifeLogRoot: File,
        tempDir: File,
        tempFiles: MutableList<File>
    ): ProcessedAttachment = withContext(Dispatchers.IO) {
        if (!tempDir.exists()) tempDir.mkdirs()

        val source = ImageDecoder.createSource(applicationContext.contentResolver, sourceUri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val (targetW, targetH) = MediaProcessingHelper.computeScaledDimensions(
                width = info.size.width,
                height = info.size.height,
                maxDimension = MediaProcessingHelper.DEFAULT_MAX_PHOTO_DIMENSION
            )
            decoder.setTargetSize(targetW, targetH)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

        val webpTemp = File(tempDir, "photo_$shortId.webp").also { tempFiles.add(it) }
        try {
            webpTemp.outputStream().use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, WEBP_QUALITY, out)
                if (!ok) error("WebP compression failed")
                out.flush()
            }
        } finally {
            bitmap.recycle()
        }

        val relativePath = MediaProcessingHelper.buildMediaRelativePath(
            localDate = localDate,
            prefix = "photo",
            extension = "webp",
            timestampMs = nowMs,
            shortId = shortId
        )
        val targetFile = encryptFileAtomically(
            plainSourceFile = webpTemp,
            lifeLogRoot = lifeLogRoot,
            relativePath = relativePath
        )

        ProcessedAttachment(
            relativePath = relativePath,
            mime = "image/webp",
            sizeBytes = targetFile.length(),
            sha256 = MediaProcessingHelper.sha256Hex(targetFile)
        )
    }

    @OptIn(UnstableApi::class)
    private suspend fun processVideo(
        sourceUri: Uri,
        localDate: String,
        nowMs: Long,
        shortId: String,
        lifeLogRoot: File,
        tempDir: File,
        tempFiles: MutableList<File>
    ): ProcessedAttachment {
        val (inputTemp, outputTemp, sourceHeight) = withContext(Dispatchers.IO) {
            if (!tempDir.exists()) tempDir.mkdirs()
            val inputFile = File(tempDir, "video_in_$shortId.mp4").also { tempFiles.add(it) }
            val outputFile = File(tempDir, "video_out_$shortId.mp4").also { tempFiles.add(it) }

            applicationContext.contentResolver.openInputStream(sourceUri)?.use { input ->
                inputFile.outputStream().use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            } ?: error("Unable to open video stream")

            val height = readVideoHeight(inputFile)
            Triple(inputFile, outputFile, height)
        }

        // Media3 Transformer must be built and started on a Looper thread (Main).
        withContext(Dispatchers.Main) {
            transcodeVideoOnMain(
                inputFile = inputTemp,
                outputFile = outputTemp,
                downscaleTo1080p = sourceHeight > TARGET_VIDEO_HEIGHT
            )
        }

        return withContext(Dispatchers.IO) {
            val relativePath = MediaProcessingHelper.buildMediaRelativePath(
                localDate = localDate,
                prefix = "video",
                extension = "mp4",
                timestampMs = nowMs,
                shortId = shortId
            )
            val targetFile = encryptFileAtomically(
                plainSourceFile = outputTemp,
                lifeLogRoot = lifeLogRoot,
                relativePath = relativePath
            )

            ProcessedAttachment(
                relativePath = relativePath,
                mime = "video/mp4",
                sizeBytes = targetFile.length(),
                sha256 = MediaProcessingHelper.sha256Hex(targetFile)
            )
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun transcodeVideoOnMain(
        inputFile: File,
        outputFile: File,
        downscaleTo1080p: Boolean
    ) = suspendCancellableCoroutine { cont ->
        val mediaItem = MediaItem.fromUri(Uri.fromFile(inputFile))
        val videoEffects = if (downscaleTo1080p) {
            listOf(Presentation.createForHeight(TARGET_VIDEO_HEIGHT))
        } else {
            emptyList()
        }
        val editedMediaItem = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(emptyList(), videoEffects))
            .build()

        val encoderFactory = DefaultEncoderFactory.Builder(applicationContext)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(TARGET_VIDEO_BITRATE_BPS)
                    .build()
            )
            .build()

        val transformer = Transformer.Builder(applicationContext)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (cont.isActive) {
                        cont.resume(Unit)
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    if (cont.isActive) {
                        cont.resumeWithException(exportException)
                    }
                }
            })
            .build()

        cont.invokeOnCancellation {
            transformer.cancel()
        }

        transformer.start(editedMediaItem, outputFile.absolutePath)
    }

    private suspend fun processAudioNote(
        sourceUri: Uri,
        localDate: String,
        displayName: String,
        mimeType: String,
        nowMs: Long,
        shortId: String,
        lifeLogRoot: File
    ): ProcessedAttachment = withContext(Dispatchers.IO) {
        val extension = resolveFileExtension(displayName, mimeType).ifBlank { "m4a" }
        val durationSec = extractDurationSeconds(sourceUri)
        val prefix = if (durationSec > 0L) "voice_${durationSec}s" else "voice"
        val relativePath = MediaProcessingHelper.buildMediaRelativePath(
            localDate = localDate,
            prefix = prefix,
            extension = extension,
            timestampMs = nowMs,
            shortId = shortId
        )

        val targetFile = File(lifeLogRoot, relativePath)
        targetFile.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }
        val tempEncrypted = File(targetFile.parentFile, ".${targetFile.name}.tmp")
        val aad = relativePath.toByteArray(StandardCharsets.UTF_8)

        try {
            applicationContext.contentResolver.openInputStream(sourceUri)?.use { input ->
                storageCipher.wrapOutputStream(tempEncrypted.outputStream(), aad).use { cipherOut ->
                    input.copyTo(cipherOut)
                    cipherOut.flush()
                }
            } ?: error("Unable to open audio stream")

            moveAtomically(tempEncrypted, targetFile)
        } catch (e: Exception) {
            tempEncrypted.delete()
            throw e
        }

        ProcessedAttachment(
            relativePath = relativePath,
            mime = mimeType,
            sizeBytes = targetFile.length(),
            sha256 = MediaProcessingHelper.sha256Hex(targetFile)
        )
    }

    private fun extractDurationSeconds(sourceUri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(applicationContext, sourceUri)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            (ms / 1_000L).coerceAtLeast(0L)
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private suspend fun processGenericFile(
        sourceUri: Uri,
        localDate: String,
        displayName: String,
        mimeType: String,
        nowMs: Long,
        shortId: String,
        lifeLogRoot: File
    ): ProcessedAttachment = withContext(Dispatchers.IO) {
        val extension = resolveFileExtension(displayName, mimeType)
        val relativePath = MediaProcessingHelper.buildMediaRelativePath(
            localDate = localDate,
            prefix = "file",
            extension = extension,
            timestampMs = nowMs,
            shortId = shortId
        )

        val targetFile = File(lifeLogRoot, relativePath)
        targetFile.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }
        val tempEncrypted = File(targetFile.parentFile, ".${targetFile.name}.tmp")
        val aad = relativePath.toByteArray(StandardCharsets.UTF_8)

        try {
            applicationContext.contentResolver.openInputStream(sourceUri)?.use { input ->
                storageCipher.wrapOutputStream(tempEncrypted.outputStream(), aad).use { cipherOut ->
                    input.copyTo(cipherOut)
                    cipherOut.flush()
                }
            } ?: error("Unable to open attachment stream")

            moveAtomically(tempEncrypted, targetFile)
        } catch (e: Exception) {
            tempEncrypted.delete()
            throw e
        }

        ProcessedAttachment(
            relativePath = relativePath,
            mime = mimeType,
            sizeBytes = targetFile.length(),
            sha256 = MediaProcessingHelper.sha256Hex(targetFile)
        )
    }

    private fun encryptFileAtomically(
        plainSourceFile: File,
        lifeLogRoot: File,
        relativePath: String
    ): File {
        val targetFile = File(lifeLogRoot, relativePath)
        targetFile.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }
        val tempEncrypted = File(targetFile.parentFile, ".${targetFile.name}.tmp")
        val aad = relativePath.toByteArray(StandardCharsets.UTF_8)

        try {
            plainSourceFile.inputStream().use { input ->
                storageCipher.wrapOutputStream(tempEncrypted.outputStream(), aad).use { cipherOut ->
                    input.copyTo(cipherOut)
                    cipherOut.flush()
                }
            }
            moveAtomically(tempEncrypted, targetFile)
        } catch (e: Exception) {
            tempEncrypted.delete()
            throw e
        }
        return targetFile
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    private fun readVideoHeight(file: File): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()
                ?: 0
        } catch (_: Exception) {
            0
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun resolveFileExtension(displayName: String, mimeType: String): String {
        val fromName = displayName.substringAfterLast('.', "")
            .takeIf { displayName.contains('.') && it.isNotBlank() }
        if (fromName != null) {
            return MediaProcessingHelper.sanitizeFileName(fromName)
        }
        val fromMime = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
        return fromMime?.takeIf { it.isNotBlank() } ?: "bin"
    }

    private data class ProcessedAttachment(
        val relativePath: String,
        val mime: String,
        val sizeBytes: Long,
        val sha256: String
    )

    companion object {
        const val KEY_LOCAL_DATE = "local_date"
        const val KEY_ENTRY_ID = "entry_id"
        const val KEY_SOURCE_URI = "source_uri"
        const val KEY_KIND = "kind"
        const val KEY_DISPLAY_NAME = "display_name"
        const val KEY_MIME_TYPE = "mime_type"

        const val KIND_PHOTO = "photo"
        const val KIND_VIDEO = "video"
        const val KIND_FILE = "file"

        private const val WEBP_QUALITY = 80
        private const val TARGET_VIDEO_HEIGHT = 1080
        private const val TARGET_VIDEO_BITRATE_BPS = 5_000_000
        private const val MAX_RETRIES = 2
    }
}
