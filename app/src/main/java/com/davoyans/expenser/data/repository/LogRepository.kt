package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.AppLogDao
import com.davoyans.expenser.data.entity.AppLogEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.util.UUID

class LogRepository(private val dao: AppLogDao) {

    fun getRecent(limit: Int = 200): Flow<List<AppLogEntity>> = dao.getRecent(limit)

    suspend fun getRecentOnce(limit: Int = 500): List<AppLogEntity> = dao.getRecentOnce(limit)

    suspend fun log(level: String, tag: String, message: String, details: String? = null) {
        dao.insert(AppLogEntity(UUID.randomUUID().toString(), level, tag, message, details, Instant.now()))
    }

    suspend fun info(tag: String, message: String, details: String? = null) = log("INFO", tag, message, details)
    suspend fun error(tag: String, message: String, details: String? = null) = log("ERROR", tag, message, details)
    suspend fun debug(tag: String, message: String, details: String? = null) = log("DEBUG", tag, message, details)

    suspend fun clearAll() = dao.clearAll()
    suspend fun clearOlderThan(before: Instant) = dao.deleteOlderThan(before.toEpochMilli())
}
