package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.PlaceAliasDao
import com.davoyans.expenser.data.entity.PlaceAliasEntity
import com.davoyans.expenser.domain.model.PlaceAlias
import java.util.UUID

class PlaceAliasRepository(private val dao: PlaceAliasDao) {

    suspend fun getAll(): List<PlaceAlias> = dao.getAllOnce().map(::toDomain)

    suspend fun getForPlace(placeId: String): List<PlaceAlias> =
        dao.getByPlaceIdOnce(placeId).map(::toDomain)

    suspend fun findByNormalizedKey(key: String): PlaceAlias? =
        dao.findByNormalizedKey(key)?.let(::toDomain)

    suspend fun search(query: String): List<PlaceAlias> =
        dao.searchByText(query.uppercase()).map(::toDomain)

    suspend fun learnAlias(placeId: String, rawText: String, normalizedKey: String, source: String) {
        val now = System.currentTimeMillis()
        val existing = dao.findByNormalizedKey(normalizedKey)
        if (existing != null) {
            dao.incrementUseCount(existing.id, now)
        } else {
            dao.insert(
                PlaceAliasEntity(
                    id = UUID.randomUUID().toString(),
                    placeId = placeId,
                    aliasText = rawText,
                    normalizedAliasKey = normalizedKey,
                    source = source,
                    useCount = 1,
                    lastUsedAt = now,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
    }

    suspend fun reassignAliasesToPlace(fromPlaceId: String, toPlaceId: String) {
        dao.reassignToPlace(fromPlaceId, toPlaceId, System.currentTimeMillis())
    }

    suspend fun countForPlace(placeId: String): Int = dao.countForPlace(placeId)

    private fun toDomain(e: PlaceAliasEntity) = PlaceAlias(
        id = e.id,
        placeId = e.placeId,
        aliasText = e.aliasText,
        normalizedAliasKey = e.normalizedAliasKey,
        source = e.source,
        useCount = e.useCount
    )
}
