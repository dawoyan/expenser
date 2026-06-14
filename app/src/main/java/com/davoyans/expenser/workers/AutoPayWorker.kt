package com.davoyans.expenser.workers

import android.content.Context
import androidx.work.*
import com.davoyans.expenser.ExpenserApplication
import com.davoyans.expenser.data.entity.AutoPayOccurrenceEntity
import com.davoyans.expenser.data.entity.ExpenseEntity
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.TimeUnit

class AutoPayWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as ExpenserApplication
        val c = app.container
        val autoPayRepo = c.autoPayRepo
        val expenseRepo = c.expenseRepo

        val today = LocalDate.now()
        val items = autoPayRepo.getActiveNotPausedOnce()
        val now = Instant.now().toEpochMilli()

        for (item in items) {
            try {
                val nextDue = LocalDate.parse(item.nextDueDate)
                if (!nextDue.isAfter(today)) {
                    // Try to generate the expense (idempotent — ignore if occurrence already exists)
                    val dueDateStr = nextDue.toString()
                    val inserted = autoPayRepo.tryInsertOccurrence(
                        AutoPayOccurrenceEntity(
                            id = UUID.randomUUID().toString(),
                            autoPayId = item.id,
                            dueDate = dueDateStr,
                            expenseId = null,
                            status = "GENERATED",
                            generatedAt = now,
                            errorMessage = null,
                            createdAt = now
                        )
                    )
                    if (inserted) {
                        val expenseId = UUID.randomUUID().toString()
                        expenseRepo.insert(
                            ExpenseEntity(
                                id = expenseId,
                                amountMinor = item.amountMinor,
                                currencyCode = item.currencyCode,
                                categoryId = item.categoryId,
                                placeId = item.placeId,
                                subcategoryId = item.subcategoryId,
                                moneySourceId = item.moneySourceId,
                                note = item.note ?: item.title,
                                expenseDateTime = nextDue.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant(),
                                createdAt = Instant.now(),
                                updatedAt = Instant.now(),
                                sourceType = "AUTO_PAY",
                                linkedToPayId = null,
                                sourceAutoPayId = item.id,
                                originalAmountMinor = item.amountMinor,
                                originalCurrencyCode = item.currencyCode
                            )
                        )
                        // Advance next due date
                        val newNext = when (item.recurrenceType) {
                            "MONTHLY" -> {
                                val day = item.dueDayOfMonth ?: nextDue.dayOfMonth
                                nextDue.plusMonths(1).let { it.withDayOfMonth(minOf(day, it.lengthOfMonth())) }
                            }
                            "YEARLY" -> nextDue.plusYears(1)
                            else -> nextDue.plusMonths(1)
                        }
                        autoPayRepo.updateNextDue(item.id, newNext.toString())
                    }
                }
            } catch (_: Exception) {
                // Log failure silently; don't crash the worker
            }
        }

        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "auto_pay_daily"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<AutoPayWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(1, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun runNow(context: Context) {
            val req = OneTimeWorkRequestBuilder<AutoPayWorker>().build()
            WorkManager.getInstance(context).enqueue(req)
        }
    }
}
