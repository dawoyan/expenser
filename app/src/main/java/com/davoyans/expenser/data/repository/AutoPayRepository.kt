package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.AutoPayDao
import com.davoyans.expenser.data.entity.AutoPayEntity
import com.davoyans.expenser.data.entity.AutoPayOccurrenceEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant

class AutoPayRepository(private val dao: AutoPayDao) {

    fun getActive(): Flow<List<AutoPayEntity>> = dao.getActive()
    fun getAll(): Flow<List<AutoPayEntity>> = dao.getAll()
    suspend fun getById(id: String): AutoPayEntity? = dao.getById(id)
    suspend fun getActiveNotPausedOnce(): List<AutoPayEntity> = dao.getActiveNotPausedOnce()
    suspend fun getAllOnce(): List<AutoPayEntity> = dao.getAllOnce()

    suspend fun insert(entity: AutoPayEntity) = dao.insert(entity)
    suspend fun update(entity: AutoPayEntity) = dao.update(entity)

    suspend fun deactivate(id: String) = dao.deactivate(id, Instant.now().toEpochMilli())
    suspend fun setPaused(id: String, paused: Boolean) = dao.setPaused(id, paused, Instant.now().toEpochMilli())
    suspend fun updateNextDue(id: String, nextDate: String) = dao.updateNextDue(id, nextDate, Instant.now().toEpochMilli())

    // Occurrences
    fun getOccurrences(autoPayId: String): Flow<List<AutoPayOccurrenceEntity>> = dao.getOccurrences(autoPayId)

    suspend fun tryInsertOccurrence(entity: AutoPayOccurrenceEntity): Boolean {
        return dao.insertOccurrence(entity) != -1L
    }

    suspend fun getOccurrence(autoPayId: String, dueDate: String): AutoPayOccurrenceEntity? =
        dao.getOccurrence(autoPayId, dueDate)
}
