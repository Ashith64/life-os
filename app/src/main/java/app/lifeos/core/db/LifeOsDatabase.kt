package app.lifeos.core.db

import androidx.room.Database
import androidx.room.RoomDatabase
import app.lifeos.core.db.dao.AppMetadataDao
import app.lifeos.core.db.dao.DailyRollupDao
import app.lifeos.core.db.dao.DiagnosticsDao
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.db.dao.JournalDao
import app.lifeos.core.db.dao.SleepNightDao
import app.lifeos.core.db.dao.SyncDao
import app.lifeos.core.db.dao.TaskDao
import app.lifeos.core.db.entity.AppMetadataEntity
import app.lifeos.core.db.entity.AttachmentEntity
import app.lifeos.core.db.entity.DailyRollupEntity
import app.lifeos.core.db.entity.EventEntity
import app.lifeos.core.db.entity.JournalEntryEntity
import app.lifeos.core.db.entity.JournalQuestionEntity
import app.lifeos.core.db.entity.PendingDriveDeleteEntity
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.db.entity.SyncStateEntity
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.db.entity.TaskTemplateEntity

@Database(
    entities = [
        EventEntity::class,
        TaskTemplateEntity::class,
        TaskInstanceEntity::class,
        JournalQuestionEntity::class,
        JournalEntryEntity::class,
        AttachmentEntity::class,
        SleepNightEntity::class,
        DailyRollupEntity::class,
        SyncStateEntity::class,
        PendingDriveDeleteEntity::class,
        AppMetadataEntity::class
    ],
    version = LifeOsDatabase.SCHEMA_VERSION,
    exportSchema = true
)
abstract class LifeOsDatabase : RoomDatabase() {

    abstract fun eventDao(): EventDao

    abstract fun diagnosticsDao(): DiagnosticsDao

    abstract fun taskDao(): TaskDao

    abstract fun journalDao(): JournalDao

    abstract fun dailyRollupDao(): DailyRollupDao

    abstract fun sleepNightDao(): SleepNightDao

    abstract fun syncDao(): SyncDao

    abstract fun appMetadataDao(): AppMetadataDao

    companion object {
        const val DATABASE_NAME = "life_os.db"
        const val SCHEMA_VERSION = 4
    }
}
