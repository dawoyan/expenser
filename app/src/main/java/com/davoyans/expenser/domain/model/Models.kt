package com.davoyans.expenser.domain.model

import java.time.Instant
import java.time.LocalDate

enum class CurrencyCode(val code: String, val symbol: String, val minorMultiplier: Int) {
    AMD("AMD", "֏", 1),
    USD("USD", "$", 100),
    EUR("EUR", "€", 100),
    GEL("GEL", "₾", 100),
    RUB("RUB", "₽", 100);

    companion object {
        fun fromCode(code: String) = entries.firstOrNull { it.code == code } ?: AMD
        val all get() = entries.toList()
    }
}

data class Category(val id: String, val name: String, val sortOrder: Int, val isActive: Boolean, val color: String? = null, val icon: String? = null)

data class Place(
    val id: String,
    val name: String,
    val sortOrder: Int,
    val isActive: Boolean,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusMeters: Int? = 150,
    val aliases: String? = null,
    val autoDetectEnabled: Boolean = true,
    val normalizedKey: String = "",
    val mergedIntoPlaceId: String? = null
)

data class PlaceAlias(
    val id: String,
    val placeId: String,
    val aliasText: String,
    val normalizedAliasKey: String,
    val source: String,
    val useCount: Int
)

data class Subcategory(val id: String, val categoryId: String, val placeId: String?, val name: String, val sortOrder: Int, val isActive: Boolean, val icon: String? = null)

data class MoneySource(
    val id: String,
    val name: String,
    val type: String,   // CASH, CARD, BANK_ACCOUNT, E_PAY, OTHER
    val last4: String?,
    val sortOrder: Int,
    val isActive: Boolean,
    val linkedMoneySourceId: String? = null,
    val requiresMonthlyBankImport: Boolean = false
)

data class Expense(
    val id: String,
    val amountMinor: Long,
    val currency: CurrencyCode,
    val category: Category?,
    val place: Place?,
    val subcategory: Subcategory?,
    val moneySource: MoneySource?,
    val note: String?,
    val expenseDateTime: Instant,
    val sourceType: String,
    val linkedToPayId: String?,
    val needsSubcatReview: Boolean = false
)

enum class ToPayStatus {
    PENDING, DUE_TODAY, OVERDUE, DONE, CANCELLED;
    companion object { fun fromString(s: String) = entries.firstOrNull { it.name == s } ?: PENDING }
}

enum class RecurrenceType {
    NONE, MONTHLY, YEARLY, EXACT_DAY_OF_MONTH, EXACT_DATE;
    companion object { fun fromString(s: String) = entries.firstOrNull { it.name == s } ?: NONE }
}

data class ToPay(
    val id: String,
    val title: String,
    val amountMinor: Long,
    val currency: CurrencyCode,
    val category: Category?,
    val place: Place?,
    val subcategory: Subcategory?,
    val moneySource: MoneySource?,
    val dueDate: LocalDate,
    val reminderEnabled: Boolean,
    val reminderHour: Int?,
    val reminderAt: Instant?,
    val note: String?,
    val status: ToPayStatus,
    val recurrenceType: RecurrenceType,
    val recurrenceDayOfMonth: Int?,
    val recurrenceMonth: Int?,
    val recurrenceDay: Int?,
    val lastDoneAt: Instant?,
    val nextDueDate: LocalDate?,
    val paidExpenseId: String?
)

data class CategoryStat(val category: Category, val totalMinor: Long, val count: Int)
data class CategoryTotals(val category: Category, val byCurrency: List<Pair<String, Long>>, val count: Int)
data class PlaceStat(val place: Place, val totalMinor: Long, val count: Int)
data class SourceStat(val moneySource: MoneySource, val totalMinor: Long, val count: Int)
data class DailyTotal(val date: LocalDate, val totalMinor: Long)
data class PeriodSummary(val totalMinor: Long, val count: Int, val currencyCode: String, val perCurrency: List<Pair<String, Long>>)
