package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface GcamConfigDao {
    @Query("SELECT * FROM gcam_configs ORDER BY timestamp DESC")
    fun getAllConfigs(): Flow<List<GcamConfig>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConfig(config: GcamConfig)

    @Delete
    suspend fun deleteConfig(config: GcamConfig)

    @Query("SELECT COUNT(*) FROM gcam_configs")
    suspend fun getConfigCount(): Int
}
