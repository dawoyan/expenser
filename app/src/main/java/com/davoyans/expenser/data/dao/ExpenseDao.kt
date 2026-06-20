package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.ExpenseEntity
import kotlinx.coroutines.flow.Flow

data class CategoryAggregate(val categoryId: String, val total: Long, val count: Int)
data class CategoryCurrencyAggregate(val categoryId: String, val currencyCode: String, val total: Long, val count: Int)
data class PlaceAggregate(val placeId: String?, val total: Long, val count: Int)
data class SourceAggregate(val moneySourceId: String, val total: Long, val count: Int)
data class DailyAggregate(val dayEpoch: Long, val total: Long, val count: Int)
data class TotalResult(val total: Long?, val count: Int)
data class CurrencyTotal(val currencyCode: String, val total: Long, val count: Int)
data class SubcatUsage(val subcategoryId: String, val count: Int)
data class SourceUsage(val moneySourceId: String, val count: Int)
data class PlaceUsage(val placeId: String, val count: Int)

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to ORDER BY expenseDateTime DESC")
    fun getByPeriod(from: Long, to: Long): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to AND currencyCode = :currency ORDER BY expenseDateTime DESC")
    fun getByPeriodAndCurrency(from: Long, to: Long, currency: String): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE isDeleted = 0 ORDER BY expenseDateTime DESC LIMIT :limit")
    fun getRecent(limit: Int): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE isDeleted = 0 ORDER BY expenseDateTime DESC")
    suspend fun getAllOnce(): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun getById(id: String): ExpenseEntity?

    @Query("SELECT * FROM expenses WHERE clientSaveId = :clientSaveId LIMIT 1")
    suspend fun getByClientSaveId(clientSaveId: String): ExpenseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ExpenseEntity)

    @Update
    suspend fun update(entity: ExpenseEntity)

    @Query("UPDATE expenses SET isDeleted = 1, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query("SELECT categoryId, SUM(amountMinor) as total, COUNT(*) as count FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to AND currencyCode = :currency GROUP BY categoryId")
    suspend fun expenseByCategory(from: Long, to: Long, currency: String): List<CategoryAggregate>

    @Query("SELECT placeId, SUM(amountMinor) as total, COUNT(*) as count FROM expenses WHERE isDeleted = 0 AND placeId IS NOT NULL AND expenseDateTime >= :from AND expenseDateTime < :to AND currencyCode = :currency GROUP BY placeId")
    suspend fun expenseByPlace(from: Long, to: Long, currency: String): List<PlaceAggregate>

    @Query("SELECT moneySourceId, SUM(amountMinor) as total, COUNT(*) as count FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to AND currencyCode = :currency GROUP BY moneySourceId")
    suspend fun expenseBySource(from: Long, to: Long, currency: String): List<SourceAggregate>

    @Query("SELECT (expenseDateTime / 86400000) as dayEpoch, SUM(amountMinor) as total, COUNT(*) as count FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to AND currencyCode = :currency GROUP BY dayEpoch ORDER BY dayEpoch ASC")
    suspend fun dailyTotals(from: Long, to: Long, currency: String): List<DailyAggregate>

    @Query("SELECT SUM(amountMinor) as total, COUNT(*) as count FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to AND currencyCode = :currency")
    suspend fun totalForPeriod(from: Long, to: Long, currency: String): TotalResult?

    @Query("SELECT currencyCode, SUM(amountMinor) as total, COUNT(*) as count FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to GROUP BY currencyCode")
    suspend fun totalsPerCurrency(from: Long, to: Long): List<CurrencyTotal>

    @Query("SELECT categoryId, SUM(amountMinor) as total, COUNT(*) as count FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to GROUP BY categoryId ORDER BY count DESC")
    suspend fun expenseByCategoryAllCurrencies(from: Long, to: Long): List<CategoryAggregate>

    @Query("SELECT categoryId, SUM(amountMinor) as total, COUNT(*) as count FROM expenses WHERE isDeleted = 0 GROUP BY categoryId ORDER BY count DESC")
    suspend fun expenseByCategoryAllTime(): List<CategoryAggregate>

    @Query("SELECT categoryId, currencyCode, SUM(amountMinor) as total, COUNT(*) as count FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to GROUP BY categoryId, currencyCode ORDER BY categoryId ASC, total DESC")
    suspend fun expenseByCategoryAndCurrency(from: Long, to: Long): List<CategoryCurrencyAggregate>

    @Query("SELECT * FROM expenses WHERE isDeleted = 0 AND categoryId = :categoryId ORDER BY expenseDateTime DESC LIMIT 1")
    suspend fun getLatestByCategory(categoryId: String): ExpenseEntity?

    @Query("SELECT * FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to AND categoryId = :categoryId ORDER BY expenseDateTime DESC")
    suspend fun getByPeriodAndCategory(from: Long, to: Long, categoryId: String): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to AND categoryId = :categoryId AND currencyCode = :currency ORDER BY expenseDateTime DESC")
    suspend fun getByPeriodAndCategoryAndCurrency(from: Long, to: Long, categoryId: String, currency: String): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to AND placeId = :placeId ORDER BY expenseDateTime DESC")
    suspend fun getByPeriodAndPlace(from: Long, to: Long, placeId: String): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to AND placeId = :placeId AND currencyCode = :currency ORDER BY expenseDateTime DESC")
    suspend fun getByPeriodAndPlaceAndCurrency(from: Long, to: Long, placeId: String, currency: String): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to AND moneySourceId = :sourceId ORDER BY expenseDateTime DESC")
    suspend fun getByPeriodAndSource(from: Long, to: Long, sourceId: String): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE isDeleted = 0 AND expenseDateTime >= :from AND expenseDateTime < :to AND moneySourceId = :sourceId AND currencyCode = :currency ORDER BY expenseDateTime DESC")
    suspend fun getByPeriodAndSourceAndCurrency(from: Long, to: Long, sourceId: String, currency: String): List<ExpenseEntity>

    @Query("SELECT COUNT(*) FROM expenses WHERE isDeleted = 0 AND placeId = :placeId")
    suspend fun countByPlace(placeId: String): Int

    @Query("SELECT COUNT(*) FROM expenses WHERE isDeleted = 0 AND categoryId = :categoryId")
    suspend fun countByCategory(categoryId: String): Int

    @Query("UPDATE expenses SET categoryId = :newCategoryId, subcategoryId = :newSubcatId WHERE categoryId = :oldCategoryId AND isDeleted = 0")
    suspend fun reassignCategory(oldCategoryId: String, newCategoryId: String, newSubcatId: String?)

    @Query("UPDATE expenses SET placeId = :newPlaceId WHERE placeId = :oldPlaceId AND isDeleted = 0")
    suspend fun reassignPlace(oldPlaceId: String, newPlaceId: String?)

    @Query("UPDATE expenses SET subcategoryId = :newSubcatId WHERE subcategoryId = :oldSubcatId AND isDeleted = 0")
    suspend fun reassignSubcategory(oldSubcatId: String, newSubcatId: String?)

    @Query("UPDATE expenses SET subcategoryId = :newSubcatId, needsSubcatReview = 1, updatedAt = :now WHERE subcategoryId = :oldSubcatId AND isDeleted = 0")
    suspend fun reassignSubcategoryWithReview(oldSubcatId: String, newSubcatId: String?, now: Long)

    @Query("UPDATE expenses SET needsSubcatReview = 0, updatedAt = :now WHERE id = :id")
    suspend fun clearSubcatReview(id: String, now: Long)

    @Query("SELECT COUNT(*) FROM expenses WHERE isDeleted = 0 AND subcategoryId = :subcatId")
    suspend fun countBySubcat(subcatId: String): Int

    @Query("SELECT subcategoryId, COUNT(*) as count FROM expenses WHERE isDeleted = 0 AND subcategoryId IS NOT NULL GROUP BY subcategoryId")
    suspend fun usageBySubcat(): List<SubcatUsage>

    @Query("SELECT moneySourceId, COUNT(*) as count FROM expenses WHERE isDeleted = 0 GROUP BY moneySourceId")
    suspend fun usageBySource(): List<SourceUsage>

    @Query("SELECT placeId, COUNT(*) as count FROM expenses WHERE isDeleted = 0 AND placeId IS NOT NULL GROUP BY placeId")
    suspend fun usageByPlace(): List<PlaceUsage>
}
