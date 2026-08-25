package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.PlaceUsageDao
import com.davoyans.expenser.data.entity.PlaceUsageEntity
import java.util.UUID

class PlaceUsageRepository(private val dao: PlaceUsageDao) {

    suspend fun getForSubcategory(subcategoryId: String, limit: Int = 5): List<Pair<String, Int>> =
        dao.getBySubcategory(subcategoryId, limit).map { it.placeId to it.useCount }

    suspend fun getForCategory(categoryId: String, limit: Int = 5): List<Pair<String, Int>> =
        dao.getByCategory(categoryId, limit).map { it.placeId to it.useCount }

    suspend fun getGlobal(limit: Int = 5): List<Pair<String, Int>> =
        dao.getGlobal(limit).map { it.placeId to it.useCount }

    /** Most-used category/subcategory previously chosen for this place, if any. */
    suspend fun getBest(placeId: String): Pair<String, String?>? =
        dao.getTopForPlace(placeId)?.let { it.categoryId to it.subcategoryId }

    suspend fun recordUsage(placeId: String, categoryId: String, subcategoryId: String?) {
        val now = System.currentTimeMillis()
        val existing = if (subcategoryId != null)
            dao.findWithSubcat(placeId, categoryId, subcategoryId)
        else
            dao.findWithoutSubcat(placeId, categoryId)

        if (existing == null) {
            dao.insert(
                PlaceUsageEntity(
                    id = UUID.randomUUID().toString(),
                    placeId = placeId,
                    categoryId = categoryId,
                    subcategoryId = subcategoryId,
                    useCount = 1,
                    lastUsedAt = now,
                    createdAt = now,
                    updatedAt = now
                )
            )
        } else {
            if (subcategoryId != null)
                dao.incrementWithSubcat(placeId, categoryId, subcategoryId, now)
            else
                dao.incrementWithoutSubcat(placeId, categoryId, now)
        }
    }
}
