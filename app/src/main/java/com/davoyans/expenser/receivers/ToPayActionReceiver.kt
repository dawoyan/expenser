package com.davoyans.expenser.receivers

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ToPayActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_SNOOZE -> {
                val itemId = intent.getStringExtra(EXTRA_ITEM_ID) ?: return
                val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
                val snoozeHours = intent.getIntExtra(EXTRA_SNOOZE_HOURS, 4)
                // Store snooze expiry in SharedPreferences
                context.getSharedPreferences(PREFS_SNOOZE, Context.MODE_PRIVATE).edit()
                    .putLong(KEY_SNOOZE + itemId, System.currentTimeMillis() + snoozeHours * 60 * 60 * 1000L)
                    .apply()
                // Cancel the notification so it disappears
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(notifId)
            }
        }
    }

    companion object {
        const val ACTION_SNOOZE = "com.davoyans.expenser.ACTION_TOPAY_SNOOZE"
        const val EXTRA_ITEM_ID = "item_id"
        const val EXTRA_NOTIF_ID = "notif_id"
        const val EXTRA_SNOOZE_HOURS = "snooze_hours"
        const val PREFS_SNOOZE = "topay_snooze"
        const val KEY_SNOOZE = "snooze_"

        fun isSnoozed(context: Context, itemId: String): Boolean {
            val until = context.getSharedPreferences(PREFS_SNOOZE, Context.MODE_PRIVATE)
                .getLong(KEY_SNOOZE + itemId, 0L)
            return until > System.currentTimeMillis()
        }

        fun clearSnooze(context: Context, itemId: String) {
            context.getSharedPreferences(PREFS_SNOOZE, Context.MODE_PRIVATE).edit()
                .remove(KEY_SNOOZE + itemId).apply()
        }
    }
}
