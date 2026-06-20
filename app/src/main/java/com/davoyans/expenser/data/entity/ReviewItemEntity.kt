package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "review_items",
    indices = [Index("status")]
)
data class ReviewItemEntity(
    @PrimaryKey val id: String,
    val type: String,          // IMPORT_MISSING, AMOUNT_MISMATCH, POSSIBLE_DUPLICATE, UNKNOWN_MERCHANT, SUBSCRIPTION_DETECTED, UNUSUAL_SPENDING
    val status: String = "OPEN", // OPEN, RESOLVED, DISMISSED
    val relatedExpenseId: String? = null,
    val relatedImportBatchId: Long? = null,
    val title: String,
    val message: String,
    val severity: String = "WARNING", // INFO, WARNING, IMPORTANT
    val createdAt: Long,
    val resolvedAt: Long? = null
)
