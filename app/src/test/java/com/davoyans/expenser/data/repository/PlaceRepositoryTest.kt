package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.CategoryPlaceCrossRefDao
import com.davoyans.expenser.data.dao.PlaceDao
import com.davoyans.expenser.data.entity.CategoryPlaceCrossRefEntity
import com.davoyans.expenser.data.entity.PlaceEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PlaceRepositoryTest {

    @Test
    fun add_uses_normalized_key_and_trimmed_name() = runBlocking {
        val dao = FakePlaceDao()
        val repo = PlaceRepository(dao, FakeCategoryPlaceCrossRefDao())

        val place = repo.add(categoryId = "cat-1", name = "  SAS Supermarket  ")

        assertEquals("SAS Supermarket", place.name)
        assertEquals("SASSUPERMARKET", place.normalizedKey)
        assertNotNull(dao.inserted[place.id])
    }

    @Test
    fun update_recomputes_normalized_key() = runBlocking {
        val dao = FakePlaceDao()
        val repo = PlaceRepository(dao, FakeCategoryPlaceCrossRefDao())
        val original = seedPlace(id = "place-1", name = "Old Name", normalizedKey = "OLDNAME")
        dao.insert(original)

        repo.update("place-1", "  New Place Name ")

        val updated = dao.getById("place-1")
        requireNotNull(updated)
        assertEquals("New Place Name", updated.name)
        assertEquals("NEWPLACENAME", updated.normalizedKey)
    }

    @Test
    fun repair_invalid_normalized_keys_backfills_legacy_rows() = runBlocking {
        val dao = FakePlaceDao()
        val repo = PlaceRepository(dao, FakeCategoryPlaceCrossRefDao())
        dao.insert(seedPlace(id = "place-1", name = " Legacy Place ", normalizedKey = ""))
        dao.insert(seedPlace(id = "place-2", name = "Valid Place", normalizedKey = "VALIDPLACE"))

        val repaired = repo.repairInvalidNormalizedKeys()

        assertEquals(1, repaired)
        assertEquals(0, repo.countInvalidNormalizedKeys())
        assertEquals("Legacy Place", dao.getById("place-1")?.name)
        assertEquals("LEGACYPLACE", dao.getById("place-1")?.normalizedKey)
        assertEquals("VALIDPLACE", dao.getById("place-2")?.normalizedKey)
    }

    @Test
    fun repair_invalid_normalized_keys_handles_blank_legacy_names() = runBlocking {
        val dao = FakePlaceDao()
        val repo = PlaceRepository(dao, FakeCategoryPlaceCrossRefDao())
        dao.insert(seedPlace(id = "legacy-id-123", name = "   ", normalizedKey = ""))

        repo.repairInvalidNormalizedKeys()

        val repaired = dao.getById("legacy-id-123")
        requireNotNull(repaired)
        assertTrue(repaired.normalizedKey.isNotBlank())
    }

    private fun seedPlace(id: String, name: String, normalizedKey: String): PlaceEntity =
        PlaceEntity(
            id = id,
            name = name,
            sortOrder = 1,
            isActive = true,
            latitude = null,
            longitude = null,
            radiusMeters = 150,
            aliases = null,
            autoDetectEnabled = true,
            createdAt = Instant.now(),
            updatedAt = Instant.now(),
            normalizedKey = normalizedKey,
            mergedIntoPlaceId = null
        )
}

private class FakePlaceDao : PlaceDao {
    val inserted = linkedMapOf<String, PlaceEntity>()

    override fun getByCategory(categoryId: String): Flow<List<PlaceEntity>> = flowOf(emptyList())

    override fun getAllByCategory(categoryId: String): Flow<List<PlaceEntity>> = flowOf(emptyList())

    override suspend fun getActiveByCategoryOnce(categoryId: String): List<PlaceEntity> =
        inserted.values.filter { it.isActive }

    override fun getAllActive(): Flow<List<PlaceEntity>> = flowOf(inserted.values.filter { it.isActive })

    override suspend fun getAllActiveOnce(): List<PlaceEntity> = inserted.values.filter { it.isActive }

    override fun getActiveCanonical(): Flow<List<PlaceEntity>> =
        flowOf(inserted.values.filter { it.isActive && it.mergedIntoPlaceId == null })

    override suspend fun getActiveCanonicalOnce(): List<PlaceEntity> =
        inserted.values.filter { it.isActive && it.mergedIntoPlaceId == null }

    override suspend fun getAllOnce(): List<PlaceEntity> = inserted.values.toList()

    override suspend fun getById(id: String): PlaceEntity? = inserted[id]

    override suspend fun findByNormalizedKey(key: String): PlaceEntity? =
        inserted.values.firstOrNull { it.normalizedKey == key && it.isActive && it.mergedIntoPlaceId == null }

    override suspend fun searchByName(query: String): List<PlaceEntity> =
        inserted.values.filter { it.name.contains(query, ignoreCase = true) }

    override suspend fun updateNormalizedKey(id: String, key: String, now: Long) {
        val existing = inserted[id] ?: return
        inserted[id] = existing.copy(normalizedKey = key, updatedAt = Instant.ofEpochMilli(now))
    }

    override suspend fun countInvalidNormalizedKeys(): Int =
        inserted.values.count { it.normalizedKey.isBlank() }

    override suspend fun getInvalidNormalizedKeyPlaces(): List<PlaceEntity> =
        inserted.values.filter { it.normalizedKey.isBlank() }

    override suspend fun insert(entity: PlaceEntity) {
        inserted[entity.id] = entity
    }

    override suspend fun update(entity: PlaceEntity) {
        inserted[entity.id] = entity
    }

    override suspend fun deactivate(id: String, now: Long) {
        val existing = inserted[id] ?: return
        inserted[id] = existing.copy(isActive = false, updatedAt = Instant.ofEpochMilli(now))
    }

    override suspend fun activate(id: String, now: Long) {
        val existing = inserted[id] ?: return
        inserted[id] = existing.copy(isActive = true, updatedAt = Instant.ofEpochMilli(now))
    }

    override suspend fun countUsages(id: String): Int = 0

    override suspend fun delete(id: String) {
        inserted.remove(id)
    }
}

private class FakeCategoryPlaceCrossRefDao : CategoryPlaceCrossRefDao {
    private val refs = mutableListOf<CategoryPlaceCrossRefEntity>()

    override fun getForCategory(categoryId: String): Flow<List<CategoryPlaceCrossRefEntity>> =
        flowOf(refs.filter { it.categoryId == categoryId })

    override suspend fun getCategoriesForPlace(placeId: String): List<CategoryPlaceCrossRefEntity> =
        refs.filter { it.placeId == placeId }

    override suspend fun getAllOnce(): List<CategoryPlaceCrossRefEntity> = refs.toList()

    override suspend fun insert(ref: CategoryPlaceCrossRefEntity) {
        if (refs.none { it.categoryId == ref.categoryId && it.placeId == ref.placeId }) {
            refs += ref
        }
    }

    override suspend fun delete(categoryId: String, placeId: String) {
        refs.removeAll { it.categoryId == categoryId && it.placeId == placeId }
    }

    override suspend fun deleteForPlace(placeId: String) {
        refs.removeAll { it.placeId == placeId }
    }

    override suspend fun exists(categoryId: String, placeId: String): Boolean =
        refs.any { it.categoryId == categoryId && it.placeId == placeId }
}
