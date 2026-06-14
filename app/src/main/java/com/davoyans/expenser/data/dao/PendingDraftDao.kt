package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.PendingTransactionDraftEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingDraftDao {
    @Query("SELECT * FROM pending_transaction_drafts WHERE status = 'PENDING' ORDER BY createdAt DESC")
    fun getPending(): Flow<List<PendingTransactionDraftEntity>>

    @Query("SELECT * FROM pending_transaction_drafts ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getRecentOnce(limit: Int): List<PendingTransactionDraftEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PendingTransactionDraftEntity)

    @Query("UPDATE pending_transaction_drafts SET status = :status, updatedAt = :now WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, now: Long)

    @Query("SELECT COUNT(*) FROM pending_transaction_drafts WHERE notificationKeyHash = :hash AND status != 'DUPLICATE'")
    suspend fun countByKeyHash(hash: String): Int

    @Query("SELECT * FROM pending_transaction_drafts WHERE notificationKeyHash = :hash LIMIT 1")
    suspend fun getByKeyHash(hash: String): PendingTransactionDraftEntity?

    @Query("DELETE FROM pending_transaction_drafts WHERE id = :id")
    suspend fun delete(id: String)
}
