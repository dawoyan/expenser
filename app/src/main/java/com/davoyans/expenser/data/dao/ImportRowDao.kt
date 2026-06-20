package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.ImportRowEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ImportRowDao {
    @Query("SELECT * FROM import_rows WHERE importBatchId = :batchId ORDER BY rowNumber ASC")
    fun getByBatch(batchId: Long): Flow<List<ImportRowEntity>>

    @Query("SELECT * FROM import_rows WHERE importBatchId = :batchId ORDER BY rowNumber ASC")
    suspend fun getByBatchOnce(batchId: Long): List<ImportRowEntity>

    @Query("SELECT * FROM import_rows ORDER BY importBatchId ASC, rowNumber ASC")
    suspend fun getAllOnce(): List<ImportRowEntity>

    @Query("SELECT COUNT(*) FROM import_rows WHERE rowHash = :hash AND status = 'APPLIED'")
    suspend fun countByRowHash(hash: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<ImportRowEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: ImportRowEntity): Long

    @Update
    suspend fun update(row: ImportRowEntity)

    @Query("UPDATE import_rows SET status = 'APPLIED', action = :action, createdExpenseId = :expId, updatedAt = :now WHERE id = :id")
    suspend fun markApplied(id: Long, action: String, expId: String?, now: Long)

    @Query("UPDATE import_rows SET status = 'SKIPPED', updatedAt = :now WHERE id = :id")
    suspend fun markSkipped(id: Long, now: Long)

    @Query("SELECT * FROM import_rows WHERE importBatchId = :batchId AND status = 'APPLIED'")
    suspend fun getAppliedByBatch(batchId: Long): List<ImportRowEntity>

    @Query("DELETE FROM import_rows WHERE importBatchId = :batchId")
    suspend fun deleteByBatch(batchId: Long)
}
