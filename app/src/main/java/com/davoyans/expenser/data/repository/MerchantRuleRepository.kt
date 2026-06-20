package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.MerchantRuleDao
import com.davoyans.expenser.data.entity.MerchantRuleEntity
import java.util.UUID

class MerchantRuleRepository(private val dao: MerchantRuleDao) {

    suspend fun findRule(merchantText: String): MerchantRuleEntity? {
        val key = normalizeKey(merchantText)
        return dao.findByKey(key)
    }

    suspend fun saveRule(
        merchantText: String,
        displayName: String,
        categoryId: String?,
        placeId: String? = null,
        subcategoryId: String? = null,
        moneySourceId: String? = null,
        confidence: Int = 70,
        createdFrom: String = "IMPORT"
    ) {
        val key = normalizeKey(merchantText)
        val existing = dao.findByKey(key)
        val now = System.currentTimeMillis()
        if (existing != null) {
            dao.upsert(existing.copy(
                categoryId = categoryId ?: existing.categoryId,
                placeId = placeId ?: existing.placeId,
                subcategoryId = subcategoryId ?: existing.subcategoryId,
                confidence = maxOf(existing.confidence, confidence),
                useCount = existing.useCount + 1,
                lastUsedAt = now,
                updatedAt = now
            ))
        } else {
            dao.upsert(MerchantRuleEntity(
                id = UUID.randomUUID().toString(),
                normalizedMerchantKey = key,
                displayName = displayName,
                categoryId = categoryId,
                placeId = placeId,
                subcategoryId = subcategoryId,
                moneySourceId = moneySourceId,
                confidence = confidence,
                useCount = 1,
                lastUsedAt = now,
                createdFrom = createdFrom,
                isActive = true,
                createdAt = now,
                updatedAt = now
            ))
        }
    }

    suspend fun getAllActive(): List<MerchantRuleEntity> = dao.getAllActive()

    fun normalizeKey(text: String): String = text.lowercase()
        .replace(Regex("[^a-z0-9\\u0400-\\u04ff\\u0531-\\u0587\\s]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
}
