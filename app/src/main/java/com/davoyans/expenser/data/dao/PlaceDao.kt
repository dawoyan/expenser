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

    // Active canonical places only (not merged into another place)
    @Query("SELECT * FROM places WHERE isActive = 1 AND mergedIntoPlaceId IS NULL ORDER BY name ASC")
    fun getActiveCanonical(): Flow<List<PlaceEntity>>

    @Query("SELECT * FROM places WHERE isActive = 1 AND mergedIntoPlaceId IS NULL ORDER BY name ASC")
    suspend fun getActiveCanonicalOnce(): List<PlaceEntity>

    @Query("SELECT * FROM places ORDER BY name ASC")
    suspend fun getAllOnce(): List<PlaceEntity>

    @Query("SELECT * FROM places WHERE id = :id")
    suspend fun getById(id: String): PlaceEntity?

    @Query("SELECT * FROM places WHERE normalizedKey = :key AND isActive = 1 AND mergedIntoPlaceId IS NULL LIMIT 1")
    suspend fun findByNormalizedKey(key: String): PlaceEntity?

    @Query("SELECT * FROM places WHERE (name LIKE '%' || :query || '%') AND isActive = 1 AND mergedIntoPlaceId IS NULL ORDER BY name ASC LIMIT 50")
    suspend fun searchByName(query: String): List<PlaceEntity>

    @Query("UPDATE places SET normalizedKey = :key, updatedAt = :now WHERE id = :id")
    suspend fun updateNormalizedKey(id: String, key: String, now: Long)

    @Query("SELECT COUNT(*) FROM places WHERE normalizedKey IS NULL OR TRIM(normalizedKey) = ''")
    suspend fun countInvalidNormalizedKeys(): Int

    @Query("SELECT * FROM places WHERE normalizedKey IS NULL OR TRIM(normalizedKey) = '' ORDER BY name ASC")
    suspend fun getInvalidNormalizedKeyPlaces(): List<PlaceEntity>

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
