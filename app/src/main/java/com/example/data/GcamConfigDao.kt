package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GcamConfigDao {
    @Query("SELECT * FROM gcam_configs ORDER BY timestamp DESC")
    fun getAllConfigs(): Flow<List<GcamConfig>>

    @Query("SELECT * FROM gcam_configs ORDER BY timestamp DESC")
    suspend fun getAllConfigsOnce(): List<GcamConfig>

    @Query("SELECT * FROM gcam_configs WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): GcamConfig?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertConfig(config: GcamConfig): Long

    @Update
    suspend fun updateConfig(config: GcamConfig)

    @Delete
    suspend fun deleteConfig(config: GcamConfig)

    @Query("SELECT COUNT(*) FROM gcam_configs")
    suspend fun getConfigCount(): Int
}
