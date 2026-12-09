package app.lifeos.export

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import app.lifeos.core.db.LifeOsDatabase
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bridges Storage Access Framework (SAF) [Uri] streams, Room DAOs, [StorageCipher],
 * and [LifeOsImporter] to verify and restore Life OS export archives on [Dispatchers.IO].
 */
@Singleton
class ImportRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: LifeOsDatabase,
    private val eventDao: EventDao,
    private val dailyRollupDao: DailyRollupDao,
    private val taskDao: TaskDao,
    private val journalDao: JournalDao,
    private val sleepNightDao: SleepNightDao,
    private val storageCipher: StorageCipher
) {

    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    private val lifeLogRootDir: File
        get() = File(context.filesDir, DayMirrorRegenerator.ROOT_DIR_NAME)

    suspend fun importFromUri(
        uri: Uri,
        mode: ImportMode,
        onProgress: (ImportProgress) -> Unit = {}
    ): ImportResult = withContext(ioDispatcher) {
        val importer = LifeOsImporter()
        val target = RoomImportTarget(mode = mode)
        importer.importZip(
            openZipStream = {
                context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Unable to open selected archive for reading.")
            },
            mode = mode,
            target = target,
            onProgress = onProgress
        )
    }

    private inner class RoomImportTarget(
        private val mode: ImportMode
    ) : ImportTarget {

        override suspend fun clearAllForReplace() {
            database.withTransaction {
                eventDao.deleteAll()
                dailyRollupDao.deleteAll()
                taskDao.deleteAllInstances()
                sleepNightDao.deleteAll()
                journalDao.deleteAllAttachments()
                journalDao.deleteAllEntries()
            }

            val daysDir = File(lifeLogRootDir, "days")
            if (daysDir.exists()) {
                daysDir.deleteRecursively()
            }
        }

        override suspend fun insertEvents(events: List<EventEntity>) {
            if (events.isEmpty()) return
            database.withTransaction {
                when (mode) {
                    ImportMode.MERGE_SKIP_EXISTING -> eventDao.insertAll(events)
                    ImportMode.REPLACE_ALL -> eventDao.upsertAll(events)
                }
            }
        }

        override suspend fun upsertRollups(rollups: List<DailyRollupEntity>) {
            if (rollups.isEmpty()) return
            database.withTransaction {
                when (mode) {
                    ImportMode.MERGE_SKIP_EXISTING -> dailyRollupDao.insertAllIgnore(rollups)
                    ImportMode.REPLACE_ALL -> dailyRollupDao.upsertAll(rollups)
                }
            }
        }

        override suspend fun upsertTaskInstances(tasks: List<TaskInstanceEntity>) {
            if (tasks.isEmpty()) return
            database.withTransaction {
                when (mode) {
                    ImportMode.MERGE_SKIP_EXISTING -> taskDao.insertInstancesIgnore(tasks)
                    ImportMode.REPLACE_ALL -> taskDao.upsertInstances(tasks)
                }
            }
        }

        override suspend fun upsertSleepNights(nights: List<SleepNightEntity>) {
            if (nights.isEmpty()) return
            database.withTransaction {
                when (mode) {
                    ImportMode.MERGE_SKIP_EXISTING -> sleepNightDao.insertAllIgnore(nights)
                    ImportMode.REPLACE_ALL -> sleepNightDao.upsertAll(nights)
                }
            }
        }

        override suspend fun upsertJournalEntries(entries: List<JournalEntryEntity>) {
            if (entries.isEmpty()) return
            database.withTransaction {
                when (mode) {
                    ImportMode.MERGE_SKIP_EXISTING -> journalDao.insertEntriesIgnore(entries)
                    ImportMode.REPLACE_ALL -> journalDao.upsertEntries(entries)
                }
            }
        }

        override suspend fun writeEncryptedMirrorOrMedia(
            relativeEncryptedPath: String,
            input: InputStream
        ) {
            val rootCanonical = lifeLogRootDir.toPath().toAbsolutePath().normalize()
            val targetPath = rootCanonical.resolve(relativeEncryptedPath).normalize()
            if (!targetPath.startsWith(rootCanonical)) {
                throw SecurityException("Rejected path outside LifeLog root: $relativeEncryptedPath")
            }

            val targetFile = targetPath.toFile()
            if (mode == ImportMode.MERGE_SKIP_EXISTING && targetFile.exists()) {
                return
            }

            val parentDir = targetFile.parentFile
            if (parentDir != null && !parentDir.exists()) {
                parentDir.mkdirs()
            }

            val aad = relativeEncryptedPath.toByteArray(StandardCharsets.UTF_8)
            val tempFile = File(parentDir, ".${targetFile.name}.tmp")
            val buffer = ByteArray(IO_BUFFER_SIZE)

            try {
                FileOutputStream(tempFile).use { fos ->
                    BufferedOutputStream(fos, IO_BUFFER_SIZE).use { bufferedOut ->
                        storageCipher.wrapOutputStream(bufferedOut, aad).use { cipherOut ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val bytesRead = input.read(buffer)
                                if (bytesRead <= 0) break
                                cipherOut.write(buffer, 0, bytesRead)
                            }
                            cipherOut.flush()
                        }
                        bufferedOut.flush()
                    }
                }

                try {
                    Files.move(
                        tempFile.toPath(),
                        targetFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(
                        tempFile.toPath(),
                        targetFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING
                    )
                }
            } catch (e: Exception) {
                tempFile.delete()
                throw e
            }
        }
    }

    private companion object {
        const val IO_BUFFER_SIZE = 8 * 1024
    }
}
