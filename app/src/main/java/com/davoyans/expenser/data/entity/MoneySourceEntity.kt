package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "money_sources")
data class MoneySourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,   // CASH, CARD, BANK, OTHER
    val last4: String?,
    val note: String?,
    val sortOrder: Int,
    val isActive: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant
)
