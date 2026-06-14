package com.davoyans.expenser.ui.addexpense

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.LocationManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.CurrencyEntity
import com.davoyans.expenser.data.entity.ExchangeRateEntity
import com.davoyans.expenser.data.repository.*
import com.davoyans.expenser.domain.model.*
import com.davoyans.expenser.domain.usecase.*
import com.davoyans.expenser.location.NearestPlaceDetector
import com.davoyans.expenser.location.NearestPlaceResult
import com.davoyans.expenser.ui.settings.AddExpensePreferencesViewModel
import com.davoyans.expenser.util.MoneyFormatter
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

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
    val saved: Boolean = false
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
    private val prefs: SharedPreferences
) : ViewModel() {

    private val _state = MutableStateFlow(AddExpenseState())
    val state: StateFlow<AddExpenseState> = _state.asStateFlow()

    init {
        viewModelScope.launch { loadLists() }
    }

    private suspend fun loadLists() {
        val cats = categoryRepo.getAllOnce().filter { it.isActive }
        val sources = moneySourceRepo.getActiveOnce()
        val currencies = currencyRepo.getActiveOnce()
        val defaultCurrency = currencyRepo.getDefault()
        val temporaryCurrency = currencyRepo.getTemporary()
        val activeCurrency = temporaryCurrency ?: defaultCurrency ?: currencies.firstOrNull()
        _state.update { it.copy(categories = cats, moneySources = sources, activeCurrencies = currencies, currency = activeCurrency, defaultCurrency = defaultCurrency) }
        updateRate()
    }

    fun loadForEdit(id: String) = viewModelScope.launch {
        val entity = expenseRepo.getById(id) ?: return@launch
        loadLists()
        val cats = _state.value.categories
        val cat = cats.find { it.id == entity.categoryId }
        val places = cat?.let { placeRepo.getActiveByCategoryOnce(cat.id) } ?: emptyList()
        val place = entity.placeId?.let { places.find { p -> p.id == it } }
        val subcats = cat?.let { subcategoryRepo.getAllByCategoryOnce(cat.id).filter { s -> s.isActive } } ?: emptyList()
        val subcat = entity.subcategoryId?.let { subcats.find { s -> s.id == it } }
        val source = moneySourceRepo.getActiveOnce().find { it.id == entity.moneySourceId }
        val currencies = _state.value.activeCurrencies
        val currency = currencies.find { it.code == entity.currencyCode } ?: currencies.firstOrNull()
        val amountMinor = entity.amountMinor
        val multiplier = multiplierFor(currency?.code ?: "AMD")
        _state.update {
            it.copy(
                isEditing = true,
                editId = id,
                amountText = if (multiplier > 1) "%.2f".format(amountMinor.toDouble() / multiplier) else amountMinor.toString(),
                currency = currency,
                selectedCategory = cat,
                selectedPlace = place,
                selectedSubcategory = subcat,
                selectedMoneySource = source,
                expenseDateTime = entity.expenseDateTime,
                note = entity.note ?: "",
                places = places,
                subcategories = subcats
            )
        }
        updateRate()
    }

    fun loadForShortcut(categoryId: String) = viewModelScope.launch {
        loadLists()
        val cat = _state.value.categories.find { it.id == categoryId } ?: return@launch
        _state.update { it.copy(selectedCategory = cat) }
        // Prefill from most recent expense in this category
        val recent = expenseRepo.getAllOnce()
            .filter { it.categoryId == categoryId && !it.isDeleted }
            .maxByOrNull { it.expenseDateTime }
        if (recent != null) {
            val places = placeRepo.getActiveByCategoryOnce(categoryId)
            val place = recent.placeId?.let { pid -> places.find { p -> p.id == pid } }
            val subcats = subcategoryRepo.getAllByCategoryOnce(categoryId).filter { it.isActive }
            val subcat = recent.subcategoryId?.let { subcats.find { s -> s.id == it } }
            val source = moneySourceRepo.getActiveOnce().find { it.id == recent.moneySourceId && it.isActive }
            val currencies = _state.value.activeCurrencies
            val defaultCurrency = _state.value.defaultCurrency
            val temporaryCurrency = currencyRepo.getTemporary()
            val currency = if (temporaryCurrency != null) temporaryCurrency
                          else currencies.find { it.code == recent.currencyCode } ?: defaultCurrency ?: currencies.firstOrNull()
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
                    subcategories = subcats
                )
            }
        } else {
            val places = placeRepo.getActiveByCategoryOnce(categoryId)
            _state.update { it.copy(selectedCategory = cat, places = places) }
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
                // Single high-confidence match — auto-apply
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
        val placesForCat = if (catId != null) placeRepo.getActiveByCategoryOnce(catId) else listOf(place)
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
        _state.update { it.copy(selectedCategory = cat, selectedPlace = null, selectedSubcategory = null, places = emptyList(), subcategories = emptyList()) }
        viewModelScope.launch {
            val places = placeRepo.getActiveByCategoryOnce(cat.id)
            val subcats = subcategoryRepo.getAllByCategoryOnce(cat.id).filter { it.isActive }
            _state.update { it.copy(places = places, subcategories = subcats) }
        }
    }

    fun selectPlace(place: Place) {
        _state.update { it.copy(selectedPlace = place) }
        val cat = _state.value.selectedCategory ?: return
        viewModelScope.launch {
            val subcats = subcategoryRepo.getAllByCategoryOnce(cat.id).filter { it.isActive && (it.placeId == null || it.placeId == place.id) }
            val current = _state.value.selectedSubcategory
            val preserved = if (current != null && subcats.any { it.id == current.id }) current else null
            _state.update { it.copy(subcategories = subcats, selectedSubcategory = preserved) }
        }
    }

    fun selectSubcategory(s: Subcategory?) = _state.update { it.copy(selectedSubcategory = s) }
    fun selectMoneySource(ms: MoneySource) = _state.update { it.copy(selectedMoneySource = ms) }

    fun quickAddPlace(categoryId: String, name: String) = viewModelScope.launch {
        val place = placeRepo.add(categoryId, name)
        val places = _state.value.places + place
        _state.update { it.copy(places = places, selectedPlace = place) }
    }

    private fun updateEquivalent() {
        val s = _state.value
        val default = s.defaultCurrency ?: return
        if (s.currency?.code == default.code) { _state.update { it.copy(defaultEquivalent = null) }; return }
        val rate = s.currentRate?.rate ?: return
        val multiplier = multiplierFor(s.currency?.code ?: "AMD")
        val amount = s.amountText.toDoubleOrNull() ?: return
        val amountMinor = (amount * multiplier).toLong()
        val defaultMultiplier = multiplierFor(default.code)
        val equivalent = (amountMinor * rate * defaultMultiplier / multiplier).toLong()
        _state.update { it.copy(defaultEquivalent = equivalent) }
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

    fun deleteExpense(onDeleted: () -> Unit) = viewModelScope.launch {
        val id = _state.value.editId ?: return@launch
        expenseRepo.softDelete(id)
        onDeleted()
    }

    fun save() = viewModelScope.launch {
        val s = _state.value
        val currCode = s.currency?.code ?: "AMD"
        val multiplier = multiplierFor(currCode)
        val amountMinor = if (multiplier > 1) {
            s.amountText.toDoubleOrNull()?.let { (it * multiplier).toLong() }
        } else {
            s.amountText.toLongOrNull()
        }
        if (amountMinor == null || amountMinor <= 0) {
            _state.update { it.copy(error = "Enter a valid amount") }; return@launch
        }
        val cat = s.selectedCategory
        if (cat == null) {
            _state.update { it.copy(error = "Select a category") }; return@launch
        }
        val source = s.selectedMoneySource
        if (source == null) {
            _state.update { it.copy(error = "Select a money source") }; return@launch
        }
        val defaultCode = s.defaultCurrency?.code
        val rate = s.currentRate
        val defaultEquiv = s.defaultEquivalent
        val input = ExpenseInput(
            amountMinor = amountMinor,
            currencyCode = currCode,
            categoryId = cat.id,
            placeId = s.selectedPlace?.id,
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
            exchangeRateDate = rate?.rateDate
        )
        val result = if (s.isEditing && s.editId != null)
            updateUseCase.execute(s.editId, input)
        else
            addUseCase.execute(input)

        when (result) {
            is ExpenseResult.Success -> _state.update { it.copy(saved = true) }
            is ExpenseResult.Failure -> _state.update { it.copy(error = result.message) }
        }
    }

    private fun multiplierFor(code: String) = when (code.uppercase()) {
        "AMD" -> 1
        else -> 100
    }
}
