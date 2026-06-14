package com.davoyans.expenser

import android.app.Application
import com.davoyans.expenser.di.AppContainer
import com.davoyans.expenser.notifications.NotificationChannels
import com.davoyans.expenser.workers.AutoPayWorker
import com.davoyans.expenser.workers.ExchangeRateRefreshWorker
import com.davoyans.expenser.workers.ToPayReminderWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ExpenserApplication : Application() {
    lateinit var container: AppContainer

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotificationChannels.createAll(this)
        try { ToPayReminderWorker.schedule(this) } catch (_: Exception) {}
        try { ExchangeRateRefreshWorker.schedule(this) } catch (_: Exception) {}
        try { AutoPayWorker.schedule(this) } catch (_: Exception) {}
        try { AutoPayWorker.runNow(this) } catch (_: Exception) {}
        CoroutineScope(Dispatchers.IO).launch {
            try { container.launcherShortcutUpdater.update() } catch (_: Exception) {}
        }
    }
}
