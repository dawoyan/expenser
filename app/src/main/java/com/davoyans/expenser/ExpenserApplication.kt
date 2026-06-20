package com.davoyans.expenser

import android.app.Application
import android.content.Context
import com.davoyans.expenser.data.repository.LogRepository
import com.davoyans.expenser.di.AppContainer
import com.davoyans.expenser.notifications.NotificationChannels
import com.davoyans.expenser.workers.AutoPayWorker
import com.davoyans.expenser.workers.BankImportReminderWorker
import com.davoyans.expenser.workers.ExchangeRateRefreshWorker
import com.davoyans.expenser.workers.ToPayReminderWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale
import android.util.Log

class ExpenserApplication : Application() {
    lateinit var container: AppContainer

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        val prefs = getSharedPreferences("expenser_settings", Context.MODE_PRIVATE)
        LogRepository.currentMinLevel = prefs.getString("log_level", "ERROR") ?: "ERROR"
        NotificationChannels.createAll(this)
        try { ToPayReminderWorker.schedule(this) } catch (_: Exception) {}
        try { ExchangeRateRefreshWorker.schedule(this) } catch (_: Exception) {}
        try { AutoPayWorker.schedule(this) } catch (_: Exception) {}
        try { AutoPayWorker.runNow(this) } catch (_: Exception) {}
        try { BankImportReminderWorker.schedule(this) } catch (_: Exception) {}
        try { BankImportReminderWorker.runNow(this) } catch (_: Exception) {}
        CoroutineScope(Dispatchers.IO).launch {
            try { container.launcherShortcutUpdater.update() } catch (_: Exception) {}
            try {
                container.placeRepo.repairInvalidNormalizedKeys()
                val invalidCount = container.placeRepo.countInvalidNormalizedKeys()
                if (BuildConfig.DEBUG) {
                    check(invalidCount == 0) { "places.normalizedKey repair failed: $invalidCount invalid rows remain" }
                } else if (invalidCount > 0) {
                    Log.e("ExpenserApplication", "places.normalizedKey invalid rows remain: $invalidCount")
                }
            } catch (e: Exception) {
                Log.e("ExpenserApplication", "places.normalizedKey repair failed", e)
            }
            if (!prefs.getBoolean("locale_currency_set", false)) {
                try {
                    setLocaleCurrency(prefs)
                } catch (_: Exception) {}
            }
        }
    }

    private suspend fun setLocaleCurrency(prefs: android.content.SharedPreferences) {
        val country = Locale.getDefault().country.uppercase()
        val currencyCode = when (country) {
            "AM" -> "AMD"
            "GE" -> "GEL"
            "RU" -> "RUB"
            "US" -> "USD"
            "DE", "FR", "IT", "ES", "PT", "NL", "BE", "AT", "FI", "GR",
            "IE", "LU", "SK", "SI", "EE", "LV", "LT", "MT", "CY" -> "EUR"
            else -> null
        }
        if (currencyCode != null) {
            container.currencyRepo.setDefault(currencyCode)
        }
        prefs.edit().putBoolean("locale_currency_set", true).apply()
    }
}
