package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.NotificationImportRuleDao
import com.davoyans.expenser.data.entity.NotificationImportRuleEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.util.UUID

class NotificationImportRuleRepository(private val dao: NotificationImportRuleDao) {
    fun getAll(): Flow<List<NotificationImportRuleEntity>> = dao.getAll()

    suspend fun add(
        name: String,
        packageName: String,
        amountPattern: String,
        currencyHint: String? = null,
        defaultCategoryId: String? = null,
        defaultMoneySourceId: String? = null
    ) {
        val now = Instant.now().toEpochMilli()
        dao.insert(NotificationImportRuleEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            packageName = packageName,
            amountPattern = amountPattern,
            currencyHint = currencyHint,
            defaultCategoryId = defaultCategoryId,
            defaultMoneySourceId = defaultMoneySourceId,
            isEnabled = true,
            createdAt = now,
            updatedAt = now
        ))
    }

    suspend fun update(entity: NotificationImportRuleEntity) =
        dao.update(entity.copy(updatedAt = Instant.now().toEpochMilli()))

    suspend fun toggleEnabled(entity: NotificationImportRuleEntity) =
        dao.update(entity.copy(isEnabled = !entity.isEnabled, updatedAt = Instant.now().toEpochMilli()))

    suspend fun delete(id: String) = dao.delete(id)
}
