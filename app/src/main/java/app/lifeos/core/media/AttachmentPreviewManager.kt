package app.lifeos.core.media

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.lifeos.core.db.entity.AttachmentEntity
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.security.StorageCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AttachmentPreviewManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storageCipher: StorageCipher
) {
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    fun enqueueCompression(
        localDate: String,
        entryId: Long,
        sourceUri: Uri,
        kind: String,
        displayName: String?,
        mimeType: String?
    ) {
        val request = OneTimeWorkRequestBuilder<MediaCompressionWorker>()
            .setInputData(
                workDataOf(
                    MediaCompressionWorker.KEY_LOCAL_DATE to localDate,
                    MediaCompressionWorker.KEY_ENTRY_ID to entryId,
                    MediaCompressionWorker.KEY_SOURCE_URI to sourceUri.toString(),
                    MediaCompressionWorker.KEY_KIND to kind,
                    MediaCompressionWorker.KEY_DISPLAY_NAME to (displayName.orEmpty()),
                    MediaCompressionWorker.KEY_MIME_TYPE to (mimeType.orEmpty())
                )
            )
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }

    suspend fun getDecryptedPreviewFile(attachment: AttachmentEntity): File? =
        withContext(ioDispatcher) {
            val cacheFile = cacheFileFor(attachment)
            if (cacheFile.exists() && cacheFile.length() > 0L) {
                return@withContext cacheFile
            }

            val encryptedSource = encryptedFileFor(attachment)
            if (!encryptedSource.exists()) {
                return@withContext null
            }

            cacheFile.parentFile?.let { parent ->
                if (!parent.exists()) parent.mkdirs()
            }

            val tempFile = File(cacheFile.parentFile, ".${cacheFile.name}.tmp")
            val aad = attachment.relativePath.toByteArray(StandardCharsets.UTF_8)

            try {
                storageCipher.wrapInputStream(encryptedSource.inputStream(), aad).use { plainIn ->
                    tempFile.outputStream().use { out ->
                        plainIn.copyTo(out)
                        out.flush()
                    }
                }
                try {
                    Files.move(
                        tempFile.toPath(),
                        cacheFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(
                        tempFile.toPath(),
                        cacheFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING
                    )
                }
                cacheFile
            } catch (_: Exception) {
                tempFile.delete()
                null
            }
        }

    suspend fun getShareUri(attachment: AttachmentEntity): Uri? {
        val file = getDecryptedPreviewFile(attachment) ?: return null
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    suspend fun deleteAttachmentFiles(attachment: AttachmentEntity) = withContext(ioDispatcher) {
        runCatching {
            val encrypted = encryptedFileFor(attachment)
            if (encrypted.exists()) encrypted.delete()
        }
        runCatching {
            val cached = cacheFileFor(attachment)
            if (cached.exists()) cached.delete()
        }
    }

    private fun encryptedFileFor(attachment: AttachmentEntity): File =
        File(
            File(context.filesDir, DayMirrorRegenerator.ROOT_DIR_NAME),
            attachment.relativePath
        )

    private fun cacheFileFor(attachment: AttachmentEntity): File {
        val rawName = attachment.relativePath.substringAfterLast('/')
        val safeName = MediaProcessingHelper.sanitizeFileName(rawName)
        val cacheDir = File(context.cacheDir, MEDIA_CACHE_DIR)
        return File(cacheDir, "${attachment.sha256.take(16)}_$safeName")
    }

    companion object {
        const val MEDIA_CACHE_DIR = "media_cache"
    }
}
