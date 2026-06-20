package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.ImportBatchEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ImportBatchDao {
    @Query("SELECT * FROM import_batches ORDER BY createdAt DESC")
    fun getAll(): Flow<List<ImportBatchEntity>>

    @Query("SELECT * FROM import_batches ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<ImportBatchEntity>

    @Query("SELECT * FROM import_batches WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ImportBatchEntity?

    @Query("SELECT COUNT(*) FROM import_batches WHERE fileHash = :hash AND status = 'APPLIED'")
    suspend fun countByFileHash(hash: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ImportBatchEntity): Long

    @Update
    suspend fun update(entity: ImportBatchEntity)

    @Query("UPDATE import_batches SET status = :status, appliedAt = :appliedAt, rowsInserted = :ins, rowsUpdated = :upd, rowsMatched = :matched, rowsSuggested = :suggested, rowsSkipped = :skipped WHERE id = :id")
    suspend fun updateApplied(id: Long, status: String, appliedAt: Long, ins: Int, upd: Int, matched: Int, suggested: Int, skipped: Int)
}
