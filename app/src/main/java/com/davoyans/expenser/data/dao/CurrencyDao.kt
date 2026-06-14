package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.CurrencyEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CurrencyDao {
    @Query("SELECT * FROM currencies ORDER BY sortOrder ASC, code ASC")
    fun getAll(): Flow<List<CurrencyEntity>>

    @Query("SELECT * FROM currencies WHERE isActive = 1 ORDER BY sortOrder ASC, code ASC")
    fun getActive(): Flow<List<CurrencyEntity>>

    @Query("SELECT * FROM currencies WHERE isActive = 1 ORDER BY sortOrder ASC, code ASC")
    suspend fun getActiveOnce(): List<CurrencyEntity>

    @Query("SELECT * FROM currencies WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefault(): CurrencyEntity?

    @Query("SELECT * FROM currencies WHERE isTemporary = 1 LIMIT 1")
    suspend fun getTemporary(): CurrencyEntity?

    @Query("SELECT * FROM currencies WHERE code = :code LIMIT 1")
    suspend fun getByCode(code: String): CurrencyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CurrencyEntity)

    @Update
    suspend fun update(entity: CurrencyEntity)

    @Query("UPDATE currencies SET isDefault = 0, updatedAt = :now WHERE isDefault = 1")
    suspend fun clearDefault(now: Long)

    @Query("UPDATE currencies SET isTemporary = 0, updatedAt = :now WHERE isTemporary = 1")
    suspend fun clearTemporary(now: Long)

    @Query("UPDATE currencies SET isActive = 0, updatedAt = :now WHERE code = :code")
    suspend fun deactivate(code: String, now: Long)

    @Query("UPDATE currencies SET isActive = 1, updatedAt = :now WHERE code = :code")
    suspend fun activate(code: String, now: Long)

    @Query("DELETE FROM currencies WHERE code = :code")
    suspend fun delete(code: String)

    @Query("SELECT COUNT(*) FROM expenses WHERE currencyCode = :code AND isDeleted = 0")
    suspend fun countUsages(code: String): Int
}
