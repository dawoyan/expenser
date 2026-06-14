package com.davoyans.expenser.ui.topay

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.repository.*
import com.davoyans.expenser.domain.model.*
import com.davoyans.expenser.domain.usecase.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class ToPayTab { PENDING, DONE, CANCELLED }

data class ToPayState(
    val tab: ToPayTab = ToPayTab.PENDING,
    val overdue: List<ToPay> = emptyList(),
    val dueToday: List<ToPay> = emptyList(),
    val upcoming: List<ToPay> = emptyList(),
    val done: List<ToPay> = emptyList(),
    val cancelled: List<ToPay> = emptyList(),
    val categories: List<Category> = emptyList(),
    val places: List<Place> = emptyList(),
    val moneySources: List<MoneySource> = emptyList()
)

class ToPayViewModel(
    private val toPayRepo: ToPayRepository,
    private val categoryRepo: CategoryRepository,
    private val placeRepo: PlaceRepository,
    private val moneySourceRepo: MoneySourceRepository,
    private val createUseCase: CreateToPayUseCase,
    private val updateUseCase: UpdateToPayUseCase,
    private val markPaidUseCase: MarkToPayAsPaidUseCase
) : ViewModel() {

    private val _tab = MutableStateFlow(ToPayTab.PENDING)

    private val _pendingItems = toPayRepo.getPendingAndOverdue()
    private val _doneItems = toPayRepo.getDone()
    private val _allItems = toPayRepo.getAll()

    // Places and sources loaded once; categories reactive so new additions appear immediately
    private val _placesAndSources = MutableStateFlow(Pair(emptyList<Place>(), emptyList<MoneySource>()))

    private val _lookupData = categoryRepo.getActive()
        .combine(_placesAndSources) { cats, (places, sources) -> Triple(cats, places, sources) }

    val state: StateFlow<ToPayState> = combine(
        _tab, _pendingItems, _doneItems, _allItems, _lookupData
    ) { tab, pending, done, all, (cats, places, sources) ->
        val today = LocalDate.now()
        val overdue = pending.filter { it.status == ToPayStatus.OVERDUE }
        val dueToday = pending.filter { it.status == ToPayStatus.DUE_TODAY || (it.status == ToPayStatus.PENDING && it.dueDate == today) }
        val upcoming = pending.filter { it.status == ToPayStatus.PENDING && it.dueDate.isAfter(today) }
        val cancelled = all.filter { it.status == ToPayStatus.CANCELLED }
        ToPayState(
            tab = tab,
            overdue = overdue,
            dueToday = dueToday,
            upcoming = upcoming,
            done = done,
            cancelled = cancelled,
            categories = cats,
            places = places,
            moneySources = sources
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ToPayState())

    init {
        viewModelScope.launch {
            toPayRepo.refreshStatuses()
            val places = placeRepo.getAllActiveOnce()
            val sources = moneySourceRepo.getActiveOnce()
            _placesAndSources.value = Pair(places, sources)
        }
    }

    fun setTab(tab: ToPayTab) { _tab.value = tab }

    fun createToPay(input: ToPayInput) = viewModelScope.launch { createUseCase.execute(input) }
    fun updateToPay(id: String, input: ToPayInput) = viewModelScope.launch { updateUseCase.execute(id, input) }
    fun markPaid(toPayId: String, expenseInput: ExpenseInput) = viewModelScope.launch { markPaidUseCase.execute(toPayId, expenseInput) }
    fun cancel(id: String) = viewModelScope.launch { toPayRepo.cancel(id) }
    fun delete(id: String) = viewModelScope.launch { toPayRepo.delete(id) }
}
