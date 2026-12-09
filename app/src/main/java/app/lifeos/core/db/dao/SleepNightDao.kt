package app.lifeos.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.lifeos.core.db.entity.SleepNightEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SleepNightDao {

    @Query(
        """
        SELECT * FROM sleep_nights
        WHERE night_date BETWEEN :startDate AND :endDate
        ORDER BY night_date ASC, nap ASC, bed_ts ASC
        """
    )
    fun observeNightsInRange(startDate: String, endDate: String): Flow<List<SleepNightEntity>>

    @Query(
        """
        SELECT * FROM sleep_nights
        WHERE nap = 0
        ORDER BY night_date DESC
        LIMIT 1
        """
    )
    fun observeLatestPrimaryNight(): Flow<SleepNightEntity?>

    @Query(
        """
        SELECT * FROM sleep_nights
        WHERE night_date = :nightDate
        ORDER BY nap ASC, bed_ts ASC
        """
    )
    suspend fun getNightsForDate(nightDate: String): List<SleepNightEntity>

    @Query(
        """
        SELECT * FROM sleep_nights
        WHERE night_date = :nightDate AND nap = 0
        LIMIT 1
        """
    )
    suspend fun getPrimaryNightForDate(nightDate: String): SleepNightEntity?

    @Query(
        """
        SELECT * FROM sleep_nights
        WHERE nap = 0 AND verified = 1
        ORDER BY night_date DESC
        LIMIT :limit
        """
    )
    suspend fun getRecentVerifiedPrimaryNights(limit: Int = 30): List<SleepNightEntity>

    @Query("SELECT * FROM sleep_nights WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SleepNightEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SleepNightEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<SleepNightEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(entities: List<SleepNightEntity>)

    @Query("DELETE FROM sleep_nights")
    suspend fun deleteAll()

    @Query(
        """
        DELETE FROM sleep_nights
        WHERE night_date = :nightDate AND verified = 0 AND source = 'auto'
        """
    )
    suspend fun deleteAutoNightsForDate(nightDate: String)

    @Query(
        """
        SELECT * FROM sleep_nights
        WHERE (:startDate IS NULL OR night_date >= :startDate)
          AND (:endDate IS NULL OR night_date <= :endDate)
        ORDER BY night_date ASC, nap ASC, bed_ts ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getNightsPageInDateRange(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<SleepNightEntity>
}
