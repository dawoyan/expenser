package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.ExchangeRateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ExchangeRateDao {
    @Query("SELECT * FROM exchange_rates ORDER BY baseCurrencyCode ASC")
    fun getAll(): Flow<List<ExchangeRateEntity>>

    @Query("SELECT * FROM exchange_rates ORDER BY baseCurrencyCode ASC")
    suspend fun getAllOnce(): List<ExchangeRateEntity>

    @Query("SELECT * FROM exchange_rates WHERE baseCurrencyCode = :base AND quoteCurrencyCode = :quote LIMIT 1")
    suspend fun getRate(base: String, quote: String): ExchangeRateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ExchangeRateEntity)

    @Update
    suspend fun update(entity: ExchangeRateEntity)

    @Query("DELETE FROM exchange_rates WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM exchange_rates WHERE baseCurrencyCode = :base AND quoteCurrencyCode = :quote AND isManual = 0")
    suspend fun deleteAutoRate(base: String, quote: String)
}
