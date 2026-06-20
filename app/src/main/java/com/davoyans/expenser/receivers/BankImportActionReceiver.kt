package com.davoyans.expenser.receivers

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.davoyans.expenser.ExpenserApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BankImportActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_DONE = "com.davoyans.expenser.ACTION_BANK_IMPORT_DONE"
        const val ACTION_SKIP = "com.davoyans.expenser.ACTION_BANK_IMPORT_SKIP"
        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_NOTIF_ID = "notif_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)
        if (reminderId < 0) return

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (notifId >= 0) nm.cancel(notifId)

        val app = context.applicationContext as ExpenserApplication
        CoroutineScope(Dispatchers.IO).launch {
            when (intent.action) {
                ACTION_DONE -> app.container.bankImportReminderRepo.markDoneByUser(reminderId)
                ACTION_SKIP -> app.container.bankImportReminderRepo.markSkipped(reminderId)
            }
        }
    }
}
