package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.BankCsvTemplateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BankCsvTemplateDao {
    @Query("SELECT * FROM bank_csv_templates ORDER BY isSystemTemplate DESC, name ASC")
    fun getAll(): Flow<List<BankCsvTemplateEntity>>

    @Query("SELECT * FROM bank_csv_templates ORDER BY isSystemTemplate DESC, name ASC")
    suspend fun getAllOnce(): List<BankCsvTemplateEntity>

    @Query("SELECT * FROM bank_csv_templates WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BankCsvTemplateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BankCsvTemplateEntity): Long

    @Update
    suspend fun update(entity: BankCsvTemplateEntity)

    @Query("DELETE FROM bank_csv_templates WHERE id = :id AND isSystemTemplate = 0")
    suspend fun deleteUserTemplate(id: Long)
}
