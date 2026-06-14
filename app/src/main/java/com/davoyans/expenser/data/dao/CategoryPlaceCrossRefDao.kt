package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.CategoryPlaceCrossRefEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryPlaceCrossRefDao {
    @Query("SELECT * FROM category_place_cross_ref WHERE categoryId = :categoryId")
    fun getForCategory(categoryId: String): Flow<List<CategoryPlaceCrossRefEntity>>

    @Query("SELECT * FROM category_place_cross_ref WHERE placeId = :placeId")
    suspend fun getCategoriesForPlace(placeId: String): List<CategoryPlaceCrossRefEntity>

    @Query("SELECT * FROM category_place_cross_ref")
    suspend fun getAllOnce(): List<CategoryPlaceCrossRefEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(ref: CategoryPlaceCrossRefEntity)

    @Query("DELETE FROM category_place_cross_ref WHERE categoryId = :categoryId AND placeId = :placeId")
    suspend fun delete(categoryId: String, placeId: String)

    @Query("DELETE FROM category_place_cross_ref WHERE placeId = :placeId")
    suspend fun deleteForPlace(placeId: String)

    @Query("SELECT EXISTS(SELECT 1 FROM category_place_cross_ref WHERE categoryId = :categoryId AND placeId = :placeId)")
    suspend fun exists(categoryId: String, placeId: String): Boolean
}
