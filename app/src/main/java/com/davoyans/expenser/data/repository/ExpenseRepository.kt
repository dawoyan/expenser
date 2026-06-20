package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.ExpenseDao
import com.davoyans.expenser.data.entity.ExpenseEntity
import com.davoyans.expenser.domain.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

class ExpenseRepository(
    private val dao: ExpenseDao,
    private val catRepo: CategoryRepository,
    private val placeRepo: PlaceRepository,
    private val subcatRepo: SubcategoryRepository,
    private val sourceRepo: MoneySourceRepository
) {
    fun getByPeriod(from: Long, to: Long, currency: String? = null): Flow<List<Expense>> =
        if (currency != null) dao.getByPeriodAndCurrency(from, to, currency).map { resolve(it) }
        else dao.getByPeriod(from, to).map { resolve(it) }

    fun getRecent(limit: Int): Flow<List<Expense>> =
        dao.getRecent(limit).map { resolve(it) }

    suspend fun getAllOnce(): List<ExpenseEntity> = dao.getAllOnce()
    suspend fun getById(id: String): ExpenseEntity? = dao.getById(id)
    suspend fun getByClientSaveId(clientSaveId: String): ExpenseEntity? = dao.getByClientSaveId(clientSaveId)

    suspend fun insert(entity: ExpenseEntity) = dao.insert(entity)
    suspend fun update(entity: ExpenseEntity) = dao.update(entity)
    suspend fun softDelete(id: String) = dao.softDelete(id, Instant.now().toEpochMilli())

    suspend fun saveExpenseOnce(entity: ExpenseEntity): String {
        val clientSaveId = entity.clientSaveId
        if (!clientSaveId.isNullOrBlank()) {
            dao.getByClientSaveId(clientSaveId)?.let { return it.id }
        }
        dao.insert(entity)
        return if (!clientSaveId.isNullOrBlank()) {
            dao.getByClientSaveId(clientSaveId)?.id ?: entity.id
        } else {
            entity.id
        }
    }

    suspend fun getByPeriodAndCategoryOnce(from: Long, to: Long, categoryId: String, currency: String? = null): List<Expense> =
        resolve(if (currency != null) dao.getByPeriodAndCategoryAndCurrency(from, to, categoryId, currency) else dao.getByPeriodAndCategory(from, to, categoryId))

    suspend fun getByPeriodAndPlaceOnce(from: Long, to: Long, placeId: String, currency: String? = null): List<Expense> =
        resolve(if (currency != null) dao.getByPeriodAndPlaceAndCurrency(from, to, placeId, currency) else dao.getByPeriodAndPlace(from, to, placeId))

    suspend fun getByPeriodAndSourceOnce(from: Long, to: Long, sourceId: String, currency: String? = null): List<Expense> =
        resolve(if (currency != null) dao.getByPeriodAndSourceAndCurrency(from, to, sourceId, currency) else dao.getByPeriodAndSource(from, to, sourceId))

    suspend fun countByPlace(placeId: String): Int = dao.countByPlace(placeId)
    suspend fun countByCategory(categoryId: String): Int = dao.countByCategory(categoryId)
    suspend fun countBySubcat(subcatId: String): Int = dao.countBySubcat(subcatId)
    suspend fun reassignPlace(oldPlaceId: String, newPlaceId: String?) = dao.reassignPlace(oldPlaceId, newPlaceId)
    suspend fun reassignSubcategory(oldSubcatId: String, newSubcatId: String?) = dao.reassignSubcategory(oldSubcatId, newSubcatId)
    suspend fun reassignSubcategoryWithReview(oldSubcatId: String, newSubcatId: String?) =
        dao.reassignSubcategoryWithReview(oldSubcatId, newSubcatId, Instant.now().toEpochMilli())
    suspend fun reassignCategory(oldCategoryId: String, newCategoryId: String, newSubcatId: String?) = dao.reassignCategory(oldCategoryId, newCategoryId, newSubcatId)
    suspend fun clearSubcatReview(id: String) = dao.clearSubcatReview(id, Instant.now().toEpochMilli())
    suspend fun usageCountsBySubcat(): Map<String, Int> = dao.usageBySubcat().associate { it.subcategoryId to it.count }
    suspend fun usageCountsBySource(): Map<String, Int> = dao.usageBySource().associate { it.moneySourceId to it.count }
    suspend fun usageCountsByPlace(): Map<String, Int> = dao.usageByPlace().associate { it.placeId to it.count }
    suspend fun usageCountsByCategory(): Map<String, Int> = dao.expenseByCategoryAllTime().associate { it.categoryId to it.count }

    private suspend fun resolve(entities: List<ExpenseEntity>): List<Expense> {
        val cats = catRepo.getAllOnce().associateBy { it.id }
        val places = placeRepo.getAllOnce().associateBy { it.id }
        val subcats = subcatRepo.getAllOnce().associateBy { it.id }
        val sources = sourceRepo.getAllOnce().associateBy { it.id }
        return entities.map { e ->
            Expense(
                id = e.id,
                amountMinor = e.amountMinor,
                currency = CurrencyCode.fromCode(e.currencyCode),
                category = cats[e.categoryId],
                place = e.placeId?.let { places[it] },
                subcategory = e.subcategoryId?.let { subcats[it] },
                moneySource = sources[e.moneySourceId],
                note = e.note,
                expenseDateTime = e.expenseDateTime,
                sourceType = e.sourceType,
                linkedToPayId = e.linkedToPayId,
                needsSubcatReview = e.needsSubcatReview
            )
        }
    }
}
