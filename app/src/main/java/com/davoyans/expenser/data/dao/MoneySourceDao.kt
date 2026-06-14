package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.MoneySourceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MoneySourceDao {
    @Query("SELECT * FROM money_sources WHERE isActive = 1 ORDER BY sortOrder ASC, name ASC")
    fun getActive(): Flow<List<MoneySourceEntity>>

    @Query("SELECT * FROM money_sources ORDER BY sortOrder ASC, name ASC")
    fun getAll(): Flow<List<MoneySourceEntity>>

    @Query("SELECT * FROM money_sources WHERE isActive = 1 ORDER BY sortOrder ASC, name ASC")
    suspend fun getActiveOnce(): List<MoneySourceEntity>

    @Query("SELECT * FROM money_sources ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllOnce(): List<MoneySourceEntity>

    @Query("SELECT * FROM money_sources WHERE id = :id")
    suspend fun getById(id: String): MoneySourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: MoneySourceEntity)

    @Update
    suspend fun update(entity: MoneySourceEntity)

    @Query("UPDATE money_sources SET isActive = 0, updatedAt = :now WHERE id = :id")
    suspend fun deactivate(id: String, now: Long)

    @Query("UPDATE money_sources SET isActive = 1, updatedAt = :now WHERE id = :id")
    suspend fun activate(id: String, now: Long)

    @Query("SELECT COUNT(*) FROM expenses WHERE moneySourceId = :id AND isDeleted = 0")
    suspend fun countUsages(id: String): Int

    @Query("DELETE FROM money_sources WHERE id = :id")
    suspend fun delete(id: String)
}
