package com.davoyans.expenser.ui.bankimport

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.ExpenseEntity
import com.davoyans.expenser.data.entity.ImportBatchEntity
import com.davoyans.expenser.data.entity.ImportRowEntity
import com.davoyans.expenser.data.repository.*
import com.davoyans.expenser.domain.model.MoneySource
import com.davoyans.expenser.util.AppConstants
import com.davoyans.expenser.util.PlaceMatcher
import com.davoyans.expenser.util.PlaceNameNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

// ─── Parsed bank row ──────────────────────────────────────────────────────────

data class BankRow(
    val rowNumber: Int,
    val transactionDate: LocalDateTime?,
    val postingDate: LocalDateTime?,
    val transactionType: String?,
    val counterpartyText: String?,
    val description: String?,
    val transactionAmountText: String?,
    val accountCurrencyAmountText: String?,
    val amountMinor: Long,
    val currencyCode: String,
    val merchantExtracted: String?,
    val isExpense: Boolean,
    val rawLine: String
)

// ─── Match result ─────────────────────────────────────────────────────────────

enum class MatchAction {
    MATCHED_NO_CHANGE, UPDATE_MANUAL_AMOUNT, SUGGEST_INSERT, SKIPPED_INCOME, DUPLICATE
}

data class MatchedRow(
    val bankRow: BankRow,
    val action: MatchAction,
    val matchedExpense: ExpenseEntity?,
    val suggestedCategoryId: String?,
    val suggestedPlaceId: String?,
    val rowHash: String,
    // user decision
    var userSkip: Boolean = false,
    var userUseBank: Boolean = true  // for UPDATE_MANUAL_AMOUNT: use bank amount?
)

// ─── Screen phases ────────────────────────────────────────────────────────────

enum class BankImportPhase {
    IDLE, DETECTING, NEEDS_MAPPING, CONFIRM_SETUP, MATCHING, REVIEW, APPLYING, DONE, ERROR
}

data class CsvColumnMap(
    val dateCol: Int = -1,
    val postingDateCol: Int = -1,
    val amountCol: Int = -1,
    val accountAmountCol: Int = -1,
    val descriptionCol: Int = -1,
    val counterpartyCol: Int = -1,
    val typeCol: Int = -1
)

data class BankImportState(
    val phase: BankImportPhase = BankImportPhase.IDLE,
    val fileName: String = "",
    val fileHash: String = "",
    val isAmeria: Boolean = false,
    val detectedHeaders: List<String> = emptyList(),
    val columnMap: CsvColumnMap = CsvColumnMap(),
    val rawRows: List<List<String>> = emptyList(),
    val detectedYearMonth: String = "",
    val selectedMoneySourceId: String? = null,
    val moneySources: List<MoneySource> = emptyList(),
    val matchedRows: List<MatchedRow> = emptyList(),
    val isDuplicate: Boolean = false,
    val error: String? = null,
    val appliedBatchId: Long? = null
)

// ─── ViewModel ────────────────────────────────────────────────────────────────

class BankCsvImportViewModel(
    private val expenseRepo: ExpenseRepository,
    private val categoryRepo: CategoryRepository,
    private val placeRepo: PlaceRepository,
    private val moneySourceRepo: MoneySourceRepository,
    private val subcategoryRepo: SubcategoryRepository,
    private val importBatchRepo: ImportBatchRepository,
    private val reminderRepo: BankImportReminderRepository,
    private val logRepo: LogRepository,
    private val placeAliasRepo: PlaceAliasRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(BankImportState())
    val state: StateFlow<BankImportState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val sources = moneySourceRepo.getAllOnce().filter { it.isActive }
            _state.update { it.copy(moneySources = sources) }
        }
    }

    fun detectFile(uri: Uri, context: Context) = viewModelScope.launch(Dispatchers.IO) {
        _state.update { it.copy(phase = BankImportPhase.DETECTING) }
        try {
            logRepo.info("BankImport", "bank_import_started")
            val fileName = uri.lastPathSegment ?: "file.csv"
            val bytes = context.contentResolver.openInputStream(uri)?.readBytes()
                ?: return@launch setState(BankImportPhase.ERROR, "Cannot read file")

            // Strip UTF-8 BOM if present
            val content = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte())
                String(bytes.drop(3).toByteArray(), Charsets.UTF_8)
            else
                String(bytes, Charsets.UTF_8)

            val fileHash = sha256(bytes)
            val isDup = importBatchRepo.isFileDuplicate(fileHash)

            val lines = content.lines().filter { it.isNotBlank() }
            if (lines.isEmpty()) return@launch setState(BankImportPhase.ERROR, "File is empty")

            val delimiter = detectDelimiter(lines.first())
            val headers = splitCsvLine(lines.first(), delimiter)
            val rawRows = lines.drop(1).map { splitCsvLine(it, delimiter) }

            val isAmeria = headers.any { h -> h.any { c -> c.code in 0x0531..0x058A } }

            val columnMap = if (isAmeria) {
                CsvColumnMap(
                    dateCol = 0, postingDateCol = 1, typeCol = 2,
                    counterpartyCol = 3, descriptionCol = 4,
                    amountCol = 5, accountAmountCol = 6
                )
            } else {
                autoDetectColumns(headers, rawRows)
            }

            // Detect statement year-month from data rows
            val detectedYm = detectYearMonth(rawRows, columnMap)

            logRepo.info("BankImport", "bank_import_template_detected", if (isAmeria) "Ameria" else "Unknown")

            if (!isAmeria && (columnMap.dateCol < 0 || columnMap.amountCol < 0)) {
                _state.update { it.copy(
                    phase = BankImportPhase.NEEDS_MAPPING,
                    fileName = fileName,
                    fileHash = fileHash,
                    isAmeria = false,
                    detectedHeaders = headers,
                    columnMap = columnMap,
                    rawRows = rawRows,
                    detectedYearMonth = detectedYm,
                    isDuplicate = isDup
                )}
                logRepo.info("BankImport", "bank_import_mapping_required")
            } else {
                _state.update { it.copy(
                    phase = BankImportPhase.CONFIRM_SETUP,
                    fileName = fileName,
                    fileHash = fileHash,
                    isAmeria = isAmeria,
                    detectedHeaders = headers,
                    columnMap = columnMap,
                    rawRows = rawRows,
                    detectedYearMonth = detectedYm,
                    isDuplicate = isDup
                )}
            }
        } catch (e: Exception) {
            logRepo.error("BankImport", "bank_import_failed", e.message)
            setState(BankImportPhase.ERROR, e.message ?: "Parse error")
        }
    }

    fun applyColumnMap(map: CsvColumnMap) {
        val ym = detectYearMonth(_state.value.rawRows, map)
        _state.update { it.copy(phase = BankImportPhase.CONFIRM_SETUP, columnMap = map, detectedYearMonth = ym) }
    }

    fun setMoneySource(id: String?) { _state.update { it.copy(selectedMoneySourceId = id) } }
    fun setYearMonth(ym: String) { _state.update { it.copy(detectedYearMonth = ym) } }

    fun startMatching() = viewModelScope.launch(Dispatchers.IO) {
        _state.update { it.copy(phase = BankImportPhase.MATCHING) }
        try {
            val s = _state.value
            val bankRows = parseRows(s.rawRows, s.columnMap, s.isAmeria)
            val expenseRows = expenseRepo.getAllOnce().filter { !it.isDeleted }
            val categories = categoryRepo.getAllOnce().associateBy { it.id }
            val places = placeRepo.getAllOnce().associateBy { it.id }

            val ym = YearMonth.parse(s.detectedYearMonth.take(7))
            val zone = ZoneId.systemDefault()
            val fromMs = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val toMs = ym.atEndOfMonth().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val periodExpenses = expenseRows.filter { it.expenseDateTime.toEpochMilli() in fromMs..toMs }

            val matched = bankRows.map { row ->
                val hash = rowHash(row)
                if (!row.isExpense) {
                    return@map MatchedRow(row, MatchAction.SKIPPED_INCOME, null, null, null, hash)
                }
                if (importBatchRepo.isRowDuplicate(hash)) {
                    return@map MatchedRow(row, MatchAction.DUPLICATE, null, null, null, hash)
                }
                val match = findMatch(row, periodExpenses, s.selectedMoneySourceId)
                if (match != null) {
                    val bankAmt = row.amountMinor
                    val manualAmt = match.amountMinor
                    if (bankAmt == manualAmt) {
                        MatchedRow(row, MatchAction.MATCHED_NO_CHANGE, match, match.categoryId, match.placeId, hash)
                    } else {
                        MatchedRow(row, MatchAction.UPDATE_MANUAL_AMOUNT, match, match.categoryId, match.placeId, hash)
                    }
                } else {
                    val guessedCat = guessCategoryId(row, categories)
                    val guessedPlace = guessPlaceId(row, places)
                    MatchedRow(row, MatchAction.SUGGEST_INSERT, null, guessedCat, guessedPlace, hash)
                }
            }

            logRepo.info("BankImport", "bank_import_preview_created", "rows=${matched.size}")
            _state.update { it.copy(phase = BankImportPhase.REVIEW, matchedRows = matched) }
        } catch (e: Exception) {
            logRepo.error("BankImport", "bank_import_failed", e.message)
            setState(BankImportPhase.ERROR, e.message ?: "Matching error")
        }
    }

    fun toggleUserSkip(index: Int) {
        _state.update { s ->
            val list = s.matchedRows.toMutableList()
            list[index] = list[index].copy(userSkip = !list[index].userSkip)
            s.copy(matchedRows = list)
        }
    }

    fun toggleUserUseBank(index: Int) {
        _state.update { s ->
            val list = s.matchedRows.toMutableList()
            list[index] = list[index].copy(userUseBank = !list[index].userUseBank)
            s.copy(matchedRows = list)
        }
    }

    fun applyImport() = viewModelScope.launch(Dispatchers.IO) {
        _state.update { it.copy(phase = BankImportPhase.APPLYING) }
        val s = _state.value
        try {
            val now = System.currentTimeMillis()
            val rows = s.matchedRows
            val ym = s.detectedYearMonth.take(7)

            val expenseDates = rows.filter { it.bankRow.isExpense && it.action != MatchAction.SKIPPED_INCOME && it.action != MatchAction.DUPLICATE }
                .mapNotNull { it.bankRow.transactionDate?.toLocalDate() }
            val startDate = expenseDates.minOrNull()?.toString()
            val endDate = expenseDates.maxOrNull()?.toString()

            val batch = ImportBatchEntity(
                sourceType = "BANK_CSV",
                bankTemplateId = if (s.isAmeria) 0L else null,
                bankName = if (s.isAmeria) "Ameria" else null,
                fileName = s.fileName,
                fileHash = s.fileHash,
                targetYearMonth = ym,
                statementStartDate = startDate,
                statementEndDate = endDate,
                moneySourceId = s.selectedMoneySourceId,
                status = "APPLIED",
                rowsTotal = rows.size,
                rowsMatched = rows.count { it.action == MatchAction.MATCHED_NO_CHANGE },
                rowsUpdated = 0,
                rowsSuggested = rows.count { it.action == MatchAction.SUGGEST_INSERT },
                rowsInserted = 0,
                rowsSkipped = rows.count { it.action == MatchAction.SKIPPED_INCOME || it.action == MatchAction.DUPLICATE || it.userSkip },
                createdAt = now,
                appliedAt = now,
                errorMessage = null
            )
            val batchId = importBatchRepo.saveBatch(batch)

            val unknownCatId = categoryRepo.ensureUnknownCategory()
            val allActivePlaces = placeRepo.getActiveCanonicalOnce()
            val allAliases = placeAliasRepo?.getAll() ?: emptyList()
            val defaultMoneySourceId = s.selectedMoneySourceId
                ?: moneySourceRepo.getAllOnce().firstOrNull { it.isActive }?.id ?: ""

            var inserted = 0
            var updated = 0

            val importRowEntities = mutableListOf<ImportRowEntity>()

            rows.forEachIndexed { idx, mr ->
                val row = mr.bankRow
                val rowE = ImportRowEntity(
                    importBatchId = batchId,
                    rowNumber = row.rowNumber,
                    transactionDate = row.transactionDate?.toString() ?: "",
                    postingDate = row.postingDate?.toString(),
                    amountMinor = row.amountMinor,
                    currencyCode = row.currencyCode,
                    originalTransactionAmountText = row.transactionAmountText,
                    accountCurrencyAmountText = row.accountCurrencyAmountText,
                    description = row.description,
                    merchantText = row.merchantExtracted,
                    counterpartyText = row.counterpartyText,
                    placeText = row.merchantExtracted ?: row.counterpartyText,
                    transactionType = row.transactionType,
                    rowHash = mr.rowHash,
                    matchedExpenseId = mr.matchedExpense?.id,
                    createdExpenseId = null,
                    previousExpenseAmountMinor = mr.matchedExpense?.amountMinor,
                    previousExpenseCurrencyCode = mr.matchedExpense?.currencyCode,
                    action = mr.action.name,
                    status = when {
                        mr.userSkip || mr.action == MatchAction.SKIPPED_INCOME || mr.action == MatchAction.DUPLICATE -> "SKIPPED"
                        else -> "APPLIED"
                    },
                    createdAt = now,
                    updatedAt = now
                )

                when {
                    mr.userSkip || mr.action == MatchAction.SKIPPED_INCOME || mr.action == MatchAction.DUPLICATE -> {
                        importRowEntities.add(rowE)
                    }
                    mr.action == MatchAction.MATCHED_NO_CHANGE -> {
                        importRowEntities.add(rowE)
                    }
                    mr.action == MatchAction.UPDATE_MANUAL_AMOUNT && mr.matchedExpense != null && mr.userUseBank -> {
                        val existing = mr.matchedExpense
                        val updated_entity = existing.copy(
                            amountMinor = row.amountMinor,
                            currencyCode = row.currencyCode,
                            updatedAt = Instant.now()
                        )
                        expenseRepo.update(updated_entity)
                        updated++
                        importRowEntities.add(rowE)
                    }
                    mr.action == MatchAction.SUGGEST_INSERT -> {
                        val merchantRaw = row.merchantExtracted ?: row.counterpartyText ?: row.description ?: "Imported"
                        val norm = PlaceNameNormalizer.normalize(merchantRaw)
                        var placeId = mr.suggestedPlaceId
                        if (placeId == null) {
                            val matchResult = PlaceMatcher.findBestMatch(merchantRaw, allActivePlaces, allAliases)
                            placeId = when {
                                matchResult != null && matchResult.action == PlaceMatcher.MatchAction.AUTO_USE -> {
                                    // Learn alias so next import maps automatically
                                    placeRepo.learnAlias(matchResult.candidatePlaceId, merchantRaw, "IMPORT")
                                    matchResult.candidatePlaceId
                                }
                                else -> {
                                    val displayName = norm.displayCandidate.ifBlank { merchantRaw }
                                    val newPlace = placeRepo.add(name = displayName, categoryId = unknownCatId)
                                    placeRepo.learnAlias(newPlace.id, merchantRaw, "IMPORT")
                                    newPlace.id
                                }
                            }
                        }
                        val merchantName = merchantRaw
                        val expId = UUID.randomUUID().toString()
                        val expense = ExpenseEntity(
                            id = expId,
                            amountMinor = row.amountMinor,
                            currencyCode = row.currencyCode,
                            categoryId = unknownCatId,
                            placeId = placeId,
                            subcategoryId = null,
                            moneySourceId = defaultMoneySourceId,
                            note = row.description?.takeIf { it.isNotBlank() },
                            expenseDateTime = row.transactionDate?.atZone(ZoneId.systemDefault())?.toInstant()
                                ?: Instant.now(),
                            createdAt = Instant.now(),
                            updatedAt = Instant.now(),
                            sourceType = "IMPORT",
                            linkedToPayId = null,
                            originalAmountMinor = row.amountMinor,
                            originalCurrencyCode = row.currencyCode
                        )
                        expenseRepo.insert(expense)
                        inserted++
                        importRowEntities.add(rowE.copy(createdExpenseId = expId))
                    }
                    else -> importRowEntities.add(rowE)
                }
            }

            importBatchRepo.saveRows(importRowEntities)
            importBatchRepo.markBatchApplied(
                batchId,
                ins = inserted,
                upd = updated,
                matched = rows.count { it.action == MatchAction.MATCHED_NO_CHANGE },
                suggested = rows.count { it.action == MatchAction.SUGGEST_INSERT && !it.userSkip },
                skipped = rows.count { it.userSkip || it.action == MatchAction.SKIPPED_INCOME || it.action == MatchAction.DUPLICATE }
            )

            // Mark reminder done if we imported for the correct month and money source
            s.selectedMoneySourceId?.let { msId ->
                reminderRepo.markDoneByImport(ym, msId, batchId)
            }

            logRepo.info("BankImport", "bank_import_applied", "batchId=$batchId ins=$inserted upd=$updated")
            _state.update { it.copy(phase = BankImportPhase.DONE, appliedBatchId = batchId) }
        } catch (e: Exception) {
            logRepo.error("BankImport", "bank_import_failed", e.message)
            setState(BankImportPhase.ERROR, e.message ?: "Apply error")
        }
    }

    fun reset() { _state.value = BankImportState(moneySources = _state.value.moneySources) }

    // ── Parsing ───────────────────────────────────────────────────────────────

    private fun parseRows(rawRows: List<List<String>>, map: CsvColumnMap, isAmeria: Boolean): List<BankRow> {
        return rawRows.mapIndexedNotNull { idx, cols ->
            try {
                val transDateStr = cols.getOrElse(map.dateCol) { "" }.trim().removeSurrounding("\"")
                val postDateStr = if (map.postingDateCol >= 0) cols.getOrElse(map.postingDateCol) { "" }.trim().removeSurrounding("\"") else ""
                val typeStr = if (map.typeCol >= 0) cols.getOrElse(map.typeCol) { "" }.trim().removeSurrounding("\"") else ""
                val counterparty = if (map.counterpartyCol >= 0) cols.getOrElse(map.counterpartyCol) { "" }.trim().removeSurrounding("\"") else ""
                val desc = if (map.descriptionCol >= 0) cols.getOrElse(map.descriptionCol) { "" }.trim().removeSurrounding("\"") else ""
                val txAmtTxt = if (map.amountCol >= 0) cols.getOrElse(map.amountCol) { "" }.trim().removeSurrounding("\"") else ""
                val accAmtTxt = if (map.accountAmountCol >= 0) cols.getOrElse(map.accountAmountCol) { "" }.trim().removeSurrounding("\"") else ""

                val primaryAmtTxt = accAmtTxt.ifBlank { txAmtTxt }
                if (primaryAmtTxt.isBlank()) return@mapIndexedNotNull null

                val (amtValue, currency) = parseAmount(primaryAmtTxt) ?: return@mapIndexedNotNull null
                val isExpense = amtValue < BigDecimal.ZERO

                val amountMinor = amtValue.abs().let { v ->
                    if (currency == "AMD") v.setScale(0, RoundingMode.HALF_UP).toLong()
                    else v.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).toLong()
                }

                val transDate = if (isAmeria) parseAmeriaDate(transDateStr) else parseGenericDate(transDateStr)
                val postDate = if (isAmeria) parseAmeriaDate(postDateStr) else parseGenericDate(postDateStr)

                val merchant = extractMerchant(desc, counterparty, isAmeria)

                BankRow(
                    rowNumber = idx + 1,
                    transactionDate = transDate,
                    postingDate = postDate,
                    transactionType = typeStr.takeIf { it.isNotBlank() },
                    counterpartyText = counterparty.takeIf { it.isNotBlank() },
                    description = desc.takeIf { it.isNotBlank() },
                    transactionAmountText = txAmtTxt.takeIf { it.isNotBlank() },
                    accountCurrencyAmountText = accAmtTxt.takeIf { it.isNotBlank() },
                    amountMinor = amountMinor,
                    currencyCode = currency,
                    merchantExtracted = merchant,
                    isExpense = isExpense,
                    rawLine = cols.joinToString(",")
                )
            } catch (_: Exception) { null }
        }
    }

    // ── Matching ──────────────────────────────────────────────────────────────

    private fun findMatch(row: BankRow, expenses: List<ExpenseEntity>, moneySourceId: String?): ExpenseEntity? {
        if (moneySourceId == null) return null  // must know which card to match against
        val rowDateTime = row.transactionDate ?: return null
        val rowMs = rowDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val twoHoursMs = 2L * 60 * 60 * 1000
        // ~$2 in minor units: AMD has no decimals (1 minor=1 AMD, ~800 AMD≈$2); others are cent-based ($2=200 minor)
        val threshold = if (row.currencyCode == "AMD") 1000L else 200L

        val candidates = expenses.filter { e ->
            val timeDiff = kotlin.math.abs(e.expenseDateTime.toEpochMilli() - rowMs)
            e.moneySourceId == moneySourceId && e.currencyCode == row.currencyCode && timeDiff <= twoHoursMs
        }
        if (candidates.isEmpty()) return null
        return candidates.minByOrNull { e ->
            kotlin.math.abs(e.amountMinor - row.amountMinor)
        }?.takeIf { e ->
            kotlin.math.abs(e.amountMinor - row.amountMinor) <= threshold
        }
    }

    private fun guessCategoryId(row: BankRow, categories: Map<String, com.davoyans.expenser.domain.model.Category>): String? {
        val text = "${row.merchantExtracted ?: ""} ${row.description ?: ""} ${row.counterpartyText ?: ""}".lowercase()
        return when {
            text.contains("supermarket") || text.contains("market") || text.contains("yerevan city") || text.contains("sas") -> categories.values.firstOrNull { it.name == "Սնունդ" }?.id
            text.contains("restaurant") || text.contains("cafe") || text.contains("hamov") || text.contains("tnak") -> categories.values.firstOrNull { it.name == "Սնունդ" }?.id
            text.contains("pharmacy") || text.contains("apteka") || text.contains("aptek") -> categories.values.firstOrNull { it.name == "Առողջություն" }?.id
            text.contains("sport") || text.contains("fitness") -> categories.values.firstOrNull { it.name == "Ժամանց" }?.id
            text.contains("fuel") || text.contains("petrol") || text.contains("gas station") -> categories.values.firstOrNull { it.name == "Տրանսպորտ" }?.id
            text.contains("amazon") || text.contains("subscription") || text.contains("apple") || text.contains("google") -> categories.values.firstOrNull { it.name == "Վճարներ" }?.id
            text.contains("tax") || text.contains("percent") || text.contains("fee") || text.contains("tarkov") -> categories.values.firstOrNull { it.name == "Վճարներ" }?.id
            else -> null
        }
    }

    private fun guessPlaceId(row: BankRow, places: Map<String, com.davoyans.expenser.domain.model.Place>): String? {
        val merchant = row.merchantExtracted ?: return null
        return places.values.firstOrNull { it.name.equals(merchant, ignoreCase = true) }?.id
    }

    // ── Format detection ──────────────────────────────────────────────────────

    private fun detectDelimiter(headerLine: String): Char {
        val commas = headerLine.count { it == ',' }
        val semis = headerLine.count { it == ';' }
        val tabs = headerLine.count { it == '\t' }
        return when {
            semis > commas && semis > tabs -> ';'
            tabs > commas && tabs > semis -> '\t'
            else -> ','
        }
    }

    private fun autoDetectColumns(headers: List<String>, rows: List<List<String>>): CsvColumnMap {
        var dateCol = -1
        var amountCol = -1
        var descCol = -1
        var counterpartyCol = -1

        headers.forEachIndexed { i, h ->
            val hl = h.lowercase()
            if (dateCol < 0 && (hl.contains("date") || hl.contains("time") || hl.contains("ամս"))) dateCol = i
            if (amountCol < 0 && (hl.contains("amount") || hl.contains("sum") || hl.contains("գumар") || hl.contains("total"))) amountCol = i
            if (descCol < 0 && (hl.contains("descr") || hl.contains("detail") || hl.contains("note") || hl.contains("narr"))) descCol = i
            if (counterpartyCol < 0 && (hl.contains("merchant") || hl.contains("benefic") || hl.contains("counter"))) counterpartyCol = i
        }

        // Fallback: scan sample rows to detect date/amount columns by value pattern
        if (rows.isNotEmpty() && (dateCol < 0 || amountCol < 0)) {
            val sample = rows.take(5)
            headers.indices.forEach { i ->
                val vals = sample.mapNotNull { it.getOrNull(i) }.filter { it.isNotBlank() }
                if (dateCol < 0 && vals.all { looksLikeDate(it) }) dateCol = i
                if (amountCol < 0 && vals.all { looksLikeAmount(it) }) amountCol = i
            }
        }
        return CsvColumnMap(dateCol = dateCol, amountCol = amountCol, descriptionCol = descCol, counterpartyCol = counterpartyCol)
    }

    private fun detectYearMonth(rows: List<List<String>>, map: CsvColumnMap): String {
        if (map.dateCol < 0) return YearMonth.now().minusMonths(1).toString()
        val dates = rows.take(30).mapNotNull {
            it.getOrNull(map.dateCol)?.trim()?.removeSurrounding("\"")
        }.mapNotNull { parseAmeriaDate(it)?.toLocalDate() ?: parseGenericDate(it)?.toLocalDate() }
        val ym = dates.maxOrNull()?.let { YearMonth.from(it) } ?: YearMonth.now().minusMonths(1)
        return ym.toString()
    }

    // ── Parsers ───────────────────────────────────────────────────────────────

    private val ameriaDateFmt = DateTimeFormatter.ofPattern("dd/MM/yy, HH:mm")

    private fun parseAmeriaDate(s: String): LocalDateTime? = try {
        LocalDateTime.parse(s.trim(), ameriaDateFmt)
    } catch (_: Exception) { null }

    private fun parseGenericDate(s: String): LocalDateTime? {
        val fmts = listOf(
            "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd", "dd/MM/yyyy", "dd/MM/yy",
            "MM/dd/yyyy", "d MMM yyyy", "dd.MM.yyyy"
        )
        for (fmt in fmts) {
            try {
                return if (fmt.contains("HH")) LocalDateTime.parse(s.trim(), DateTimeFormatter.ofPattern(fmt))
                else LocalDate.parse(s.trim(), DateTimeFormatter.ofPattern(fmt)).atStartOfDay()
            } catch (_: Exception) {}
        }
        return null
    }

    private fun parseAmount(s: String): Pair<BigDecimal, String>? {
        val cleaned = s.trim().removeSurrounding("\"")
        val negative = cleaned.startsWith("-")
        val positive = cleaned.startsWith("+")
        val sign = if (negative) BigDecimal("-1") else BigDecimal("1")

        // Extract currency code (3 uppercase letters at end or start)
        val currencyRegex = Regex("[A-Z]{3}")
        val currencyMatch = currencyRegex.find(cleaned)
        val currency = currencyMatch?.value ?: "AMD"

        // Remove sign, currency, spaces, thousand separators
        val numPart = cleaned.replace("+", "").replace("-", "")
            .replace(currency, "").replace(",", "").replace(" ", "").trim()

        val value = numPart.toBigDecimalOrNull() ?: return null
        return Pair(value.multiply(sign), currency)
    }

    private fun extractMerchant(description: String, counterparty: String, isAmeria: Boolean): String? {
        if (description.isBlank() && counterparty.isBlank()) return null

        if (isAmeria && description.isNotBlank()) {
            // Ameria format: "Ք: MERCHANT CITY AM DIGITS" or just the Armenian text
            var text = description
            // Strip Armenian card prefix characters (Ք:, Q:, etc.)
            text = text.replace(Regex("^[Ք Q]:?\\s*"), "").trim()

            // Remove trailing reference codes: city + AM + digits
            text = text.replace(Regex("\\s+[A-Z]+\\s+AM\\s+\\d[\\d ]*$"), "").trim()

            // Remove trailing pure digit sequences
            text = text.replace(Regex("\\s+\\d[\\d ]{2,}$"), "").trim()

            // Remove duplicate words
            val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
            val deduped = words.distinct()

            // Remove known Armenian cities at end
            val cities = setOf("YEREVAN", "GYUMRI", "VANADZOR", "ABOVYAN", "IJEVAN", "KAPAN", "HRAZDAN")
            val final = deduped.filter { it !in cities }

            val result = final.joinToString(" ").trim()
            return result.takeIf { it.isNotBlank() }
        }

        // For unknown format, try description first then counterparty
        return description.takeIf { it.isNotBlank() } ?: counterparty.takeIf { it.isNotBlank() }
    }

    private fun looksLikeDate(s: String): Boolean =
        Regex("\\d{2}[/.-]\\d{2}[/.-]\\d{2,4}").containsMatchIn(s) ||
        Regex("\\d{4}-\\d{2}-\\d{2}").containsMatchIn(s)

    private fun looksLikeAmount(s: String): Boolean =
        Regex("[+-]?\\d[\\d,. ]*[A-Z]{0,3}").matches(s.trim())

    private fun rowHash(row: BankRow): String {
        val key = "${row.transactionDate}|${row.amountMinor}|${row.currencyCode}|${row.description}|${row.counterpartyText}"
        return sha256(key.toByteArray())
    }

    private fun sha256(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun setState(phase: BankImportPhase, error: String?) {
        _state.update { it.copy(phase = phase, error = error) }
    }

    private fun splitCsvLine(line: String, delimiter: Char = ','): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == delimiter && !inQuotes -> { result.add(cur.toString()); cur.clear() }
                else -> cur.append(ch)
            }
        }
        result.add(cur.toString())
        return result
    }
}

// ─── Screen ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BankCsvImportScreen(vm: BankCsvImportViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { vm.detectFile(it, context) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bank CSV Import") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (state.phase) {
                BankImportPhase.IDLE -> IdleScreen(onPickFile = { filePicker.launch("*/*") })
                BankImportPhase.DETECTING -> LoadingScreen("Detecting format…")
                BankImportPhase.NEEDS_MAPPING -> MappingScreen(state, vm)
                BankImportPhase.CONFIRM_SETUP -> SetupScreen(state, vm)
                BankImportPhase.MATCHING -> LoadingScreen("Matching with your expenses…")
                BankImportPhase.REVIEW -> ReviewScreen(state, vm)
                BankImportPhase.APPLYING -> LoadingScreen("Applying import…")
                BankImportPhase.DONE -> DoneScreen(state, onDone = { vm.reset(); onBack() })
                BankImportPhase.ERROR -> ErrorScreen(state.error ?: "Unknown error", onRetry = { vm.reset() })
            }
        }
    }
}

@Composable
private fun IdleScreen(onPickFile: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(32.dp))
        Icon(Icons.Default.AccountBalance, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Bank CSV Import", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Import bank statement CSV to fill missing expenses. The app will detect Ameria/MyAmeria format automatically, or you can map columns manually.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("How to use:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                listOf(
                    "1. Open your bank app (MyAmeria, etc.)",
                    "2. Export CSV statement for last month",
                    "3. Select the CSV file here",
                    "4. Review and confirm matching"
                ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
        Button(onClick = onPickFile, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.FolderOpen, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Select Bank CSV File")
        }
    }
}

@Composable
private fun LoadingScreen(message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator()
            Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MappingScreen(state: BankImportState, vm: BankCsvImportViewModel) {
    var dateCol by remember { mutableIntStateOf(state.columnMap.dateCol) }
    var amountCol by remember { mutableIntStateOf(state.columnMap.amountCol) }
    var accAmountCol by remember { mutableIntStateOf(state.columnMap.accountAmountCol) }
    var descCol by remember { mutableIntStateOf(state.columnMap.descriptionCol) }
    var counterpartyCol by remember { mutableIntStateOf(state.columnMap.counterpartyCol) }

    val headers = state.detectedHeaders
    val headerOptions = listOf(-1 to "— None —") + headers.mapIndexed { i, h -> i to "$i: $h" }

    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Map CSV Columns", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("We couldn't auto-detect all columns. Please map them:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        ColumnPicker("Date column *", headerOptions, dateCol) { dateCol = it }
        ColumnPicker("Amount column *", headerOptions, amountCol) { amountCol = it }
        ColumnPicker("Account currency amount", headerOptions, accAmountCol) { accAmountCol = it }
        ColumnPicker("Description / place", headerOptions, descCol) { descCol = it }
        ColumnPicker("Counterparty / merchant", headerOptions, counterpartyCol) { counterpartyCol = it }

        Button(
            onClick = {
                vm.applyColumnMap(CsvColumnMap(
                    dateCol = dateCol, amountCol = amountCol,
                    accountAmountCol = accAmountCol, descriptionCol = descCol,
                    counterpartyCol = counterpartyCol
                ))
            },
            enabled = dateCol >= 0 && amountCol >= 0,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Continue") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnPicker(label: String, options: List<Pair<Int, String>>, selected: Int, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second ?: "— None —"
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selectedLabel, onValueChange = {}, readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(), singleLine = true
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (idx, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { onSelect(idx); expanded = false })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SetupScreen(state: BankImportState, vm: BankCsvImportViewModel) {
    var selectedSourceId by remember { mutableStateOf(state.selectedMoneySourceId) }
    var ymText by remember { mutableStateOf(state.detectedYearMonth.take(7)) }
    var sourceExpanded by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.isAmeria) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    Text("Ameria/MyAmeria CSV detected", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (state.isDuplicate) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text("Warning: This file was already imported.", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
        }

        Text("File: ${state.fileName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Rows: ${state.rawRows.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        OutlinedTextField(
            value = ymText,
            onValueChange = { ymText = it },
            label = { Text("Statement month (YYYY-MM)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        ExposedDropdownMenuBox(expanded = sourceExpanded, onExpandedChange = { sourceExpanded = it }) {
            val srcLabel = state.moneySources.firstOrNull { it.id == selectedSourceId }?.let { "${it.name} (${it.type})" } ?: "— Select money source —"
            OutlinedTextField(
                value = srcLabel, onValueChange = {}, readOnly = true,
                label = { Text("Card / Bank account") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(sourceExpanded) },
                modifier = Modifier.fillMaxWidth().menuAnchor(), singleLine = true
            )
            ExposedDropdownMenu(expanded = sourceExpanded, onDismissRequest = { sourceExpanded = false }) {
                DropdownMenuItem(text = { Text("— None —") }, onClick = { selectedSourceId = null; sourceExpanded = false })
                state.moneySources.forEach { src ->
                    DropdownMenuItem(
                        text = { Text("${src.name} (${src.type})") },
                        onClick = { selectedSourceId = src.id; sourceExpanded = false }
                    )
                }
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Warning, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                Text(
                    "After import, review your expenses carefully — there may be duplicates if you already entered some transactions manually.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
        Button(
            onClick = {
                vm.setMoneySource(selectedSourceId)
                vm.setYearMonth(ymText)
                vm.startMatching()
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = ymText.matches(Regex("\\d{4}-\\d{2}"))
        ) { Text("Preview & Match") }
    }
}

@Composable
private fun ReviewScreen(state: BankImportState, vm: BankCsvImportViewModel) {
    val rows = state.matchedRows
    val srcName = state.moneySources.firstOrNull { it.id == state.selectedMoneySourceId }?.name ?: "—"

    val exact = rows.count { it.action == MatchAction.MATCHED_NO_CHANGE }
    val differs = rows.filter { it.action == MatchAction.UPDATE_MANUAL_AMOUNT }
    val missing = rows.filter { it.action == MatchAction.SUGGEST_INSERT && !it.userSkip }
    val skippedIncome = rows.count { it.action == MatchAction.SKIPPED_INCOME }
    val duplicates = rows.count { it.action == MatchAction.DUPLICATE }

    Column(Modifier.fillMaxSize()) {
        // Summary header
        Surface(color = MaterialTheme.colorScheme.primaryContainer) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Import Preview · ${state.detectedYearMonth.take(7)} · $srcName",
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    SummaryChip("Total", rows.size.toString())
                    SummaryChip("Matched", exact.toString(), Color(0xFF43A047))
                    SummaryChip("Differs", differs.size.toString(), MaterialTheme.colorScheme.tertiary)
                    SummaryChip("Missing", missing.size.toString(), MaterialTheme.colorScheme.secondary)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    SummaryChip("Income skip", skippedIncome.toString(), MaterialTheme.colorScheme.onSurfaceVariant)
                    SummaryChip("Duplicate", duplicates.toString(), MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        LazyColumn(Modifier.weight(1f)) {
            // Amount differs section
            if (differs.isNotEmpty()) {
                item { ReviewSectionHeader("Amount differs (${differs.size})") }
                items(differs) { mr ->
                    val idx = rows.indexOf(mr)
                    DiffersRow(mr, onToggleUseBank = { vm.toggleUserUseBank(idx) }, onSkip = { vm.toggleUserSkip(idx) })
                }
            }
            // Missing section
            if (missing.isNotEmpty()) {
                item { ReviewSectionHeader("Missing expenses (${missing.size})") }
                items(missing) { mr ->
                    val idx = rows.indexOf(mr)
                    MissingRow(mr, onSkip = { vm.toggleUserSkip(idx) })
                }
            }
            // Skipped/duplicates summary
            if (exact > 0 || skippedIncome > 0 || duplicates > 0) {
                item { ReviewSectionHeader("Summary") }
                item {
                    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (exact > 0) Text("$exact rows match exactly — no changes needed", style = MaterialTheme.typography.bodySmall)
                            if (skippedIncome > 0) Text("$skippedIncome income/credit rows skipped", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (duplicates > 0) Text("$duplicates duplicate rows skipped", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }

        // Confirm bar
        Surface(shadowElevation = 8.dp) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.reset() }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(onClick = { vm.applyImport() }, modifier = Modifier.weight(2f)) {
                    Icon(Icons.Default.CloudUpload, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Apply Import")
                }
            }
        }
    }
}

@Composable
private fun SummaryChip(label: String, value: String, color: Color = Color.Unspecified) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$label:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f))
        Text(value, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            color = if (color != Color.Unspecified) color else MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun ReviewSectionHeader(title: String) {
    Text(title, Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun DiffersRow(mr: MatchedRow, onToggleUseBank: () -> Unit, onSkip: () -> Unit) {
    val row = mr.bankRow
    val existing = mr.matchedExpense
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            .background(if (mr.userSkip) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(row.merchantExtracted ?: row.description ?: "—", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text("Date: ${row.transactionDate?.toLocalDate()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Manual: ${existing?.amountMinor ?: "?"} ${existing?.currencyCode ?: ""}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Bank: ${row.amountMinor} ${row.currencyCode}",
                        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }
            }
            if (!mr.userSkip) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mr.userUseBank,
                        onClick = onToggleUseBank,
                        label = { Text("Use bank amount", style = MaterialTheme.typography.labelSmall) }
                    )
                    OutlinedButton(onClick = onSkip, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                        Text("Skip", style = MaterialTheme.typography.labelSmall)
                    }
                }
            } else {
                Text("Skipped", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onSkip) { Text("Undo", style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}

@Composable
private fun MissingRow(mr: MatchedRow, onSkip: () -> Unit) {
    val row = mr.bankRow
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(row.merchantExtracted ?: row.description ?: "—", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("${row.amountMinor} ${row.currencyCode}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Text("Date: ${row.transactionDate?.toLocalDate() ?: "—"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            row.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (!mr.userSkip) {
                OutlinedButton(onClick = onSkip, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("Skip this expense", style = MaterialTheme.typography.labelSmall)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Skipped", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = onSkip) { Text("Undo") }
                }
            }
        }
    }
}

@Composable
private fun DoneScreen(state: BankImportState, onDone: () -> Unit) {
    val inserted = state.matchedRows.count { it.action == MatchAction.SUGGEST_INSERT && !it.userSkip }
    val updated = state.matchedRows.count { it.action == MatchAction.UPDATE_MANUAL_AMOUNT && it.userUseBank && !it.userSkip }
    val skipped = state.matchedRows.count { it.userSkip || it.action == MatchAction.SKIPPED_INCOME || it.action == MatchAction.DUPLICATE }

    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(32.dp))
        Icon(Icons.Default.CheckCircle, null, Modifier.size(64.dp), tint = Color(0xFF43A047))
        Text("Import Complete", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF1B5E20).copy(alpha = 0.1f))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ResultLine("Inserted expenses", "$inserted", Color(0xFF43A047))
                ResultLine("Amount updates applied", "$updated", MaterialTheme.colorScheme.tertiary)
                ResultLine("Rows skipped", "$skipped", MaterialTheme.colorScheme.onSurfaceVariant)
                state.appliedBatchId?.let { ResultLine("Batch ID", "#$it", MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Done") }
    }
}

@Composable
private fun ResultLine(label: String, value: String, color: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun ErrorScreen(error: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(32.dp))
        Icon(Icons.Default.ErrorOutline, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.error)
        Text("Import Failed", style = MaterialTheme.typography.headlineSmall)
        Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onRetry) { Text("Try Again") }
    }
}
