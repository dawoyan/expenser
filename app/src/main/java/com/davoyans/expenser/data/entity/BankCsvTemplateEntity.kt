package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bank_csv_templates")
data class BankCsvTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val bankName: String?,
    val delimiter: String?,
    val dateColumnName: String?,
    val postingDateColumnName: String?,
    val amountColumnName: String?,
    val accountCurrencyAmountColumnName: String?,
    val currencyColumnName: String?,
    val descriptionColumnName: String?,
    val merchantColumnName: String?,
    val counterpartyColumnName: String?,
    val transactionTypeColumnName: String?,
    val debitCreditColumnName: String?,
    val accountColumnName: String?,
    val isSystemTemplate: Boolean,
    val createdAt: Long,
    val updatedAt: Long
)
