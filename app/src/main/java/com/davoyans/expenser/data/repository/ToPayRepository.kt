package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.ToPayDao
import com.davoyans.expenser.data.entity.ToPayEntity
import com.davoyans.expenser.domain.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate

class ToPayRepository(
    private val dao: ToPayDao,
    private val catRepo: CategoryRepository,
    private val placeRepo: PlaceRepository,
    private val subcatRepo: SubcategoryRepository,
    private val sourceRepo: MoneySourceRepository
) {
    fun getPendingAndOverdue(): Flow<List<ToPay>> = dao.getPendingAndOverdue().map { resolve(it) }
    fun getActive(): Flow<List<ToPay>> = dao.getActive().map { resolve(it) }
    fun getAll(): Flow<List<ToPay>> = dao.getAll().map { resolve(it) }
    fun getDone(): Flow<List<ToPay>> = dao.getDone().map { resolve(it) }

    suspend fun getById(id: String): ToPayEntity? = dao.getById(id)
    suspend fun getAllEntitiesOnce(): List<ToPayEntity> = dao.getAllOnce()

    suspend fun insert(entity: ToPayEntity) = dao.insert(entity)
    suspend fun update(entity: ToPayEntity) = dao.update(entity)

    suspend fun markPaid(id: String, expenseId: String) =
        dao.markPaid(id, expenseId, Instant.now().toEpochMilli())

    suspend fun cancel(id: String) = dao.cancel(id, Instant.now().toEpochMilli())
    suspend fun delete(id: String) = dao.delete(id)

    suspend fun refreshStatuses() {
        val todayEpoch = LocalDate.now().toEpochDay()
        val nowMs = Instant.now().toEpochMilli()
        dao.markDueToday(todayEpoch, nowMs)
        dao.markOverdue(todayEpoch, nowMs)
    }

    private suspend fun resolve(entities: List<ToPayEntity>): List<ToPay> {
        val cats = catRepo.getAllOnce().associateBy { it.id }
        val places = placeRepo.getAllOnce().associateBy { it.id }
        val subcats = subcatRepo.getAllOnce().associateBy { it.id }
        val sources = sourceRepo.getAllOnce().associateBy { it.id }
        return entities.map { e ->
            ToPay(
                id = e.id,
                title = e.title,
                amountMinor = e.amountMinor,
                currency = CurrencyCode.fromCode(e.currencyCode),
                category = e.categoryId?.let { cats[it] },
                place = e.placeId?.let { places[it] },
                subcategory = e.subcategoryId?.let { subcats[it] },
                moneySource = e.plannedMoneySourceId?.let { sources[it] },
                dueDate = e.dueDate,
                reminderEnabled = e.reminderEnabled,
                reminderHour = e.reminderHour,
                reminderAt = e.reminderAt,
                note = e.note,
                status = ToPayStatus.fromString(e.status),
                recurrenceType = RecurrenceType.fromString(e.recurrenceType),
                recurrenceDayOfMonth = e.recurrenceDayOfMonth,
                recurrenceMonth = e.recurrenceMonth,
                recurrenceDay = e.recurrenceDay,
                lastDoneAt = e.lastDoneAt?.let { Instant.ofEpochMilli(it) },
                nextDueDate = e.nextDueDate,
                paidExpenseId = e.paidExpenseId
            )
        }
    }
}
