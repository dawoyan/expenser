package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate

@Entity(
    tableName = "to_pay_items",
    indices = [Index("status"), Index("dueDate")]
)
data class ToPayEntity(
    @PrimaryKey val id: String,
    val title: String,
    val amountMinor: Long,
    val currencyCode: String,
    val categoryId: String?,
    val placeId: String?,
    val subcategoryId: String?,
    val plannedMoneySourceId: String?,
    val dueDate: LocalDate,
    val reminderEnabled: Boolean = false,
    val reminderHour: Int? = 9,
    val reminderAt: Instant?,
    val note: String?,
    val status: String,         // PENDING, DUE_TODAY, OVERDUE, DONE, CANCELLED
    val recurrenceType: String = "NONE",  // NONE, MONTHLY, YEARLY, EXACT_DAY_OF_MONTH, EXACT_DATE
    val recurrenceDayOfMonth: Int? = null,
    val recurrenceMonth: Int? = null,
    val recurrenceDay: Int? = null,
    val lastDoneAt: Long? = null,
    val nextDueDate: LocalDate? = null,
    val calendarEventId: String? = null,
    val paidExpenseId: String?,
    val createdAt: Instant,
    val updatedAt: Instant
)
