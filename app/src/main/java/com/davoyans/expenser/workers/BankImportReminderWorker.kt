package com.davoyans.expenser.workers

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.davoyans.expenser.ExpenserApplication
import com.davoyans.expenser.MainActivity
import com.davoyans.expenser.notifications.NotificationChannels
import com.davoyans.expenser.receivers.BankImportActionReceiver
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class BankImportReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val today = LocalDate.now()
        val dayOfMonth = today.dayOfMonth
        if (dayOfMonth > 3) return Result.success()

        val app = applicationContext as ExpenserApplication
        val reminderRepo = app.container.bankImportReminderRepo

        val targetYm = YearMonth.from(today).minusMonths(1)
        val targetYmStr = "${targetYm.year}-${targetYm.monthValue.toString().padStart(2, '0')}"
        val targetMonthLabel = targetYm.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)

        reminderRepo.ensureRemindersForMonth(targetYmStr)

        val pending = reminderRepo.getPendingOnce()
            .filter { it.targetYearMonth == targetYmStr }

        if (pending.isEmpty()) return Result.success()

        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val sources = app.container.moneySourceRepo.getAllOnce().associateBy { it.id }

        pending.forEachIndexed { idx, reminder ->
            val src = sources[reminder.moneySourceId] ?: return@forEachIndexed
            val notifId = ("bank_import_${reminder.id}").hashCode()

            val openIntent = PendingIntent.getActivity(
                applicationContext, notifId,
                Intent(applicationContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra("open_bank_import", true)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val doneIntent = PendingIntent.getBroadcast(
                applicationContext, notifId + 1,
                Intent(applicationContext, BankImportActionReceiver::class.java).apply {
                    action = BankImportActionReceiver.ACTION_DONE
                    putExtra(BankImportActionReceiver.EXTRA_REMINDER_ID, reminder.id)
                    putExtra(BankImportActionReceiver.EXTRA_NOTIF_ID, notifId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val skipIntent = PendingIntent.getBroadcast(
                applicationContext, notifId + 2,
                Intent(applicationContext, BankImportActionReceiver::class.java).apply {
                    action = BankImportActionReceiver.ACTION_SKIP
                    putExtra(BankImportActionReceiver.EXTRA_REMINDER_ID, reminder.id)
                    putExtra(BankImportActionReceiver.EXTRA_NOTIF_ID, notifId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notif = NotificationCompat.Builder(applicationContext, NotificationChannels.CHANNEL_BANK_IMPORT)
                .setSmallIcon(android.R.drawable.ic_menu_upload)
                .setContentTitle("Import $targetMonthLabel bank statement")
                .setContentText("Export CSV from bank app for ${src.name} and import it into Expenser.")
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .addAction(android.R.drawable.ic_menu_upload, "Import", openIntent)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Skip", skipIntent)
                .addAction(android.R.drawable.checkbox_on_background, "Done", doneIntent)
                .build()

            nm.notify(notifId, notif)
        }

        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "bank_import_reminder"

        fun schedule(context: Context) {
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()

            // Schedule to run at 9am on days 1, 2, 3 of next month
            val nextMonth = YearMonth.from(today).plusMonths(1)
            val triggerDay1 = nextMonth.atDay(1).atTime(9, 0).atZone(zone).toInstant()
            val delayMs = triggerDay1.toEpochMilli() - System.currentTimeMillis()
            val delay = if (delayMs > 0) delayMs else 0L

            val request = PeriodicWorkRequestBuilder<BankImportReminderWorker>(30, TimeUnit.DAYS)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().build())
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<BankImportReminderWorker>().build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
