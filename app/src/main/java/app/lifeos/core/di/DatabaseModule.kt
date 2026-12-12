package app.lifeos.core.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.lifeos.core.db.LifeOsDatabase
import app.lifeos.core.db.dao.AppMetadataDao
import app.lifeos.core.db.dao.DailyRollupDao
import app.lifeos.core.db.dao.DiagnosticsDao
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.db.dao.JournalDao
import app.lifeos.core.db.dao.SleepNightDao
import app.lifeos.core.db.dao.SyncDao
import app.lifeos.core.db.dao.TaskDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `app_metadata` (
                    `package_name` TEXT NOT NULL,
                    `app_label` TEXT NOT NULL,
                    `updated_ts` INTEGER NOT NULL,
                    PRIMARY KEY(`package_name`)
                )
                """.trimIndent()
            )
        }
    }

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `sleep_nights` ADD COLUMN `quality` INTEGER"
            )
        }
    }

    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `task_templates` ADD COLUMN `reminder_enabled` INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE `task_templates` ADD COLUMN `reminder_hour` INTEGER NOT NULL DEFAULT 8"
            )
            db.execSQL(
                "ALTER TABLE `task_templates` ADD COLUMN `reminder_minute` INTEGER NOT NULL DEFAULT 0"
            )
        }
    }

    @Provides
    @Singleton
    fun provideLifeOsDatabase(
        @ApplicationContext context: Context
    ): LifeOsDatabase {
        // Explicit migrations only — never use fallbackToDestructiveMigration().
        return Room.databaseBuilder(
            context,
            LifeOsDatabase::class.java,
            LifeOsDatabase.DATABASE_NAME
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
    }

    @Provides
    fun provideEventDao(database: LifeOsDatabase): EventDao = database.eventDao()

    @Provides
    fun provideDiagnosticsDao(database: LifeOsDatabase): DiagnosticsDao = database.diagnosticsDao()

    @Provides
    fun provideTaskDao(database: LifeOsDatabase): TaskDao = database.taskDao()

    @Provides
    fun provideJournalDao(database: LifeOsDatabase): JournalDao = database.journalDao()

    @Provides
    fun provideDailyRollupDao(database: LifeOsDatabase): DailyRollupDao = database.dailyRollupDao()

    @Provides
    fun provideSleepNightDao(database: LifeOsDatabase): SleepNightDao = database.sleepNightDao()

    @Provides
    fun provideSyncDao(database: LifeOsDatabase): SyncDao = database.syncDao()

    @Provides
    fun provideAppMetadataDao(database: LifeOsDatabase): AppMetadataDao = database.appMetadataDao()
}
