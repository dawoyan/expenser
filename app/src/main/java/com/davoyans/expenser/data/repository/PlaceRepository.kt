package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.CategoryPlaceCrossRefDao
import com.davoyans.expenser.data.dao.PlaceAliasDao
import com.davoyans.expenser.data.dao.PlaceDao
import com.davoyans.expenser.data.entity.CategoryPlaceCrossRefEntity
import com.davoyans.expenser.data.entity.PlaceAliasEntity
import com.davoyans.expenser.data.entity.PlaceEntity
import com.davoyans.expenser.data.entity.PlaceFactory
import com.davoyans.expenser.domain.model.Place
import com.davoyans.expenser.util.PlaceNameNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.util.UUID

class PlaceRepository(
    private val dao: PlaceDao,
    private val crossRefDao: CategoryPlaceCrossRefDao,
    private val aliasDao: PlaceAliasDao? = null
) {

    fun getActiveCanonical(): Flow<List<Place>> =
        dao.getActiveCanonical().map { it.map(::toDomain) }

    suspend fun getActiveCanonicalOnce(): List<Place> =
        dao.getActiveCanonicalOnce().map(::toDomain)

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
        val entity = PlaceFactory.create(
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
        dao.update(PlaceFactory.rename(existing, name, Instant.now()))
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

    /** Merge fromPlaceId into toPlaceId. Marks fromPlace inactive + sets mergedIntoPlaceId. */
    suspend fun mergeInto(fromPlaceId: String, toPlaceId: String, expenseRepo: ExpenseRepository): Int {
        val from = dao.getById(fromPlaceId) ?: return 0
        val now = Instant.now()

        // Count affected expenses
        val affected = expenseRepo.countByPlace(fromPlaceId)

        // Reassign all expenses from fromPlace to toPlace
        expenseRepo.reassignPlace(fromPlaceId, toPlaceId)

        // Reassign category-place cross-refs
        val refs = crossRefDao.getCategoriesForPlace(fromPlaceId)
        refs.forEach { ref ->
            val exists = crossRefDao.exists(ref.categoryId, toPlaceId)
            if (!exists) crossRefDao.insert(CategoryPlaceCrossRefEntity(ref.categoryId, toPlaceId))
            crossRefDao.delete(ref.categoryId, fromPlaceId)
        }

        // Move aliases to canonical place
        aliasDao?.reassignToPlace(fromPlaceId, toPlaceId, now.toEpochMilli())

        // Create alias from old name
        learnAlias(toPlaceId, from.name, "MERGE")

        // Mark old place inactive + merged
        dao.update(from.copy(isActive = false, mergedIntoPlaceId = toPlaceId, updatedAt = now))

        return affected
    }

    /** Learn/upsert an alias for a place. */
    suspend fun learnAlias(placeId: String, rawText: String, source: String) {
        val ad = aliasDao ?: return
        val norm = PlaceNameNormalizer.normalize(rawText)
        val key = norm.normalizedKey
        if (key.isBlank()) return
        val now = System.currentTimeMillis()
        val existing = ad.findByNormalizedKey(key)
        if (existing != null) {
            ad.incrementUseCount(existing.id, now)
        } else {
            ad.insert(
                PlaceAliasEntity(
                    id = UUID.randomUUID().toString(),
                    placeId = placeId,
                    aliasText = rawText,
                    normalizedAliasKey = key,
                    source = source,
                    useCount = 1,
                    lastUsedAt = now,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
    }

    /** Populate normalizedKey for all existing places that have an empty key. */
    suspend fun backfillNormalizedKeys() {
        repairInvalidNormalizedKeys()
    }

    suspend fun repairInvalidNormalizedKeys(): Int {
        val invalidPlaces = dao.getInvalidNormalizedKeyPlaces()
        if (invalidPlaces.isEmpty()) return 0
        val now = Instant.now()
        invalidPlaces.forEach { place ->
            dao.update(PlaceFactory.repair(place, now))
        }
        return invalidPlaces.size
    }

    suspend fun countInvalidNormalizedKeys(): Int = dao.countInvalidNormalizedKeys()

    private fun toDomain(e: PlaceEntity) = Place(
        id = e.id,
        name = e.name,
        sortOrder = e.sortOrder,
        isActive = e.isActive,
        latitude = e.latitude,
        longitude = e.longitude,
        radiusMeters = e.radiusMeters,
        aliases = e.aliases,
        autoDetectEnabled = e.autoDetectEnabled,
        normalizedKey = e.normalizedKey,
        mergedIntoPlaceId = e.mergedIntoPlaceId
    )
}
