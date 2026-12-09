package app.lifeos.export

import android.content.Context
import android.net.Uri
import app.lifeos.BuildConfig
import app.lifeos.core.db.dao.DailyRollupDao
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.db.dao.JournalDao
import app.lifeos.core.db.dao.SleepNightDao
import app.lifeos.core.db.dao.TaskDao
import app.lifeos.core.db.entity.DailyRollupEntity
import app.lifeos.core.db.entity.EventEntity
import app.lifeos.core.db.entity.JournalEntryEntity
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.security.StorageCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bridges Room DAOs, local encrypted `LifeLog/` day files + media attachments, [StorageCipher],
 * and [LifeOsExporter] to stream exports directly to a Storage Access Framework (SAF) [Uri]
 * on [Dispatchers.IO].
 *
 * Note: Resolves the canonical `LifeLog/` root directly via `File(context.filesDir, DayMirrorRegenerator.ROOT_DIR_NAME)`
 * matching `DayMirrorRegenerator` without requiring a Hilt binding for `DayFileWriter`.
 */
@Singleton
class ExportRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val eventDao: EventDao,
    private val dailyRollupDao: DailyRollupDao,
    private val taskDao: TaskDao,
    private val journalDao: JournalDao,
    private val sleepNightDao: SleepNightDao,
    private val storageCipher: StorageCipher
) : ExportDataSource {

    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    private val lifeLogRootDir: File
        get() = File(context.filesDir, DayMirrorRegenerator.ROOT_DIR_NAME)

    suspend fun exportToUri(
        uri: Uri,
        request: ExportRequest,
        onProgress: (ExportProgress) -> Unit = {}
    ): Result<ExportResult> = withContext(ioDispatcher) {
        try {
            val outputStream = context.contentResolver.openOutputStream(uri, "w")
                ?: return@withContext Result.failure(
                    IOException("Unable to open destination file for writing.")
                )
            val result = outputStream.use { out ->
                exportToOutputStream(
                    output = out,
                    request = request,
                    onProgress = onProgress
                )
            }
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportToOutputStream(
        output: OutputStream,
        request: ExportRequest,
        onProgress: (ExportProgress) -> Unit = {}
    ): ExportResult = withContext(ioDispatcher) {
        val exporter = LifeOsExporter()
        exporter.export(
            request = request,
            output = output,
            dataSource = this@ExportRepository,
            appVersion = BuildConfig.VERSION_NAME,
            onProgress = onProgress
        )
    }

    override suspend fun getEventsPage(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<EventEntity> = eventDao.getPageInDateRange(
        startDate = startDate,
        endDate = endDate,
        limit = limit,
        offset = offset
    )

    override suspend fun getDailyRollupsPage(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<DailyRollupEntity> = dailyRollupDao.getPageInDateRange(
        startDate = startDate,
        endDate = endDate,
        limit = limit,
        offset = offset
    )

    override suspend fun getTaskInstancesPage(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<TaskInstanceEntity> = taskDao.getInstancesPageInDateRange(
        startDate = startDate,
        endDate = endDate,
        limit = limit,
        offset = offset
    )

    override suspend fun getSleepNightsPage(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<SleepNightEntity> = sleepNightDao.getNightsPageInDateRange(
        startDate = startDate,
        endDate = endDate,
        limit = limit,
        offset = offset
    )

    override suspend fun getJournalEntriesPage(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<JournalEntryEntity> = journalDao.getEntriesPageInDateRange(
        startDate = startDate,
        endDate = endDate,
        limit = limit,
        offset = offset
    )

    override fun listArchiveFiles(
        startDate: String?,
        endDate: String?,
        includeMedia: Boolean
    ): List<ExportFileSource> = collectArchiveFiles(
        rootDir = lifeLogRootDir,
        storageCipher = storageCipher,
        startDate = startDate,
        endDate = endDate,
        includeMedia = includeMedia
    )

    internal companion object {
        const val MEDIA_DIR_PREFIX = "media"
        const val DAYS_DIR_PREFIX = "days/"
        val DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
        val DAY_MEDIA_REGEX = Regex("""^days/(\d{4}-\d{2}-\d{2})/media/(.+)$""")

        internal fun collectArchiveFiles(
            rootDir: File,
            storageCipher: StorageCipher,
            startDate: String?,
            endDate: String?,
            includeMedia: Boolean
        ): List<ExportFileSource> {
            if (!rootDir.exists() || !rootDir.isDirectory) {
                return emptyList()
            }

            val rootPath = rootDir.toPath().toAbsolutePath().normalize()
            val files = mutableListOf<ExportFileSource>()

            rootDir.walkTopDown()
                .filter { file ->
                    file.isFile &&
                        !file.name.startsWith('.') &&
                        !file.name.endsWith(".tmp")
                }
                .forEach { file ->
                    val relPath = rootPath
                        .relativize(file.toPath().toAbsolutePath().normalize())
                        .toString()
                        .replace('\\', '/')

                    // Only export day mirror files (and their media/ subdirectories);
                    // never read _meta/ key material through StorageCipher.
                    if (!relPath.startsWith(DAYS_DIR_PREFIX)) {
                        return@forEach
                    }

                    val dateSegment = relPath.removePrefix(DAYS_DIR_PREFIX).substringBefore('/')
                    if (DATE_REGEX.matches(dateSegment)) {
                        if (startDate != null && dateSegment < startDate) return@forEach
                        if (endDate != null && dateSegment > endDate) return@forEach
                    }

                    val isMediaFile = relPath.contains("/media/")
                    if (isMediaFile && !includeMedia) {
                        return@forEach
                    }

                    val archivePath = if (isMediaFile) {
                        val mediaMatch = DAY_MEDIA_REGEX.matchEntire(relPath)
                        if (mediaMatch != null) {
                            val day = mediaMatch.groupValues[1]
                            val mediaRel = mediaMatch.groupValues[2]
                            "$MEDIA_DIR_PREFIX/$day/$mediaRel"
                        } else {
                            "$MEDIA_DIR_PREFIX/$relPath"
                        }
                    } else {
                        "${LifeOsExporter.LIFELOG_DIR_PREFIX}/$relPath"
                    }

                    val aadBytes = relPath.toByteArray(StandardCharsets.UTF_8)
                    files.add(
                        ExportFileSource(
                            archivePath = archivePath,
                            relativeEncryptedPath = relPath,
                            openDecryptedStream = {
                                storageCipher.wrapInputStream(
                                    file.inputStream().buffered(),
                                    aadBytes
                                )
                            }
                        )
                    )
                }

            return files.sortedBy { it.archivePath }
        }
    }
}
