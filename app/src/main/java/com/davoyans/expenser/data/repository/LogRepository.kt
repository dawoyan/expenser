package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.AppLogDao
import com.davoyans.expenser.data.entity.AppLogEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.util.UUID

class LogRepository(private val dao: AppLogDao) {

    companion object {
        val LEVELS = listOf("ERROR", "WARN", "INFO", "DEBUG", "VERBOSE")
        private val levelOrder = mapOf("ERROR" to 0, "WARN" to 1, "INFO" to 2, "DEBUG" to 3, "VERBOSE" to 4)
        var currentMinLevel: String = "ERROR"

        fun shouldLog(level: String): Boolean {
            val v = levelOrder[level] ?: return false
            val min = levelOrder[currentMinLevel] ?: 0
            return v <= min
        }
    }

    fun getRecent(limit: Int = 200): Flow<List<AppLogEntity>> = dao.getRecent(limit)
    suspend fun getRecentOnce(limit: Int = 500): List<AppLogEntity> = dao.getRecentOnce(limit)

    suspend fun log(level: String, tag: String, message: String, details: String? = null) {
        if (!shouldLog(level)) return
        dao.insert(AppLogEntity(UUID.randomUUID().toString(), level, tag, message, details, Instant.now()))
    }

    // Always stored regardless of current level (fatal errors, export failures, DB errors)
    suspend fun alwaysLog(level: String, tag: String, message: String, details: String? = null) {
        dao.insert(AppLogEntity(UUID.randomUUID().toString(), level, tag, message, details, Instant.now()))
    }

    suspend fun info(tag: String, message: String, details: String? = null) = log("INFO", tag, message, details)
    suspend fun warn(tag: String, message: String, details: String? = null) = log("WARN", tag, message, details)
    suspend fun error(tag: String, message: String, details: String? = null) = log("ERROR", tag, message, details)
    suspend fun debug(tag: String, message: String, details: String? = null) = log("DEBUG", tag, message, details)
    suspend fun verbose(tag: String, message: String, details: String? = null) = log("VERBOSE", tag, message, details)

    suspend fun clearAll() = dao.clearAll()
    suspend fun clearOlderThan(before: Instant) = dao.deleteOlderThan(before.toEpochMilli())
}
