package app.lifeos.core.di

import android.content.Context
import androidx.room.Room
import app.lifeos.core.db.LifeOsDatabase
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
        ).build()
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
}
