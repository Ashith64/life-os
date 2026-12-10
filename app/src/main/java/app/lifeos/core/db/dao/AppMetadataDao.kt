package app.lifeos.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.lifeos.core.db.entity.AppMetadataEntity

@Dao
interface AppMetadataDao {

    @Query("SELECT * FROM app_metadata WHERE package_name IN (:packageNames)")
    suspend fun getByPackages(packageNames: List<String>): List<AppMetadataEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<AppMetadataEntity>)
}
