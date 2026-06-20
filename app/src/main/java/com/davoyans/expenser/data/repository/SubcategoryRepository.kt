package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.SubcategoryDao
import com.davoyans.expenser.data.entity.SubcategoryEntity
import com.davoyans.expenser.domain.model.Subcategory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.util.UUID

class SubcategoryRepository(private val dao: SubcategoryDao) {

    fun getByCategory(categoryId: String): Flow<List<Subcategory>> =
        dao.getByCategory(categoryId).map { it.map(::toDomain) }

    fun getAllByCategory(categoryId: String): Flow<List<Subcategory>> =
        dao.getAllByCategory(categoryId).map { it.map(::toDomain) }

    fun getByCategoryAndPlace(categoryId: String, placeId: String): Flow<List<Subcategory>> =
        dao.getByCategoryAndPlace(categoryId, placeId).map { it.map(::toDomain) }

    suspend fun getAllByCategoryOnce(categoryId: String): List<Subcategory> =
        dao.getAllByCategoryOnce(categoryId).map(::toDomain)

    suspend fun getAllOnce(): List<Subcategory> = dao.getAllOnce().map(::toDomain)
    suspend fun getById(id: String): Subcategory? = dao.getById(id)?.let(::toDomain)

    suspend fun add(categoryId: String, name: String, placeId: String? = null, sortOrder: Int = 99, icon: String? = null): Subcategory {
        val now = Instant.now()
        val entity = SubcategoryEntity(UUID.randomUUID().toString(), categoryId, placeId, name, sortOrder, true, now, now, icon)
        dao.insert(entity)
        return toDomain(entity)
    }

    suspend fun update(id: String, name: String, categoryId: String? = null, placeId: String? = null, icon: String? = null) {
        val existing = dao.getById(id) ?: return
        dao.update(existing.copy(
            name = name,
            categoryId = categoryId ?: existing.categoryId,
            placeId = placeId ?: existing.placeId,
            icon = icon,
            updatedAt = Instant.now()
        ))
    }

    suspend fun deactivate(id: String) = dao.deactivate(id, Instant.now().toEpochMilli())
    suspend fun activate(id: String) = dao.activate(id, Instant.now().toEpochMilli())
    suspend fun countUsages(id: String) = dao.countUsages(id)

    suspend fun findByNameAndCategory(name: String, categoryId: String): Subcategory? =
        dao.getByNameAndCategory(name, categoryId)?.let(::toDomain)

    suspend fun moveToCategory(id: String, targetCategoryId: String, newName: String, newIcon: String?) {
        val existing = dao.getById(id) ?: return
        dao.update(existing.copy(name = newName, categoryId = targetCategoryId, placeId = null, icon = newIcon, updatedAt = java.time.Instant.now()))
    }

    suspend fun deleteForce(id: String) = dao.delete(id)
    suspend fun deleteByCategory(categoryId: String) = dao.deleteByCategory(categoryId)

    suspend fun delete(id: String): Boolean {
        if (dao.countUsages(id) > 0) return false
        dao.delete(id)
        return true
    }

    private fun toDomain(e: SubcategoryEntity) = Subcategory(e.id, e.categoryId, e.placeId, e.name, e.sortOrder, e.isActive, e.icon)
}
