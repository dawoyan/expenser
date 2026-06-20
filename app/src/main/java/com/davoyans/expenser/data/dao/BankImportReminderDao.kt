package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.BankImportReminderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BankImportReminderDao {
    @Query("SELECT * FROM bank_import_reminders ORDER BY targetYearMonth DESC, createdAt DESC")
    fun getAll(): Flow<List<BankImportReminderEntity>>

    @Query("SELECT * FROM bank_import_reminders WHERE status = 'PENDING' ORDER BY targetYearMonth DESC")
    fun getPending(): Flow<List<BankImportReminderEntity>>

    @Query("SELECT * FROM bank_import_reminders WHERE status = 'PENDING' ORDER BY targetYearMonth DESC")
    suspend fun getPendingOnce(): List<BankImportReminderEntity>

    @Query("SELECT * FROM bank_import_reminders WHERE targetYearMonth = :ym AND moneySourceId = :msId LIMIT 1")
    suspend fun getByYearMonthAndSource(ym: String, msId: String): BankImportReminderEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: BankImportReminderEntity): Long

    @Update
    suspend fun update(entity: BankImportReminderEntity)

    @Query("UPDATE bank_import_reminders SET status = 'DONE', doneBy = :doneBy, doneAt = :doneAt, importBatchId = :batchId, updatedAt = :now WHERE id = :id")
    suspend fun markDone(id: Long, doneBy: String, doneAt: Long, batchId: Long?, now: Long)

    @Query("UPDATE bank_import_reminders SET status = 'SKIPPED', updatedAt = :now WHERE id = :id")
    suspend fun markSkipped(id: Long, now: Long)
}
