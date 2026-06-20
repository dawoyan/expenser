package com.davoyans.expenser.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

object NotificationChannels {
    const val CHANNEL_TO_PAY = "expenser_to_pay"
    const val CHANNEL_SYSTEM = "expenser_system"
    const val CHANNEL_BANK_IMPORT = "expenser_bank_import"

    fun createAll(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannels(listOf(
            NotificationChannel(CHANNEL_TO_PAY, "Payment Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Reminders for upcoming and overdue payments"
            },
            NotificationChannel(CHANNEL_SYSTEM, "System", NotificationManager.IMPORTANCE_LOW).apply {
                description = "System and debug messages"
            },
            NotificationChannel(CHANNEL_BANK_IMPORT, "Bank Import Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Monthly reminders to import bank CSV statements"
            }
        ))
    }
}
