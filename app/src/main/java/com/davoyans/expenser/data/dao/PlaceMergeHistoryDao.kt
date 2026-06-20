package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.PlaceMergeHistoryEntity

@Dao
interface PlaceMergeHistoryDao {

    @Query("SELECT * FROM place_merge_history ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<PlaceMergeHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PlaceMergeHistoryEntity)
}
