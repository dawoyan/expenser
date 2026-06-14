package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.PlaceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaceDao {
    @Query("""
        SELECT p.* FROM places p
        INNER JOIN category_place_cross_ref r ON p.id = r.placeId
        WHERE r.categoryId = :categoryId AND p.isActive = 1
        ORDER BY p.sortOrder ASC, p.name ASC
    """)
    fun getByCategory(categoryId: String): Flow<List<PlaceEntity>>

    @Query("""
        SELECT p.* FROM places p
        INNER JOIN category_place_cross_ref r ON p.id = r.placeId
        WHERE r.categoryId = :categoryId
        ORDER BY p.sortOrder ASC, p.name ASC
    """)
    fun getAllByCategory(categoryId: String): Flow<List<PlaceEntity>>

    @Query("""
        SELECT p.* FROM places p
        INNER JOIN category_place_cross_ref r ON p.id = r.placeId
        WHERE r.categoryId = :categoryId AND p.isActive = 1
        ORDER BY p.sortOrder ASC, p.name ASC
    """)
    suspend fun getActiveByCategoryOnce(categoryId: String): List<PlaceEntity>

    @Query("SELECT * FROM places WHERE isActive = 1 ORDER BY name ASC")
    fun getAllActive(): Flow<List<PlaceEntity>>

    @Query("SELECT * FROM places WHERE isActive = 1 ORDER BY name ASC")
    suspend fun getAllActiveOnce(): List<PlaceEntity>

    @Query("SELECT * FROM places ORDER BY name ASC")
    suspend fun getAllOnce(): List<PlaceEntity>

    @Query("SELECT * FROM places WHERE id = :id")
    suspend fun getById(id: String): PlaceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PlaceEntity)

    @Update
    suspend fun update(entity: PlaceEntity)

    @Query("UPDATE places SET isActive = 0, updatedAt = :now WHERE id = :id")
    suspend fun deactivate(id: String, now: Long)

    @Query("UPDATE places SET isActive = 1, updatedAt = :now WHERE id = :id")
    suspend fun activate(id: String, now: Long)

    @Query("SELECT COUNT(*) FROM expenses WHERE placeId = :id AND isDeleted = 0")
    suspend fun countUsages(id: String): Int

    @Query("DELETE FROM places WHERE id = :id")
    suspend fun delete(id: String)
}
