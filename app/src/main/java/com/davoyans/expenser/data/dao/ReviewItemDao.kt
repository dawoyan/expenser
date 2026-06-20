package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.ReviewItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReviewItemDao {
    @Query("SELECT * FROM review_items WHERE status = 'OPEN' ORDER BY createdAt DESC")
    fun getOpen(): Flow<List<ReviewItemEntity>>

    @Query("SELECT COUNT(*) FROM review_items WHERE status = 'OPEN'")
    fun getOpenCount(): Flow<Int>

    @Query("SELECT * FROM review_items ORDER BY createdAt DESC")
    fun getAll(): Flow<List<ReviewItemEntity>>

    @Query("SELECT * FROM review_items ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<ReviewItemEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: ReviewItemEntity)

    @Query("UPDATE review_items SET status = 'RESOLVED', resolvedAt = :now WHERE id = :id")
    suspend fun resolve(id: String, now: Long)

    @Query("UPDATE review_items SET status = 'DISMISSED', resolvedAt = :now WHERE id = :id")
    suspend fun dismiss(id: String, now: Long)

    @Query("DELETE FROM review_items WHERE id = :id")
    suspend fun delete(id: String)
}
