package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.ReviewItemDao
import com.davoyans.expenser.data.entity.ReviewItemEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class ReviewItemRepository(private val dao: ReviewItemDao) {

    fun getOpen(): Flow<List<ReviewItemEntity>> = dao.getOpen()
    fun getOpenCount(): Flow<Int> = dao.getOpenCount()
    fun getAll(): Flow<List<ReviewItemEntity>> = dao.getAll()

    suspend fun add(
        type: String,
        title: String,
        message: String,
        severity: String = "WARNING",
        relatedExpenseId: String? = null,
        relatedImportBatchId: Long? = null
    ) = dao.insert(ReviewItemEntity(
        id = UUID.randomUUID().toString(),
        type = type,
        status = "OPEN",
        relatedExpenseId = relatedExpenseId,
        relatedImportBatchId = relatedImportBatchId,
        title = title,
        message = message,
        severity = severity,
        createdAt = System.currentTimeMillis()
    ))

    suspend fun resolve(id: String) = dao.resolve(id, System.currentTimeMillis())
    suspend fun dismiss(id: String) = dao.dismiss(id, System.currentTimeMillis())
    suspend fun delete(id: String) = dao.delete(id)
}
