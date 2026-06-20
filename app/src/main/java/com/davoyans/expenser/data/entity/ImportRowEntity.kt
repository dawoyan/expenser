package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "import_rows", indices = [Index("importBatchId"), Index("matchedExpenseId"), Index("createdExpenseId")])
data class ImportRowEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val importBatchId: Long,
    val rowNumber: Int,
    val transactionDate: String,
    val postingDate: String?,
    val amountMinor: Long,
    val currencyCode: String,
    val originalTransactionAmountText: String?,
    val accountCurrencyAmountText: String?,
    val description: String?,
    val merchantText: String?,
    val counterpartyText: String?,
    val placeText: String?,
    val transactionType: String?,
    val rowHash: String,
    val matchedExpenseId: String?,
    val createdExpenseId: String?,
    val previousExpenseAmountMinor: Long?,
    val previousExpenseCurrencyCode: String?,
    val action: String,  // MATCHED_NO_CHANGE, UPDATE_MANUAL_AMOUNT, SUGGEST_INSERT, INSERTED, SKIPPED, DUPLICATE
    val status: String,  // PENDING_REVIEW, APPLIED, SKIPPED
    val createdAt: Long,
    val updatedAt: Long
)
