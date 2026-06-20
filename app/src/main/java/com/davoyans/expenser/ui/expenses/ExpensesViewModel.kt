package com.davoyans.expenser.ui.expenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.repository.CategoryRepository
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.ReportRepository
import com.davoyans.expenser.data.repository.SubcategoryRepository
import com.davoyans.expenser.domain.model.Category
import com.davoyans.expenser.domain.model.Expense
import com.davoyans.expenser.domain.model.PeriodSummary
import com.davoyans.expenser.domain.model.Subcategory
import com.davoyans.expenser.domain.usecase.DeleteExpenseUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class ExpenseFilter(
    val categoryId: String? = null,
    val subcategoryId: String? = null,
    val sourceType: String? = null  // null = All, "MANUAL", "IMPORT", "TO_PAY", "AUTO_PAY"
)

data class ExpensesState(
    val selectedDate: LocalDate = LocalDate.now(),
    val selectedCurrency: String? = null,
    val filter: ExpenseFilter = ExpenseFilter(),
    val expenses: List<Expense> = emptyList(),
    val groupedByDay: Map<LocalDate, List<Expense>> = emptyMap(),
    val summary: PeriodSummary = PeriodSummary(0L, 0, "AMD", emptyList()),
    val categories: List<Category> = emptyList(),
    val filterSubcategories: List<Subcategory> = emptyList()
) {
    val yearMonth: YearMonth get() = YearMonth.from(selectedDate)
}

@OptIn(ExperimentalCoroutinesApi::class)
class ExpensesViewModel(
    private val expenseRepo: ExpenseRepository,
    private val reportRepo: ReportRepository,
    private val deleteUseCase: DeleteExpenseUseCase,
    private val categoryRepo: CategoryRepository,
    private val subcategoryRepo: SubcategoryRepository
) : ViewModel() {

    private val _selectedDate = MutableStateFlow(LocalDate.now())
    private val _currency = MutableStateFlow<String?>(null)
    private val _filter = MutableStateFlow(ExpenseFilter())
    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    private val _filterSubcats = MutableStateFlow<List<Subcategory>>(emptyList())

    init {
        viewModelScope.launch {
            _categories.value = categoryRepo.getAllOnce().filter { it.isActive }
        }
    }

    val state: StateFlow<ExpensesState> = combine(
        _selectedDate, _currency, _filter, _categories, _filterSubcats
    ) { date, cur, flt, cats, subcats ->
        val ym = YearMonth.from(date)
        val (from, to) = ym.toRange()
        // Fetch synchronously inside flatMapLatest below; here just pass through
        PartialState(date, cur, flt, cats, subcats)
    }.flatMapLatest { ps ->
        val (from, to) = YearMonth.from(ps.date).toRange()
        expenseRepo.getByPeriod(from, to, ps.cur).map { raw ->
            val filtered = raw.filter { e ->
                (ps.flt.categoryId == null || e.category?.id == ps.flt.categoryId) &&
                (ps.flt.subcategoryId == null || e.subcategory?.id == ps.flt.subcategoryId) &&
                (ps.flt.sourceType == null || e.sourceType == ps.flt.sourceType)
            }
            val grouped = filtered
                .groupBy { it.expenseDateTime.atZone(ZoneId.systemDefault()).toLocalDate() }
                .toSortedMap(compareByDescending { it })
            ExpensesState(
                selectedDate = ps.date,
                selectedCurrency = ps.cur,
                filter = ps.flt,
                expenses = filtered,
                groupedByDay = grouped,
                summary = PeriodSummary(
                    totalMinor = filtered.sumOf { it.amountMinor },
                    count = filtered.size,
                    currencyCode = ps.cur ?: "AMD",
                    perCurrency = filtered.groupBy { it.currency.code }
                        .map { (code, list) -> code to list.sumOf { it.amountMinor } }
                ),
                categories = ps.cats,
                filterSubcategories = ps.subcats
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ExpensesState())

    fun prevMonth() {
        _selectedDate.update { d ->
            val prev = YearMonth.from(d).minusMonths(1)
            prev.atDay(minOf(d.dayOfMonth, prev.lengthOfMonth()))
        }
    }

    fun nextMonth() {
        _selectedDate.update { d ->
            val next = YearMonth.from(d).plusMonths(1)
            next.atDay(minOf(d.dayOfMonth, next.lengthOfMonth()))
        }
    }

    fun selectDate(date: LocalDate) { _selectedDate.value = date }
    fun selectCurrency(code: String?) { _currency.value = code }

    fun setFilterCategory(id: String?) {
        _filter.update { it.copy(categoryId = id, subcategoryId = null) }
        _filterSubcats.value = emptyList()
        if (id != null) {
            viewModelScope.launch {
                _filterSubcats.value = subcategoryRepo.getAllByCategoryOnce(id).filter { it.isActive }
            }
        }
    }

    fun setFilterSubcategory(id: String?) { _filter.update { it.copy(subcategoryId = id) } }
    fun setFilterSourceType(source: String?) { _filter.update { it.copy(sourceType = source) } }

    fun preloadFilterSubcats(catId: String?) {
        _filterSubcats.value = emptyList()
        if (catId != null) {
            viewModelScope.launch {
                _filterSubcats.value = subcategoryRepo.getAllByCategoryOnce(catId).filter { it.isActive }
            }
        }
    }

    fun deleteExpense(id: String) = viewModelScope.launch { deleteUseCase.execute(id) }
    fun clearSubcatReview(id: String) = viewModelScope.launch { expenseRepo.clearSubcatReview(id) }

    private fun YearMonth.toRange(): Pair<Long, Long> {
        val zone = ZoneId.systemDefault()
        val from = atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = atEndOfMonth().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return from to to
    }

    private data class PartialState(
        val date: LocalDate,
        val cur: String?,
        val flt: ExpenseFilter,
        val cats: List<Category>,
        val subcats: List<Subcategory>
    )
}
