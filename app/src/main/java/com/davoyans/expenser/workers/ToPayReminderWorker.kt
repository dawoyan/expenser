package com.davoyans.expenser.workers

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.davoyans.expenser.ExpenserApplication
import com.davoyans.expenser.MainActivity
import com.davoyans.expenser.domain.model.ToPayStatus
import com.davoyans.expenser.notifications.NotificationChannels
import com.davoyans.expenser.receivers.ToPayActionReceiver
import com.davoyans.expenser.util.MoneyFormatter
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class ToPayReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as ExpenserApplication
        val repo = app.container.toPayRepo

        repo.refreshStatuses()

        val allActive = repo.getPendingAndOverdue().first()
        val today = LocalDate.now()
        val overdue = allActive.filter { it.status == ToPayStatus.OVERDUE }
        val dueToday = allActive.filter { it.status == ToPayStatus.DUE_TODAY || it.dueDate == today }

        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        dueToday.forEachIndexed { i, item ->
            if (ToPayActionReceiver.isSnoozed(applicationContext, item.id)) return@forEachIndexed

            val notifId = ("due_today_${item.id}").hashCode()
            val openIntent = openAppIntent(i)
            val snoozeIntent = snoozeIntent(item.id, notifId, 4)
            val doneIntent = openAppForDoneIntent(i + 500, item.id)

            val notif = NotificationCompat.Builder(applicationContext, NotificationChannels.CHANNEL_TO_PAY)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Due Today: ${item.title}")
                .setContentText(MoneyFormatter.formatRaw(item.amountMinor, item.currency.code))
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .addAction(android.R.drawable.ic_input_get, "Done/Paid", doneIntent)
                .addAction(android.R.drawable.ic_lock_idle_alarm, "Snooze 4h", snoozeIntent)
                .build()
            nm.notify(notifId, notif)
        }

        overdue.forEachIndexed { i, item ->
            if (ToPayActionReceiver.isSnoozed(applicationContext, item.id)) return@forEachIndexed

            val notifId = ("overdue_${item.id}").hashCode()
            val openIntent = openAppIntent(1000 + i)
            val snoozeIntent = snoozeIntent(item.id, notifId, 4)
            val doneIntent = openAppForDoneIntent(1500 + i, item.id)

            val notif = NotificationCompat.Builder(applicationContext, NotificationChannels.CHANNEL_TO_PAY)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Overdue: ${item.title}")
                .setContentText("${MoneyFormatter.formatRaw(item.amountMinor, item.currency.code)} — was due ${item.dueDate}")
                .setAutoCancel(false)
                .setOngoing(true)
                .setContentIntent(openIntent)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .addAction(android.R.drawable.ic_input_get, "Done/Paid", doneIntent)
                .addAction(android.R.drawable.ic_lock_idle_alarm, "Snooze 4h", snoozeIntent)
                .build()
            nm.notify(notifId, notif)
        }

        return Result.success()
    }

    private fun openAppIntent(requestCode: Int): PendingIntent {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("navigate_to", "topay")
        }
        return PendingIntent.getActivity(applicationContext, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun openAppForDoneIntent(requestCode: Int, itemId: String): PendingIntent {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("navigate_to", "topay")
            putExtra("mark_paid_id", itemId)
        }
        return PendingIntent.getActivity(applicationContext, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun snoozeIntent(itemId: String, notifId: Int, hours: Int): PendingIntent {
        val intent = Intent(applicationContext, ToPayActionReceiver::class.java).apply {
            action = ToPayActionReceiver.ACTION_SNOOZE
            putExtra(ToPayActionReceiver.EXTRA_ITEM_ID, itemId)
            putExtra(ToPayActionReceiver.EXTRA_NOTIF_ID, notifId)
            putExtra(ToPayActionReceiver.EXTRA_SNOOZE_HOURS, hours)
        }
        return PendingIntent.getBroadcast(applicationContext, notifId, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        private const val WORK_NAME = "to_pay_reminder"

        fun schedule(context: Context) {
            // Run every 2 hours; first run at 9am if possible
            val req = PeriodicWorkRequestBuilder<ToPayReminderWorker>(2, TimeUnit.HOURS)
                .setInitialDelay(computeInitialDelayMinutes(), TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        private fun computeInitialDelayMinutes(): Long {
            val now = java.time.LocalTime.now()
            val targetHour = 9
            val minutesUntilTarget = if (now.hour < targetHour) {
                ((targetHour - now.hour) * 60 - now.minute).toLong()
            } else {
                ((24 - now.hour + targetHour) * 60 - now.minute).toLong()
            }
            // Cap at 120 minutes (2h) so we don't wait more than one cycle
            return minutesUntilTarget.coerceAtMost(120L)
        }
    }
}
