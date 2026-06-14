package com.davoyans.expenser.domain.usecase

import com.davoyans.expenser.data.entity.ToPayEntity
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.LogRepository
import com.davoyans.expenser.data.repository.ToPayRepository
import com.davoyans.expenser.domain.model.RecurrenceType
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class ToPayInput(
    val title: String,
    val amountMinor: Long,
    val currencyCode: String,
    val categoryId: String?,
    val placeId: String?,
    val subcategoryId: String?,
    val plannedMoneySourceId: String?,
    val dueDate: LocalDate,
    val note: String?,
    val reminderEnabled: Boolean = false,
    val reminderHour: Int? = 9,
    val recurrenceType: String = "NONE",
    val recurrenceDayOfMonth: Int? = null,
    val recurrenceMonth: Int? = null,
    val recurrenceDay: Int? = null
)

class CreateToPayUseCase(private val repo: ToPayRepository, private val log: LogRepository) {
    suspend fun execute(input: ToPayInput): String {
        val now = Instant.now()
        val entity = ToPayEntity(
            id = UUID.randomUUID().toString(),
            title = input.title,
            amountMinor = input.amountMinor,
            currencyCode = input.currencyCode,
            categoryId = input.categoryId,
            placeId = input.placeId,
            subcategoryId = input.subcategoryId,
            plannedMoneySourceId = input.plannedMoneySourceId,
            dueDate = input.dueDate,
            reminderEnabled = input.reminderEnabled,
            reminderHour = input.reminderHour,
            reminderAt = null,
            note = input.note?.takeIf { it.isNotBlank() },
            status = "PENDING",
            recurrenceType = input.recurrenceType,
            recurrenceDayOfMonth = input.recurrenceDayOfMonth,
            recurrenceMonth = input.recurrenceMonth,
            recurrenceDay = input.recurrenceDay,
            lastDoneAt = null,
            nextDueDate = null,
            calendarEventId = null,
            paidExpenseId = null,
            createdAt = now,
            updatedAt = now
        )
        repo.insert(entity)
        log.info("topay", "to_pay_created id=${entity.id} recurrence=${input.recurrenceType}")
        return entity.id
    }
}

class UpdateToPayUseCase(private val repo: ToPayRepository, private val log: LogRepository) {
    suspend fun execute(id: String, input: ToPayInput) {
        val existing = repo.getById(id) ?: return
        repo.update(existing.copy(
            title = input.title,
            amountMinor = input.amountMinor,
            currencyCode = input.currencyCode,
            categoryId = input.categoryId,
            placeId = input.placeId,
            subcategoryId = input.subcategoryId,
            plannedMoneySourceId = input.plannedMoneySourceId,
            dueDate = input.dueDate,
            reminderEnabled = input.reminderEnabled,
            reminderHour = input.reminderHour,
            note = input.note?.takeIf { it.isNotBlank() },
            recurrenceType = input.recurrenceType,
            recurrenceDayOfMonth = input.recurrenceDayOfMonth,
            recurrenceMonth = input.recurrenceMonth,
            recurrenceDay = input.recurrenceDay,
            updatedAt = Instant.now()
        ))
        log.info("topay", "to_pay_updated id=$id")
    }
}

class MarkToPayAsPaidUseCase(
    private val toPayRepo: ToPayRepository,
    private val expenseRepo: ExpenseRepository,
    private val log: LogRepository
) {
    suspend fun execute(toPayId: String, input: ExpenseInput): ExpenseResult {
        val existing = toPayRepo.getById(toPayId) ?: return ExpenseResult.Failure("ToPay not found")
        val addResult = AddExpenseUseCase(expenseRepo, log).execute(
            input.copy(sourceType = "TO_PAY", linkedToPayId = toPayId)
        )
        if (addResult is ExpenseResult.Failure) return addResult
        val expenseId = (addResult as ExpenseResult.Success).id
        toPayRepo.markPaid(toPayId, expenseId)

        // Create next occurrence if recurring
        val recurrenceType = RecurrenceType.fromString(existing.recurrenceType)
        if (recurrenceType != RecurrenceType.NONE) {
            val nextDue = computeNextDueDate(existing.dueDate, recurrenceType, existing.recurrenceDayOfMonth, existing.recurrenceMonth, existing.recurrenceDay)
            if (nextDue != null) {
                val now = Instant.now()
                toPayRepo.insert(existing.copy(
                    id = UUID.randomUUID().toString(),
                    dueDate = nextDue,
                    status = "PENDING",
                    paidExpenseId = null,
                    lastDoneAt = null,
                    nextDueDate = null,
                    createdAt = now,
                    updatedAt = now
                ))
                log.info("topay", "to_pay_next_created from=$toPayId nextDue=$nextDue")
            }
        }

        log.info("topay", "to_pay_marked_paid id=$toPayId expense=$expenseId")
        return addResult
    }

    private fun computeNextDueDate(
        current: LocalDate,
        type: RecurrenceType,
        dayOfMonth: Int?,
        month: Int?,
        day: Int?
    ): LocalDate? = when (type) {
        RecurrenceType.MONTHLY -> current.plusMonths(1).let { next ->
            dayOfMonth?.let { d -> next.withDayOfMonth(minOf(d, next.lengthOfMonth())) } ?: next
        }
        RecurrenceType.YEARLY -> current.plusYears(1).let { next ->
            if (month != null && day != null) {
                try { next.withMonth(month).withDayOfMonth(day) } catch (e: Exception) { next }
            } else next
        }
        RecurrenceType.EXACT_DAY_OF_MONTH -> dayOfMonth?.let { d ->
            val next = current.plusMonths(1)
            next.withDayOfMonth(minOf(d, next.lengthOfMonth()))
        }
        RecurrenceType.EXACT_DATE -> null // one-time exact date, no next
        RecurrenceType.NONE -> null
    }
}
