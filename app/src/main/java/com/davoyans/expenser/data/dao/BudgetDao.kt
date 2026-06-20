package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.BudgetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets WHERE isActive = 1 ORDER BY createdAt ASC")
    fun getActive(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets ORDER BY createdAt ASC")
    suspend fun getAllOnce(): List<BudgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BudgetEntity)

    @Query("DELETE FROM budgets WHERE id = :id")
    suspend fun delete(id: String)
}
