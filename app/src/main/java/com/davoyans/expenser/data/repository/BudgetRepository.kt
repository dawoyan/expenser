package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.BudgetDao
import com.davoyans.expenser.data.entity.BudgetEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class BudgetRepository(private val dao: BudgetDao) {

    fun getActive(): Flow<List<BudgetEntity>> = dao.getActive()

    suspend fun getAllOnce(): List<BudgetEntity> = dao.getAllOnce()

    suspend fun upsert(
        id: String? = null,
        categoryId: String,
        monthlyLimitMinor: Long,
        currencyCode: String,
        warnAtPercent: Int = 80
    ) {
        val now = System.currentTimeMillis()
        val existing = if (id != null) dao.getAllOnce().find { it.id == id } else null
        dao.upsert(BudgetEntity(
            id = id ?: UUID.randomUUID().toString(),
            categoryId = categoryId,
            monthlyLimitMinor = monthlyLimitMinor,
            currencyCode = currencyCode,
            warnAtPercent = warnAtPercent,
            isActive = true,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        ))
    }

    suspend fun delete(id: String) = dao.delete(id)
}
