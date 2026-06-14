package com.davoyans.expenser.workers

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.*
import com.davoyans.expenser.ExpenserApplication
import com.davoyans.expenser.data.repository.*
import com.davoyans.expenser.util.MoneyFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.PrintWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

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

            val cats = categoryRepo.getAllOnce().associateBy { it.id }
            val sources = moneySourceRepo.getAllOnce().associateBy { it.id }
            val places = placeRepo.getAllOnce().associateBy { it.id }
            val subcats = subcategoryRepo.getAllOnce().associateBy { it.id }

            val baos = ByteArrayOutputStream()
            ZipOutputStream(baos).use { zos ->

                // expenses.csv
                zos.putNextEntry(ZipEntry("expenses.csv"))
                val expWriter = PrintWriter(zos.writer())
                expWriter.println("id,datetime,amount,currency,category,subcategory,place,money_source,note,source_type,source_auto_pay_id,original_amount,original_currency")
                expenseRepo.getAllOnce().filter { !it.isDeleted }.forEach { e ->
                    val catName = cats[e.categoryId]?.name ?: ""
                    val subName = e.subcategoryId?.let { subcats[it]?.name } ?: ""
                    val placeName = e.placeId?.let { places[it]?.name } ?: ""
                    val srcName = sources[e.moneySourceId]?.name ?: ""
                    val amt = formatAmount(e.amountMinor, e.currencyCode)
                    val origAmt = formatAmount(e.originalAmountMinor, e.originalCurrencyCode)
                    expWriter.println("${e.id},${e.expenseDateTime},$amt,${e.currencyCode},\"$catName\",\"$subName\",\"$placeName\",\"$srcName\",\"${e.note?.csv()}\",${e.sourceType},${e.sourceAutoPayId ?: ""},$origAmt,${e.originalCurrencyCode}")
                }
                expWriter.flush()
                zos.closeEntry()

                // to_pay.csv
                zos.putNextEntry(ZipEntry("to_pay.csv"))
                val tpWriter = PrintWriter(zos.writer())
                tpWriter.println("id,title,amount,currency,category,place,due_date,status,recurrence,note")
                toPayRepo.getAllEntitiesOnce().forEach { tp ->
                    val catName = tp.categoryId?.let { cats[it]?.name } ?: ""
                    val placeName = tp.placeId?.let { places[it]?.name } ?: ""
                    val amt = formatAmount(tp.amountMinor, tp.currencyCode)
                    tpWriter.println("${tp.id},\"${tp.title.csv()}\",$amt,${tp.currencyCode},\"$catName\",\"$placeName\",${tp.dueDate},${tp.status},${tp.recurrenceType},\"${tp.note?.csv() ?: ""}\"")
                }
                tpWriter.flush()
                zos.closeEntry()

                // auto_pay.csv
                zos.putNextEntry(ZipEntry("auto_pay.csv"))
                val apWriter = PrintWriter(zos.writer())
                apWriter.println("id,title,amount,currency,category,subcategory,recurrence,due_day,due_month,next_due_date,is_active,is_paused,note")
                autoPayRepo.getAllOnce().forEach { ap ->
                    val catName = cats[ap.categoryId]?.name ?: ""
                    val subName = ap.subcategoryId?.let { subcats[it]?.name } ?: ""
                    val amt = formatAmount(ap.amountMinor, ap.currencyCode)
                    apWriter.println("${ap.id},\"${ap.title.csv()}\",$amt,${ap.currencyCode},\"$catName\",\"$subName\",${ap.recurrenceType},${ap.dueDayOfMonth ?: ""},${ap.dueMonth ?: ""},${ap.nextDueDate},${ap.isActive},${ap.isPaused},\"${ap.note?.csv() ?: ""}\"")
                }
                apWriter.flush()
                zos.closeEntry()

                // categories.csv
                zos.putNextEntry(ZipEntry("categories.csv"))
                val catWriter = PrintWriter(zos.writer())
                catWriter.println("id,name,color,is_active")
                cats.values.forEach { c -> catWriter.println("${c.id},\"${c.name.csv()}\",${c.color ?: ""},${c.isActive}") }
                catWriter.flush()
                zos.closeEntry()

                // subcategories.csv
                zos.putNextEntry(ZipEntry("subcategories.csv"))
                val subWriter = PrintWriter(zos.writer())
                subWriter.println("id,category_id,category_name,name,is_active")
                subcats.values.forEach { s ->
                    val catName = cats[s.categoryId]?.name ?: ""
                    subWriter.println("${s.id},${s.categoryId},\"$catName\",\"${s.name.csv()}\",${s.isActive}")
                }
                subWriter.flush()
                zos.closeEntry()

                // places.csv
                zos.putNextEntry(ZipEntry("places.csv"))
                val placeWriter = PrintWriter(zos.writer())
                placeWriter.println("id,name,is_active")
                places.values.forEach { p ->
                    placeWriter.println("${p.id},\"${p.name.csv()}\",${p.isActive}")
                }
                placeWriter.flush()
                zos.closeEntry()

                // money_sources.csv
                zos.putNextEntry(ZipEntry("money_sources.csv"))
                val srcWriter = PrintWriter(zos.writer())
                srcWriter.println("id,name,type")
                sources.values.forEach { s -> srcWriter.println("${s.id},\"${s.name.csv()}\",${s.type}") }
                srcWriter.flush()
                zos.closeEntry()

                // currencies.csv
                zos.putNextEntry(ZipEntry("currencies.csv"))
                val curWriter = PrintWriter(zos.writer())
                curWriter.println("code,display_name,symbol,is_active,is_default")
                currencyRepo.getActiveOnce().forEach { cur ->
                    curWriter.println("${cur.code},\"${cur.displayName?.csv() ?: ""}\",\"${cur.symbol?.csv() ?: ""}\",${cur.isActive},${cur.isDefault}")
                }
                curWriter.flush()
                zos.closeEntry()

                // exchange_rates.csv
                zos.putNextEntry(ZipEntry("exchange_rates.csv"))
                val rateWriter = PrintWriter(zos.writer())
                rateWriter.println("base_currency,quote_currency,rate,is_manual,rate_date")
                exchangeRateRepo.getAllOnce().forEach { r ->
                    rateWriter.println("${r.baseCurrencyCode},${r.quoteCurrencyCode},${r.rate},${r.isManual},${r.rateDate ?: ""}")
                }
                rateWriter.flush()
                zos.closeEntry()

                // settings_summary.csv
                zos.putNextEntry(ZipEntry("settings_summary.csv"))
                val settWriter = PrintWriter(zos.writer())
                settWriter.println("key,value")
                settWriter.println("export_timestamp,${LocalDateTime.now()}")
                settWriter.println("expense_count,${expenseRepo.getAllOnce().count { !it.isDeleted }}")
                settWriter.println("to_pay_count,${toPayRepo.getAllEntitiesOnce().size}")
                settWriter.println("auto_pay_count,${autoPayRepo.getAllOnce().size}")
                settWriter.println("category_count,${cats.size}")
                settWriter.println("currency_count,${currencyRepo.getActiveOnce().size}")
                settWriter.flush()
                zos.closeEntry()
            }

            context.contentResolver.openOutputStream(zipFile.uri)?.use { out ->
                out.write(baos.toByteArray())
            } ?: throw Exception("Cannot write to file")

            return zipName
        }

        private fun formatAmount(minor: Long, currency: String): String =
            if (currency == "AMD") minor.toString() else "%.2f".format(minor.toDouble() / 100)

        private fun String.csv() = replace("\"", "'")
    }
}
