package com.davoyans.expenser.workers

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.*
import com.davoyans.expenser.ExpenserApplication
import com.davoyans.expenser.data.importexport.ExpenserBackupZip
import com.davoyans.expenser.data.repository.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

class AutoExportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = applicationContext.getSharedPreferences("expenser_auto_export", Context.MODE_PRIVATE)
        val folderUriStr = prefs.getString("folder_uri", null) ?: return@withContext Result.failure()
        val app = applicationContext as ExpenserApplication
        val c = app.container
        try {
            val path = doExportNow(
                applicationContext, Uri.parse(folderUriStr),
                c.expenseRepo, c.categoryRepo, c.moneySourceRepo,
                c.placeRepo, c.subcategoryRepo, c.toPayRepo, c.autoPayRepo,
                c.currencyRepo, c.exchangeRateRepo
            )
            prefs.edit()
                .putString("last_status", "SUCCESS")
                .putString("last_path", path)
                .putString("last_error", null)
                .putLong("last_at", System.currentTimeMillis())
                .apply()
            Result.success()
        } catch (e: Exception) {
            prefs.edit()
                .putString("last_status", "FAILED")
                .putString("last_error", e.message)
                .putLong("last_at", System.currentTimeMillis())
                .apply()
            Result.failure()
        }
    }

    companion object {
        private const val WORK_NAME = "auto_export"

        fun schedule(context: Context, frequency: String) {
            val interval = when (frequency) {
                "WEEKLY" -> 7L * 24L
                "MONTHLY" -> 30L * 24L
                else -> 24L
            }
            val req = PeriodicWorkRequestBuilder<AutoExportWorker>(interval, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.REPLACE, req
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }

        suspend fun doExportNow(
            context: Context,
            folderUri: Uri,
            expenseRepo: ExpenseRepository,
            categoryRepo: CategoryRepository,
            moneySourceRepo: MoneySourceRepository,
            placeRepo: PlaceRepository,
            subcategoryRepo: SubcategoryRepository,
            toPayRepo: ToPayRepository,
            autoPayRepo: AutoPayRepository,
            currencyRepo: CurrencyRepository,
            exchangeRateRepo: ExchangeRateRepository
        ): String {
            val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm"))
            val zipName = "Expenser_backup_$timestamp.zip"

            val folder = DocumentFile.fromTreeUri(context, folderUri)
                ?: throw Exception("Cannot access folder")
            val zipFile = folder.createFile("application/zip", zipName)
                ?: throw Exception("Cannot create file in folder")
            val bytes = ExpenserBackupZip.export((context.applicationContext as ExpenserApplication).container.db)

            context.contentResolver.openOutputStream(zipFile.uri)?.use { out ->
                out.write(bytes)
            } ?: throw Exception("Cannot write to file")

            return zipName
        }
    }
}
