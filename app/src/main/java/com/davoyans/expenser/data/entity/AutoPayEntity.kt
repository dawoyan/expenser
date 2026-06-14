package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "auto_pay")
data class AutoPayEntity(
    @PrimaryKey val id: String,
    val title: String,
    val amountMinor: Long,
    val currencyCode: String,
    val categoryId: String,
    val placeId: String?,
    val subcategoryId: String?,
    val moneySourceId: String,
    val recurrenceType: String,  // MONTHLY | YEARLY
    val dueDayOfMonth: Int?,
    val dueMonth: Int?,
    val note: String?,
    val isActive: Boolean = true,
    val isPaused: Boolean = false,
    val nextDueDate: String,
    val lastGeneratedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "auto_pay_occurrence",
    indices = [androidx.room.Index(value = ["autoPayId", "dueDate"], unique = true)]
)
data class AutoPayOccurrenceEntity(
    @PrimaryKey val id: String,
    val autoPayId: String,
    val dueDate: String,
    val expenseId: String?,
    val status: String,   // GENERATED | SKIPPED | FAILED
    val generatedAt: Long?,
    val errorMessage: String?,
    val createdAt: Long
)
