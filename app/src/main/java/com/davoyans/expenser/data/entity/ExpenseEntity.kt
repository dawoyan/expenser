package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(
    tableName = "expenses",
    indices = [
        Index("categoryId"), Index("placeId"), Index("moneySourceId"),
        Index("expenseDateTime"), Index("isDeleted"),
        Index(value = ["clientSaveId"], unique = true)
    ]
)
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val amountMinor: Long,
    val currencyCode: String,
    val categoryId: String,
    val placeId: String?,
    val subcategoryId: String?,
    val moneySourceId: String,
    val note: String?,
    val expenseDateTime: Instant,
    val createdAt: Instant,
    val updatedAt: Instant,
    val sourceType: String,     // MANUAL, NOTIFICATION_DRAFT, TO_PAY, AUTO_PAY, IMPORT
    val linkedToPayId: String?,
    val isDeleted: Boolean = false,
    // Currency snapshot fields
    val originalAmountMinor: Long = amountMinor,
    val originalCurrencyCode: String = currencyCode,
    val defaultCurrencyCodeAtSave: String? = null,
    val defaultEquivalentAmountMinorAtSave: Long? = null,
    val exchangeRateUsed: Double? = null,
    val exchangeRateProviderUsed: String? = null,   // MANUAL, FRANKFURTER, ARM_CBA, NONE
    val exchangeRateDate: String? = null,
    // Added in migration 7→8
    val sourceAutoPayId: String? = null,
    // Added in migration 15→16
    val needsSubcatReview: Boolean = false,
    // Added in migration 19→20
    val clientSaveId: String? = null
)
