package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.CategoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE isActive = 1 ORDER BY sortOrder ASC, name ASC")
    fun getActive(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    fun getAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllOnce(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CategoryEntity)

    @Update
    suspend fun update(entity: CategoryEntity)

    @Query("UPDATE categories SET isActive = 0, updatedAt = :now WHERE id = :id")
    suspend fun deactivate(id: String, now: Long)

    @Query("UPDATE categories SET isActive = 1, updatedAt = :now WHERE id = :id")
    suspend fun activate(id: String, now: Long)

    @Query("UPDATE categories SET color = :color, updatedAt = :now WHERE id = :id")
    suspend fun updateColor(id: String, color: String?, now: Long)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM expenses WHERE categoryId = :id AND isDeleted = 0")
    suspend fun countUsages(id: String): Int
}
