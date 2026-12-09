package app.lifeos.sync

import android.app.PendingIntent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thrown when Google Identity Services requires interactive user consent before
 * Drive API requests can proceed.
 */
class DriveResolutionRequiredException(
    val pendingIntent: PendingIntent,
    message: String = "Google Drive authorization requires user consent."
) : Exception(message)

/**
 * Represents a non-success HTTP status returned by the Google Drive REST v3 API.
 * HTTP 408, 429, and 5xx responses are marked [isRetryable] = true for exponential backoff.
 */
class DriveHttpException(
    val statusCode: Int,
    message: String,
    val isRetryable: Boolean = isRetryableStatusCode(statusCode)
) : IOException(message) {

    companion object {
        fun isRetryableStatusCode(statusCode: Int): Boolean =
            statusCode == 408 || statusCode == 429 || statusCode in 500..599
    }
}

/**
 * Internal token provider abstraction allowing [DriveRestClient.executeWithAuthRetry]
 * to be unit-tested without Android Play Services or PendingIntent mocks.
 */
internal interface DriveTokenProvider {
    suspend fun authorize(): DriveAuthState
    suspend fun clearAndReauthorize(staleToken: String): DriveAuthState
}

private class DriveAuthManagerTokenProvider(
    private val authManager: DriveAuthManager
) : DriveTokenProvider {
    override suspend fun authorize(): DriveAuthState = authManager.authorize()
    override suspend fun clearAndReauthorize(staleToken: String): DriveAuthState =
        authManager.clearAndReauthorize(staleToken)
}

/**
 * Google Drive REST v3 implementation backed solely by [HttpURLConnection] and
 * `kotlinx.serialization`, streaming on-disk bytes directly (plaintext under `NoOpCipher`
 * in Phase 5, Tink ciphertext in Phase 8) without decrypting before upload.
 *
 * Security invariants:
 * - Communicates exclusively with Google Drive API endpoints (`www.googleapis.com`).
 * - Never logs access tokens, filenames, or personal data.
 * - On HTTP 401, clears the stale GIS token and retries the request once.
 */
@Singleton
class DriveRestClient internal constructor(
    private val tokenProvider: DriveTokenProvider,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : DriveRemoteClient {

    @Inject
    constructor(authManager: DriveAuthManager) : this(
        tokenProvider = DriveAuthManagerTokenProvider(authManager),
        ioDispatcher = Dispatchers.IO
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    private val folderCache = ConcurrentHashMap<String, String>()

    fun clearFolderCache() {
        folderCache.clear()
    }

    override suspend fun ensureRootFolder(folderName: String): String =
        withContext(ioDispatcher) {
            val cacheKey = "root/$folderName"
            folderCache[cacheKey]?.let { return@withContext it }

            val folderId = executeWithAuthRetry { token ->
                findFolderId(token = token, parentId = "root", folderName = folderName)
                    ?: createFolder(token = token, parentId = "root", folderName = folderName)
            }
            folderCache[cacheKey] = folderId
            folderId
        }

    override suspend fun ensureFolderHierarchy(rootFolderId: String, relativeDir: String): String =
        withContext(ioDispatcher) {
            val segments = relativeDir
                .replace('\\', '/')
                .split('/')
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            if (segments.isEmpty()) {
                return@withContext rootFolderId
            }

            var currentParentId = rootFolderId
            for (segment in segments) {
                val cacheKey = "$currentParentId/$segment"
                val cachedId = folderCache[cacheKey]
                currentParentId = if (cachedId != null) {
                    cachedId
                } else {
                    val resolvedId = executeWithAuthRetry { token ->
                        findFolderId(token = token, parentId = currentParentId, folderName = segment)
                            ?: createFolder(token = token, parentId = currentParentId, folderName = segment)
                    }
                    folderCache[cacheKey] = resolvedId
                    resolvedId
                }
            }
            currentParentId
        }

    override suspend fun uploadMultipart(
        parentFolderId: String,
        fileName: String,
        mimeType: String,
        localFile: File,
        existingDriveFileId: String?
    ): String = withContext(ioDispatcher) {
        require(localFile.exists() && localFile.isFile) {
            "Local file does not exist for multipart upload."
        }

        executeWithAuthRetry { token ->
            val boundary = "lifeos_mp_${UUID.randomUUID().toString().replace("-", "")}"
            val metadata = if (existingDriveFileId.isNullOrBlank()) {
                DriveFileMetadataRequest(name = fileName, parents = listOf(parentFolderId))
            } else {
                DriveFileMetadataRequest(name = fileName)
            }
            val metadataBytes = json.encodeToString(metadata).toByteArray(StandardCharsets.UTF_8)

            val preamble = buildString {
                append("--").append(boundary).append("\r\n")
                append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            }.toByteArray(StandardCharsets.UTF_8)

            val mediaHeader = buildString {
                append("\r\n--").append(boundary).append("\r\n")
                append("Content-Type: ").append(mimeType).append("\r\n\r\n")
            }.toByteArray(StandardCharsets.UTF_8)

            val closing = "\r\n--$boundary--\r\n".toByteArray(StandardCharsets.UTF_8)
            val totalContentLength = preamble.size.toLong() +
                metadataBytes.size.toLong() +
                mediaHeader.size.toLong() +
                localFile.length() +
                closing.size.toLong()

            val isUpdate = !existingDriveFileId.isNullOrBlank()
            val endpoint = if (isUpdate) {
                "$DRIVE_UPLOAD_BASE_URL/${encodePathSegment(existingDriveFileId!!)}?uploadType=multipart&fields=id"
            } else {
                "$DRIVE_UPLOAD_BASE_URL?uploadType=multipart&fields=id"
            }

            val connection = openConnection(
                urlString = endpoint,
                method = if (isUpdate) "PATCH" else "POST",
                token = token
            )
            try {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
                connection.setFixedLengthStreamingMode(totalContentLength)

                BufferedOutputStream(connection.outputStream).use { out ->
                    out.write(preamble)
                    out.write(metadataBytes)
                    out.write(mediaHeader)
                    FileInputStream(localFile).use { input ->
                        input.copyTo(out, BUFFER_SIZE_BYTES)
                    }
                    out.write(closing)
                    out.flush()
                }

                val code = connection.responseCode
                val body = readResponseBody(connection, isError = code !in 200..299)
                if (code !in 200..299) {
                    throw DriveHttpException(
                        statusCode = code,
                        message = "Drive multipart upload failed (HTTP $code)."
                    )
                }
                parseFileId(body)
            } finally {
                connection.disconnect()
            }
        }
    }

    override suspend fun uploadResumable(
        parentFolderId: String,
        fileName: String,
        mimeType: String,
        localFile: File,
        existingDriveFileId: String?
    ): String = withContext(ioDispatcher) {
        require(localFile.exists() && localFile.isFile) {
            "Local file does not exist for resumable upload."
        }

        val totalSize = localFile.length()

        executeWithAuthRetry { token ->
            val sessionUri = initiateResumableSession(
                token = token,
                parentFolderId = parentFolderId,
                fileName = fileName,
                mimeType = mimeType,
                totalSize = totalSize,
                existingDriveFileId = existingDriveFileId
            )

            if (totalSize == 0L) {
                return@executeWithAuthRetry uploadEmptyResumable(
                    token = token,
                    sessionUri = sessionUri,
                    mimeType = mimeType
                )
            }

            val buffer = ByteArray(RESUMABLE_CHUNK_SIZE_BYTES)
            var offset = 0L

            RandomAccessFile(localFile, "r").use { raf ->
                while (offset < totalSize) {
                    val remaining = totalSize - offset
                    val chunkSize = minOf(RESUMABLE_CHUNK_SIZE_BYTES.toLong(), remaining).toInt()
                    raf.seek(offset)
                    raf.readFully(buffer, 0, chunkSize)

                    val rangeEnd = offset + chunkSize - 1L
                    val connection = openConnection(
                        urlString = sessionUri,
                        method = "PUT",
                        token = token
                    )
                    try {
                        connection.instanceFollowRedirects = false
                        connection.doOutput = true
                        connection.setRequestProperty("Content-Type", mimeType)
                        connection.setRequestProperty(
                            "Content-Range",
                            "bytes $offset-$rangeEnd/$totalSize"
                        )
                        connection.setFixedLengthStreamingMode(chunkSize)

                        BufferedOutputStream(connection.outputStream).use { out ->
                            out.write(buffer, 0, chunkSize)
                            out.flush()
                        }

                        val code = connection.responseCode
                        when (code) {
                            200, 201 -> {
                                val body = readResponseBody(connection, isError = false)
                                return@executeWithAuthRetry parseFileId(body)
                            }

                            308 -> {
                                val rangeHeader = connection.getHeaderField("Range")
                                val ackEnd = parseRangeLastByte(rangeHeader)
                                offset = if (ackEnd != null && ackEnd >= offset) {
                                    ackEnd + 1L
                                } else {
                                    offset + chunkSize
                                }
                            }

                            else -> {
                                throw DriveHttpException(
                                    statusCode = code,
                                    message = "Drive resumable chunk upload failed (HTTP $code)."
                                )
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }
                }
            }

            throw IOException("Resumable upload finished without receiving a Drive file ID.")
        }
    }

    override suspend fun deleteFile(driveFileId: String): RemoteDeleteResult =
        withContext(ioDispatcher) {
            executeWithAuthRetry { token ->
                val endpoint = "$DRIVE_FILES_BASE_URL/${encodePathSegment(driveFileId)}"
                val connection = openConnection(
                    urlString = endpoint,
                    method = "DELETE",
                    token = token
                )
                try {
                    val code = connection.responseCode
                    when (code) {
                        204, 200 -> RemoteDeleteResult.DELETED
                        404 -> RemoteDeleteResult.ALREADY_NOT_FOUND
                        else -> throw DriveHttpException(
                            statusCode = code,
                            message = "Drive file delete failed (HTTP $code)."
                        )
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }

    override suspend fun getStorageQuota(): DriveQuotaInfo =
        withContext(ioDispatcher) {
            executeWithAuthRetry { token ->
                val endpoint = "$DRIVE_ABOUT_URL?fields=${urlEncode("storageQuota(usage,limit)")}"
                val connection = openConnection(
                    urlString = endpoint,
                    method = "GET",
                    token = token
                )
                try {
                    val code = connection.responseCode
                    val body = readResponseBody(connection, isError = code !in 200..299)
                    if (code !in 200..299) {
                        throw DriveHttpException(
                            statusCode = code,
                            message = "Drive quota request failed (HTTP $code)."
                        )
                    }
                    val parsed = json.decodeFromString<DriveAboutResponse>(body)
                    DriveQuotaInfo(
                        usageBytes = parsed.storageQuota?.usage?.toLongOrNull() ?: 0L,
                        limitBytes = parsed.storageQuota?.limit?.toLongOrNull() ?: 0L
                    )
                } finally {
                    connection.disconnect()
                }
            }
        }

    override suspend fun listFilesRecursive(rootFolderId: String): List<DriveRemoteFile> =
        withContext(ioDispatcher) {
            val results = mutableListOf<DriveRemoteFile>()
            val queue = ArrayDeque<Pair<String, String>>()
            queue.addLast(rootFolderId to "")

            while (queue.isNotEmpty()) {
                val (folderId, prefix) = queue.removeFirst()
                val children = listChildren(folderId)
                for (child in children) {
                    val relPath = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                    if (child.mimeType == FOLDER_MIME_TYPE) {
                        queue.addLast(child.id to relPath)
                    } else {
                        results.add(
                            DriveRemoteFile(
                                driveFileId = child.id,
                                name = child.name,
                                relativePath = relPath,
                                mimeType = child.mimeType,
                                sizeBytes = child.size?.toLongOrNull() ?: 0L,
                                md5Checksum = child.md5Checksum
                            )
                        )
                    }
                }
            }

            results.sortedBy { it.relativePath }
        }

    override suspend fun downloadFile(driveFileId: String, targetFile: File): Unit =
        withContext(ioDispatcher) {
            val parent = targetFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }

            executeWithAuthRetry { token ->
                val endpoint = "$DRIVE_FILES_BASE_URL/${encodePathSegment(driveFileId)}?alt=media"
                val tempFile = File(
                    targetFile.parentFile,
                    ".${targetFile.name}.${UUID.randomUUID()}.tmp"
                )
                val connection = openConnection(
                    urlString = endpoint,
                    method = "GET",
                    token = token
                )
                try {
                    val code = connection.responseCode
                    if (code !in 200..299) {
                        throw DriveHttpException(
                            statusCode = code,
                            message = "Drive file download failed (HTTP $code)."
                        )
                    }
                    connection.inputStream.use { input ->
                        FileOutputStream(tempFile).use { output ->
                            input.copyTo(output, BUFFER_SIZE_BYTES)
                            output.fd.sync()
                        }
                    }
                    moveAtomically(tempFile, targetFile)
                } catch (e: Throwable) {
                    tempFile.delete()
                    throw e
                } finally {
                    connection.disconnect()
                }
            }
        }

    /**
     * Authorizes via [DriveTokenProvider], executes [block], and if [block] fails with HTTP 401
     * clears the stale token and retries [block] at most once.
     */
    internal suspend fun <T> executeWithAuthRetry(
        block: suspend (accessToken: String) -> T
    ): T {
        val initialToken = resolveToken(tokenProvider.authorize())
        return try {
            block(initialToken)
        } catch (e: DriveHttpException) {
            if (e.statusCode != HTTP_UNAUTHORIZED) {
                throw e
            }
            val refreshedToken = resolveToken(tokenProvider.clearAndReauthorize(initialToken))
            block(refreshedToken)
        }
    }

    private fun resolveToken(state: DriveAuthState): String =
        when (state) {
            is DriveAuthState.Authorized -> state.accessToken
            is DriveAuthState.ResolutionRequired -> throw DriveResolutionRequiredException(state.pendingIntent)
            is DriveAuthState.Error -> throw IOException(state.message)
        }

    private suspend fun listChildren(folderId: String): List<DriveFileItemDto> {
        val allItems = mutableListOf<DriveFileItemDto>()
        var pageToken: String? = null

        do {
            val currentPageToken = pageToken
            val page = executeWithAuthRetry { token ->
                val query = "'${escapeQueryValue(folderId)}' in parents and trashed = false"
                val fields = "nextPageToken,files(id,name,mimeType,size,md5Checksum)"
                val urlBuilder = StringBuilder(DRIVE_FILES_BASE_URL)
                    .append("?q=").append(urlEncode(query))
                    .append("&fields=").append(urlEncode(fields))
                    .append("&spaces=drive&pageSize=1000")
                if (!currentPageToken.isNullOrBlank()) {
                    urlBuilder.append("&pageToken=").append(urlEncode(currentPageToken))
                }

                val connection = openConnection(
                    urlString = urlBuilder.toString(),
                    method = "GET",
                    token = token
                )
                try {
                    val code = connection.responseCode
                    val body = readResponseBody(connection, isError = code !in 200..299)
                    if (code !in 200..299) {
                        throw DriveHttpException(
                            statusCode = code,
                            message = "Drive list files failed (HTTP $code)."
                        )
                    }
                    json.decodeFromString<DriveFileListResponse>(body)
                } finally {
                    connection.disconnect()
                }
            }
            allItems.addAll(page.files)
            pageToken = page.nextPageToken
        } while (!pageToken.isNullOrBlank())

        return allItems
    }

    private fun findFolderId(token: String, parentId: String, folderName: String): String? {
        val escapedName = escapeQueryValue(folderName)
        val escapedParent = escapeQueryValue(parentId)
        val query = "name = '$escapedName' and " +
            "mimeType = '$FOLDER_MIME_TYPE' and " +
            "'$escapedParent' in parents and trashed = false"
        val url = "$DRIVE_FILES_BASE_URL?q=${urlEncode(query)}" +
            "&fields=${urlEncode("files(id,name)")}&spaces=drive&pageSize=1"

        val connection = openConnection(urlString = url, method = "GET", token = token)
        try {
            val code = connection.responseCode
            val body = readResponseBody(connection, isError = code !in 200..299)
            if (code !in 200..299) {
                throw DriveHttpException(
                    statusCode = code,
                    message = "Drive folder lookup failed (HTTP $code)."
                )
            }
            return json.decodeFromString<DriveFileListResponse>(body).files.firstOrNull()?.id
        } finally {
            connection.disconnect()
        }
    }

    private fun createFolder(token: String, parentId: String, folderName: String): String {
        val metadata = DriveFileMetadataRequest(
            name = folderName,
            mimeType = FOLDER_MIME_TYPE,
            parents = listOf(parentId)
        )
        val bodyBytes = json.encodeToString(metadata).toByteArray(StandardCharsets.UTF_8)
        val url = "$DRIVE_FILES_BASE_URL?fields=id"

        val connection = openConnection(urlString = url, method = "POST", token = token)
        try {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.setFixedLengthStreamingMode(bodyBytes.size)
            connection.outputStream.use { out ->
                out.write(bodyBytes)
                out.flush()
            }

            val code = connection.responseCode
            val responseBody = readResponseBody(connection, isError = code !in 200..299)
            if (code !in 200..299) {
                throw DriveHttpException(
                    statusCode = code,
                    message = "Drive folder creation failed (HTTP $code)."
                )
            }
            return parseFileId(responseBody)
        } finally {
            connection.disconnect()
        }
    }

    private fun initiateResumableSession(
        token: String,
        parentFolderId: String,
        fileName: String,
        mimeType: String,
        totalSize: Long,
        existingDriveFileId: String?
    ): String {
        val isUpdate = !existingDriveFileId.isNullOrBlank()
        val metadata = if (isUpdate) {
            DriveFileMetadataRequest(name = fileName)
        } else {
            DriveFileMetadataRequest(name = fileName, parents = listOf(parentFolderId))
        }
        val bodyBytes = json.encodeToString(metadata).toByteArray(StandardCharsets.UTF_8)

        val endpoint = if (isUpdate) {
            "$DRIVE_UPLOAD_BASE_URL/${encodePathSegment(existingDriveFileId!!)}?uploadType=resumable&fields=id"
        } else {
            "$DRIVE_UPLOAD_BASE_URL?uploadType=resumable&fields=id"
        }

        val connection = openConnection(
            urlString = endpoint,
            method = if (isUpdate) "PATCH" else "POST",
            token = token
        )
        try {
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.setRequestProperty("X-Upload-Content-Type", mimeType)
            connection.setRequestProperty("X-Upload-Content-Length", totalSize.toString())
            connection.setFixedLengthStreamingMode(bodyBytes.size)

            connection.outputStream.use { out ->
                out.write(bodyBytes)
                out.flush()
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                throw DriveHttpException(
                    statusCode = code,
                    message = "Drive resumable session initiation failed (HTTP $code)."
                )
            }
            val location = connection.getHeaderField("Location")
            if (location.isNullOrBlank()) {
                throw IOException("Drive resumable initiation response missing Location header.")
            }
            return location
        } finally {
            connection.disconnect()
        }
    }

    private fun uploadEmptyResumable(
        token: String,
        sessionUri: String,
        mimeType: String
    ): String {
        val connection = openConnection(
            urlString = sessionUri,
            method = "PUT",
            token = token
        )
        try {
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", mimeType)
            connection.setRequestProperty("Content-Range", "bytes */0")
            connection.setFixedLengthStreamingMode(0)
            connection.outputStream.use { it.flush() }

            val code = connection.responseCode
            val body = readResponseBody(connection, isError = code !in 200..299)
            if (code !in 200..299) {
                throw DriveHttpException(
                    statusCode = code,
                    message = "Drive empty resumable upload failed (HTTP $code)."
                )
            }
            return parseFileId(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(
        urlString: String,
        method: String,
        token: String
    ): HttpURLConnection {
        val connection = URL(urlString).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.useCaches = false
        connection.setRequestProperty("Authorization", "Bearer $token")
        return connection
    }

    private fun readResponseBody(connection: HttpURLConnection, isError: Boolean): String {
        val stream = try {
            if (isError) connection.errorStream else connection.inputStream
        } catch (_: IOException) {
            connection.errorStream
        } ?: return ""
        return stream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
    }

    private fun parseFileId(body: String): String {
        val parsed = json.decodeFromString<DriveFileIdResponse>(body)
        if (parsed.id.isBlank()) {
            throw IOException("Drive API response did not contain a file ID.")
        }
        return parsed.id
    }

    private fun parseRangeLastByte(rangeHeader: String?): Long? {
        if (rangeHeader.isNullOrBlank()) return null
        val dashIdx = rangeHeader.indexOf('-')
        if (dashIdx < 0 || dashIdx + 1 >= rangeHeader.length) return null
        return rangeHeader.substring(dashIdx + 1).trim().toLongOrNull()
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

    private fun escapeQueryValue(value: String): String =
        value.replace("\\", "\\\\").replace("'", "\\'")

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun encodePathSegment(segment: String): String =
        URLEncoder.encode(segment, StandardCharsets.UTF_8.name()).replace("+", "%20")

    @Serializable
    private data class DriveFileMetadataRequest(
        @SerialName("name") val name: String,
        @SerialName("mimeType") val mimeType: String? = null,
        @SerialName("parents") val parents: List<String>? = null
    )

    @Serializable
    private data class DriveFileIdResponse(
        @SerialName("id") val id: String = ""
    )

    @Serializable
    private data class DriveFileItemDto(
        @SerialName("id") val id: String,
        @SerialName("name") val name: String,
        @SerialName("mimeType") val mimeType: String = "",
        @SerialName("size") val size: String? = null,
        @SerialName("md5Checksum") val md5Checksum: String? = null
    )

    @Serializable
    private data class DriveFileListResponse(
        @SerialName("nextPageToken") val nextPageToken: String? = null,
        @SerialName("files") val files: List<DriveFileItemDto> = emptyList()
    )

    @Serializable
    private data class DriveStorageQuotaDto(
        @SerialName("usage") val usage: String? = null,
        @SerialName("limit") val limit: String? = null
    )

    @Serializable
    private data class DriveAboutResponse(
        @SerialName("storageQuota") val storageQuota: DriveStorageQuotaDto? = null
    )

    companion object {
        private const val DRIVE_FILES_BASE_URL = "https://www.googleapis.com/drive/v3/files"
        private const val DRIVE_UPLOAD_BASE_URL = "https://www.googleapis.com/upload/drive/v3/files"
        private const val DRIVE_ABOUT_URL = "https://www.googleapis.com/drive/v3/about"
        private const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
        private const val HTTP_UNAUTHORIZED = 401
        private const val CONNECT_TIMEOUT_MS = 30_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val BUFFER_SIZE_BYTES = 64 * 1024

        // 1 MiB chunk size — exact multiple of Google Drive's required 256 KiB granularity.
        const val RESUMABLE_CHUNK_SIZE_BYTES = 1024 * 1024
    }
}
