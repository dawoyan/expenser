package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.MerchantMappingEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MerchantMappingDao {
    @Query("SELECT * FROM merchant_mappings WHERE isActive = 1 ORDER BY matchText ASC")
    fun getAll(): Flow<List<MerchantMappingEntity>>

    @Query("SELECT * FROM merchant_mappings WHERE isActive = 1 ORDER BY matchText ASC")
    suspend fun getAllOnce(): List<MerchantMappingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: MerchantMappingEntity)

    @Update
    suspend fun update(entity: MerchantMappingEntity)

    @Query("UPDATE merchant_mappings SET isActive = 0, updatedAt = :now WHERE id = :id")
    suspend fun deactivate(id: String, now: Long)

    @Query("DELETE FROM merchant_mappings WHERE id = :id")
    suspend fun delete(id: String)
}
