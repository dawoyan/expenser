package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.CategoryDao
import com.davoyans.expenser.data.entity.CategoryEntity
import com.davoyans.expenser.domain.model.Category
import com.davoyans.expenser.util.AppConstants
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.util.UUID

class CategoryRepository(private val dao: CategoryDao) {

    fun getActive(): Flow<List<Category>> = dao.getActive().map { it.map(::toDomain) }
    fun getAll(): Flow<List<Category>> = dao.getAll().map { it.map(::toDomain) }
    suspend fun getAllOnce(): List<Category> = dao.getAllOnce().map(::toDomain)

    suspend fun add(name: String, sortOrder: Int = 99, color: String? = null, icon: String? = null): Category {
        val now = Instant.now()
        val entity = CategoryEntity(UUID.randomUUID().toString(), name, sortOrder, true, now, now, color, icon)
        dao.insert(entity)
        return toDomain(entity)
    }

    suspend fun update(id: String, name: String, color: String? = null, icon: String? = null) {
        val existing = dao.getById(id) ?: return
        dao.update(existing.copy(name = name, color = color, icon = icon, updatedAt = Instant.now()))
    }

    suspend fun updateColor(id: String, color: String?) =
        dao.updateColor(id, color, Instant.now().toEpochMilli())

    suspend fun deactivate(id: String) = dao.deactivate(id, Instant.now().toEpochMilli())
    suspend fun activate(id: String) = dao.activate(id, Instant.now().toEpochMilli())

    suspend fun delete(id: String): Boolean {
        if (dao.countUsages(id) > 0) return false
        dao.delete(id)
        return true
    }

    suspend fun deleteForce(id: String) = dao.delete(id)

    suspend fun countUsages(id: String) = dao.countUsages(id)

    suspend fun ensureUnknownCategory(): String {
        if (dao.getById(AppConstants.UNKNOWN_CATEGORY_ID) == null) {
            val now = Instant.now()
            dao.insert(CategoryEntity(AppConstants.UNKNOWN_CATEGORY_ID, "UNKNOWN", 999, true, now, now, "#F44336", "❓"))
        }
        return AppConstants.UNKNOWN_CATEGORY_ID
    }

    private fun toDomain(e: CategoryEntity) = Category(e.id, e.name, e.sortOrder, e.isActive, e.color, e.icon)
}
