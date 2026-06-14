package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.ToPayEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ToPayDao {
    @Query("SELECT * FROM to_pay_items WHERE status IN ('PENDING', 'DUE_TODAY', 'OVERDUE') ORDER BY dueDate ASC")
    fun getPendingAndOverdue(): Flow<List<ToPayEntity>>

    @Query("SELECT * FROM to_pay_items WHERE status NOT IN ('CANCELLED', 'DONE') ORDER BY dueDate ASC")
    fun getActive(): Flow<List<ToPayEntity>>

    @Query("SELECT * FROM to_pay_items WHERE status = 'DONE' ORDER BY updatedAt DESC")
    fun getDone(): Flow<List<ToPayEntity>>

    @Query("SELECT * FROM to_pay_items ORDER BY dueDate DESC")
    fun getAll(): Flow<List<ToPayEntity>>

    @Query("SELECT * FROM to_pay_items ORDER BY dueDate DESC")
    suspend fun getAllOnce(): List<ToPayEntity>

    @Query("SELECT * FROM to_pay_items WHERE id = :id")
    suspend fun getById(id: String): ToPayEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ToPayEntity)

    @Update
    suspend fun update(entity: ToPayEntity)

    @Query("UPDATE to_pay_items SET status = 'DONE', paidExpenseId = :expenseId, lastDoneAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun markPaid(id: String, expenseId: String, now: Long)

    @Query("UPDATE to_pay_items SET status = 'CANCELLED', updatedAt = :now WHERE id = :id")
    suspend fun cancel(id: String, now: Long)

    @Query("UPDATE to_pay_items SET status = 'DUE_TODAY', updatedAt = :now WHERE status = 'PENDING' AND dueDate = :today")
    suspend fun markDueToday(today: Long, now: Long)

    @Query("UPDATE to_pay_items SET status = 'OVERDUE', updatedAt = :now WHERE status IN ('PENDING', 'DUE_TODAY') AND dueDate < :today")
    suspend fun markOverdue(today: Long, now: Long)

    @Query("DELETE FROM to_pay_items WHERE id = :id")
    suspend fun delete(id: String)
}
