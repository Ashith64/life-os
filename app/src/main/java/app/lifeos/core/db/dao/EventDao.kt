package app.lifeos.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.lifeos.core.db.entity.EventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(events: List<EventEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(events: List<EventEntity>)

    @Query("DELETE FROM events")
    suspend fun deleteAll()

    @Query(
        """
        SELECT * FROM events
        WHERE local_date = :localDate AND stream = :stream
        ORDER BY ts_utc ASC
        """
    )
    fun observeByDateAndStream(localDate: String, stream: String): Flow<List<EventEntity>>

    @Query(
        """
        SELECT * FROM events
        WHERE local_date = :localDate
        ORDER BY ts_utc ASC
        """
    )
    suspend fun getByDate(localDate: String): List<EventEntity>

    @Query(
        """
        SELECT * FROM events
        WHERE stream = :stream AND ts_utc BETWEEN :startTs AND :endTs
        ORDER BY ts_utc ASC
        """
    )
    suspend fun getByStreamAndTimeRange(
        stream: String,
        startTs: Long,
        endTs: Long
    ): List<EventEntity>

    @Query("SELECT MAX(ts_utc) FROM events WHERE stream = :stream")
    suspend fun getLatestTimestampForStream(stream: String): Long?

    @Query(
        """
        SELECT * FROM events
        WHERE (:startDate IS NULL OR local_date >= :startDate)
          AND (:endDate IS NULL OR local_date <= :endDate)
        ORDER BY local_date ASC, ts_utc ASC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getPageInDateRange(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<EventEntity>
}
