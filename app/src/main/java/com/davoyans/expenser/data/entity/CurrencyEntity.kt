package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "currencies")
data class CurrencyEntity(
    @PrimaryKey val code: String,
    val displayName: String?,
    val symbol: String?,
    val isActive: Boolean = true,
    val isDefault: Boolean = false,
    val isTemporary: Boolean = false,
    val sortOrder: Int = 99,
    val minorFactor: Int = 100,
    val decimalDigits: Int = 2,
    val createdAt: Long,
    val updatedAt: Long
)
