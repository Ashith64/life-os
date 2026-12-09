package app.lifeos.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.lifeos.core.db.entity.DailyRollupEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DailyRollupDao {

    @Query("SELECT * FROM daily_rollups WHERE local_date = :localDate LIMIT 1")
    fun observeRollup(localDate: String): Flow<DailyRollupEntity?>

    @Query(
        """
        SELECT * FROM daily_rollups
        WHERE local_date BETWEEN :startDate AND :endDate
        ORDER BY local_date ASC
        """
    )
    fun observeRollupsInRange(startDate: String, endDate: String): Flow<List<DailyRollupEntity>>

    @Query("SELECT * FROM daily_rollups WHERE local_date = :localDate LIMIT 1")
    suspend fun getRollup(localDate: String): DailyRollupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRollup(entity: DailyRollupEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<DailyRollupEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(entities: List<DailyRollupEntity>)

    @Query("DELETE FROM daily_rollups")
    suspend fun deleteAll()

    @Query("SELECT * FROM daily_rollups ORDER BY local_date DESC LIMIT 1")
    fun observeLatestRollup(): Flow<DailyRollupEntity?>

    @Query(
        """
        SELECT * FROM daily_rollups
        WHERE (:startDate IS NULL OR local_date >= :startDate)
          AND (:endDate IS NULL OR local_date <= :endDate)
        ORDER BY local_date ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getPageInDateRange(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<DailyRollupEntity>
}
