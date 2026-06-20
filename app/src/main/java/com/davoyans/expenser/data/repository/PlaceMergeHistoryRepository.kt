package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.PlaceMergeHistoryDao
import com.davoyans.expenser.data.entity.PlaceMergeHistoryEntity
import java.util.UUID

class PlaceMergeHistoryRepository(private val dao: PlaceMergeHistoryDao) {

    suspend fun record(
        fromPlaceId: String,
        toPlaceId: String,
        fromName: String,
        toName: String,
        reason: String,
        affectedExpenses: Int,
        affectedAliases: Int
    ) {
        dao.insert(
            PlaceMergeHistoryEntity(
                id = UUID.randomUUID().toString(),
                fromPlaceId = fromPlaceId,
                toPlaceId = toPlaceId,
                fromName = fromName,
                toName = toName,
                reason = reason,
                affectedExpenseCount = affectedExpenses,
                affectedAliasCount = affectedAliases,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getAll() = dao.getAllOnce()
}
