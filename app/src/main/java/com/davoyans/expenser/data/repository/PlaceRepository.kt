package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.CategoryPlaceCrossRefDao
import com.davoyans.expenser.data.dao.PlaceDao
import com.davoyans.expenser.data.entity.CategoryPlaceCrossRefEntity
import com.davoyans.expenser.data.entity.PlaceEntity
import com.davoyans.expenser.domain.model.Place
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.util.UUID

class PlaceRepository(private val dao: PlaceDao, private val crossRefDao: CategoryPlaceCrossRefDao) {

    fun getByCategory(categoryId: String): Flow<List<Place>> =
        dao.getByCategory(categoryId).map { it.map(::toDomain) }

    fun getAllByCategory(categoryId: String): Flow<List<Place>> =
        dao.getAllByCategory(categoryId).map { it.map(::toDomain) }

    fun getAllActive(): Flow<List<Place>> =
        dao.getAllActive().map { it.map(::toDomain) }

    suspend fun getActiveByCategoryOnce(categoryId: String): List<Place> =
        dao.getActiveByCategoryOnce(categoryId).map(::toDomain)

    suspend fun getAllActiveOnce(): List<Place> = dao.getAllActiveOnce().map(::toDomain)
    suspend fun getAllOnce(): List<Place> = dao.getAllOnce().map(::toDomain)
    suspend fun getAllEntityOnce(): List<PlaceEntity> = dao.getAllOnce()
    suspend fun getById(id: String): Place? = dao.getById(id)?.let(::toDomain)
    suspend fun getEntityById(id: String): PlaceEntity? = dao.getById(id)

    suspend fun getCategoriesForPlace(placeId: String): List<String> =
        crossRefDao.getCategoriesForPlace(placeId).map { it.categoryId }

    suspend fun isLinkedToCategory(placeId: String, categoryId: String): Boolean =
        crossRefDao.exists(categoryId, placeId)

    suspend fun linkToCategory(placeId: String, categoryId: String) {
        crossRefDao.insert(CategoryPlaceCrossRefEntity(categoryId, placeId))
    }

    suspend fun unlinkFromCategory(placeId: String, categoryId: String) {
        crossRefDao.delete(categoryId, placeId)
    }

    /** Add a global place (no category ownership) and optionally link to a category. */
    suspend fun add(
        name: String,
        sortOrder: Int = 99,
        latitude: Double? = null,
        longitude: Double? = null,
        radiusMeters: Int? = 150,
        aliases: String? = null,
        categoryId: String? = null
    ): Place {
        val now = Instant.now()
        val entity = PlaceEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            sortOrder = sortOrder,
            isActive = true,
            latitude = latitude,
            longitude = longitude,
            radiusMeters = radiusMeters,
            aliases = aliases,
            autoDetectEnabled = true,
            createdAt = now,
            updatedAt = now
        )
        dao.insert(entity)
        if (categoryId != null) {
            crossRefDao.insert(CategoryPlaceCrossRefEntity(categoryId, entity.id))
        }
        return toDomain(entity)
    }

    /** Convenience overload used by existing call sites that pass categoryId first. */
    suspend fun add(
        categoryId: String,
        name: String,
        sortOrder: Int = 99,
        latitude: Double? = null,
        longitude: Double? = null,
        radiusMeters: Int? = 150,
        aliases: String? = null
    ): Place = add(name, sortOrder, latitude, longitude, radiusMeters, aliases, categoryId)

    suspend fun update(id: String, name: String) {
        val existing = dao.getById(id) ?: return
        dao.update(existing.copy(name = name, updatedAt = Instant.now()))
    }

    suspend fun updateLocation(id: String, latitude: Double?, longitude: Double?, radiusMeters: Int?, aliases: String?, autoDetectEnabled: Boolean) {
        val existing = dao.getById(id) ?: return
        dao.update(existing.copy(latitude = latitude, longitude = longitude, radiusMeters = radiusMeters, aliases = aliases, autoDetectEnabled = autoDetectEnabled, updatedAt = Instant.now()))
    }

    suspend fun deactivate(id: String) = dao.deactivate(id, Instant.now().toEpochMilli())
    suspend fun activate(id: String) = dao.activate(id, Instant.now().toEpochMilli())
    suspend fun countUsages(id: String) = dao.countUsages(id)

    suspend fun delete(id: String): Boolean {
        if (dao.countUsages(id) > 0) return false
        crossRefDao.deleteForPlace(id)
        dao.delete(id)
        return true
    }

    private fun toDomain(e: PlaceEntity) = Place(
        id = e.id,
        name = e.name,
        sortOrder = e.sortOrder,
        isActive = e.isActive,
        latitude = e.latitude,
        longitude = e.longitude,
        radiusMeters = e.radiusMeters,
        aliases = e.aliases,
        autoDetectEnabled = e.autoDetectEnabled
    )
}
