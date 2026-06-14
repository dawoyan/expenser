package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "notification_import_rules")
data class NotificationImportRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val packageName: String,
    val amountPattern: String,
    val currencyHint: String? = null,
    val defaultCategoryId: String? = null,
    val defaultMoneySourceId: String? = null,
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)
