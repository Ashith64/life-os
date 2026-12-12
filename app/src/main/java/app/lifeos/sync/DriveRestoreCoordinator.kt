package app.lifeos.sync

import android.content.Context
import androidx.room.withTransaction
import app.lifeos.core.db.LifeOsDatabase
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.db.dao.JournalDao
import app.lifeos.core.db.dao.SleepNightDao
import app.lifeos.core.db.dao.SyncDao
import app.lifeos.core.db.dao.TaskDao
import app.lifeos.core.db.entity.AttachmentEntity
import app.lifeos.core.db.entity.EventEntity
import app.lifeos.core.db.entity.JournalEntryEntity
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.db.entity.SyncStateEntity
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.journal.JournalAnswerCodec
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.rollups.DailyRollupRepository
import app.lifeos.security.DelegatingStorageCipher
import app.lifeos.security.EncryptionMeta
import app.lifeos.security.StorageCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

class EncryptionKeyRequiredException(
    val hasPassphraseEnvelope: Boolean,
    val mkFingerprintPrefix: String
) : Exception("Encryption key required to decrypt Drive backup.")

data class DriveRestoreSummary(
    val daysRestored: Int = 0,
    val filesDownloaded: Int = 0,
    val eventsRestored: Int = 0,
    val tasksRestored: Int = 0,
    val journalEntriesRestored: Int = 0,
    val sleepNightsRestored: Int = 0,
    val attachmentsRestored: Int = 0
)

/**
 * Downloads the remote `LifeLog/` backup tree from Google Drive, restores day files and media
 * locally, upserts records into Room transactionally and idempotently, populates `sync_state`
 * so the next sync skips unchanged files, and rebuilds `daily_rollups`.
 *
 * Privacy invariant: never logs personal data, filenames, or access tokens.
 */
@Singleton
class DriveRestoreCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: LifeOsDatabase,
    private val eventDao: EventDao,
    private val taskDao: TaskDao,
    private val journalDao: JournalDao,
    private val sleepNightDao: SleepNightDao,
    private val syncDao: SyncDao,
    private val dailyRollupRepository: DailyRollupRepository,
    private val driveClient: DriveRemoteClient,
    private val preferencesRepository: UserPreferencesRepository,
    private val cipher: StorageCipher
) {

    private val json: Json = EventEnvelope.DefaultJson
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val restoreMutex = Mutex()

    suspend fun restoreFromDrive(): DriveRestoreSummary = restoreMutex.withLock {
        withContext(ioDispatcher) {
            val nowUtc = System.currentTimeMillis()
            val lifeLogRoot = File(context.filesDir, DayMirrorRegenerator.ROOT_DIR_NAME)
            if (!lifeLogRoot.exists()) {
                lifeLogRoot.mkdirs()
            }
            val canonicalRoot = lifeLogRoot.canonicalPath

            // 1. Locate LifeLog root folder and list all backed-up files recursively.
            val rootFolderId = driveClient.ensureRootFolder(DriveRemoteClient.ROOT_FOLDER_NAME)
            val remoteFiles = driveClient.listFilesRecursive(rootFolderId)

            val relevantFiles = remoteFiles
                .map { it.copy(relativePath = SyncPlanner.normalizePath(it.relativePath)) }
                .filter { isRestorablePath(it.relativePath) }
                .sortedBy { it.relativePath }

            // 2. Download files under days/ (including media/*) and _meta/ and compute SHA-256 hashes.
            val restoredSyncStates = mutableListOf<SyncStateEntity>()
            val restoredDates = linkedSetOf<String>()
            var filesDownloaded = 0

            for (remoteFile in relevantFiles) {
                val targetFile = resolveSafeTargetFile(
                    lifeLogRoot = lifeLogRoot,
                    canonicalRoot = canonicalRoot,
                    relativePath = remoteFile.relativePath
                ) ?: continue

                driveClient.downloadFile(
                    driveFileId = remoteFile.driveFileId,
                    targetFile = targetFile
                )
                filesDownloaded++

                val hash = sha256File(targetFile)
                restoredSyncStates.add(
                    SyncStateEntity(
                        relativePath = remoteFile.relativePath,
                        contentHash = hash,
                        driveFileId = remoteFile.driveFileId,
                        lastSuccessTs = nowUtc,
                        lastError = null
                    )
                )

                extractDayDate(remoteFile.relativePath)?.let { restoredDates.add(it) }
            }

            ensureEncryptionUnlockedIfNeeded(lifeLogRoot)

            // 3. Parse each restored day directory through StorageCipher and validate schema_version.
            val parser = DriveRestoreParser(cipher = cipher, json = json)
            val sortedDates = restoredDates.sorted()
            val parsedDays = sortedDates.map { date ->
                parser.parseDayDirectory(rootDir = lifeLogRoot, localDate = date)
            }

            // 4. Insert restored records into Room idempotently inside a single transaction.
            var eventsRestored = 0
            var tasksRestored = 0
            var journalEntriesRestored = 0
            var sleepNightsRestored = 0
            var attachmentsRestored = 0

            database.withTransaction {
                val existingTemplateIds = taskDao.getAllTemplates().map { it.id }.toSet()

                for (day in parsedDays) {
                    if (day.events.isNotEmpty()) {
                        val eventEntities = day.events.map { envelope ->
                            EventEntity(
                                id = envelope.id,
                                tsUtc = envelope.tsUtc,
                                tzOffsetMin = envelope.tzOffsetMin,
                                localDate = envelope.localDate,
                                stream = envelope.stream,
                                type = envelope.type,
                                payload = json.encodeToString(envelope.payload),
                                source = envelope.source,
                                schemaVersion = envelope.schemaVersion,
                                appVersion = envelope.appVersion
                            )
                        }
                        eventDao.insertAll(eventEntities)
                        eventsRestored += eventEntities.size
                    }

                    val tasksDoc = day.tasks
                    if (tasksDoc != null && tasksDoc.tasks.isNotEmpty()) {
                        val existingTasks = taskDao.getInstancesForDate(day.localDate)
                        if (existingTasks.isEmpty()) {
                            val taskEntities = tasksDoc.tasks.map { dto ->
                                val resolvedTemplateId = dto.templateId?.takeIf { it in existingTemplateIds }
                                TaskInstanceEntity(
                                    id = 0L,
                                    date = dto.date,
                                    templateId = resolvedTemplateId,
                                    title = dto.title,
                                    status = dto.status,
                                    completedTs = dto.completedTs,
                                    originDate = dto.originDate,
                                    daysOverdue = dto.daysOverdue,
                                    carryOver = dto.carryOver,
                                    isExtra = dto.isExtra
                                )
                            }
                            taskDao.insertInstances(taskEntities)
                            tasksRestored += taskEntities.size
                        }
                    }

                    val journalDoc = day.journal
                    if (journalDoc != null) {
                        val existingEntry = journalDao.getEntryForDate(day.localDate)
                        if (existingEntry == null) {
                            val newEntryId = journalDao.insertEntry(
                                JournalEntryEntity(
                                    id = 0L,
                                    localDate = day.localDate,
                                    answers = JournalAnswerCodec.encode(journalDoc.answers, json),
                                    freeText = journalDoc.freeText,
                                    mood = journalDoc.mood
                                )
                            )
                            journalEntriesRestored++

                            for (att in journalDoc.attachments) {
                                journalDao.insertAttachment(
                                    AttachmentEntity(
                                        id = 0L,
                                        entryId = newEntryId,
                                        relativePath = SyncPlanner.normalizePath(att.relativePath),
                                        mime = att.mime,
                                        size = att.size,
                                        sha256 = att.sha256
                                    )
                                )
                                attachmentsRestored++
                            }
                        }
                    }

                    val sleepDoc = day.sleep
                    if (sleepDoc != null && sleepDoc.nights.isNotEmpty()) {
                        val existingNights = sleepNightDao.getNightsForDate(day.localDate)
                        if (existingNights.isEmpty()) {
                            for (night in sleepDoc.nights) {
                                sleepNightDao.upsert(
                                    SleepNightEntity(
                                        id = 0L,
                                        nightDate = night.nightDate,
                                        bedTs = night.bedTs,
                                        wakeTs = night.wakeTs,
                                        source = night.source,
                                        confidence = night.confidence,
                                        verified = night.verified,
                                        awakenings = night.awakenings,
                                        nap = night.nap,
                                        engineVersion = night.engineVersion,
                                        quality = night.quality?.takeIf { it in 1..5 }
                                    )
                                )
                                sleepNightsRestored++
                            }
                        }
                    }
                }

                if (restoredSyncStates.isNotEmpty()) {
                    syncDao.upsertSyncStates(restoredSyncStates)
                }
            }

            // 5. Rebuild daily_rollups for every restored day without regenerating the mirror.
            for (date in sortedDates) {
                dailyRollupRepository.rebuildDay(
                    localDate = date,
                    regenerateMirror = false
                )
            }

            // 6. Persist root folder ID, sync timestamp, and updated Drive storage quota.
            preferencesRepository.setDriveRootFolderId(rootFolderId)
            preferencesRepository.recordDriveSyncSuccess(System.currentTimeMillis())

            try {
                val quota = driveClient.getStorageQuota()
                preferencesRepository.setDriveQuota(
                    usedBytes = quota.usageBytes,
                    limitBytes = quota.limitBytes
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Quota refresh is best-effort and must not fail a completed restore.
            }

            DriveRestoreSummary(
                daysRestored = sortedDates.size,
                filesDownloaded = filesDownloaded,
                eventsRestored = eventsRestored,
                tasksRestored = tasksRestored,
                journalEntriesRestored = journalEntriesRestored,
                sleepNightsRestored = sleepNightsRestored,
                attachmentsRestored = attachmentsRestored
            )
        }
    }

    private fun ensureEncryptionUnlockedIfNeeded(lifeLogRoot: File) {
        val metaDir = File(lifeLogRoot, EncryptionMeta.META_DIR_NAME)
        val metaFile = File(metaDir, EncryptionMeta.FILE_ENCRYPTION_META)
        val dekFile = File(metaDir, EncryptionMeta.FILE_DEK_KEYSET)
        if (!metaFile.exists() || !dekFile.exists()) return

        val meta = runCatching {
            json.decodeFromString<EncryptionMeta>(metaFile.readText())
        }.getOrNull() ?: return

        if (meta.migrationState != EncryptionMeta.STATE_ENCRYPTED) return

        val delegating = cipher as? DelegatingStorageCipher ?: return
        if (!delegating.reloadFromStorage()) {
            val hasPassphrase = File(metaDir, EncryptionMeta.FILE_MK_PASSPHRASE).exists()
            throw EncryptionKeyRequiredException(
                hasPassphraseEnvelope = hasPassphrase,
                mkFingerprintPrefix = meta.mkFingerprintSha256Prefix
            )
        }
    }

    private fun isRestorablePath(relativePath: String): Boolean =
        relativePath.startsWith("days/") || relativePath.startsWith("_meta/")

    private fun resolveSafeTargetFile(
        lifeLogRoot: File,
        canonicalRoot: String,
        relativePath: String
    ): File? {
        val candidate = File(lifeLogRoot, relativePath)
        val canonicalCandidate = candidate.canonicalPath
        val prefix = if (canonicalRoot.endsWith(File.separator)) {
            canonicalRoot
        } else {
            canonicalRoot + File.separator
        }
        return if (canonicalCandidate.startsWith(prefix)) candidate else null
    }

    private fun extractDayDate(relativePath: String): String? {
        if (!relativePath.startsWith("days/")) return null
        val segment = relativePath.removePrefix("days/").substringBefore('/')
        return segment.takeIf { DATE_REGEX.matches(segment) }
    }

    private fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(HASH_BUFFER_BYTES)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return toHex(digest.digest())
    }

    private fun toHex(digest: ByteArray): String {
        val hex = StringBuilder(digest.size * 2)
        for (b in digest) {
            val value = b.toInt() and 0xFF
            hex.append(HEX_CHARS[value ushr 4])
            hex.append(HEX_CHARS[value and 0x0F])
        }
        return hex.toString()
    }

    companion object {
        private const val HASH_BUFFER_BYTES = 64 * 1024
        private val DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
