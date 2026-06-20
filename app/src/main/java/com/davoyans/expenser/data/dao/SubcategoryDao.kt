package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.SubcategoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubcategoryDao {
    @Query("SELECT * FROM subcategories WHERE categoryId = :categoryId AND isActive = 1 ORDER BY sortOrder ASC, name ASC")
    fun getByCategory(categoryId: String): Flow<List<SubcategoryEntity>>

    @Query("SELECT * FROM subcategories WHERE categoryId = :categoryId ORDER BY sortOrder ASC, name ASC")
    fun getAllByCategory(categoryId: String): Flow<List<SubcategoryEntity>>

    @Query("SELECT * FROM subcategories WHERE categoryId = :categoryId AND (placeId IS NULL OR placeId = :placeId) AND isActive = 1 ORDER BY sortOrder ASC, name ASC")
    fun getByCategoryAndPlace(categoryId: String, placeId: String): Flow<List<SubcategoryEntity>>

    @Query("SELECT * FROM subcategories WHERE categoryId = :categoryId ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllByCategoryOnce(categoryId: String): List<SubcategoryEntity>

    @Query("SELECT * FROM subcategories ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllOnce(): List<SubcategoryEntity>

    @Query("SELECT * FROM subcategories WHERE id = :id")
    suspend fun getById(id: String): SubcategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SubcategoryEntity)

    @Update
    suspend fun update(entity: SubcategoryEntity)

    @Query("UPDATE subcategories SET isActive = 0, updatedAt = :now WHERE id = :id")
    suspend fun deactivate(id: String, now: Long)

    @Query("UPDATE subcategories SET isActive = 1, updatedAt = :now WHERE id = :id")
    suspend fun activate(id: String, now: Long)

    @Query("SELECT COUNT(*) FROM expenses WHERE subcategoryId = :id AND isDeleted = 0")
    suspend fun countUsages(id: String): Int

    @Query("DELETE FROM subcategories WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM subcategories WHERE categoryId = :categoryId")
    suspend fun deleteByCategory(categoryId: String)

    @Query("SELECT * FROM subcategories WHERE categoryId = :categoryId AND lower(name) = lower(:name) LIMIT 1")
    suspend fun getByNameAndCategory(name: String, categoryId: String): SubcategoryEntity?
}
