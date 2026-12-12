package app.lifeos.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.db.entity.TaskTemplateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {

    @Query("SELECT * FROM task_templates ORDER BY archived ASC, sort_order ASC, id ASC")
    fun observeAllTemplates(): Flow<List<TaskTemplateEntity>>

    @Query("SELECT * FROM task_templates WHERE archived = 0 ORDER BY sort_order ASC, id ASC")
    fun observeActiveTemplates(): Flow<List<TaskTemplateEntity>>

    @Query("SELECT * FROM task_templates ORDER BY sort_order ASC, id ASC")
    suspend fun getAllTemplates(): List<TaskTemplateEntity>

    @Query("SELECT * FROM task_templates WHERE id = :id LIMIT 1")
    suspend fun getTemplateById(id: Long): TaskTemplateEntity?

    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM task_templates")
    suspend fun getMaxTemplateSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTemplate(template: TaskTemplateEntity): Long

    @Update
    suspend fun updateTemplate(template: TaskTemplateEntity)

    @Update
    suspend fun updateTemplates(templates: List<TaskTemplateEntity>)

    @Query("SELECT * FROM task_instances WHERE date = :date ORDER BY is_extra ASC, id ASC")
    fun observeInstancesForDate(date: String): Flow<List<TaskInstanceEntity>>

    @Query("SELECT * FROM task_instances WHERE date = :date AND status = 'missed' ORDER BY id ASC")
    fun observeMissedForDate(date: String): Flow<List<TaskInstanceEntity>>

    @Query("SELECT * FROM task_instances WHERE date = :date ORDER BY id ASC")
    suspend fun getInstancesForDate(date: String): List<TaskInstanceEntity>

    @Query("SELECT * FROM task_instances WHERE date < :date AND status = 'open' ORDER BY date ASC, id ASC")
    suspend fun getOpenInstancesBefore(date: String): List<TaskInstanceEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertInstance(instance: TaskInstanceEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertInstances(instances: List<TaskInstanceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInstances(instances: List<TaskInstanceEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertInstancesIgnore(instances: List<TaskInstanceEntity>)

    @Update
    suspend fun updateInstance(instance: TaskInstanceEntity)

    @Update
    suspend fun updateInstances(instances: List<TaskInstanceEntity>)

    @Query("DELETE FROM task_instances WHERE id = :id")
    suspend fun deleteInstanceById(id: Long)

    @Query("DELETE FROM task_instances")
    suspend fun deleteAllInstances()

    @Query(
        """
        SELECT * FROM task_instances
        WHERE (:startDate IS NULL OR date >= :startDate)
          AND (:endDate IS NULL OR date <= :endDate)
        ORDER BY date ASC, is_extra ASC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getInstancesPageInDateRange(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<TaskInstanceEntity>
}
