package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.ExpenseDao
import com.davoyans.expenser.domain.model.*
import com.davoyans.expenser.data.dao.CategoryCurrencyAggregate
import java.time.LocalDate

class ReportRepository(
    private val dao: ExpenseDao,
    private val catRepo: CategoryRepository,
    private val placeRepo: PlaceRepository,
    private val sourceRepo: MoneySourceRepository
) {
    suspend fun getSummary(from: Long, to: Long, currency: String): PeriodSummary {
        val result = dao.totalForPeriod(from, to, currency)
        val perCurrency = dao.totalsPerCurrency(from, to).map { it.currencyCode to it.total }
        return PeriodSummary(result?.total ?: 0L, result?.count ?: 0, currency, perCurrency)
    }

    suspend fun getSummaryAllCurrencies(from: Long, to: Long): PeriodSummary {
        val rows = dao.totalsPerCurrency(from, to)
        val perCurrency = rows.map { it.currencyCode to it.total }
        val totalCount = rows.sumOf { it.count }
        return PeriodSummary(0L, totalCount, "ALL", perCurrency)
    }

    suspend fun getCategoryStats(from: Long, to: Long, currency: String): List<CategoryStat> {
        val cats = catRepo.getAllOnce().associateBy { it.id }
        return dao.expenseByCategory(from, to, currency)
            .mapNotNull { agg -> cats[agg.categoryId]?.let { CategoryStat(it, agg.total, agg.count) } }
            .sortedByDescending { it.totalMinor }
    }

    suspend fun getCategoryStatsAllCurrencies(from: Long, to: Long): List<CategoryStat> {
        val cats = catRepo.getAllOnce().associateBy { it.id }
        return dao.expenseByCategoryAllCurrencies(from, to)
            .mapNotNull { agg -> cats[agg.categoryId]?.let { CategoryStat(it, agg.total, agg.count) } }
            .sortedByDescending { it.count }
    }

    suspend fun getPlaceStats(from: Long, to: Long, currency: String): List<PlaceStat> {
        val places = placeRepo.getAllOnce().associateBy { it.id }
        return dao.expenseByPlace(from, to, currency)
            .mapNotNull { agg -> agg.placeId?.let { places[it] }?.let { PlaceStat(it, agg.total, agg.count) } }
            .sortedByDescending { it.totalMinor }
    }

    suspend fun getPlaceStatsAllCurrencies(from: Long, to: Long): List<PlaceStat> {
        val places = placeRepo.getAllOnce().associateBy { it.id }
        // Use first available currency to get place stats (approximate for display)
        val perCurr = dao.totalsPerCurrency(from, to).firstOrNull()?.currencyCode ?: "AMD"
        return dao.expenseByPlace(from, to, perCurr)
            .mapNotNull { agg -> agg.placeId?.let { places[it] }?.let { PlaceStat(it, agg.total, agg.count) } }
            .sortedByDescending { it.totalMinor }
    }

    suspend fun getSourceStats(from: Long, to: Long, currency: String): List<SourceStat> {
        val sources = sourceRepo.getAllOnce().associateBy { it.id }
        return dao.expenseBySource(from, to, currency)
            .mapNotNull { agg -> sources[agg.moneySourceId]?.let { SourceStat(it, agg.total, agg.count) } }
            .sortedByDescending { it.totalMinor }
    }

    suspend fun getDailyTotals(from: Long, to: Long, currency: String): List<DailyTotal> =
        dao.dailyTotals(from, to, currency).map { agg ->
            DailyTotal(LocalDate.ofEpochDay(agg.dayEpoch), agg.total)
        }

    suspend fun getDailyTotalsAllCurrencies(from: Long, to: Long): List<DailyTotal> {
        val currency = dao.totalsPerCurrency(from, to).firstOrNull()?.currencyCode ?: "AMD"
        return getDailyTotals(from, to, currency)
    }

    suspend fun getCategoryTotalsAllCurrencies(from: Long, to: Long): List<CategoryTotals> {
        val cats = catRepo.getAllOnce().associateBy { it.id }
        val rows = dao.expenseByCategoryAndCurrency(from, to)
        return rows.groupBy { it.categoryId }
            .mapNotNull { (catId, entries) ->
                cats[catId]?.let { cat ->
                    CategoryTotals(cat, entries.map { it.currencyCode to it.total }, entries.sumOf { it.count })
                }
            }
            .sortedByDescending { it.count }
    }
}
