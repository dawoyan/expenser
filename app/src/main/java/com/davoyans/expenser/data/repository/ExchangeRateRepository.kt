package com.davoyans.expenser.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.davoyans.expenser.data.dao.ExchangeRateDao
import com.davoyans.expenser.data.entity.ExchangeRateEntity
import kotlinx.coroutines.flow.Flow

class ExchangeRateRepository(
    private val dao: ExchangeRateDao,
    private val prefs: SharedPreferences
) {
    companion object {
        const val PREF_PROVIDER = "exchange_rate_provider"
        const val PREF_LAST_REFRESH = "exchange_rate_last_refresh"
        const val PREF_LAST_ERROR = "exchange_rate_last_error"
        const val PROVIDER_NONE = "NONE"
        const val PROVIDER_FRANKFURTER = "FRANKFURTER"
        const val PROVIDER_ARM_CBA = "ARM_CBA"
        const val PROVIDER_MANUAL = "MANUAL"
    }

    fun getAll(): Flow<List<ExchangeRateEntity>> = dao.getAll()
    suspend fun getAllOnce(): List<ExchangeRateEntity> = dao.getAllOnce()

    suspend fun getRate(base: String, quote: String): ExchangeRateEntity? {
        val direct = dao.getRate(base, quote)
        if (direct != null) return direct
        val reverse = dao.getRate(quote, base)
        if (reverse != null && reverse.rate != 0.0) {
            return reverse.copy(
                baseCurrencyCode = base,
                quoteCurrencyCode = quote,
                rate = 1.0 / reverse.rate,
                previousRate = reverse.previousRate?.let { if (it != 0.0) 1.0 / it else null }
            )
        }
        return null
    }

    suspend fun upsertAutoRate(base: String, quote: String, rate: Double, provider: String, rateDate: String?) {
        val now = System.currentTimeMillis()
        val existing = dao.getRate(base, quote)
        if (existing != null && existing.isManual) return
        if (existing != null) {
            dao.update(existing.copy(previousRate = existing.rate, rate = rate, provider = provider, rateDate = rateDate, fetchedAt = now, updatedAt = now))
        } else {
            dao.insert(ExchangeRateEntity(baseCurrencyCode = base, quoteCurrencyCode = quote, rate = rate, previousRate = null, provider = provider, rateDate = rateDate, fetchedAt = now, isManual = false, createdAt = now, updatedAt = now))
        }
    }

    suspend fun upsertManualRate(base: String, quote: String, rate: Double) {
        val now = System.currentTimeMillis()
        val existing = dao.getRate(base, quote)
        if (existing != null) {
            dao.update(existing.copy(previousRate = existing.rate, rate = rate, provider = PROVIDER_MANUAL, isManual = true, updatedAt = now))
        } else {
            dao.insert(ExchangeRateEntity(baseCurrencyCode = base, quoteCurrencyCode = quote, rate = rate, previousRate = null, provider = PROVIDER_MANUAL, rateDate = null, fetchedAt = now, isManual = true, createdAt = now, updatedAt = now))
        }
    }

    suspend fun delete(id: Long) = dao.delete(id)

    fun getProvider(): String = prefs.getString(PREF_PROVIDER, PROVIDER_ARM_CBA) ?: PROVIDER_ARM_CBA
    fun setProvider(provider: String) = prefs.edit().putString(PREF_PROVIDER, provider).apply()

    fun getLastRefreshAt(): Long = prefs.getLong(PREF_LAST_REFRESH, 0L)
    fun setLastRefreshAt(ms: Long) = prefs.edit().putLong(PREF_LAST_REFRESH, ms).apply()

    fun getLastError(): String? = prefs.getString(PREF_LAST_ERROR, null)
    fun setLastError(error: String?) = prefs.edit().putString(PREF_LAST_ERROR, error).apply()
}
