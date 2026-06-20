package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "budgets",
    indices = [Index("categoryId")]
)
data class BudgetEntity(
    @PrimaryKey val id: String,
    val categoryId: String,
    val monthlyLimitMinor: Long,
    val currencyCode: String,
    val warnAtPercent: Int = 80,
    val isActive: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long
)
