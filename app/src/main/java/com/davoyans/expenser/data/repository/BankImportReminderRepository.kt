package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.BankImportReminderDao
import com.davoyans.expenser.data.dao.MoneySourceDao
import com.davoyans.expenser.data.entity.BankImportReminderEntity
import kotlinx.coroutines.flow.Flow

class BankImportReminderRepository(
    private val dao: BankImportReminderDao,
    private val moneySourceDao: MoneySourceDao
) {
    fun getPending(): Flow<List<BankImportReminderEntity>> = dao.getPending()
    suspend fun getPendingOnce(): List<BankImportReminderEntity> = dao.getPendingOnce()

    suspend fun ensureRemindersForMonth(targetYearMonth: String) {
        val now = System.currentTimeMillis()
        val sources = moneySourceDao.getActiveOnce()
        sources.filter { it.requiresMonthlyBankImport && it.isActive }.forEach { src ->
            val existing = dao.getByYearMonthAndSource(targetYearMonth, src.id)
            if (existing == null) {
                dao.insert(BankImportReminderEntity(
                    targetYearMonth = targetYearMonth,
                    moneySourceId = src.id,
                    status = "PENDING",
                    doneBy = "NONE",
                    doneAt = null,
                    importBatchId = null,
                    createdAt = now,
                    updatedAt = now
                ))
            }
        }
    }

    suspend fun markDoneByImport(targetYearMonth: String, moneySourceId: String, batchId: Long) {
        val now = System.currentTimeMillis()
        val reminder = dao.getByYearMonthAndSource(targetYearMonth, moneySourceId) ?: return
        if (reminder.status == "PENDING") {
            dao.markDone(reminder.id, "IMPORT", now, batchId, now)
        }
    }

    suspend fun markDoneByUser(id: Long) {
        dao.markDone(id, "USER", System.currentTimeMillis(), null, System.currentTimeMillis())
    }

    suspend fun markSkipped(id: Long) {
        dao.markSkipped(id, System.currentTimeMillis())
    }
}
