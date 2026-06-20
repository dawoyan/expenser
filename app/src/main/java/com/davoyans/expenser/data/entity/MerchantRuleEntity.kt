package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "merchant_rules",
    indices = [Index(value = ["normalizedMerchantKey"], unique = true)]
)
data class MerchantRuleEntity(
    @PrimaryKey val id: String,
    val normalizedMerchantKey: String,
    val displayName: String,
    val placeId: String? = null,
    val categoryId: String? = null,
    val subcategoryId: String? = null,
    val moneySourceId: String? = null,
    val confidence: Int = 50,
    val useCount: Int = 0,
    val lastUsedAt: Long? = null,
    val createdFrom: String = "IMPORT", // MANUAL, IMPORT, USER_CORRECTION
    val isActive: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long
)
