package com.davoyans.expenser.ui.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.CurrencyEntity
import com.davoyans.expenser.data.repository.CurrencyRepository
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.ReportRepository
import com.davoyans.expenser.domain.model.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class ReportsState(
    val yearMonth: YearMonth = YearMonth.now(),
    val selectedCurrencyCode: String? = null,
    val availableCurrencies: List<CurrencyEntity> = emptyList(),
    val summary: PeriodSummary = PeriodSummary(0L, 0, "ALL", emptyList()),
    val categoryStats: List<CategoryStat> = emptyList(),
    val placeStats: List<PlaceStat> = emptyList(),
    val sourceStats: List<SourceStat> = emptyList(),
    val dailyTotals: List<DailyTotal> = emptyList(),
    val categoryTotals: List<CategoryTotals> = emptyList(),
    val isLoading: Boolean = false
)

data class DrillDownState(
    val title: String = "",
    val expenses: List<Expense> = emptyList(),
    val isLoading: Boolean = false
)

class ReportsViewModel(
    private val repo: ReportRepository,
    private val currencyRepo: CurrencyRepository,
    private val expenseRepo: ExpenseRepository
) : ViewModel() {

    private val _yearMonth = MutableStateFlow(YearMonth.now())
    private val _currencyCode = MutableStateFlow<String?>(null)
    private val _currencies = MutableStateFlow<List<CurrencyEntity>>(emptyList())

    init {
        viewModelScope.launch {
            _currencies.value = currencyRepo.getActiveOnce()
        }
    }

    val state: StateFlow<ReportsState> = combine(_yearMonth, _currencyCode, _currencies) { ym, code, currencies ->
        Triple(ym, code, currencies)
    }.flatMapLatest { (ym, code, currencies) ->
        flow {
            emit(ReportsState(ym, code, currencies, isLoading = true))
            try {
                val (from, to) = ym.toRange()
                val zone = ZoneId.systemDefault()
                val monthEnd = ym.atEndOfMonth()
                val today = LocalDate.now(zone)
                val effectiveEnd = if (monthEnd.isAfter(today)) today else monthEnd
                val from30 = effectiveEnd.minusDays(29).atStartOfDay(zone).toInstant().toEpochMilli()
                val to30 = effectiveEnd.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val summary = if (code != null) repo.getSummary(from, to, code) else repo.getSummaryAllCurrencies(from, to)
                val cats = if (code != null) repo.getCategoryStats(from, to, code) else repo.getCategoryStatsAllCurrencies(from, to)
                val catTotals = if (code != null) emptyList() else repo.getCategoryTotalsAllCurrencies(from, to)
                val places = if (code != null) repo.getPlaceStats(from, to, code) else repo.getPlaceStatsAllCurrencies(from, to)
                val sources = if (code != null) repo.getSourceStats(from, to, code) else emptyList()
                val daily = if (code != null) repo.getDailyTotals(from30, to30, code) else repo.getDailyTotalsAllCurrencies(from30, to30)
                emit(ReportsState(ym, code, currencies, summary, cats, places, sources, daily, catTotals, false))
            } catch (_: Exception) {
                emit(ReportsState(ym, code, currencies, isLoading = false))
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ReportsState())

    private val _drillDown = MutableStateFlow<DrillDownState?>(null)
    val drillDown: StateFlow<DrillDownState?> = _drillDown.asStateFlow()

    fun drillDownCategory(id: String, name: String) = startDrillDown(name) { from, to, cur ->
        expenseRepo.getByPeriodAndCategoryOnce(from, to, id, cur)
    }
    fun drillDownPlace(id: String, name: String) = startDrillDown(name) { from, to, cur ->
        expenseRepo.getByPeriodAndPlaceOnce(from, to, id, cur)
    }
    fun drillDownSource(id: String, name: String) = startDrillDown(name) { from, to, cur ->
        expenseRepo.getByPeriodAndSourceOnce(from, to, id, cur)
    }
    fun clearDrillDown() { _drillDown.value = null }

    private fun startDrillDown(title: String, fetch: suspend (Long, Long, String?) -> List<Expense>) {
        val (from, to) = _yearMonth.value.toRange()
        val cur = _currencyCode.value
        viewModelScope.launch {
            _drillDown.value = DrillDownState(title, isLoading = true)
            try {
                _drillDown.value = DrillDownState(title, fetch(from, to, cur), false)
            } catch (_: Exception) {
                _drillDown.value = DrillDownState(title, isLoading = false)
            }
        }
    }

    fun prevMonth() { _yearMonth.value = _yearMonth.value.minusMonths(1) }
    fun nextMonth() { _yearMonth.value = _yearMonth.value.plusMonths(1) }
    fun setYearMonth(ym: YearMonth) { _yearMonth.value = ym }
    fun selectCurrencyCode(code: String?) { _currencyCode.value = code }

    private fun YearMonth.toRange(): Pair<Long, Long> {
        val zone = ZoneId.systemDefault()
        val from = atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = atEndOfMonth().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return from to to
    }
}
