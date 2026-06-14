package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "exchange_rates",
    indices = [Index(value = ["baseCurrencyCode", "quoteCurrencyCode"], unique = true)]
)
data class ExchangeRateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val baseCurrencyCode: String,
    val quoteCurrencyCode: String,
    val rate: Double,
    val previousRate: Double?,
    val provider: String,   // MANUAL, FRANKFURTER, ARM_CBA, NONE
    val rateDate: String?,
    val fetchedAt: Long?,
    val isManual: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)
