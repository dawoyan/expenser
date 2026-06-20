package com.davoyans.expenser.ui.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.CurrencyEntity
import com.davoyans.expenser.data.repository.BudgetRepository
import com.davoyans.expenser.data.repository.CategoryRepository
import com.davoyans.expenser.data.repository.CurrencyRepository
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.ReportRepository
import com.davoyans.expenser.domain.model.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class BudgetProgress(
    val categoryId: String,
    val categoryName: String,
    val categoryIcon: String?,
    val currencyCode: String,
    val limitMinor: Long,
    val spentMinor: Long,
    val warnAtPercent: Int
) {
    val percent: Int get() = if (limitMinor > 0) ((spentMinor * 100) / limitMinor).toInt().coerceAtMost(100) else 0
    val isWarning: Boolean get() = percent >= warnAtPercent
    val isOver: Boolean get() = spentMinor > limitMinor
}

data class SafeToSpendInfo(
    val currencyCode: String,
    val dailyAmountMinor: Long,
    val isOverBudget: Boolean,
    val overBudgetByMinor: Long,
    val hasPendingReview: Boolean = false
)

data class CategoryComparison(
    val categoryId: String,
    val categoryName: String,
    val categoryIcon: String?,
    val currencyCode: String,
    val currentMinor: Long,
    val prevMinor: Long
) {
    val diffMinor: Long get() = currentMinor - prevMinor
    val isUp: Boolean get() = diffMinor > 0
    val diffPercent: Int get() = if (prevMinor > 0) ((diffMinor * 100) / prevMinor).toInt() else 0
}

data class UnusualWarning(
    val categoryName: String,
    val categoryIcon: String?,
    val currencyCode: String,
    val currentMinor: Long,
    val avgMinor: Long,
    val increasePercent: Int
)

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
    val budgetProgress: List<BudgetProgress> = emptyList(),
    val safeToSpend: SafeToSpendInfo? = null,
    val prevMonthComparison: List<CategoryComparison> = emptyList(),
    val unusualWarnings: List<UnusualWarning> = emptyList(),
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
    private val expenseRepo: ExpenseRepository,
    private val budgetRepo: BudgetRepository,
    private val categoryRepo: CategoryRepository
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

                // Budget progress
                val budgets = budgetRepo.getAllOnce().filter { it.isActive }
                val allCategories = categoryRepo.getAllOnce().associateBy { it.id }
                val budgetProgress = budgets.mapNotNull { budget ->
                    val cat = allCategories[budget.categoryId] ?: return@mapNotNull null
                    val (bFrom, bTo) = ym.toRange()
                    val spent = repo.getCategoryStats(bFrom, bTo, budget.currencyCode)
                        .firstOrNull { it.category.id == budget.categoryId }?.totalMinor ?: 0L
                    BudgetProgress(
                        categoryId = budget.categoryId,
                        categoryName = cat.name,
                        categoryIcon = cat.icon,
                        currencyCode = budget.currencyCode,
                        limitMinor = budget.monthlyLimitMinor,
                        spentMinor = spent,
                        warnAtPercent = budget.warnAtPercent
                    )
                }

                // Safe-to-spend (use default/first budget currency if budgets exist)
                val safeToSpend = if (budgetProgress.isNotEmpty()) {
                    val firstCurrency = budgetProgress.first().currencyCode
                    val sameCurrencyBudgets = budgetProgress.filter { it.currencyCode == firstCurrency }
                    val totalLimit = sameCurrencyBudgets.sumOf { it.limitMinor }
                    val totalSpent = sameCurrencyBudgets.sumOf { it.spentMinor }
                    val daysLeft = if (ym == YearMonth.now()) {
                        (ym.atEndOfMonth().dayOfMonth - today.dayOfMonth + 1).coerceAtLeast(1)
                    } else 1
                    val remaining = totalLimit - totalSpent
                    if (remaining <= 0) {
                        SafeToSpendInfo(firstCurrency, 0L, true, -remaining)
                    } else {
                        SafeToSpendInfo(firstCurrency, remaining / daysLeft, false, 0L)
                    }
                } else null

                // Previous month comparison
                val prevYm = ym.minusMonths(1)
                val (prevFrom, prevTo) = prevYm.toRange()
                val prevMonthComparison = if (code != null) {
                    val prevCats = repo.getCategoryStats(prevFrom, prevTo, code).associateBy { it.category.id }
                    cats.filter { it.totalMinor > 0 || prevCats.containsKey(it.category.id) }
                        .map { cs ->
                            val prev = prevCats[cs.category.id]?.totalMinor ?: 0L
                            CategoryComparison(
                                categoryId = cs.category.id,
                                categoryName = cs.category.name,
                                categoryIcon = cs.category.icon,
                                currencyCode = code,
                                currentMinor = cs.totalMinor,
                                prevMinor = prev
                            )
                        }
                        .filter { it.currentMinor > 0 && it.prevMinor > 0 }
                        .sortedByDescending { kotlin.math.abs(it.diffMinor) }
                        .take(5)
                } else emptyList()

                // Unusual spending warnings (current > 20% above 3-month average)
                val unusualWarnings = if (code != null) {
                    val months3 = (1..3).map { ym.minusMonths(it.toLong()) }
                    val avgMap = mutableMapOf<String, Long>()
                    months3.forEach { m ->
                        val (mFrom, mTo) = m.toRange()
                        repo.getCategoryStats(mFrom, mTo, code).forEach { cs ->
                            avgMap[cs.category.id] = (avgMap.getOrDefault(cs.category.id, 0L) + cs.totalMinor)
                        }
                    }
                    avgMap.entries.forEach { (k, v) -> avgMap[k] = v / 3 }

                    cats.mapNotNull { cs ->
                        val avg = avgMap[cs.category.id] ?: return@mapNotNull null
                        if (avg <= 0 || cs.totalMinor <= 0) return@mapNotNull null
                        val increasePercent = ((cs.totalMinor - avg) * 100 / avg).toInt()
                        if (increasePercent >= 20) {
                            UnusualWarning(
                                categoryName = cs.category.name,
                                categoryIcon = cs.category.icon,
                                currencyCode = code,
                                currentMinor = cs.totalMinor,
                                avgMinor = avg,
                                increasePercent = increasePercent
                            )
                        } else null
                    }.sortedByDescending { it.increasePercent }
                } else emptyList()

                emit(ReportsState(
                    ym, code, currencies, summary, cats, places, sources, daily, catTotals,
                    budgetProgress, safeToSpend, prevMonthComparison, unusualWarnings, false
                ))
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
