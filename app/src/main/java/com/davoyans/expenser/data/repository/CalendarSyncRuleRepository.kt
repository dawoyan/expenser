package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.CalendarSyncRuleDao
import com.davoyans.expenser.data.entity.CalendarSyncRuleEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.util.UUID

class CalendarSyncRuleRepository(private val dao: CalendarSyncRuleDao) {
    fun getAll(): Flow<List<CalendarSyncRuleEntity>> = dao.getAll()

    suspend fun add(
        name: String,
        categoryId: String? = null,
        minAmountAmd: Long? = null,
        targetCalendarName: String? = null,
        titleFormat: String = "{category}: {amount} {currency}"
    ) {
        val now = Instant.now().toEpochMilli()
        dao.insert(CalendarSyncRuleEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            isEnabled = true,
            categoryId = categoryId,
            minAmountAmd = minAmountAmd,
            targetCalendarName = targetCalendarName,
            titleFormat = titleFormat,
            createdAt = now,
            updatedAt = now
        ))
    }

    suspend fun update(entity: CalendarSyncRuleEntity) =
        dao.update(entity.copy(updatedAt = Instant.now().toEpochMilli()))

    suspend fun toggleEnabled(entity: CalendarSyncRuleEntity) =
        dao.update(entity.copy(isEnabled = !entity.isEnabled, updatedAt = Instant.now().toEpochMilli()))

    suspend fun delete(id: String) = dao.delete(id)
}
