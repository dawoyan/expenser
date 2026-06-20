package com.davoyans.expenser.data.importexport

import android.net.Uri
import androidx.room.withTransaction
import com.davoyans.expenser.data.db.AppDatabase
import com.davoyans.expenser.data.entity.*
import com.davoyans.expenser.data.repository.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class ImportFileType {
    EXPENSER_BACKUP_ZIP,
    EXPENSER_EXPENSES_CSV,
    MONEY_MANAGER_CSV,
    BANK_STATEMENT_CSV,
    GENERIC_MANUAL_CSV
}

data class ImportPreviewSummary(
    val rowsTotal: Int,
    val rowsValid: Int,
    val rowsNeedingReview: Int,
    val rowsDuplicates: Int,
    val rowsFailed: Int
)

data class BackupRestorePreview(
    val fileName: String,
    val entryCount: Int,
    val importSummary: ImportPreviewSummary,
    val files: List<String>,
    val omittedFiles: List<String>
)

data class ExpenserExpenseCsvRow(
    val rowNumber: Int,
    val id: String,
    val clientSaveId: String,
    val dateTimeText: String,
    val amountText: String,
    val currencyCode: String,
    val categoryId: String,
    val categoryName: String,
    val subcategoryId: String,
    val subcategoryName: String,
    val placeId: String,
    val placeName: String,
    val moneySourceId: String,
    val moneySourceName: String,
    val note: String,
    val sourceType: String,
    val sourceImportBatchId: String,
    val sourceAutoPayId: String,
    val createdAtText: String,
    val updatedAtText: String
)

enum class ExpenserImportRowStatus {
    VALID,
    DUPLICATE,
    NEEDS_REVIEW,
    FAILED
}

data class PreparedExpenserImportRow(
    val row: ExpenserExpenseCsvRow,
    val status: ExpenserImportRowStatus,
    val message: String? = null
)

object ImportExportSupport {
    private val manifestJson = Json {
        prettyPrint = true
    }

    const val BACKUP_MANIFEST_FILE = "export_manifest.json"
    const val EXPENSES_FILE = "expenses.csv"
    const val CATEGORIES_FILE = "categories.csv"
    const val SUBCATEGORIES_FILE = "subcategories.csv"
    const val PLACES_FILE = "places.csv"
    const val PLACE_ALIASES_FILE = "place_aliases.csv"
    const val CATEGORY_PLACE_LINKS_FILE = "category_place_links.csv"
    const val MONEY_SOURCES_FILE = "money_sources.csv"
    const val CURRENCIES_FILE = "currencies.csv"
    const val EXCHANGE_RATES_FILE = "exchange_rates.csv"
    const val TO_PAY_FILE = "to_pay.csv"
    const val AUTO_PAY_FILE = "auto_pay.csv"
    const val AUTO_PAY_OCCURRENCES_FILE = "auto_pay_occurrences.csv"
    const val IMPORT_BATCHES_FILE = "import_batches.csv"
    const val IMPORT_ROWS_FILE = "import_rows.csv"
    const val REVIEW_ITEMS_FILE = "review_items.csv"

    val requiredBackupFiles = listOf(
        EXPENSES_FILE,
        CATEGORIES_FILE,
        SUBCATEGORIES_FILE,
        PLACES_FILE,
        PLACE_ALIASES_FILE,
        CATEGORY_PLACE_LINKS_FILE,
        MONEY_SOURCES_FILE,
        CURRENCIES_FILE,
        EXCHANGE_RATES_FILE,
        TO_PAY_FILE,
        AUTO_PAY_FILE,
        AUTO_PAY_OCCURRENCES_FILE,
        IMPORT_BATCHES_FILE,
        IMPORT_ROWS_FILE,
        REVIEW_ITEMS_FILE
    )

    val expenserExpenseHeaders = listOf(
        "id",
        "clientSaveId",
        "datetime",
        "amount",
        "currency",
        "category_id",
        "category_name",
        "subcategory_id",
        "subcategory_name",
        "place_id",
        "place_name",
        "money_source_id",
        "money_source_name",
        "note",
        "sourceType",
        "sourceImportBatchId",
        "sourceAutoPayId",
        "createdAt",
        "updatedAt"
    )

    private val moneyManagerHeaders = setOf("datetime", "amount", "category", "money_source")
    private val bankHeaders = setOf("transaction date", "posting date", "counterparty", "transaction amount")
    private val genericDateHeaders = setOf("datetime", "date", "time")

    data class CsvTable(
        val headers: List<String>,
        val rows: List<List<String>>
    ) {
        private val headerIndex = headers.mapIndexed { index, name -> name.trim().lowercase() to index }.toMap()
        fun get(row: List<String>, header: String): String =
            headerIndex[header.trim().lowercase()]?.let { row.getOrNull(it) }?.trim().orEmpty()
    }

    fun csvEscape(value: String?): String {
        val safe = (value ?: "").replace("\r\n", "\n").replace('\r', '\n').replace('\n', ' ')
        return if (safe.contains(',') || safe.contains('"')) {
            "\"${safe.replace("\"", "\"\"")}\""
        } else {
            safe
        }
    }

    fun buildCsvRow(values: List<String?>): String =
        values.joinToString(",") { csvEscape(it) }

    fun parseCsv(input: String): CsvTable {
        val lines = input.replace("\uFEFF", "").lineSequence().filter { it.isNotBlank() }.toList()
        if (lines.isEmpty()) return CsvTable(emptyList(), emptyList())
        val rows = lines.map(::splitCsvLine)
        return CsvTable(rows.first(), rows.drop(1))
    }

    fun splitCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i++
                }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    result += current.toString()
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result += current.toString()
        return result
    }

    fun detectCsvType(headers: List<String>): ImportFileType {
        val normalized = headers.map { it.trim().lowercase() }.toSet()
        return when {
            expenserExpenseHeaders.map { it.lowercase() }.all { normalized.contains(it) } -> ImportFileType.EXPENSER_EXPENSES_CSV
            moneyManagerHeaders.all { normalized.contains(it) } -> ImportFileType.MONEY_MANAGER_CSV
            normalized.any { it in bankHeaders } || normalized.any { it.contains("counterparty") } -> ImportFileType.BANK_STATEMENT_CSV
            normalized.any { it in genericDateHeaders } && normalized.contains("amount") -> ImportFileType.GENERIC_MANUAL_CSV
            else -> ImportFileType.GENERIC_MANUAL_CSV
        }
    }

    fun detectZipType(entryNames: Collection<String>): ImportFileType? =
        if (entryNames.contains(BACKUP_MANIFEST_FILE)) ImportFileType.EXPENSER_BACKUP_ZIP else null

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun parseInstantFlexible(value: String): Instant? {
        val text = value.trim()
        if (text.isBlank()) return null
        return runCatching { Instant.parse(text) }.getOrNull()
            ?: runCatching {
                LocalDateTime.parse(text, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
            }.getOrNull()
            ?: runCatching {
                LocalDate.parse(text).atStartOfDay(ZoneId.systemDefault()).toInstant()
            }.getOrNull()
    }

    fun parseAmountMinor(amountText: String, currencyCode: String, currencies: Map<String, CurrencyEntity>): Long? {
        val normalized = amountText.trim().replace(" ", "")
        if (normalized.isBlank()) return null
        val currency = currencies[currencyCode.uppercase()]
        val factor = currency?.minorFactor ?: if (currencyCode.uppercase() == "AMD") 1 else 100
        return normalized.toBigDecimalOrNull()
            ?.multiply(factor.toBigDecimal())
            ?.setScale(0, java.math.RoundingMode.HALF_UP)
            ?.toLong()
    }

    fun createBackupManifest(createdAt: Instant, files: List<String>, omittedFiles: List<String>): JsonObject =
        buildJsonObject {
            put("app", JsonPrimitive("Expenser"))
            put("formatVersion", JsonPrimitive(1))
            put("createdAt", JsonPrimitive(createdAt.toString()))
            put("files", buildJsonArray { files.forEach { add(JsonPrimitive(it)) } })
            put("omittedFiles", buildJsonArray { omittedFiles.forEach { add(JsonPrimitive(it)) } })
        }

    fun encodeManifest(manifest: JsonObject): String = manifestJson.encodeToString(JsonObject.serializer(), manifest)

    fun decodeManifest(text: String): JsonObject = manifestJson.parseToJsonElement(text).jsonObject
}

object ExpenserBackupZip {
    suspend fun export(db: AppDatabase): ByteArray {
        val createdAt = Instant.now()
        val files = linkedMapOf<String, String>()
        val omitted = mutableListOf<String>()

        files[ImportExportSupport.EXPENSES_FILE] = exportExpenses(db.expenseDao().getAllOnce())
        files[ImportExportSupport.CATEGORIES_FILE] = exportCategories(db.categoryDao().getAllOnce())
        files[ImportExportSupport.SUBCATEGORIES_FILE] = exportSubcategories(db.subcategoryDao().getAllOnce())
        files[ImportExportSupport.PLACES_FILE] = exportPlaces(db.placeDao().getAllOnce())
        files[ImportExportSupport.PLACE_ALIASES_FILE] = exportPlaceAliases(db.placeAliasDao().getAllOnce())
        files[ImportExportSupport.CATEGORY_PLACE_LINKS_FILE] = exportCategoryPlaceLinks(db.categoryPlaceCrossRefDao().getAllOnce())
        files[ImportExportSupport.MONEY_SOURCES_FILE] = exportMoneySources(db.moneySourceDao().getAllOnce())
        files[ImportExportSupport.CURRENCIES_FILE] = exportCurrencies(db.currencyDao().getAll().first())
        files[ImportExportSupport.EXCHANGE_RATES_FILE] = exportExchangeRates(db.exchangeRateDao().getAllOnce())
        files[ImportExportSupport.TO_PAY_FILE] = exportToPay(db.toPayDao().getAllOnce())
        files[ImportExportSupport.AUTO_PAY_FILE] = exportAutoPay(db.autoPayDao().getAllOnce())
        files[ImportExportSupport.AUTO_PAY_OCCURRENCES_FILE] = exportAutoPayOccurrences(db.autoPayDao().getAllOccurrencesOnce())
        files[ImportExportSupport.IMPORT_BATCHES_FILE] = exportImportBatches(db.importBatchDao().getAllOnce())
        files[ImportExportSupport.IMPORT_ROWS_FILE] = exportImportRows(db.importRowDao().getAllOnce())
        files[ImportExportSupport.REVIEW_ITEMS_FILE] = exportReviewItems(db.reviewItemDao().getAllOnce())

        val manifest = ImportExportSupport.createBackupManifest(createdAt, files.keys.toList(), omitted)

        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            zip.putNextEntry(ZipEntry(ImportExportSupport.BACKUP_MANIFEST_FILE))
            zip.write(ImportExportSupport.encodeManifest(manifest).toByteArray(StandardCharsets.UTF_8))
            zip.closeEntry()

            files.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(StandardCharsets.UTF_8))
                zip.closeEntry()
            }
        }
        return buffer.toByteArray()
    }

    suspend fun preview(fileName: String, bytes: ByteArray): BackupRestorePreview {
        val entries = readEntries(bytes)
        val manifest = entries[ImportExportSupport.BACKUP_MANIFEST_FILE]?.let(ImportExportSupport::decodeManifest)
        val files = manifest?.get("files")?.jsonArray?.map { it.jsonPrimitive.content }
            ?: entries.keys.filter { it != ImportExportSupport.BACKUP_MANIFEST_FILE }
        val omitted = manifest?.get("omittedFiles")?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
        val expenseRows = entries[ImportExportSupport.EXPENSES_FILE]?.let { ImportExportSupport.parseCsv(it).rows.size } ?: 0
        return BackupRestorePreview(
            fileName = fileName,
            entryCount = entries.size,
            importSummary = ImportPreviewSummary(
                rowsTotal = expenseRows,
                rowsValid = expenseRows,
                rowsNeedingReview = 0,
                rowsDuplicates = 0,
                rowsFailed = 0
            ),
            files = files,
            omittedFiles = omitted
        )
    }

    suspend fun restore(db: AppDatabase, bytes: ByteArray): ImportPreviewSummary {
        val entries = readEntries(bytes)
        return db.withTransaction {
            entries[ImportExportSupport.CURRENCIES_FILE]?.let { restoreCurrencies(db, it) }
            entries[ImportExportSupport.CATEGORIES_FILE]?.let { restoreCategories(db, it) }
            entries[ImportExportSupport.SUBCATEGORIES_FILE]?.let { restoreSubcategories(db, it) }
            entries[ImportExportSupport.PLACES_FILE]?.let { restorePlaces(db, it) }
            entries[ImportExportSupport.PLACE_ALIASES_FILE]?.let { restorePlaceAliases(db, it) }
            entries[ImportExportSupport.CATEGORY_PLACE_LINKS_FILE]?.let { restoreCategoryPlaceLinks(db, it) }
            entries[ImportExportSupport.MONEY_SOURCES_FILE]?.let { restoreMoneySources(db, it) }
            entries[ImportExportSupport.EXCHANGE_RATES_FILE]?.let { restoreExchangeRates(db, it) }
            entries[ImportExportSupport.EXPENSES_FILE]?.let { restoreExpenses(db, it) }
            entries[ImportExportSupport.TO_PAY_FILE]?.let { restoreToPay(db, it) }
            entries[ImportExportSupport.AUTO_PAY_FILE]?.let { restoreAutoPay(db, it) }
            entries[ImportExportSupport.AUTO_PAY_OCCURRENCES_FILE]?.let { restoreAutoPayOccurrences(db, it) }
            entries[ImportExportSupport.IMPORT_BATCHES_FILE]?.let { restoreImportBatches(db, it) }
            entries[ImportExportSupport.IMPORT_ROWS_FILE]?.let { restoreImportRows(db, it) }
            entries[ImportExportSupport.REVIEW_ITEMS_FILE]?.let { restoreReviewItems(db, it) }

            val totalExpenses = entries[ImportExportSupport.EXPENSES_FILE]?.let { ImportExportSupport.parseCsv(it).rows.size } ?: 0
            ImportPreviewSummary(totalExpenses, totalExpenses, 0, 0, 0)
        }
    }

    private fun readEntries(bytes: ByteArray): Map<String, String> {
        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zip.readBytes().toString(StandardCharsets.UTF_8)
                }
                entry = zip.nextEntry
            }
        }
        return entries
    }

    private fun exportExpenses(expenses: List<ExpenseEntity>): String = buildString {
        appendLine(ImportExportSupport.buildCsvRow(ImportExportSupport.expenserExpenseHeaders))
        expenses.filter { !it.isDeleted }.forEach { expense ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        expense.id,
                        expense.clientSaveId,
                        expense.expenseDateTime.toString(),
                        formatAmount(expense.originalAmountMinor, expense.originalCurrencyCode),
                        expense.originalCurrencyCode,
                        expense.categoryId,
                        null,
                        expense.subcategoryId,
                        null,
                        expense.placeId,
                        null,
                        expense.moneySourceId,
                        null,
                        expense.note,
                        expense.sourceType,
                        "",
                        expense.sourceAutoPayId,
                        expense.createdAt.toString(),
                        expense.updatedAt.toString()
                    )
                )
            )
        }
    }

    private fun exportCategories(categories: List<CategoryEntity>): String = buildString {
        appendLine("id,name,sortOrder,isActive,createdAt,updatedAt,color,icon,nameRu,nameEn")
        categories.forEach { category ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        category.id,
                        category.name,
                        category.sortOrder.toString(),
                        category.isActive.toString(),
                        category.createdAt.toString(),
                        category.updatedAt.toString(),
                        category.color,
                        category.icon,
                        category.nameRu,
                        category.nameEn
                    )
                )
            )
        }
    }

    private fun exportSubcategories(subcategories: List<SubcategoryEntity>): String = buildString {
        appendLine("id,categoryId,placeId,name,sortOrder,isActive,createdAt,updatedAt,icon,nameRu,nameEn")
        subcategories.forEach { item ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        item.id,
                        item.categoryId,
                        item.placeId,
                        item.name,
                        item.sortOrder.toString(),
                        item.isActive.toString(),
                        item.createdAt.toString(),
                        item.updatedAt.toString(),
                        item.icon,
                        item.nameRu,
                        item.nameEn
                    )
                )
            )
        }
    }

    private fun exportPlaces(places: List<PlaceEntity>): String = buildString {
        appendLine("id,name,sortOrder,isActive,latitude,longitude,radiusMeters,aliases,autoDetectEnabled,createdAt,updatedAt,normalizedKey,mergedIntoPlaceId")
        places.forEach { place ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        place.id,
                        place.name,
                        place.sortOrder.toString(),
                        place.isActive.toString(),
                        place.latitude?.toString(),
                        place.longitude?.toString(),
                        place.radiusMeters?.toString(),
                        place.aliases,
                        place.autoDetectEnabled.toString(),
                        place.createdAt.toString(),
                        place.updatedAt.toString(),
                        place.normalizedKey,
                        place.mergedIntoPlaceId
                    )
                )
            )
        }
    }

    private fun exportPlaceAliases(aliases: List<PlaceAliasEntity>): String = buildString {
        appendLine("id,placeId,aliasText,normalizedAliasKey,source,useCount,lastUsedAt,createdAt,updatedAt")
        aliases.forEach { alias ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        alias.id,
                        alias.placeId,
                        alias.aliasText,
                        alias.normalizedAliasKey,
                        alias.source,
                        alias.useCount.toString(),
                        alias.lastUsedAt.toString(),
                        alias.createdAt.toString(),
                        alias.updatedAt.toString()
                    )
                )
            )
        }
    }

    private fun exportCategoryPlaceLinks(links: List<CategoryPlaceCrossRefEntity>): String = buildString {
        appendLine("categoryId,placeId,createdAt")
        links.forEach { link ->
            appendLine(ImportExportSupport.buildCsvRow(listOf(link.categoryId, link.placeId, link.createdAt.toString())))
        }
    }

    private fun exportMoneySources(sources: List<MoneySourceEntity>): String = buildString {
        appendLine("id,name,type,last4,note,sortOrder,isActive,createdAt,updatedAt,linkedMoneySourceId,requiresMonthlyBankImport")
        sources.forEach { source ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        source.id,
                        source.name,
                        source.type,
                        source.last4,
                        source.note,
                        source.sortOrder.toString(),
                        source.isActive.toString(),
                        source.createdAt.toString(),
                        source.updatedAt.toString(),
                        source.linkedMoneySourceId,
                        source.requiresMonthlyBankImport.toString()
                    )
                )
            )
        }
    }

    private fun exportCurrencies(currencies: List<CurrencyEntity>): String = buildString {
        appendLine("code,displayName,symbol,isActive,isDefault,isTemporary,sortOrder,minorFactor,decimalDigits,createdAt,updatedAt")
        currencies.forEach { currency ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        currency.code,
                        currency.displayName,
                        currency.symbol,
                        currency.isActive.toString(),
                        currency.isDefault.toString(),
                        currency.isTemporary.toString(),
                        currency.sortOrder.toString(),
                        currency.minorFactor.toString(),
                        currency.decimalDigits.toString(),
                        currency.createdAt.toString(),
                        currency.updatedAt.toString()
                    )
                )
            )
        }
    }

    private fun exportExchangeRates(rates: List<ExchangeRateEntity>): String = buildString {
        appendLine("id,baseCurrencyCode,quoteCurrencyCode,rate,previousRate,provider,rateDate,fetchedAt,isManual,createdAt,updatedAt")
        rates.forEach { rate ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        rate.id.toString(),
                        rate.baseCurrencyCode,
                        rate.quoteCurrencyCode,
                        rate.rate.toString(),
                        rate.previousRate?.toString(),
                        rate.provider,
                        rate.rateDate,
                        rate.fetchedAt?.toString(),
                        rate.isManual.toString(),
                        rate.createdAt.toString(),
                        rate.updatedAt.toString()
                    )
                )
            )
        }
    }

    private fun exportToPay(items: List<ToPayEntity>): String = buildString {
        appendLine("id,title,amountMinor,currencyCode,categoryId,placeId,subcategoryId,plannedMoneySourceId,dueDate,reminderEnabled,reminderHour,reminderAt,note,status,recurrenceType,recurrenceDayOfMonth,recurrenceMonth,recurrenceDay,lastDoneAt,nextDueDate,calendarEventId,paidExpenseId,createdAt,updatedAt")
        items.forEach { item ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        item.id,
                        item.title,
                        item.amountMinor.toString(),
                        item.currencyCode,
                        item.categoryId,
                        item.placeId,
                        item.subcategoryId,
                        item.plannedMoneySourceId,
                        item.dueDate.toString(),
                        item.reminderEnabled.toString(),
                        item.reminderHour?.toString(),
                        item.reminderAt?.toString(),
                        item.note,
                        item.status,
                        item.recurrenceType,
                        item.recurrenceDayOfMonth?.toString(),
                        item.recurrenceMonth?.toString(),
                        item.recurrenceDay?.toString(),
                        item.lastDoneAt?.toString(),
                        item.nextDueDate?.toString(),
                        item.calendarEventId,
                        item.paidExpenseId,
                        item.createdAt.toString(),
                        item.updatedAt.toString()
                    )
                )
            )
        }
    }

    private fun exportAutoPay(items: List<AutoPayEntity>): String = buildString {
        appendLine("id,title,amountMinor,currencyCode,categoryId,placeId,subcategoryId,moneySourceId,recurrenceType,dueDayOfMonth,dueMonth,note,isActive,isPaused,nextDueDate,lastGeneratedAt,createdAt,updatedAt")
        items.forEach { item ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        item.id,
                        item.title,
                        item.amountMinor.toString(),
                        item.currencyCode,
                        item.categoryId,
                        item.placeId,
                        item.subcategoryId,
                        item.moneySourceId,
                        item.recurrenceType,
                        item.dueDayOfMonth?.toString(),
                        item.dueMonth?.toString(),
                        item.note,
                        item.isActive.toString(),
                        item.isPaused.toString(),
                        item.nextDueDate,
                        item.lastGeneratedAt?.toString(),
                        item.createdAt.toString(),
                        item.updatedAt.toString()
                    )
                )
            )
        }
    }

    private fun exportAutoPayOccurrences(items: List<AutoPayOccurrenceEntity>): String = buildString {
        appendLine("id,autoPayId,dueDate,expenseId,status,generatedAt,errorMessage,createdAt")
        items.forEach { item ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        item.id,
                        item.autoPayId,
                        item.dueDate,
                        item.expenseId,
                        item.status,
                        item.generatedAt?.toString(),
                        item.errorMessage,
                        item.createdAt.toString()
                    )
                )
            )
        }
    }

    private fun exportImportBatches(items: List<ImportBatchEntity>): String = buildString {
        appendLine("id,sourceType,bankTemplateId,bankName,fileName,fileHash,targetYearMonth,statementStartDate,statementEndDate,moneySourceId,status,rowsTotal,rowsMatched,rowsUpdated,rowsSuggested,rowsInserted,rowsSkipped,createdAt,appliedAt,errorMessage")
        items.forEach { item ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        item.id.toString(),
                        item.sourceType,
                        item.bankTemplateId?.toString(),
                        item.bankName,
                        item.fileName,
                        item.fileHash,
                        item.targetYearMonth,
                        item.statementStartDate,
                        item.statementEndDate,
                        item.moneySourceId,
                        item.status,
                        item.rowsTotal.toString(),
                        item.rowsMatched.toString(),
                        item.rowsUpdated.toString(),
                        item.rowsSuggested.toString(),
                        item.rowsInserted.toString(),
                        item.rowsSkipped.toString(),
                        item.createdAt.toString(),
                        item.appliedAt?.toString(),
                        item.errorMessage
                    )
                )
            )
        }
    }

    private fun exportImportRows(items: List<ImportRowEntity>): String = buildString {
        appendLine("id,importBatchId,rowNumber,transactionDate,postingDate,amountMinor,currencyCode,originalTransactionAmountText,accountCurrencyAmountText,description,merchantText,counterpartyText,placeText,transactionType,rowHash,matchedExpenseId,createdExpenseId,previousExpenseAmountMinor,previousExpenseCurrencyCode,action,status,createdAt,updatedAt")
        items.forEach { item ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        item.id.toString(),
                        item.importBatchId.toString(),
                        item.rowNumber.toString(),
                        item.transactionDate,
                        item.postingDate,
                        item.amountMinor.toString(),
                        item.currencyCode,
                        item.originalTransactionAmountText,
                        item.accountCurrencyAmountText,
                        item.description,
                        item.merchantText,
                        item.counterpartyText,
                        item.placeText,
                        item.transactionType,
                        item.rowHash,
                        item.matchedExpenseId,
                        item.createdExpenseId,
                        item.previousExpenseAmountMinor?.toString(),
                        item.previousExpenseCurrencyCode,
                        item.action,
                        item.status,
                        item.createdAt.toString(),
                        item.updatedAt.toString()
                    )
                )
            )
        }
    }

    private fun exportReviewItems(items: List<ReviewItemEntity>): String = buildString {
        appendLine("id,type,status,relatedExpenseId,relatedImportBatchId,title,message,severity,createdAt,resolvedAt")
        items.forEach { item ->
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        item.id,
                        item.type,
                        item.status,
                        item.relatedExpenseId,
                        item.relatedImportBatchId?.toString(),
                        item.title,
                        item.message,
                        item.severity,
                        item.createdAt.toString(),
                        item.resolvedAt?.toString()
                    )
                )
            )
        }
    }

    private suspend fun restoreCurrencies(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.currencyDao().insert(
                CurrencyEntity(
                    code = table.get(row, "code"),
                    displayName = table.get(row, "displayName").ifBlank { null },
                    symbol = table.get(row, "symbol").ifBlank { null },
                    isActive = table.get(row, "isActive").toBooleanStrictOrNull() ?: true,
                    isDefault = table.get(row, "isDefault").toBooleanStrictOrNull() ?: false,
                    isTemporary = table.get(row, "isTemporary").toBooleanStrictOrNull() ?: false,
                    sortOrder = table.get(row, "sortOrder").toIntOrNull() ?: 99,
                    minorFactor = table.get(row, "minorFactor").toIntOrNull() ?: 100,
                    decimalDigits = table.get(row, "decimalDigits").toIntOrNull() ?: 2,
                    createdAt = table.get(row, "createdAt").toLongOrNull() ?: System.currentTimeMillis(),
                    updatedAt = table.get(row, "updatedAt").toLongOrNull() ?: System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun restoreCategories(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.categoryDao().insert(
                CategoryEntity(
                    id = table.get(row, "id"),
                    name = table.get(row, "name"),
                    sortOrder = table.get(row, "sortOrder").toIntOrNull() ?: 99,
                    isActive = table.get(row, "isActive").toBooleanStrictOrNull() ?: true,
                    createdAt = ImportExportSupport.parseInstantFlexible(table.get(row, "createdAt")) ?: Instant.now(),
                    updatedAt = ImportExportSupport.parseInstantFlexible(table.get(row, "updatedAt")) ?: Instant.now(),
                    color = table.get(row, "color").ifBlank { null },
                    icon = table.get(row, "icon").ifBlank { null },
                    nameRu = table.get(row, "nameRu").ifBlank { null },
                    nameEn = table.get(row, "nameEn").ifBlank { null }
                )
            )
        }
    }

    private suspend fun restoreSubcategories(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.subcategoryDao().insert(
                SubcategoryEntity(
                    id = table.get(row, "id"),
                    categoryId = table.get(row, "categoryId"),
                    placeId = table.get(row, "placeId").ifBlank { null },
                    name = table.get(row, "name"),
                    sortOrder = table.get(row, "sortOrder").toIntOrNull() ?: 99,
                    isActive = table.get(row, "isActive").toBooleanStrictOrNull() ?: true,
                    createdAt = ImportExportSupport.parseInstantFlexible(table.get(row, "createdAt")) ?: Instant.now(),
                    updatedAt = ImportExportSupport.parseInstantFlexible(table.get(row, "updatedAt")) ?: Instant.now(),
                    icon = table.get(row, "icon").ifBlank { null },
                    nameRu = table.get(row, "nameRu").ifBlank { null },
                    nameEn = table.get(row, "nameEn").ifBlank { null }
                )
            )
        }
    }

    private suspend fun restorePlaces(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.placeDao().insert(
                PlaceEntity(
                    id = table.get(row, "id"),
                    name = table.get(row, "name"),
                    sortOrder = table.get(row, "sortOrder").toIntOrNull() ?: 99,
                    isActive = table.get(row, "isActive").toBooleanStrictOrNull() ?: true,
                    latitude = table.get(row, "latitude").toDoubleOrNull(),
                    longitude = table.get(row, "longitude").toDoubleOrNull(),
                    radiusMeters = table.get(row, "radiusMeters").toIntOrNull(),
                    aliases = table.get(row, "aliases").ifBlank { null },
                    autoDetectEnabled = table.get(row, "autoDetectEnabled").toBooleanStrictOrNull() ?: true,
                    createdAt = ImportExportSupport.parseInstantFlexible(table.get(row, "createdAt")) ?: Instant.now(),
                    updatedAt = ImportExportSupport.parseInstantFlexible(table.get(row, "updatedAt")) ?: Instant.now(),
                    normalizedKey = table.get(row, "normalizedKey"),
                    mergedIntoPlaceId = table.get(row, "mergedIntoPlaceId").ifBlank { null }
                )
            )
        }
    }

    private suspend fun restorePlaceAliases(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.placeAliasDao().insert(
                PlaceAliasEntity(
                    id = table.get(row, "id"),
                    placeId = table.get(row, "placeId"),
                    aliasText = table.get(row, "aliasText"),
                    normalizedAliasKey = table.get(row, "normalizedAliasKey"),
                    source = table.get(row, "source"),
                    useCount = table.get(row, "useCount").toIntOrNull() ?: 0,
                    lastUsedAt = table.get(row, "lastUsedAt").toLongOrNull() ?: 0L,
                    createdAt = table.get(row, "createdAt").toLongOrNull() ?: 0L,
                    updatedAt = table.get(row, "updatedAt").toLongOrNull() ?: 0L
                )
            )
        }
    }

    private suspend fun restoreCategoryPlaceLinks(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.categoryPlaceCrossRefDao().insert(
                CategoryPlaceCrossRefEntity(
                    categoryId = table.get(row, "categoryId"),
                    placeId = table.get(row, "placeId"),
                    createdAt = table.get(row, "createdAt").toLongOrNull() ?: System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun restoreMoneySources(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.moneySourceDao().insert(
                MoneySourceEntity(
                    id = table.get(row, "id"),
                    name = table.get(row, "name"),
                    type = table.get(row, "type"),
                    last4 = table.get(row, "last4").ifBlank { null },
                    note = table.get(row, "note").ifBlank { null },
                    sortOrder = table.get(row, "sortOrder").toIntOrNull() ?: 99,
                    isActive = table.get(row, "isActive").toBooleanStrictOrNull() ?: true,
                    createdAt = ImportExportSupport.parseInstantFlexible(table.get(row, "createdAt")) ?: Instant.now(),
                    updatedAt = ImportExportSupport.parseInstantFlexible(table.get(row, "updatedAt")) ?: Instant.now(),
                    linkedMoneySourceId = table.get(row, "linkedMoneySourceId").ifBlank { null },
                    requiresMonthlyBankImport = table.get(row, "requiresMonthlyBankImport").toBooleanStrictOrNull() ?: false
                )
            )
        }
    }

    private suspend fun restoreExchangeRates(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.exchangeRateDao().insert(
                ExchangeRateEntity(
                    id = table.get(row, "id").toLongOrNull() ?: 0L,
                    baseCurrencyCode = table.get(row, "baseCurrencyCode"),
                    quoteCurrencyCode = table.get(row, "quoteCurrencyCode"),
                    rate = table.get(row, "rate").toDoubleOrNull() ?: 0.0,
                    previousRate = table.get(row, "previousRate").toDoubleOrNull(),
                    provider = table.get(row, "provider"),
                    rateDate = table.get(row, "rateDate").ifBlank { null },
                    fetchedAt = table.get(row, "fetchedAt").toLongOrNull(),
                    isManual = table.get(row, "isManual").toBooleanStrictOrNull() ?: false,
                    createdAt = table.get(row, "createdAt").toLongOrNull() ?: System.currentTimeMillis(),
                    updatedAt = table.get(row, "updatedAt").toLongOrNull() ?: System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun restoreExpenses(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        val currencies = db.currencyDao().getAll().first().associateBy { it.code }
        table.rows.forEach { row ->
            val currency = table.get(row, "currency")
            val amountMinor = ImportExportSupport.parseAmountMinor(table.get(row, "amount"), currency, currencies) ?: 0L
            db.expenseDao().insert(
                ExpenseEntity(
                    id = table.get(row, "id").ifBlank { UUID.randomUUID().toString() },
                    amountMinor = amountMinor,
                    currencyCode = currency,
                    categoryId = table.get(row, "category_id"),
                    placeId = table.get(row, "place_id").ifBlank { null },
                    subcategoryId = table.get(row, "subcategory_id").ifBlank { null },
                    moneySourceId = table.get(row, "money_source_id"),
                    note = table.get(row, "note").ifBlank { null },
                    expenseDateTime = ImportExportSupport.parseInstantFlexible(table.get(row, "datetime")) ?: Instant.now(),
                    createdAt = ImportExportSupport.parseInstantFlexible(table.get(row, "createdAt")) ?: Instant.now(),
                    updatedAt = ImportExportSupport.parseInstantFlexible(table.get(row, "updatedAt")) ?: Instant.now(),
                    sourceType = table.get(row, "sourceType").ifBlank { "IMPORT" },
                    linkedToPayId = null,
                    originalAmountMinor = amountMinor,
                    originalCurrencyCode = currency,
                    sourceAutoPayId = table.get(row, "sourceAutoPayId").ifBlank { null },
                    clientSaveId = table.get(row, "clientSaveId").ifBlank { null }
                )
            )
        }
    }

    private suspend fun restoreToPay(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.toPayDao().insert(
                ToPayEntity(
                    id = table.get(row, "id"),
                    title = table.get(row, "title"),
                    amountMinor = table.get(row, "amountMinor").toLongOrNull() ?: 0L,
                    currencyCode = table.get(row, "currencyCode"),
                    categoryId = table.get(row, "categoryId").ifBlank { null },
                    placeId = table.get(row, "placeId").ifBlank { null },
                    subcategoryId = table.get(row, "subcategoryId").ifBlank { null },
                    plannedMoneySourceId = table.get(row, "plannedMoneySourceId").ifBlank { null },
                    dueDate = LocalDate.parse(table.get(row, "dueDate")),
                    reminderEnabled = table.get(row, "reminderEnabled").toBooleanStrictOrNull() ?: false,
                    reminderHour = table.get(row, "reminderHour").toIntOrNull(),
                    reminderAt = ImportExportSupport.parseInstantFlexible(table.get(row, "reminderAt")),
                    note = table.get(row, "note").ifBlank { null },
                    status = table.get(row, "status"),
                    recurrenceType = table.get(row, "recurrenceType"),
                    recurrenceDayOfMonth = table.get(row, "recurrenceDayOfMonth").toIntOrNull(),
                    recurrenceMonth = table.get(row, "recurrenceMonth").toIntOrNull(),
                    recurrenceDay = table.get(row, "recurrenceDay").toIntOrNull(),
                    lastDoneAt = table.get(row, "lastDoneAt").toLongOrNull(),
                    nextDueDate = table.get(row, "nextDueDate").ifBlank { null }?.let(LocalDate::parse),
                    calendarEventId = table.get(row, "calendarEventId").ifBlank { null },
                    paidExpenseId = table.get(row, "paidExpenseId").ifBlank { null },
                    createdAt = ImportExportSupport.parseInstantFlexible(table.get(row, "createdAt")) ?: Instant.now(),
                    updatedAt = ImportExportSupport.parseInstantFlexible(table.get(row, "updatedAt")) ?: Instant.now()
                )
            )
        }
    }

    private suspend fun restoreAutoPay(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.autoPayDao().insert(
                AutoPayEntity(
                    id = table.get(row, "id"),
                    title = table.get(row, "title"),
                    amountMinor = table.get(row, "amountMinor").toLongOrNull() ?: 0L,
                    currencyCode = table.get(row, "currencyCode"),
                    categoryId = table.get(row, "categoryId"),
                    placeId = table.get(row, "placeId").ifBlank { null },
                    subcategoryId = table.get(row, "subcategoryId").ifBlank { null },
                    moneySourceId = table.get(row, "moneySourceId"),
                    recurrenceType = table.get(row, "recurrenceType"),
                    dueDayOfMonth = table.get(row, "dueDayOfMonth").toIntOrNull(),
                    dueMonth = table.get(row, "dueMonth").toIntOrNull(),
                    note = table.get(row, "note").ifBlank { null },
                    isActive = table.get(row, "isActive").toBooleanStrictOrNull() ?: true,
                    isPaused = table.get(row, "isPaused").toBooleanStrictOrNull() ?: false,
                    nextDueDate = table.get(row, "nextDueDate"),
                    lastGeneratedAt = table.get(row, "lastGeneratedAt").toLongOrNull(),
                    createdAt = table.get(row, "createdAt").toLongOrNull() ?: System.currentTimeMillis(),
                    updatedAt = table.get(row, "updatedAt").toLongOrNull() ?: System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun restoreAutoPayOccurrences(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.autoPayDao().insertOccurrence(
                AutoPayOccurrenceEntity(
                    id = table.get(row, "id"),
                    autoPayId = table.get(row, "autoPayId"),
                    dueDate = table.get(row, "dueDate"),
                    expenseId = table.get(row, "expenseId").ifBlank { null },
                    status = table.get(row, "status"),
                    generatedAt = table.get(row, "generatedAt").toLongOrNull(),
                    errorMessage = table.get(row, "errorMessage").ifBlank { null },
                    createdAt = table.get(row, "createdAt").toLongOrNull() ?: System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun restoreImportBatches(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.importBatchDao().insert(
                ImportBatchEntity(
                    id = table.get(row, "id").toLongOrNull() ?: 0L,
                    sourceType = table.get(row, "sourceType"),
                    bankTemplateId = table.get(row, "bankTemplateId").toLongOrNull(),
                    bankName = table.get(row, "bankName").ifBlank { null },
                    fileName = table.get(row, "fileName"),
                    fileHash = table.get(row, "fileHash"),
                    targetYearMonth = table.get(row, "targetYearMonth"),
                    statementStartDate = table.get(row, "statementStartDate").ifBlank { null },
                    statementEndDate = table.get(row, "statementEndDate").ifBlank { null },
                    moneySourceId = table.get(row, "moneySourceId").ifBlank { null },
                    status = table.get(row, "status"),
                    rowsTotal = table.get(row, "rowsTotal").toIntOrNull() ?: 0,
                    rowsMatched = table.get(row, "rowsMatched").toIntOrNull() ?: 0,
                    rowsUpdated = table.get(row, "rowsUpdated").toIntOrNull() ?: 0,
                    rowsSuggested = table.get(row, "rowsSuggested").toIntOrNull() ?: 0,
                    rowsInserted = table.get(row, "rowsInserted").toIntOrNull() ?: 0,
                    rowsSkipped = table.get(row, "rowsSkipped").toIntOrNull() ?: 0,
                    createdAt = table.get(row, "createdAt").toLongOrNull() ?: System.currentTimeMillis(),
                    appliedAt = table.get(row, "appliedAt").toLongOrNull(),
                    errorMessage = table.get(row, "errorMessage").ifBlank { null }
                )
            )
        }
    }

    private suspend fun restoreImportRows(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.importRowDao().insert(
                ImportRowEntity(
                    id = table.get(row, "id").toLongOrNull() ?: 0L,
                    importBatchId = table.get(row, "importBatchId").toLongOrNull() ?: 0L,
                    rowNumber = table.get(row, "rowNumber").toIntOrNull() ?: 0,
                    transactionDate = table.get(row, "transactionDate"),
                    postingDate = table.get(row, "postingDate").ifBlank { null },
                    amountMinor = table.get(row, "amountMinor").toLongOrNull() ?: 0L,
                    currencyCode = table.get(row, "currencyCode"),
                    originalTransactionAmountText = table.get(row, "originalTransactionAmountText").ifBlank { null },
                    accountCurrencyAmountText = table.get(row, "accountCurrencyAmountText").ifBlank { null },
                    description = table.get(row, "description").ifBlank { null },
                    merchantText = table.get(row, "merchantText").ifBlank { null },
                    counterpartyText = table.get(row, "counterpartyText").ifBlank { null },
                    placeText = table.get(row, "placeText").ifBlank { null },
                    transactionType = table.get(row, "transactionType").ifBlank { null },
                    rowHash = table.get(row, "rowHash"),
                    matchedExpenseId = table.get(row, "matchedExpenseId").ifBlank { null },
                    createdExpenseId = table.get(row, "createdExpenseId").ifBlank { null },
                    previousExpenseAmountMinor = table.get(row, "previousExpenseAmountMinor").toLongOrNull(),
                    previousExpenseCurrencyCode = table.get(row, "previousExpenseCurrencyCode").ifBlank { null },
                    action = table.get(row, "action"),
                    status = table.get(row, "status"),
                    createdAt = table.get(row, "createdAt").toLongOrNull() ?: System.currentTimeMillis(),
                    updatedAt = table.get(row, "updatedAt").toLongOrNull() ?: System.currentTimeMillis()
                )
            )
        }
    }

    private suspend fun restoreReviewItems(db: AppDatabase, content: String) {
        val table = ImportExportSupport.parseCsv(content)
        table.rows.forEach { row ->
            db.reviewItemDao().insert(
                ReviewItemEntity(
                    id = table.get(row, "id"),
                    type = table.get(row, "type"),
                    status = table.get(row, "status").ifBlank { "OPEN" },
                    relatedExpenseId = table.get(row, "relatedExpenseId").ifBlank { null },
                    relatedImportBatchId = table.get(row, "relatedImportBatchId").toLongOrNull(),
                    title = table.get(row, "title"),
                    message = table.get(row, "message"),
                    severity = table.get(row, "severity").ifBlank { "WARNING" },
                    createdAt = table.get(row, "createdAt").toLongOrNull() ?: System.currentTimeMillis(),
                    resolvedAt = table.get(row, "resolvedAt").toLongOrNull()
                )
            )
        }
    }

    private fun formatAmount(minor: Long, currencyCode: String): String =
        if (currencyCode.uppercase() == "AMD") minor.toString() else "%.2f".format(minor.toDouble() / 100.0)
}

object ExpenserExpenseCsvImporter {
    suspend fun preview(
        content: String,
        expenseRepo: ExpenseRepository,
        categoryRepo: CategoryRepository,
        subcategoryRepo: SubcategoryRepository,
        placeRepo: PlaceRepository,
        moneySourceRepo: MoneySourceRepository,
        currencyRepo: CurrencyRepository
    ): Pair<List<PreparedExpenserImportRow>, ImportPreviewSummary> {
        val table = ImportExportSupport.parseCsv(content)
        val headers = table.headers
        require(ImportExportSupport.detectCsvType(headers) == ImportFileType.EXPENSER_EXPENSES_CSV) {
            "CSV format not recognized as Expenser expenses export"
        }
        val existingExpenses = expenseRepo.getAllOnce()
        val currencies = currencyRepo.getAll().first().associateBy { it.code }
        val categories = categoryRepo.getAllOnce()
        val subcategories = subcategoryRepo.getAllOnce()
        val places = placeRepo.getAllOnce()
        val moneySources = moneySourceRepo.getAllOnce()

        val byId = existingExpenses.associateBy { it.id }
        val byClientSaveId = existingExpenses.filter { !it.clientSaveId.isNullOrBlank() }.associateBy { it.clientSaveId!! }
        val duplicateKeys = existingExpenses.mapTo(mutableSetOf()) { expense ->
            "${expense.expenseDateTime}|${expense.amountMinor}|${expense.currencyCode}|${expense.placeId.orEmpty()}|${expense.moneySourceId}"
        }

        val prepared = table.rows.mapIndexed { index, row ->
            val csvRow = ExpenserExpenseCsvRow(
                rowNumber = index + 1,
                id = table.get(row, "id"),
                clientSaveId = table.get(row, "clientSaveId"),
                dateTimeText = table.get(row, "datetime"),
                amountText = table.get(row, "amount"),
                currencyCode = table.get(row, "currency"),
                categoryId = table.get(row, "category_id"),
                categoryName = table.get(row, "category_name"),
                subcategoryId = table.get(row, "subcategory_id"),
                subcategoryName = table.get(row, "subcategory_name"),
                placeId = table.get(row, "place_id"),
                placeName = table.get(row, "place_name"),
                moneySourceId = table.get(row, "money_source_id"),
                moneySourceName = table.get(row, "money_source_name"),
                note = table.get(row, "note"),
                sourceType = table.get(row, "sourceType"),
                sourceImportBatchId = table.get(row, "sourceImportBatchId"),
                sourceAutoPayId = table.get(row, "sourceAutoPayId"),
                createdAtText = table.get(row, "createdAt"),
                updatedAtText = table.get(row, "updatedAt")
            )

            val instant = ImportExportSupport.parseInstantFlexible(csvRow.dateTimeText)
            val amountMinor = ImportExportSupport.parseAmountMinor(csvRow.amountText, csvRow.currencyCode, currencies)
            if (instant == null || amountMinor == null || amountMinor <= 0L) {
                return@mapIndexed PreparedExpenserImportRow(csvRow, ExpenserImportRowStatus.FAILED, "Invalid datetime or amount")
            }

            if (csvRow.clientSaveId.isNotBlank() && byClientSaveId.containsKey(csvRow.clientSaveId)) {
                return@mapIndexed PreparedExpenserImportRow(csvRow, ExpenserImportRowStatus.DUPLICATE, "clientSaveId already exists")
            }
            if (csvRow.id.isNotBlank() && byId.containsKey(csvRow.id)) {
                return@mapIndexed PreparedExpenserImportRow(csvRow, ExpenserImportRowStatus.DUPLICATE, "Expense id already exists")
            }
            val duplicateKey = "${instant}|${amountMinor}|${csvRow.currencyCode.uppercase()}|${csvRow.placeId}|${csvRow.moneySourceId}"
            if (duplicateKeys.contains(duplicateKey)) {
                return@mapIndexed PreparedExpenserImportRow(csvRow, ExpenserImportRowStatus.DUPLICATE, "Likely duplicate expense")
            }

            val categoryOk = resolveRequired(csvRow.categoryId, csvRow.categoryName, categories.map { it.id to it.name })
            val sourceOk = resolveRequired(csvRow.moneySourceId, csvRow.moneySourceName, moneySources.map { it.id to it.name })
            val placeOk = resolveOptional(csvRow.placeId, csvRow.placeName, places.map { it.id to it.name })
            val subcategoryOk = if (csvRow.subcategoryId.isBlank() && csvRow.subcategoryName.isBlank()) true
            else resolveOptional(csvRow.subcategoryId, csvRow.subcategoryName, subcategories.map { it.id to it.name })

            when {
                !categoryOk -> PreparedExpenserImportRow(csvRow, ExpenserImportRowStatus.NEEDS_REVIEW, "Category is missing or cannot be resolved")
                !sourceOk -> PreparedExpenserImportRow(csvRow, ExpenserImportRowStatus.NEEDS_REVIEW, "Money source is missing or cannot be resolved")
                !placeOk -> PreparedExpenserImportRow(csvRow, ExpenserImportRowStatus.NEEDS_REVIEW, "Place id/name cannot be resolved")
                !subcategoryOk -> PreparedExpenserImportRow(csvRow, ExpenserImportRowStatus.NEEDS_REVIEW, "Subcategory id/name cannot be resolved")
                else -> PreparedExpenserImportRow(csvRow, ExpenserImportRowStatus.VALID)
            }
        }

        val summary = ImportPreviewSummary(
            rowsTotal = prepared.size,
            rowsValid = prepared.count { it.status == ExpenserImportRowStatus.VALID },
            rowsNeedingReview = prepared.count { it.status == ExpenserImportRowStatus.NEEDS_REVIEW },
            rowsDuplicates = prepared.count { it.status == ExpenserImportRowStatus.DUPLICATE },
            rowsFailed = prepared.count { it.status == ExpenserImportRowStatus.FAILED }
        )
        return prepared to summary
    }

    suspend fun apply(
        fileName: String,
        fileHash: String,
        preparedRows: List<PreparedExpenserImportRow>,
        expenseRepo: ExpenseRepository,
        categoryRepo: CategoryRepository,
        subcategoryRepo: SubcategoryRepository,
        placeRepo: PlaceRepository,
        moneySourceRepo: MoneySourceRepository,
        currencyRepo: CurrencyRepository,
        importBatchRepo: ImportBatchRepository,
        reviewItemRepo: ReviewItemRepository
    ): ImportPreviewSummary {
        val now = System.currentTimeMillis()
        val batchId = importBatchRepo.saveBatch(
            ImportBatchEntity(
                sourceType = ImportFileType.EXPENSER_EXPENSES_CSV.name,
                bankTemplateId = null,
                bankName = null,
                fileName = fileName,
                fileHash = fileHash,
                targetYearMonth = Instant.now().toString().take(7),
                statementStartDate = null,
                statementEndDate = null,
                moneySourceId = null,
                status = "PREVIEWED",
                rowsTotal = preparedRows.size,
                rowsMatched = 0,
                rowsUpdated = 0,
                rowsSuggested = preparedRows.count { it.status == ExpenserImportRowStatus.NEEDS_REVIEW },
                rowsInserted = 0,
                rowsSkipped = preparedRows.count { it.status == ExpenserImportRowStatus.DUPLICATE || it.status == ExpenserImportRowStatus.FAILED },
                createdAt = now,
                appliedAt = null,
                errorMessage = null
            )
        )

        val savedRowIds = preparedRows.associate { prepared ->
            val row = prepared.row
            prepared.row.rowNumber to importBatchRepo.saveRow(
                ImportRowEntity(
                    importBatchId = batchId,
                    rowNumber = row.rowNumber,
                    transactionDate = row.dateTimeText,
                    postingDate = null,
                    amountMinor = 0L,
                    currencyCode = row.currencyCode,
                    originalTransactionAmountText = row.amountText,
                    accountCurrencyAmountText = null,
                    description = row.note,
                    merchantText = null,
                    counterpartyText = null,
                    placeText = row.placeName.ifBlank { row.placeId },
                    transactionType = row.sourceType,
                    rowHash = ImportExportSupport.sha256("${row.id}|${row.clientSaveId}|${row.dateTimeText}|${row.amountText}".toByteArray(StandardCharsets.UTF_8)),
                    matchedExpenseId = null,
                    createdExpenseId = null,
                    previousExpenseAmountMinor = null,
                    previousExpenseCurrencyCode = null,
                    action = prepared.status.name,
                    status = when (prepared.status) {
                        ExpenserImportRowStatus.VALID -> "PENDING_REVIEW"
                        ExpenserImportRowStatus.NEEDS_REVIEW -> "PENDING_REVIEW"
                        ExpenserImportRowStatus.DUPLICATE -> "SKIPPED"
                        ExpenserImportRowStatus.FAILED -> "SKIPPED"
                    },
                    createdAt = now,
                    updatedAt = now
                )
            )
        }

        val currencies = currencyRepo.getAll().first().associateBy { it.code }
        var inserted = 0
        var duplicates = 0
        var failed = 0
        var review = 0

        preparedRows.filter { it.status == ExpenserImportRowStatus.VALID }.forEachIndexed { index, prepared ->
            val row = prepared.row
            val categories = categoryRepo.getAllOnce()
            val category = resolveOrCreateCategory(row, categories, categoryRepo)
            val moneySources = moneySourceRepo.getAllOnce()
            val moneySource = resolveOrCreateMoneySource(row, moneySources, moneySourceRepo)
            if (category == null || moneySource == null) {
                review++
                reviewItemRepo.add(
                    type = "IMPORT_MISSING",
                    title = "Imported expense needs review",
                    message = "Row ${row.rowNumber} could not resolve category or money source",
                    relatedImportBatchId = batchId
                )
                return@forEachIndexed
            }
            val places = placeRepo.getAllOnce()
            val place = resolveOrCreatePlace(row, places, placeRepo, category.id)
            if ((row.placeId.isNotBlank() || row.placeName.isNotBlank()) && place == null) {
                review++
                reviewItemRepo.add(
                    type = "IMPORT_MISSING",
                    title = "Imported expense needs review",
                    message = "Row ${row.rowNumber} could not resolve place",
                    relatedImportBatchId = batchId
                )
                return@forEachIndexed
            }
            val subcategory = resolveOrCreateSubcategory(row, category.id, subcategoryRepo)
            if ((row.subcategoryId.isNotBlank() || row.subcategoryName.isNotBlank()) && subcategory == null) {
                review++
                reviewItemRepo.add(
                    type = "IMPORT_MISSING",
                    title = "Imported expense needs review",
                    message = "Row ${row.rowNumber} could not resolve subcategory",
                    relatedImportBatchId = batchId
                )
                return@forEachIndexed
            }

            val instant = ImportExportSupport.parseInstantFlexible(row.dateTimeText)
            val amountMinor = ImportExportSupport.parseAmountMinor(row.amountText, row.currencyCode, currencies)
            if (instant == null || amountMinor == null || amountMinor <= 0L) {
                failed++
                return@forEachIndexed
            }
            expenseRepo.insert(
                ExpenseEntity(
                    id = row.id.ifBlank { UUID.randomUUID().toString() },
                    amountMinor = amountMinor,
                    currencyCode = row.currencyCode.uppercase(),
                    categoryId = category.id,
                    placeId = place?.id,
                    subcategoryId = subcategory?.id,
                    moneySourceId = moneySource.id,
                    note = row.note.ifBlank { null },
                    expenseDateTime = instant,
                    createdAt = ImportExportSupport.parseInstantFlexible(row.createdAtText) ?: Instant.now(),
                    updatedAt = ImportExportSupport.parseInstantFlexible(row.updatedAtText) ?: Instant.now(),
                    sourceType = row.sourceType.ifBlank { "IMPORT" },
                    linkedToPayId = null,
                    originalAmountMinor = amountMinor,
                    originalCurrencyCode = row.currencyCode.uppercase(),
                    sourceAutoPayId = row.sourceAutoPayId.ifBlank { null },
                    clientSaveId = row.clientSaveId.ifBlank { null }
                )
            )
            inserted++
            savedRowIds[row.rowNumber]?.let { rowId ->
                importBatchRepo.markRowApplied(rowId, "INSERTED", row.id.ifBlank { null })
            }
        }

        preparedRows.filter { it.status == ExpenserImportRowStatus.DUPLICATE }.forEach { prepared ->
            duplicates++
            savedRowIds[prepared.row.rowNumber]?.let { rowId ->
                importBatchRepo.markRowSkipped(rowId)
            }
        }

        preparedRows.filter { it.status == ExpenserImportRowStatus.NEEDS_REVIEW }.forEach {
            review++
            reviewItemRepo.add(
                type = "IMPORT_MISSING",
                title = "Imported expense needs review",
                message = it.message ?: "Row ${it.row.rowNumber} needs review",
                relatedImportBatchId = batchId
            )
        }

        val summary = ImportPreviewSummary(
            rowsTotal = preparedRows.size,
            rowsValid = inserted,
            rowsNeedingReview = review,
            rowsDuplicates = duplicates,
            rowsFailed = failed
        )
        importBatchRepo.markBatchApplied(batchId, inserted, 0, 0, review, duplicates + failed)
        return summary
    }

    private fun resolveRequired(id: String, name: String, values: List<Pair<String, String>>): Boolean {
        if (id.isNotBlank()) {
            return values.any { it.first == id } || name.isNotBlank()
        }
        return name.isNotBlank()
    }

    private fun resolveOptional(id: String, name: String, values: List<Pair<String, String>>): Boolean {
        if (id.isBlank() && name.isBlank()) return true
        return values.any { it.first == id } || values.any { it.second.equals(name, ignoreCase = true) } || name.isNotBlank()
    }

    private suspend fun resolveOrCreateCategory(
        row: ExpenserExpenseCsvRow,
        categories: List<com.davoyans.expenser.domain.model.Category>,
        repo: CategoryRepository
    ): com.davoyans.expenser.domain.model.Category? {
        categories.firstOrNull { it.id == row.categoryId }?.let { return it }
        categories.firstOrNull { it.name.equals(row.categoryName, ignoreCase = true) }?.let { return it }
        return row.categoryName.takeIf { it.isNotBlank() }?.let { repo.add(it) }
    }

    private suspend fun resolveOrCreateMoneySource(
        row: ExpenserExpenseCsvRow,
        sources: List<com.davoyans.expenser.domain.model.MoneySource>,
        repo: MoneySourceRepository
    ): com.davoyans.expenser.domain.model.MoneySource? {
        sources.firstOrNull { it.id == row.moneySourceId }?.let { return it }
        sources.firstOrNull { it.name.equals(row.moneySourceName, ignoreCase = true) }?.let { return it }
        return row.moneySourceName.takeIf { it.isNotBlank() }?.let { repo.add(it, "CASH") }
    }

    private suspend fun resolveOrCreatePlace(
        row: ExpenserExpenseCsvRow,
        places: List<com.davoyans.expenser.domain.model.Place>,
        repo: PlaceRepository,
        categoryId: String
    ): com.davoyans.expenser.domain.model.Place? {
        places.firstOrNull { it.id == row.placeId }?.let { return it }
        places.firstOrNull { it.name.equals(row.placeName, ignoreCase = true) }?.let { return it }
        return row.placeName.takeIf { it.isNotBlank() }?.let { repo.add(categoryId, it) }
    }

    private suspend fun resolveOrCreateSubcategory(
        row: ExpenserExpenseCsvRow,
        categoryId: String,
        repo: SubcategoryRepository
    ): com.davoyans.expenser.domain.model.Subcategory? {
        row.subcategoryId.takeIf { it.isNotBlank() }?.let { id ->
            repo.getById(id)?.let { return it }
        }
        row.subcategoryName.takeIf { it.isNotBlank() }?.let { name ->
            repo.findByNameAndCategory(name, categoryId)?.let { return it }
            return repo.add(categoryId, name)
        }
        return null
    }
}
