package com.davoyans.expenser.ui.addexpense

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.LocationManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.CurrencyEntity
import com.davoyans.expenser.data.entity.ExchangeRateEntity
import com.davoyans.expenser.data.repository.*
import com.davoyans.expenser.domain.model.*
import com.davoyans.expenser.shortcuts.LauncherShortcutUpdater
import com.davoyans.expenser.util.PlaceMatcher
import com.davoyans.expenser.util.PlaceNameNormalizer
import com.davoyans.expenser.util.AppConstants
import com.davoyans.expenser.domain.usecase.*
import com.davoyans.expenser.location.NearestPlaceDetector
import com.davoyans.expenser.location.NearestPlaceResult
import com.davoyans.expenser.ui.settings.AddExpensePreferencesViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.util.UUID

data class FastAddPattern(
    val label: String,
    val categoryId: String,
    val categoryName: String,
    val categoryIcon: String?,
    val placeId: String?,
    val placeName: String?,
    val subcategoryId: String?,
    val subcategoryName: String?,
    val moneySourceId: String,
    val moneySourceName: String,
    val currencyCode: String,
    val useCount: Int
)

/** A place option shown in the place selector bottom sheet. */
data class PlaceOption(
    val place: Place,
    val matchedAlias: String? = null,
    val usageHint: String? = null
)

data class AddExpenseState(
    val isEditing: Boolean = false,
    val editId: String? = null,
    val amountText: String = "",
    val currency: CurrencyEntity? = null,
    val selectedCategory: Category? = null,
    val selectedPlace: Place? = null,
    val selectedSubcategory: Subcategory? = null,
    val selectedMoneySource: MoneySource? = null,
    val expenseDateTime: Instant = Instant.now(),
    val note: String = "",
    val categories: List<Category> = emptyList(),
    val places: List<Place> = emptyList(),
    val subcategories: List<Subcategory> = emptyList(),
    val moneySources: List<MoneySource> = emptyList(),
    val activeCurrencies: List<CurrencyEntity> = emptyList(),
    val currentRate: ExchangeRateEntity? = null,
    val defaultCurrency: CurrencyEntity? = null,
    val defaultEquivalent: Long? = null,
    val nearestSuggestions: List<NearestPlaceResult> = emptyList(),
    val error: String? = null,
    val isSaving: Boolean = false,
    val hasCompletedSave: Boolean = false,
    val saveSuccessToken: Long? = null,
    val isNeedsReview: Boolean = false,
    val boldCategoryIds: Set<String> = emptySet(),
    val boldSubcatIds: Set<String> = emptySet(),
    val boldPlaceIds: Set<String> = emptySet(),
    val boldSourceIds: Set<String> = emptySet(),
    val fastPatterns: List<FastAddPattern> = emptyList(),
    // Place selector bottom sheet
    val placeBottomSheetOpen: Boolean = false,
    val placeContextualSuggestions: List<PlaceOption> = emptyList(),
    val placeSearchQuery: String = "",           // also used as "pending place text" when selectedPlace == null
    val placeSearchResults: List<PlaceOption> = emptyList(),
    // Conflict dialog (shown at save time when pending text matches existing place)
    val showPlaceConflictDialog: Boolean = false,
    val conflictCandidate: Place? = null,
    // Legacy — kept for compatibility with existing callers
    val suggestedDuplicate: Place? = null
)

class AddExpenseViewModel(
    private val expenseRepo: ExpenseRepository,
    private val categoryRepo: CategoryRepository,
    private val placeRepo: PlaceRepository,
    private val subcategoryRepo: SubcategoryRepository,
    private val moneySourceRepo: MoneySourceRepository,
    private val currencyRepo: CurrencyRepository,
    private val rateRepo: ExchangeRateRepository,
    private val addUseCase: AddExpenseUseCase,
    private val updateUseCase: UpdateExpenseUseCase,
    private val nearestPlaceDetector: NearestPlaceDetector,
    private val prefs: SharedPreferences,
    private val placeAliasRepo: PlaceAliasRepository? = null,
    private val placeUsageRepo: PlaceUsageRepository? = null,
    private val logRepo: LogRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    companion object {
        private const val KEY_CLIENT_SAVE_ID = "clientSaveId"
        private const val KEY_CONSUMED_SHORTCUT_REQUEST_ID = "consumedShortcutRequestId"
        private const val KEY_LOADED_EDIT_ID = "loadedEditId"
        private const val KEY_HAS_COMPLETED_SAVE = "hasCompletedSave"
        private const val KEY_SAVE_SUCCESS_TOKEN = "saveSuccessToken"
    }

    private val _state = MutableStateFlow(
        AddExpenseState(
            hasCompletedSave = savedStateHandle[KEY_HAS_COMPLETED_SAVE] ?: false,
            saveSuccessToken = savedStateHandle[KEY_SAVE_SUCCESS_TOKEN]
        )
    )
    val state: StateFlow<AddExpenseState> = _state.asStateFlow()

    private var usageCatCounts: Map<String, Int> = emptyMap()
    private var usageSourceCounts: Map<String, Int> = emptyMap()
    private var usagePlaceCounts: Map<String, Int> = emptyMap()
    private var usageSubcatCounts: Map<String, Int> = emptyMap()
    private var isSavingInFlight = false

    init {
        viewModelScope.launch { loadLists() }
    }

    private fun <T> sortByUsage(items: List<T>, idOf: (T) -> String, counts: Map<String, Int>, nameOf: (T) -> String): List<T> {
        val total = counts.values.sum()
        val (bold, rest) = if (total > 0) items.partition { counts.getOrDefault(idOf(it), 0) * 100 / total > 50 }
                           else emptyList<T>() to items
        return bold.sortedByDescending { counts.getOrDefault(idOf(it), 0) } + rest.sortedBy { nameOf(it) }
    }

    private fun boldIds(counts: Map<String, Int>, ids: Collection<String>): Set<String> {
        val total = counts.values.sum()
        if (total == 0) return emptySet()
        return ids.filter { counts.getOrDefault(it, 0) * 100 / total > 50 }.toSet()
    }

    private suspend fun loadLists() {
        usageCatCounts = expenseRepo.usageCountsByCategory()
        usageSourceCounts = expenseRepo.usageCountsBySource()
        usagePlaceCounts = expenseRepo.usageCountsByPlace()
        usageSubcatCounts = expenseRepo.usageCountsBySubcat()

        val rawCats = categoryRepo.getAllOnce().filter { it.isActive && it.id != AppConstants.UNKNOWN_CATEGORY_ID }
        val cats = sortByUsage(rawCats, { it.id }, usageCatCounts, { it.name })
        val rawSources = moneySourceRepo.getActiveOnce()
        val sources = sortByUsage(rawSources, { it.id }, usageSourceCounts, { it.name })
        val currencies = currencyRepo.getActiveOnce()
        val defaultCurrency = currencyRepo.getDefault()
        val temporaryCurrency = currencyRepo.getTemporary()
        val activeCurrency = temporaryCurrency ?: defaultCurrency ?: currencies.firstOrNull()
        val fastPatterns = loadFastPatterns(rawCats, rawSources, currencies)
        _state.update {
            it.copy(
                categories = cats,
                moneySources = sources,
                activeCurrencies = currencies,
                currency = activeCurrency,
                defaultCurrency = defaultCurrency,
                boldCategoryIds = boldIds(usageCatCounts, cats.map { c -> c.id }),
                boldSourceIds = boldIds(usageSourceCounts, sources.map { s -> s.id }),
                fastPatterns = fastPatterns
            )
        }
        updateRate()
    }

    private suspend fun loadFastPatterns(
        cats: List<Category>,
        sources: List<MoneySource>,
        currencies: List<CurrencyEntity>
    ): List<FastAddPattern> {
        try {
            val cutoff = Instant.now().minusSeconds(90L * 24 * 3600)
            val recent = expenseRepo.getAllOnce()
                .filter { !it.isDeleted && it.categoryId != AppConstants.UNKNOWN_CATEGORY_ID && it.expenseDateTime.isAfter(cutoff) }
            val catMap = cats.associateBy { it.id }
            val srcMap = sources.associateBy { it.id }
            data class PatKey(val catId: String, val placeId: String?, val subcatId: String?, val srcId: String, val cur: String)
            val counts = mutableMapOf<PatKey, Int>()
            recent.forEach { e ->
                val key = PatKey(e.categoryId, e.placeId, e.subcategoryId, e.moneySourceId, e.currencyCode)
                counts[key] = (counts[key] ?: 0) + 1
            }
            val allPlaces = placeRepo.getAllOnce().associateBy { it.id }
            val allSubcats = subcategoryRepo.getAllOnce().associateBy { it.id }
            return counts.entries
                .sortedByDescending { it.value }
                .take(6)
                .mapNotNull { (key, count) ->
                    val cat = catMap[key.catId] ?: return@mapNotNull null
                    val src = srcMap[key.srcId] ?: return@mapNotNull null
                    val place = key.placeId?.let { allPlaces[it] }
                    val subcat = key.subcatId?.let { allSubcats[it] }
                    val label = place?.name ?: cat.name
                    FastAddPattern(
                        label = label,
                        categoryId = cat.id,
                        categoryName = cat.name,
                        categoryIcon = cat.icon,
                        placeId = place?.id,
                        placeName = place?.name,
                        subcategoryId = subcat?.id,
                        subcategoryName = subcat?.name,
                        moneySourceId = src.id,
                        moneySourceName = src.name,
                        currencyCode = key.cur,
                        useCount = count
                    )
                }
        } catch (_: Exception) { return emptyList() }
    }

    private suspend fun loadContextualSuggestions(
        catId: String?,
        subcatId: String?,
        subcatName: String?,
        catName: String?,
        places: List<Place>
    ): List<PlaceOption> {
        val placeMap = places.associateBy { it.id }
        val usagePairs: List<Pair<String, Int>> = when {
            subcatId != null -> placeUsageRepo?.getForSubcategory(subcatId) ?: emptyList()
            catId != null -> placeUsageRepo?.getForCategory(catId) ?: emptyList()
            else -> placeUsageRepo?.getGlobal() ?: emptyList()
        }
        val contextLabel = subcatName ?: catName
        return usagePairs.mapNotNull { (placeId, count) ->
            val place = placeMap[placeId] ?: return@mapNotNull null
            val hint = if (contextLabel != null) "used $count times for $contextLabel" else "used $count times"
            PlaceOption(place = place, usageHint = hint)
        }.take(5)
    }

    fun loadForEdit(id: String) = viewModelScope.launch {
        if (savedStateHandle.get<String>(KEY_LOADED_EDIT_ID) == id) return@launch
        val entity = expenseRepo.getById(id) ?: return@launch
        savedStateHandle[KEY_LOADED_EDIT_ID] = id
        loadLists()
        val cats = _state.value.categories
        val isNeedsReview = entity.categoryId == AppConstants.UNKNOWN_CATEGORY_ID
        val cat = if (isNeedsReview) null else cats.find { it.id == entity.categoryId }
        val places = placeRepo.getAllActiveOnce()
        val place = entity.placeId?.let { pid -> places.find { p -> p.id == pid } }
        val subcats = cat?.let { subcategoryRepo.getAllByCategoryOnce(cat.id).filter { s -> s.isActive } } ?: emptyList()
        val subcat = entity.subcategoryId?.let { subcats.find { s -> s.id == it } }
        val source = moneySourceRepo.getActiveOnce().find { it.id == entity.moneySourceId }
        val currencies = _state.value.activeCurrencies
        val currency = currencies.find { it.code == entity.currencyCode } ?: currencies.firstOrNull()
        val amountMinor = entity.amountMinor
        val minorFactor = currency?.minorFactor ?: multiplierFor(currency?.code ?: "AMD")
        val decimalDigits = currency?.decimalDigits ?: 2
        _state.update {
            it.copy(
                isEditing = true,
                editId = id,
                amountText = if (minorFactor > 1) "%.${decimalDigits}f".format(amountMinor.toDouble() / minorFactor) else amountMinor.toString(),
                currency = currency,
                selectedCategory = cat,
                selectedPlace = place,
                selectedSubcategory = subcat,
                selectedMoneySource = source,
                expenseDateTime = entity.expenseDateTime,
                note = entity.note ?: "",
                places = places,
                subcategories = subcats,
                isNeedsReview = isNeedsReview
            )
        }
        updateRate()
    }

    fun loadForShortcut(categoryId: String?, shortcutRequestId: String?) = viewModelScope.launch {
        if (shortcutRequestId != null) {
            logRepo.info("expense_form", "shortcut_intent_received source=${LauncherShortcutUpdater.SOURCE_LAUNCHER}")
            val consumedRequestId = savedStateHandle.get<String>(KEY_CONSUMED_SHORTCUT_REQUEST_ID)
            if (consumedRequestId == shortcutRequestId) {
                logRepo.info("expense_form", "shortcut_intent_ignored_already_consumed requestId=$shortcutRequestId")
                return@launch
            }
            savedStateHandle[KEY_CONSUMED_SHORTCUT_REQUEST_ID] = shortcutRequestId
            logRepo.info("expense_form", "shortcut_intent_consumed requestId=$shortcutRequestId")
        }
        loadLists()
        val cat = categoryId?.let { id -> _state.value.categories.find { it.id == id } }
        if (cat != null) {
            _state.update { it.copy(selectedCategory = cat) }
        }
        if (categoryId != null && cat == null) return@launch

        val recent = categoryId?.let { id ->
            expenseRepo.getAllOnce()
                .filter { it.categoryId == id && !it.isDeleted }
                .maxByOrNull { it.expenseDateTime }
        }
        if (recent != null && cat != null) {
            val places = placeRepo.getAllActiveOnce()
            val place = recent.placeId?.let { pid -> places.find { p -> p.id == pid } }
            val subcats = subcategoryRepo.getAllByCategoryOnce(categoryId).filter { it.isActive }
            val subcat = recent.subcategoryId?.let { subcats.find { s -> s.id == it } }
            val source = moneySourceRepo.getActiveOnce().find { it.id == recent.moneySourceId && it.isActive }
            val currencies = _state.value.activeCurrencies
            val defaultCurrency = _state.value.defaultCurrency
            val temporaryCurrency = currencyRepo.getTemporary()
            val currency = if (temporaryCurrency != null) temporaryCurrency
            else currencies.find { it.code == recent.currencyCode } ?: defaultCurrency ?: currencies.firstOrNull()
            val contextual = loadContextualSuggestions(cat.id, subcat?.id, subcat?.name, cat.name, places)
            _state.update {
                it.copy(
                    selectedCategory = cat,
                    selectedPlace = place,
                    selectedSubcategory = subcat,
                    selectedMoneySource = source,
                    currency = currency,
                    note = "",
                    amountText = "",
                    places = places,
                    subcategories = subcats,
                    placeContextualSuggestions = contextual
                )
            }
        } else {
            val places = placeRepo.getAllActiveOnce()
            val contextual = if (cat != null) {
                loadContextualSuggestions(cat.id, null, null, cat.name, places)
            } else {
                emptyList()
            }
            _state.update {
                it.copy(
                    selectedCategory = cat,
                    selectedPlace = null,
                    selectedSubcategory = null,
                    note = "",
                    amountText = "",
                    places = places,
                    subcategories = if (cat != null) subcategoryRepo.getAllByCategoryOnce(cat.id).filter { s -> s.isActive } else emptyList(),
                    placeContextualSuggestions = contextual
                )
            }
        }
        updateRate()
    }

    fun tryNearestPlace(context: Context) = viewModelScope.launch {
        val enabled = prefs.getBoolean(AddExpensePreferencesViewModel.PREF_NEAREST_PLACE, false)
        if (!enabled) return@launch
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Log.d("AddExpense", "nearest_place_location_permission_denied")
            return@launch
        }
        try {
            val lm = context.getSystemService(android.location.LocationManager::class.java)
            var lat: Double? = null; var lon: Double? = null
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                try {
                    @Suppress("MissingPermission")
                    val loc = lm?.getLastKnownLocation(provider)
                    if (loc != null) { lat = loc.latitude; lon = loc.longitude; break }
                } catch (_: Exception) {}
            }
            if (lat == null || lon == null) {
                Log.d("AddExpense", "nearest_place_no_location_available")
                return@launch
            }
            Log.d("AddExpense", "nearest_place_detection_started lat=$lat lon=$lon")
            val suggestions = nearestPlaceDetector.detectNearbyPlaces(lat, lon)
            Log.d("AddExpense", "nearest_place_detection_succeeded count=${suggestions.size}")
            if (suggestions.isEmpty()) return@launch

            val askFirst = prefs.getBoolean(AddExpensePreferencesViewModel.PREF_ASK_BEFORE_APPLY, true)
            if (askFirst || suggestions.size > 1) {
                _state.update { it.copy(nearestSuggestions = suggestions) }
            } else {
                applyNearestSuggestion(suggestions.first())
            }
        } catch (e: Exception) {
            Log.e("AddExpense", "nearest_place_detection_failed err=${e.message}")
        }
    }

    fun applyNearestSuggestion(suggestion: NearestPlaceResult) = viewModelScope.launch {
        val place = placeRepo.getById(suggestion.placeId) ?: return@launch
        val catId = suggestion.categoryId ?: _state.value.selectedCategory?.id
        val cat = catId?.let { categoryRepo.getAllOnce().find { c -> c.id == it && c.isActive } }
            ?: _state.value.selectedCategory
        val placesForCat = placeRepo.getAllActiveOnce()
        val subcats = if (catId != null) subcategoryRepo.getAllByCategoryOnce(catId).filter { it.isActive } else emptyList()
        _state.update {
            it.copy(
                selectedCategory = cat ?: it.selectedCategory,
                selectedPlace = place,
                places = placesForCat,
                subcategories = subcats,
                nearestSuggestions = emptyList()
            )
        }
    }

    fun dismissNearestSuggestions() = _state.update { it.copy(nearestSuggestions = emptyList()) }

    fun applyFastPattern(pattern: FastAddPattern) = viewModelScope.launch {
        val cat = _state.value.categories.find { it.id == pattern.categoryId } ?: return@launch
        val places = placeRepo.getAllActiveOnce()
        val place = pattern.placeId?.let { pid -> places.find { it.id == pid } }
        val subcats = subcategoryRepo.getAllByCategoryOnce(cat.id).filter { it.isActive }
        val subcat = pattern.subcategoryId?.let { sid -> subcats.find { it.id == sid } }
        val source = _state.value.moneySources.find { it.id == pattern.moneySourceId }
        val currency = _state.value.activeCurrencies.find { it.code == pattern.currencyCode }
        val contextual = loadContextualSuggestions(cat.id, subcat?.id, subcat?.name, cat.name, places)
        _state.update {
            it.copy(
                selectedCategory = cat,
                selectedPlace = place,
                selectedSubcategory = subcat,
                selectedMoneySource = source ?: it.selectedMoneySource,
                currency = currency ?: it.currency,
                places = places,
                subcategories = subcats,
                amountText = "",
                placeContextualSuggestions = contextual
            )
        }
        updateRate()
    }

    fun setAmount(text: String) {
        _state.update { it.copy(amountText = text, error = null) }
        updateEquivalent()
    }

    fun setCurrency(c: CurrencyEntity) {
        _state.update { it.copy(currency = c) }
        viewModelScope.launch { updateRate() }
    }

    fun setNote(n: String) = _state.update { it.copy(note = n) }
    fun setDateTime(dt: Instant) = _state.update { it.copy(expenseDateTime = dt) }

    fun selectCategory(cat: Category) {
        _state.update { it.copy(
            selectedCategory = cat,
            selectedPlace = null,
            selectedSubcategory = null,
            places = emptyList(),
            subcategories = emptyList(),
            placeSearchQuery = "",
            placeSearchResults = emptyList(),
            placeContextualSuggestions = emptyList()
        )}
        viewModelScope.launch {
            val rawPlaces = placeRepo.getAllActiveOnce()
            val places = sortByUsage(rawPlaces, { it.id }, usagePlaceCounts, { it.name })
            val rawSubcats = subcategoryRepo.getAllByCategoryOnce(cat.id).filter { it.isActive }
            val subcats = sortByUsage(rawSubcats, { it.id }, usageSubcatCounts, { it.name })
            val contextual = loadContextualSuggestions(cat.id, null, null, cat.name, places)
            _state.update {
                it.copy(
                    places = places,
                    subcategories = subcats,
                    boldPlaceIds = boldIds(usagePlaceCounts, places.map { p -> p.id }),
                    boldSubcatIds = boldIds(usageSubcatCounts, subcats.map { s -> s.id }),
                    placeContextualSuggestions = contextual
                )
            }
        }
    }

    fun selectPlace(place: Place) {
        _state.update { it.copy(selectedPlace = place) }
        val cat = _state.value.selectedCategory ?: return
        viewModelScope.launch {
            val rawSubcats = subcategoryRepo.getAllByCategoryOnce(cat.id).filter { it.isActive }
            val subcats = sortByUsage(rawSubcats, { it.id }, usageSubcatCounts, { it.name })
            val current = _state.value.selectedSubcategory
            val preserved = if (current != null && subcats.any { it.id == current.id }) current else null
            _state.update {
                it.copy(
                    subcategories = subcats,
                    selectedSubcategory = preserved,
                    boldSubcatIds = boldIds(usageSubcatCounts, subcats.map { s -> s.id })
                )
            }
        }
    }

    fun clearPlace() {
        _state.update { it.copy(selectedPlace = null, placeSearchQuery = "") }
        val cat = _state.value.selectedCategory ?: return
        viewModelScope.launch {
            val rawSubcats = subcategoryRepo.getAllByCategoryOnce(cat.id).filter { it.isActive }
            val subcats = sortByUsage(rawSubcats, { it.id }, usageSubcatCounts, { it.name })
            val current = _state.value.selectedSubcategory
            val preserved = if (current != null && subcats.any { it.id == current.id }) current else null
            _state.update {
                it.copy(
                    subcategories = subcats,
                    selectedSubcategory = preserved,
                    boldSubcatIds = boldIds(usageSubcatCounts, subcats.map { s -> s.id })
                )
            }
        }
    }

    fun selectSubcategory(s: Subcategory?) {
        _state.update { it.copy(selectedSubcategory = s) }
        if (s != null) {
            viewModelScope.launch {
                val places = _state.value.places.ifEmpty { placeRepo.getAllActiveOnce() }
                val contextual = loadContextualSuggestions(
                    catId = _state.value.selectedCategory?.id,
                    subcatId = s.id,
                    subcatName = s.name,
                    catName = _state.value.selectedCategory?.name,
                    places = places
                )
                _state.update { it.copy(placeContextualSuggestions = contextual) }
            }
        }
    }

    fun selectMoneySource(ms: MoneySource) = _state.update { it.copy(selectedMoneySource = ms) }

    // --- Place selector bottom sheet ---

    fun openPlaceSelector() = viewModelScope.launch {
        val s = _state.value
        if (s.placeContextualSuggestions.isEmpty() && (s.selectedCategory != null || s.places.isNotEmpty())) {
            val places = s.places.ifEmpty { placeRepo.getAllActiveOnce() }
            val contextual = loadContextualSuggestions(
                catId = s.selectedCategory?.id,
                subcatId = s.selectedSubcategory?.id,
                subcatName = s.selectedSubcategory?.name,
                catName = s.selectedCategory?.name,
                places = places
            )
            _state.update { it.copy(placeContextualSuggestions = contextual, placeBottomSheetOpen = true) }
        } else {
            _state.update { it.copy(placeBottomSheetOpen = true) }
        }
    }

    fun closePlaceSelector() {
        _state.update { it.copy(placeBottomSheetOpen = false) }
    }

    fun setPlaceQuery(query: String) {
        _state.update { it.copy(placeSearchQuery = query) }
        if (query.length < 3) {
            _state.update { it.copy(placeSearchResults = emptyList()) }
            return
        }
        viewModelScope.launch {
            val aliases = placeAliasRepo?.getAll() ?: emptyList()
            val raw = PlaceMatcher.searchWithAliases(query, _state.value.places, aliases)
            val results = raw.map { (place, alias) -> PlaceOption(place = place, matchedAlias = alias) }
            _state.update { it.copy(placeSearchResults = results) }
        }
    }

    /** Called when user selects an existing place from the bottom sheet. Learns alias if query was typed. */
    fun selectPlaceFromSearch(place: Place, searchQuery: String) {
        if (searchQuery.length >= 3 && !searchQuery.trim().equals(place.name, ignoreCase = true)) {
            viewModelScope.launch { placeRepo.learnAlias(place.id, searchQuery.trim(), "MANUAL") }
        }
        _state.update { it.copy(
            placeSearchQuery = "",
            placeSearchResults = emptyList(),
            placeBottomSheetOpen = false
        )}
        selectPlace(place)
    }

    /** Called when user taps "Create new: X" row or closes sheet with typed text — preserves text as pending. */
    fun setPendingPlaceText(text: String) {
        _state.update { it.copy(
            placeSearchQuery = text,
            placeBottomSheetOpen = false
        )}
    }

    fun checkPlaceDuplicate(name: String) = viewModelScope.launch {
        if (name.isBlank()) { _state.update { it.copy(suggestedDuplicate = null) }; return@launch }
        val aliases = placeAliasRepo?.getAll() ?: emptyList()
        val matchResult = PlaceMatcher.findBestMatch(name, _state.value.places, aliases)
        if (matchResult != null && matchResult.score >= 0.85f) {
            val dup = _state.value.places.firstOrNull { it.id == matchResult.candidatePlaceId }
            _state.update { it.copy(suggestedDuplicate = dup) }
        } else {
            _state.update { it.copy(suggestedDuplicate = null) }
        }
    }

    fun clearSuggestedDuplicate() = _state.update { it.copy(suggestedDuplicate = null) }

    // --- Conflict dialog ---

    fun dismissPlaceConflict() {
        _state.update { it.copy(showPlaceConflictDialog = false, conflictCandidate = null) }
    }

    /** User chose to use the existing similar place and learn the typed text as its alias. */
    fun useExistingPlace() = viewModelScope.launch {
        val s = _state.value
        val existing = s.conflictCandidate ?: return@launch
        if (s.placeSearchQuery.isNotBlank()) {
            placeRepo.learnAlias(existing.id, s.placeSearchQuery.trim(), "USER_CORRECTION")
        }
        _state.update { it.copy(
            selectedPlace = existing,
            placeSearchQuery = "",
            conflictCandidate = null,
            showPlaceConflictDialog = false
        )}
        if (!beginSaveAttempt()) return@launch
        saveOnce(existing.id, resolvePendingPlace = false)
    }

    /** User chose to create a new separate branch place. */
    fun createBranchPlace() = viewModelScope.launch {
        val s = _state.value
        val pendingText = s.placeSearchQuery.trim()
        val cat = s.selectedCategory ?: return@launch
        if (pendingText.isBlank()) return@launch
        val norm = PlaceNameNormalizer.normalize(pendingText)
        val newPlace = placeRepo.add(cat.id, norm.displayCandidate.ifBlank { pendingText })
        placeRepo.learnAlias(newPlace.id, pendingText, "MANUAL")
        _state.update { it.copy(
            selectedPlace = newPlace,
            placeSearchQuery = "",
            conflictCandidate = null,
            showPlaceConflictDialog = false
        )}
        if (!beginSaveAttempt()) return@launch
        saveOnce(newPlace.id, resolvePendingPlace = false)
    }

    // --- Save ---

    fun save() {
        if (!beginSaveAttempt()) return
        viewModelScope.launch { saveOnce() }
    }

    private fun beginSaveAttempt(): Boolean {
        if (isSavingInFlight || _state.value.isSaving) {
            viewModelScope.launch { logRepo.info("expense_form", "expense_save_ignored_already_saving") }
            return false
        }
        if (_state.value.hasCompletedSave || savedStateHandle.get<Boolean>(KEY_HAS_COMPLETED_SAVE) == true) {
            viewModelScope.launch { logRepo.info("expense_form", "expense_save_ignored_already_saving reason=completed") }
            return false
        }
        isSavingInFlight = true
        _state.update { it.copy(isSaving = true, error = null) }
        return true
    }

    private fun endSaveAttempt(error: String? = null) {
        isSavingInFlight = false
        _state.update { it.copy(isSaving = false, error = error) }
    }

    private suspend fun saveOnce(
        resolvedPlaceIdOverride: String? = null,
        resolvePendingPlace: Boolean = true
    ) {
        logRepo.info("expense_form", "expense_save_started")
        val s = _state.value
        val currCode = s.currency?.code ?: "AMD"
        val minorFactor = s.currency?.minorFactor ?: multiplierFor(currCode)
        val amountMinor = if (minorFactor > 1) {
            s.amountText.toDoubleOrNull()?.let { (it * minorFactor).toLong() }
        } else {
            s.amountText.toLongOrNull()
        }
        if (amountMinor == null || amountMinor <= 0) {
            endSaveAttempt("Enter a valid amount")
            return
        }
        val cat = s.selectedCategory
        if (cat == null) {
            endSaveAttempt(if (s.isNeedsReview) "Select a category to complete review" else "Select a category")
            return
        }
        val source = s.selectedMoneySource
        if (source == null) {
            endSaveAttempt("Select a money source")
            return
        }

        var resolvedPlaceId = resolvedPlaceIdOverride ?: s.selectedPlace?.id
        if (resolvePendingPlace && resolvedPlaceId == null) {
            val pendingText = s.placeSearchQuery.trim()
            if (pendingText.isNotBlank()) {
                val aliases = placeAliasRepo?.getAll() ?: emptyList()
                val matchResult = PlaceMatcher.findBestMatch(pendingText, s.places, aliases)
                if (matchResult != null && matchResult.score >= 0.75f) {
                    val candidate = s.places.firstOrNull { it.id == matchResult.candidatePlaceId }
                    _state.update { it.copy(conflictCandidate = candidate, showPlaceConflictDialog = true) }
                    endSaveAttempt()
                    return
                }
                val norm = PlaceNameNormalizer.normalize(pendingText)
                val newPlace = placeRepo.add(cat.id, norm.displayCandidate.ifBlank { pendingText })
                placeRepo.learnAlias(newPlace.id, pendingText, "MANUAL")
                resolvedPlaceId = newPlace.id
            }
        }

        val defaultCode = s.defaultCurrency?.code
        val rate = s.currentRate
        val defaultEquiv = s.defaultEquivalent
        val input = ExpenseInput(
            amountMinor = amountMinor,
            currencyCode = currCode,
            categoryId = cat.id,
            placeId = resolvedPlaceId,
            subcategoryId = s.selectedSubcategory?.id,
            moneySourceId = source.id,
            note = s.note,
            expenseDateTime = s.expenseDateTime,
            originalAmountMinor = amountMinor,
            originalCurrencyCode = currCode,
            defaultCurrencyCodeAtSave = defaultCode,
            defaultEquivalentAmountMinorAtSave = defaultEquiv,
            exchangeRateUsed = rate?.rate,
            exchangeRateProviderUsed = rate?.provider,
            exchangeRateDate = rate?.rateDate,
            clientSaveId = if (s.isEditing) null else ensureClientSaveId()
        )
        val result = try {
            if (s.isEditing && s.editId != null) {
                updateUseCase.execute(s.editId, input)
            } else {
                addUseCase.execute(input)
            }
        } catch (error: Exception) {
            logRepo.error("expense_form", "expense_save_failed", error.message)
            endSaveAttempt(error.message ?: "Failed to save expense")
            return
        }

        when (result) {
            is ExpenseResult.Success -> {
                if (resolvedPlaceId != null) {
                    placeUsageRepo?.recordUsage(resolvedPlaceId, cat.id, s.selectedSubcategory?.id)
                }
                val successToken = System.currentTimeMillis()
                savedStateHandle[KEY_HAS_COMPLETED_SAVE] = true
                savedStateHandle[KEY_SAVE_SUCCESS_TOKEN] = successToken
                isSavingInFlight = false
                _state.update {
                    it.copy(
                        isSaving = false,
                        hasCompletedSave = true,
                        saveSuccessToken = successToken,
                        error = null,
                        placeBottomSheetOpen = false,
                        placeSearchResults = emptyList(),
                        placeSearchQuery = "",
                        showPlaceConflictDialog = false,
                        conflictCandidate = null
                    )
                }
                logRepo.info("expense_form", "expense_save_success")
                logRepo.info("expense_form", "expense_form_navigate_after_save")
            }
            is ExpenseResult.Failure -> {
                logRepo.error("expense_form", "expense_save_failed", result.message)
                endSaveAttempt(result.message)
            }
        }
    }

    fun deleteExpense(onDeleted: () -> Unit) = viewModelScope.launch {
        val id = _state.value.editId ?: return@launch
        expenseRepo.softDelete(id)
        onDeleted()
    }

    fun quickAddPlace(categoryId: String, name: String) = viewModelScope.launch {
        val norm = PlaceNameNormalizer.normalize(name)
        val place = placeRepo.add(categoryId, norm.displayCandidate.ifBlank { name })
        placeRepo.learnAlias(place.id, name, "MANUAL")
        val places = _state.value.places + place
        _state.update { it.copy(places = places, selectedPlace = place, placeSearchQuery = "", placeSearchResults = emptyList(), suggestedDuplicate = null) }
    }

    private fun ensureClientSaveId(): String {
        val existing = savedStateHandle.get<String>(KEY_CLIENT_SAVE_ID)
        if (!existing.isNullOrBlank()) return existing
        val generated = UUID.randomUUID().toString()
        savedStateHandle[KEY_CLIENT_SAVE_ID] = generated
        return generated
    }

    private fun updateEquivalent() {
        val s = _state.value
        val fromCur = s.currency ?: return
        val default = s.defaultCurrency ?: return
        if (fromCur.code == default.code) { _state.update { it.copy(defaultEquivalent = null) }; return }
        val rate = s.currentRate?.rate ?: return
        val amount = s.amountText.toDoubleOrNull() ?: return
        if (amount <= 0) { _state.update { it.copy(defaultEquivalent = null) }; return }

        val fromFactor = fromCur.minorFactor
        val toFactor = default.minorFactor

        val amountMinor = BigDecimal(amount).multiply(BigDecimal(fromFactor)).setScale(0, RoundingMode.HALF_UP).toLong()
        val amountMajor = BigDecimal(amountMinor).divide(BigDecimal(fromFactor), 10, RoundingMode.HALF_UP)
        val convertedMajor = amountMajor.multiply(BigDecimal(rate))
        val convertedMinor = convertedMajor
            .multiply(BigDecimal(toFactor))
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()

        _state.update { it.copy(defaultEquivalent = convertedMinor) }
    }

    private suspend fun updateRate() {
        val s = _state.value
        val currCode = s.currency?.code ?: return
        val defaultCode = s.defaultCurrency?.code ?: return
        if (currCode == defaultCode) { _state.update { it.copy(currentRate = null, defaultEquivalent = null) }; return }
        val rate = rateRepo.getRate(currCode, defaultCode)
        _state.update { it.copy(currentRate = rate) }
        updateEquivalent()
    }

    private fun multiplierFor(code: String) = when (code.uppercase()) {
        "AMD" -> 1
        else -> 100
    }
}
