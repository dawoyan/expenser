package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.MerchantRuleEntity

@Dao
interface MerchantRuleDao {
    @Query("SELECT * FROM merchant_rules WHERE isActive = 1 ORDER BY useCount DESC")
    suspend fun getAllActive(): List<MerchantRuleEntity>

    @Query("SELECT * FROM merchant_rules WHERE normalizedMerchantKey = :key LIMIT 1")
    suspend fun findByKey(key: String): MerchantRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MerchantRuleEntity)

    @Query("UPDATE merchant_rules SET useCount = useCount + 1, lastUsedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun incrementUseCount(id: String, now: Long)
}
