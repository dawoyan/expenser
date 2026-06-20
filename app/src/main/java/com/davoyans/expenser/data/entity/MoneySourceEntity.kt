package com.davoyans.expenser.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "money_sources")
data class MoneySourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,   // CASH, CARD, BANK_ACCOUNT, E_PAY, OTHER
    val last4: String?,
    val note: String?,
    val sortOrder: Int,
    val isActive: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant,
    // Added in migration 13→14
    val linkedMoneySourceId: String? = null,
    @ColumnInfo(defaultValue = "0") val requiresMonthlyBankImport: Boolean = false
)
