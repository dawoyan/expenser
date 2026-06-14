package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "calendar_sync_rules")
data class CalendarSyncRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isEnabled: Boolean = true,
    val categoryId: String? = null,
    val minAmountAmd: Long? = null,
    val targetCalendarName: String? = null,
    val titleFormat: String = "{category}: {amount} {currency}",
    val sortOrder: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)
