package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.CurrencyDao
import com.davoyans.expenser.data.entity.CurrencyEntity
import kotlinx.coroutines.flow.Flow

class CurrencyRepository(private val dao: CurrencyDao) {

    fun getAll(): Flow<List<CurrencyEntity>> = dao.getAll()
    fun getActive(): Flow<List<CurrencyEntity>> = dao.getActive()
    suspend fun getActiveOnce(): List<CurrencyEntity> = dao.getActiveOnce()
    suspend fun getDefault(): CurrencyEntity? = dao.getDefault()
    suspend fun getTemporary(): CurrencyEntity? = dao.getTemporary()
    suspend fun getByCode(code: String): CurrencyEntity? = dao.getByCode(code)

    suspend fun add(code: String, displayName: String?, symbol: String?): CurrencyEntity {
        val now = System.currentTimeMillis()
        val existing = dao.getByCode(code)
        if (existing != null) {
            val updated = existing.copy(isActive = true, displayName = displayName ?: existing.displayName, symbol = symbol ?: existing.symbol, updatedAt = now)
            dao.update(updated)
            return updated
        }
        val hasDefault = dao.getDefault() != null
        val entity = CurrencyEntity(
            code = code.uppercase(),
            displayName = displayName,
            symbol = symbol,
            isActive = true,
            isDefault = !hasDefault,
            isTemporary = false,
            sortOrder = 99,
            createdAt = now,
            updatedAt = now
        )
        dao.insert(entity)
        return entity
    }

    suspend fun update(code: String, displayName: String?, symbol: String?) {
        val existing = dao.getByCode(code) ?: return
        dao.update(existing.copy(displayName = displayName, symbol = symbol, updatedAt = System.currentTimeMillis()))
    }

    suspend fun setDefault(code: String) {
        val now = System.currentTimeMillis()
        dao.clearDefault(now)
        val entity = dao.getByCode(code) ?: return
        dao.update(entity.copy(isDefault = true, isTemporary = false, updatedAt = now))
    }

    suspend fun setTemporary(code: String?) {
        val now = System.currentTimeMillis()
        dao.clearTemporary(now)
        if (code != null) {
            val entity = dao.getByCode(code) ?: return
            dao.update(entity.copy(isTemporary = true, updatedAt = now))
        }
    }

    suspend fun deactivate(code: String) = dao.deactivate(code, System.currentTimeMillis())
    suspend fun activate(code: String) = dao.activate(code, System.currentTimeMillis())

    suspend fun delete(code: String): Boolean {
        if (dao.countUsages(code) > 0) return false
        dao.delete(code)
        return true
    }
}
