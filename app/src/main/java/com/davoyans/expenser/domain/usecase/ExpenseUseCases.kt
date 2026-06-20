package com.davoyans.expenser.domain.usecase

import com.davoyans.expenser.data.entity.ExpenseEntity
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.LogRepository
import java.time.Instant
import java.util.UUID

data class ExpenseInput(
    val amountMinor: Long,
    val currencyCode: String,
    val categoryId: String,
    val placeId: String?,
    val subcategoryId: String?,
    val moneySourceId: String,
    val note: String?,
    val expenseDateTime: Instant,
    val sourceType: String = "MANUAL",
    val linkedToPayId: String? = null,
    val originalAmountMinor: Long = amountMinor,
    val originalCurrencyCode: String = currencyCode,
    val defaultCurrencyCodeAtSave: String? = null,
    val defaultEquivalentAmountMinorAtSave: Long? = null,
    val exchangeRateUsed: Double? = null,
    val exchangeRateProviderUsed: String? = null,
    val exchangeRateDate: String? = null,
    val clientSaveId: String? = null
)

sealed class ExpenseResult {
    data class Success(val id: String) : ExpenseResult()
    data class Failure(val message: String) : ExpenseResult()
}

private fun validate(input: ExpenseInput): String? = when {
    input.amountMinor <= 0 -> "Amount must be greater than zero"
    input.categoryId.isBlank() -> "Category is required"
    input.moneySourceId.isBlank() -> "Money source is required"
    else -> null
}

class AddExpenseUseCase(private val repo: ExpenseRepository, private val log: LogRepository) {
    suspend fun execute(input: ExpenseInput): ExpenseResult {
        validate(input)?.let { return ExpenseResult.Failure(it) }
        val now = Instant.now()
        val entity = ExpenseEntity(
            id = UUID.randomUUID().toString(),
            amountMinor = input.amountMinor,
            currencyCode = input.currencyCode,
            categoryId = input.categoryId,
            placeId = input.placeId,
            subcategoryId = input.subcategoryId,
            moneySourceId = input.moneySourceId,
            note = input.note?.takeIf { it.isNotBlank() },
            expenseDateTime = input.expenseDateTime,
            createdAt = now,
            updatedAt = now,
            sourceType = input.sourceType,
            linkedToPayId = input.linkedToPayId,
            originalAmountMinor = input.originalAmountMinor,
            originalCurrencyCode = input.originalCurrencyCode,
            defaultCurrencyCodeAtSave = input.defaultCurrencyCodeAtSave,
            defaultEquivalentAmountMinorAtSave = input.defaultEquivalentAmountMinorAtSave,
            exchangeRateUsed = input.exchangeRateUsed,
            exchangeRateProviderUsed = input.exchangeRateProviderUsed,
            exchangeRateDate = input.exchangeRateDate,
            clientSaveId = input.clientSaveId
        )
        val savedId = repo.saveExpenseOnce(entity)
        if (!input.clientSaveId.isNullOrBlank() && savedId != entity.id) {
            log.info("expense", "expense_save_duplicate_clientSaveId_detected clientSaveId=${input.clientSaveId}")
        }
        log.info("expense", "expense_created id=$savedId currency=${input.currencyCode} provider=${input.exchangeRateProviderUsed ?: "none"}")
        return ExpenseResult.Success(savedId)
    }
}

class UpdateExpenseUseCase(private val repo: ExpenseRepository, private val log: LogRepository) {
    suspend fun execute(id: String, input: ExpenseInput): ExpenseResult {
        validate(input)?.let { return ExpenseResult.Failure(it) }
        val existing = repo.getById(id) ?: return ExpenseResult.Failure("Expense not found")
        val updated = existing.copy(
            amountMinor = input.amountMinor,
            currencyCode = input.currencyCode,
            categoryId = input.categoryId,
            placeId = input.placeId,
            subcategoryId = input.subcategoryId,
            moneySourceId = input.moneySourceId,
            note = input.note?.takeIf { it.isNotBlank() },
            expenseDateTime = input.expenseDateTime,
            updatedAt = Instant.now(),
            originalAmountMinor = input.originalAmountMinor,
            originalCurrencyCode = input.originalCurrencyCode,
            defaultCurrencyCodeAtSave = input.defaultCurrencyCodeAtSave,
            defaultEquivalentAmountMinorAtSave = input.defaultEquivalentAmountMinorAtSave,
            exchangeRateUsed = input.exchangeRateUsed,
            exchangeRateProviderUsed = input.exchangeRateProviderUsed,
            exchangeRateDate = input.exchangeRateDate,
            needsSubcatReview = false
        )
        repo.update(updated)
        log.info("expense", "expense_updated id=$id")
        return ExpenseResult.Success(id)
    }
}

class DeleteExpenseUseCase(private val repo: ExpenseRepository, private val log: LogRepository) {
    suspend fun execute(id: String) {
        repo.softDelete(id)
        log.info("expense", "expense_deleted id=$id")
    }
}
