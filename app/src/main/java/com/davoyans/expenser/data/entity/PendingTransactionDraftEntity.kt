package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "pending_transaction_drafts")
data class PendingTransactionDraftEntity(
    @PrimaryKey val id: String,
    val sourceType: String,
    val sourceAppName: String?,
    val sourcePackageName: String?,
    val notificationKeyHash: String?,
    val amountMinor: Long?,
    val currencyCode: String?,
    val guessedPlaceId: String?,
    val guessedCategoryId: String?,
    val guessedSubcategoryId: String?,
    val guessedMoneySourceId: String?,
    val rawMerchantText: String?,
    val note: String?,
    val eventTime: Long?,
    val parserConfidence: Float,
    val status: String,   // PENDING, SAVED, IGNORED, DUPLICATE
    val createdAt: Instant,
    val updatedAt: Instant
)
