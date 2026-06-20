package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.MoneySourceDao
import com.davoyans.expenser.data.entity.MoneySourceEntity
import com.davoyans.expenser.domain.model.MoneySource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.util.UUID

class MoneySourceRepository(private val dao: MoneySourceDao) {

    fun getActive(): Flow<List<MoneySource>> = dao.getActive().map { it.map(::toDomain) }
    fun getAll(): Flow<List<MoneySource>> = dao.getAll().map { it.map(::toDomain) }
    suspend fun getActiveOnce(): List<MoneySource> = dao.getActiveOnce().map(::toDomain)
    suspend fun getAllOnce(): List<MoneySource> = dao.getAllOnce().map(::toDomain)
    suspend fun getById(id: String): MoneySource? = dao.getById(id)?.let(::toDomain)

    suspend fun add(
        name: String,
        type: String,
        last4: String? = null,
        note: String? = null,
        sortOrder: Int = 99,
        linkedMoneySourceId: String? = null,
        requiresMonthlyBankImport: Boolean = false
    ): MoneySource {
        val now = Instant.now()
        val entity = MoneySourceEntity(
            id = UUID.randomUUID().toString(),
            name = name, type = type, last4 = last4, note = note,
            sortOrder = sortOrder, isActive = true, createdAt = now, updatedAt = now,
            linkedMoneySourceId = linkedMoneySourceId,
            requiresMonthlyBankImport = requiresMonthlyBankImport
        )
        dao.insert(entity)
        return toDomain(entity)
    }

    suspend fun update(
        id: String,
        name: String,
        type: String,
        last4: String? = null,
        note: String? = null,
        linkedMoneySourceId: String? = null,
        requiresMonthlyBankImport: Boolean = false
    ) {
        val existing = dao.getById(id) ?: return
        dao.update(existing.copy(
            name = name, type = type, last4 = last4, note = note,
            linkedMoneySourceId = linkedMoneySourceId,
            requiresMonthlyBankImport = requiresMonthlyBankImport,
            updatedAt = Instant.now()
        ))
    }

    suspend fun deactivate(id: String) = dao.deactivate(id, Instant.now().toEpochMilli())
    suspend fun activate(id: String) = dao.activate(id, Instant.now().toEpochMilli())
    suspend fun countUsages(id: String) = dao.countUsages(id)

    suspend fun delete(id: String): Boolean {
        if (dao.countUsages(id) > 0) return false
        dao.delete(id)
        return true
    }

    private fun toDomain(e: MoneySourceEntity) = MoneySource(
        id = e.id, name = e.name, type = e.type, last4 = e.last4,
        sortOrder = e.sortOrder, isActive = e.isActive,
        linkedMoneySourceId = e.linkedMoneySourceId,
        requiresMonthlyBankImport = e.requiresMonthlyBankImport
    )
}
