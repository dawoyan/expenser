package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "merchant_mappings")
data class MerchantMappingEntity(
    @PrimaryKey val id: String,
    val matchText: String,
    val categoryId: String?,
    val placeId: String?,
    val subcategoryId: String?,
    val moneySourceId: String?,
    val isActive: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant
)
