package com.davoyans.expenser.ui.photoimport

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.ExpenseEntity
import com.davoyans.expenser.data.entity.ImportBatchEntity
import com.davoyans.expenser.data.entity.ImportRowEntity
import com.davoyans.expenser.data.repository.*
import com.davoyans.expenser.domain.model.Category
import com.davoyans.expenser.domain.model.CurrencyCode
import com.davoyans.expenser.domain.model.MoneySource
import com.davoyans.expenser.domain.model.Subcategory
import com.davoyans.expenser.util.AppConstants
import com.davoyans.expenser.util.ImportPlaceCategoryResolver
import com.davoyans.expenser.util.PlaceMatcher
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class PhotoRow(
    val rowNumber: Int,
    val transactionDate: LocalDate?,
    val merchantExtracted: String,
    val amountMinor: Long,
    val currencyCode: String,
    val rawText: String
)

enum class PhotoMatchAction { MATCHED_NO_CHANGE, SUGGEST_INSERT, DUPLICATE }

data class PhotoMatchedRow(
    val row: PhotoRow,
    val action: PhotoMatchAction,
    val matchedExpense: ExpenseEntity?,
    val suggestedPlaceId: String?,
    val rowHash: String,
    val previewCategoryId: String? = null,
    val previewSubcategoryId: String? = null,
    val userSkip: Boolean = false,
    val overrideCategoryId: String? = null,
    val overrideSubcategoryId: String? = null
)

enum class PhotoImportPhase { IDLE, RECOGNIZING, CONFIRM_YEAR, MATCHING, REVIEW, APPLYING, DONE, ERROR }

data class PhotoImportState(
    val phase: PhotoImportPhase = PhotoImportPhase.IDLE,
    val imageUri: Uri? = null,
    val imageHash: String? = null,
    val year: Int = LocalDate.now().year,
    val moneySources: List<MoneySource> = emptyList(),
    val selectedMoneySourceId: String? = null,
    val categories: List<Category> = emptyList(),
    val subcategoriesByCategory: Map<String, List<Subcategory>> = emptyMap(),
    val unknownCategoryId: String = AppConstants.UNKNOWN_CATEGORY_ID,
    val matchedRows: List<PhotoMatchedRow> = emptyList(),
    val error: String? = null,
    val appliedBatchId: Long? = null
)

class PhotoImportViewModel(
    private val expenseRepo: ExpenseRepository,
    private val categoryRepo: CategoryRepository,
    private val placeRepo: PlaceRepository,
    private val subcategoryRepo: SubcategoryRepository,
    private val moneySourceRepo: MoneySourceRepository,
    private val placeAliasRepo: PlaceAliasRepository? = null,
    private val placeUsageRepo: PlaceUsageRepository? = null,
    private val importBatchRepo: ImportBatchRepository,
    private val logRepo: LogRepository
) : ViewModel() {

    private val _state = MutableStateFlow(PhotoImportState())
    val state: StateFlow<PhotoImportState> = _state.asStateFlow()

    private var recognizedRows: List<PhotoRow> = emptyList()

    fun start(uri: Uri, context: Context) = viewModelScope.launch(Dispatchers.IO) {
        _state.update { PhotoImportState(phase = PhotoImportPhase.RECOGNIZING, imageUri = uri) }
        try {
            val sources = moneySourceRepo.getActiveOnce()
            val cats = categoryRepo.getAllOnce().filter { it.isActive && it.id != AppConstants.UNKNOWN_CATEGORY_ID }
            val subcatsByCategory = cats.associate { it.id to subcategoryRepo.getAllByCategoryOnce(it.id).filter { s -> s.isActive } }

            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Could not read image")
            val imageHash = sha256(bytes)

            val bitmap = decodeBitmap(context, uri) ?: throw IllegalStateException("Could not decode image")
            val text = recognizeText(bitmap)
            val defaultYear = LocalDate.now().year
            recognizedRows = parseRows(text, defaultYear)

            _state.update {
                it.copy(
                    phase = PhotoImportPhase.CONFIRM_YEAR,
                    imageHash = imageHash,
                    year = defaultYear,
                    moneySources = sources,
                    selectedMoneySourceId = sources.firstOrNull()?.id,
                    categories = cats,
                    subcategoriesByCategory = subcatsByCategory
                )
            }
            logRepo.info("PhotoImport", "photo_import_recognized", "rows=${recognizedRows.size}")
        } catch (e: Exception) {
            logRepo.error("PhotoImport", "photo_import_recognize_failed", e.message)
            _state.update { it.copy(phase = PhotoImportPhase.ERROR, error = e.message ?: "Could not read image") }
        }
    }

    fun setYear(year: Int) {
        _state.update { it.copy(year = year) }
        recognizedRows = recognizedRows.map { it.copy(transactionDate = it.transactionDate?.withYear(year)) }
    }

    fun setMoneySource(id: String) {
        _state.update { it.copy(selectedMoneySourceId = id) }
    }

    fun confirmYearAndMatch() = viewModelScope.launch(Dispatchers.IO) {
        _state.update { it.copy(phase = PhotoImportPhase.MATCHING) }
        try {
            val yearAdjusted = recognizedRows.map { row ->
                if (row.transactionDate != null) row else row
            }
            val matched = classifyRows(yearAdjusted)
            _state.update { it.copy(phase = PhotoImportPhase.REVIEW, matchedRows = matched) }
        } catch (e: Exception) {
            logRepo.error("PhotoImport", "photo_import_match_failed", e.message)
            _state.update { it.copy(phase = PhotoImportPhase.ERROR, error = e.message ?: "Matching error") }
        }
    }

    fun toggleUserSkip(index: Int) {
        _state.update { s ->
            val list = s.matchedRows.toMutableList()
            list[index] = list[index].copy(userSkip = !list[index].userSkip)
            s.copy(matchedRows = list)
        }
    }

    fun setRowCategory(index: Int, categoryId: String?, subcategoryId: String?) {
        _state.update { s ->
            val list = s.matchedRows.toMutableList()
            list[index] = list[index].copy(overrideCategoryId = categoryId, overrideSubcategoryId = subcategoryId)
            s.copy(matchedRows = list)
        }
    }

    fun applyImport() = viewModelScope.launch(Dispatchers.IO) {
        _state.update { it.copy(phase = PhotoImportPhase.APPLYING) }
        val s = _state.value
        try {
            val now = System.currentTimeMillis()
            val rows = s.matchedRows
            val unknownCatId = categoryRepo.ensureUnknownCategory()
            val allActivePlaces = placeRepo.getActiveCanonicalOnce()
            val allAliases = placeAliasRepo?.getAll() ?: emptyList()
            val defaultMoneySourceId = s.selectedMoneySourceId
                ?: moneySourceRepo.getAllOnce().firstOrNull { it.isActive }?.id ?: ""

            val months = rows.mapNotNull { it.row.transactionDate?.monthValue }
            val targetMonth = months.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: LocalDate.now().monthValue
            val targetYearMonth = "%04d-%02d".format(s.year, targetMonth)

            val batch = ImportBatchEntity(
                sourceType = "PHOTO_IMPORT",
                bankTemplateId = null,
                bankName = null,
                fileName = s.imageUri?.lastPathSegment ?: "photo_import",
                fileHash = s.imageHash ?: UUID.randomUUID().toString(),
                targetYearMonth = targetYearMonth,
                statementStartDate = rows.mapNotNull { it.row.transactionDate }.minOrNull()?.toString(),
                statementEndDate = rows.mapNotNull { it.row.transactionDate }.maxOrNull()?.toString(),
                moneySourceId = s.selectedMoneySourceId,
                status = "APPLIED",
                rowsTotal = rows.size,
                rowsMatched = rows.count { it.action == PhotoMatchAction.MATCHED_NO_CHANGE },
                rowsUpdated = 0,
                rowsSuggested = rows.count { it.action == PhotoMatchAction.SUGGEST_INSERT },
                rowsInserted = 0,
                rowsSkipped = rows.count { it.userSkip || it.action == PhotoMatchAction.DUPLICATE },
                createdAt = now,
                appliedAt = now,
                errorMessage = null
            )
            val batchId = importBatchRepo.saveBatch(batch)

            var inserted = 0
            var updated = 0
            val importRowEntities = mutableListOf<ImportRowEntity>()

            rows.forEach { mr ->
                val row = mr.row
                val rowE = ImportRowEntity(
                    importBatchId = batchId,
                    rowNumber = row.rowNumber,
                    transactionDate = row.transactionDate?.toString() ?: "",
                    postingDate = null,
                    amountMinor = row.amountMinor,
                    currencyCode = row.currencyCode,
                    originalTransactionAmountText = null,
                    accountCurrencyAmountText = null,
                    description = row.rawText,
                    merchantText = row.merchantExtracted,
                    counterpartyText = null,
                    placeText = row.merchantExtracted,
                    transactionType = null,
                    rowHash = mr.rowHash,
                    matchedExpenseId = mr.matchedExpense?.id,
                    createdExpenseId = null,
                    previousExpenseAmountMinor = mr.matchedExpense?.amountMinor,
                    previousExpenseCurrencyCode = mr.matchedExpense?.currencyCode,
                    action = mr.action.name,
                    status = if (mr.userSkip || mr.action == PhotoMatchAction.DUPLICATE) "SKIPPED" else "APPLIED",
                    createdAt = now,
                    updatedAt = now
                )

                when {
                    mr.userSkip || mr.action == PhotoMatchAction.DUPLICATE -> {
                        importRowEntities.add(rowE)
                    }
                    mr.action == PhotoMatchAction.MATCHED_NO_CHANGE && mr.matchedExpense != null -> {
                        val existing = mr.matchedExpense
                        if (existing.placeId == null) {
                            val placeId = ImportPlaceCategoryResolver.resolveOrCreatePlaceId(
                                row.merchantExtracted, mr.suggestedPlaceId, allActivePlaces, allAliases, unknownCatId, placeRepo
                            )
                            expenseRepo.update(existing.copy(placeId = placeId, updatedAt = Instant.now()))
                            updated++
                        }
                        importRowEntities.add(rowE)
                    }
                    mr.action == PhotoMatchAction.SUGGEST_INSERT -> {
                        val placeId = ImportPlaceCategoryResolver.resolveOrCreatePlaceId(
                            row.merchantExtracted, mr.suggestedPlaceId, allActivePlaces, allAliases, unknownCatId, placeRepo
                        )
                        val categoryId = mr.overrideCategoryId ?: mr.previewCategoryId ?: unknownCatId
                        val subcategoryId = mr.overrideSubcategoryId
                            ?: mr.previewSubcategoryId.takeIf { mr.overrideCategoryId == null && categoryId == mr.previewCategoryId }
                        val expId = UUID.randomUUID().toString()
                        expenseRepo.insert(
                            ExpenseEntity(
                                id = expId,
                                amountMinor = row.amountMinor,
                                currencyCode = row.currencyCode,
                                categoryId = categoryId,
                                placeId = placeId,
                                subcategoryId = subcategoryId,
                                moneySourceId = defaultMoneySourceId,
                                note = null,
                                expenseDateTime = row.transactionDate?.atStartOfDay(ZoneId.systemDefault())?.toInstant() ?: Instant.now(),
                                createdAt = Instant.now(),
                                updatedAt = Instant.now(),
                                sourceType = "IMPORT",
                                linkedToPayId = null,
                                originalAmountMinor = row.amountMinor,
                                originalCurrencyCode = row.currencyCode
                            )
                        )
                        if (categoryId != unknownCatId && placeUsageRepo != null) {
                            placeUsageRepo.recordUsage(placeId, categoryId, subcategoryId)
                        }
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
                matched = rows.count { it.action == PhotoMatchAction.MATCHED_NO_CHANGE },
                suggested = rows.count { it.action == PhotoMatchAction.SUGGEST_INSERT },
                skipped = rows.count { it.userSkip || it.action == PhotoMatchAction.DUPLICATE }
            )

            logRepo.info("PhotoImport", "photo_import_applied", "batchId=$batchId ins=$inserted upd=$updated")
            _state.update { it.copy(phase = PhotoImportPhase.DONE, appliedBatchId = batchId) }
        } catch (e: Exception) {
            logRepo.error("PhotoImport", "photo_import_apply_failed", e.message)
            _state.update { it.copy(phase = PhotoImportPhase.ERROR, error = e.message ?: "Apply error") }
        }
    }

    fun reset() { _state.value = PhotoImportState() }

    // ── Matching ──────────────────────────────────────────────────────────────

    private suspend fun classifyRows(rows: List<PhotoRow>): List<PhotoMatchedRow> {
        val allExpenses = expenseRepo.getAllOnce().filter { !it.isDeleted }
        val places = placeRepo.getAllOnce()
        val aliases = placeAliasRepo?.getAll() ?: emptyList()
        val unknownCatId = categoryRepo.ensureUnknownCategory()

        return rows.map { row ->
            val hash = rowHash(row)
            if (importBatchRepo.isRowDuplicate(hash)) {
                return@map PhotoMatchedRow(row, PhotoMatchAction.DUPLICATE, null, null, hash)
            }
            val match = findDateAmountMatch(row, allExpenses)
            if (match != null) {
                PhotoMatchedRow(row, PhotoMatchAction.MATCHED_NO_CHANGE, match, match.placeId, hash, match.categoryId, match.subcategoryId)
            } else {
                val placeMatch = PlaceMatcher.findBestMatch(row.merchantExtracted, places, aliases)
                val suggestedPlaceId = placeMatch?.takeIf { it.action == PlaceMatcher.MatchAction.AUTO_USE }?.candidatePlaceId
                val (previewCat, previewSubcat) = ImportPlaceCategoryResolver.resolveCategoryForPlace(suggestedPlaceId, unknownCatId, placeUsageRepo)
                PhotoMatchedRow(row, PhotoMatchAction.SUGGEST_INSERT, null, suggestedPlaceId, hash, previewCat, previewSubcat)
            }
        }
    }

    private fun findDateAmountMatch(row: PhotoRow, expenses: List<ExpenseEntity>): ExpenseEntity? {
        val date = row.transactionDate ?: return null
        return expenses
            .filter { e -> e.amountMinor == row.amountMinor && e.currencyCode == row.currencyCode }
            .map { e -> e to kotlin.math.abs(ChronoUnit.DAYS.between(date, e.expenseDateTime.atZone(ZoneId.systemDefault()).toLocalDate())) }
            .filter { (_, dayDiff) -> dayDiff <= 3 }
            .minByOrNull { (_, dayDiff) -> dayDiff }
            ?.first
    }

    private fun rowHash(row: PhotoRow): String {
        val key = "${row.transactionDate}|${row.amountMinor}|${row.currencyCode}|${row.merchantExtracted}"
        return sha256(key.toByteArray())
    }

    private fun sha256(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }.take(32)
    }

    // ── OCR ───────────────────────────────────────────────────────────────────

    private fun decodeBitmap(context: Context, uri: Uri): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                // ML Kit can't read pixels from a HARDWARE bitmap, which ImageDecoder defaults to on API 28+.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
            }
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
    } catch (e: Exception) {
        null
    }

    private suspend fun recognizeText(bitmap: Bitmap): Text {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val image = InputImage.fromBitmap(bitmap, 0)
        return suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
    }

    // ── Row parsing ──────────────────────────────────────────────────────────

    private data class OcrLine(val text: String, val rect: Rect)

    private fun parseRows(text: Text, year: Int): List<PhotoRow> {
        val lines = text.textBlocks.flatMap { block ->
            block.lines.mapNotNull { line -> line.boundingBox?.let { OcrLine(line.text, it) } }
        }
        if (lines.isEmpty()) return emptyList()

        data class AmountHit(val line: OcrLine, val amountMinor: Long, val currency: String)
        val amountHits = lines.mapNotNull { l ->
            val m = AMOUNT_REGEX.find(l.text) ?: return@mapNotNull null
            val currency = m.groupValues[1].ifBlank { m.groupValues[4] }
            val numText = m.groupValues[2].ifBlank { m.groupValues[3] }
            val amount = parseAmountText(numText, currency) ?: return@mapNotNull null
            AmountHit(l, amount, currency)
        }.sortedBy { it.line.rect.centerY() }
        if (amountHits.isEmpty()) return emptyList()

        val boundaries = (0 until amountHits.size - 1).map { i ->
            (amountHits[i].line.rect.centerY() + amountHits[i + 1].line.rect.centerY()) / 2
        }
        fun bandIndexFor(y: Int): Int {
            var idx = 0
            for (b in boundaries) { if (y > b) idx++ else break }
            return idx
        }

        // Cap the outer edges to roughly one row-height beyond the first/last amount so
        // unrelated header/footer text (status bar, instructions, nav bar) isn't swept in.
        val gaps = (0 until amountHits.size - 1).map { i ->
            amountHits[i + 1].line.rect.centerY() - amountHits[i].line.rect.centerY()
        }
        val typicalGap = if (gaps.isNotEmpty()) gaps.sorted()[gaps.size / 2] else Int.MAX_VALUE / 4
        val lowerEdge = amountHits.first().line.rect.centerY() - typicalGap
        val upperEdge = amountHits.last().line.rect.centerY() + typicalGap

        val amountLineRefs = amountHits.map { it.line }.toSet()
        val bandLines = HashMap<Int, MutableList<OcrLine>>()
        lines.forEach { l ->
            if (l in amountLineRefs) return@forEach
            val y = l.rect.centerY()
            if (y < lowerEdge || y > upperEdge) return@forEach
            val idx = bandIndexFor(y)
            bandLines.getOrPut(idx) { mutableListOf() }.add(l)
        }

        return amountHits.mapIndexed { idx, hit ->
            val candidates = (bandLines[idx] ?: emptyList()).sortedBy { it.rect.top }
            val dateLine = candidates.firstOrNull { DATE_REGEX.containsMatchIn(it.text) }
            val date = dateLine?.let { dl ->
                val m = DATE_REGEX.find(dl.text)
                val month = m?.groupValues?.get(1)?.let { monthFromAbbrev(it) }
                val day = m?.groupValues?.get(2)?.toIntOrNull()
                if (month != null && day != null) runCatching { LocalDate.of(year, month, day) }.getOrNull() else null
            }
            val merchantText = candidates.filter { it !== dateLine }.joinToString(" ") { it.text }.trim()
            PhotoRow(
                rowNumber = idx + 1,
                transactionDate = date,
                merchantExtracted = merchantText.ifBlank { "Imported" },
                amountMinor = hit.amountMinor,
                currencyCode = hit.currency,
                rawText = (candidates.map { it.text } + hit.line.text).joinToString(" ")
            )
        }
    }

    private fun parseAmountText(numText: String, currencyCode: String): Long? {
        val cleaned = numText.replace(",", "")
        val value = cleaned.toBigDecimalOrNull() ?: return null
        val multiplier = CurrencyCode.fromCode(currencyCode).minorMultiplier
        return value.multiply(BigDecimal(multiplier)).setScale(0, RoundingMode.HALF_UP).toLong()
    }

    private fun monthFromAbbrev(abbrev: String): Int? {
        val idx = MONTH_ABBREVS.indexOf(abbrev.take(3).lowercase())
        return if (idx >= 0) idx + 1 else null
    }

    companion object {
        private val KNOWN_CURRENCIES = CurrencyCode.entries.map { it.code }
        private val CURRENCY_ALT = KNOWN_CURRENCIES.joinToString("|")
        private val AMOUNT_REGEX = Regex(
            "(?:($CURRENCY_ALT)\\s?([\\d][\\d,]*(?:\\.\\d{1,2})?))" +
                "|(?:([\\d][\\d,]*(?:\\.\\d{1,2})?)\\s?($CURRENCY_ALT))"
        )
        private val MONTH_ABBREVS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        private val DATE_REGEX = Regex("(?i)\\b(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\\.?\\s+(\\d{1,2})\\b")
    }
}
