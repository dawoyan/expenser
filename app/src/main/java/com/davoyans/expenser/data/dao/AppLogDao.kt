package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.AppLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AppLogDao {
    @Query("SELECT * FROM app_logs ORDER BY createdAt DESC LIMIT :limit")
    fun getRecent(limit: Int): Flow<List<AppLogEntity>>

    @Query("SELECT * FROM app_logs ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getRecentOnce(limit: Int): List<AppLogEntity>

    @Insert
    suspend fun insert(entity: AppLogEntity)

    @Query("DELETE FROM app_logs WHERE createdAt < :before")
    suspend fun deleteOlderThan(before: Long)

    @Query("DELETE FROM app_logs")
    suspend fun clearAll()
}
