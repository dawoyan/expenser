package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.PlaceUsageEntity

@Dao
interface PlaceUsageDao {

    @Query("SELECT * FROM place_usage WHERE subcategoryId = :subcategoryId ORDER BY useCount DESC, lastUsedAt DESC LIMIT :limit")
    suspend fun getBySubcategory(subcategoryId: String, limit: Int): List<PlaceUsageEntity>

    @Query("SELECT * FROM place_usage WHERE categoryId = :categoryId ORDER BY useCount DESC, lastUsedAt DESC LIMIT :limit")
    suspend fun getByCategory(categoryId: String, limit: Int): List<PlaceUsageEntity>

    @Query("SELECT * FROM place_usage ORDER BY useCount DESC, lastUsedAt DESC LIMIT :limit")
    suspend fun getGlobal(limit: Int): List<PlaceUsageEntity>

    @Query("SELECT * FROM place_usage WHERE placeId = :placeId AND categoryId = :categoryId AND subcategoryId = :subcategoryId LIMIT 1")
    suspend fun findWithSubcat(placeId: String, categoryId: String, subcategoryId: String): PlaceUsageEntity?

    @Query("SELECT * FROM place_usage WHERE placeId = :placeId AND categoryId = :categoryId AND subcategoryId IS NULL LIMIT 1")
    suspend fun findWithoutSubcat(placeId: String, categoryId: String): PlaceUsageEntity?

    @Query("SELECT * FROM place_usage WHERE placeId = :placeId ORDER BY useCount DESC, lastUsedAt DESC LIMIT 1")
    suspend fun getTopForPlace(placeId: String): PlaceUsageEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: PlaceUsageEntity)

    @Query("UPDATE place_usage SET useCount = useCount + 1, lastUsedAt = :now, updatedAt = :now WHERE placeId = :placeId AND categoryId = :categoryId AND subcategoryId = :subcategoryId")
    suspend fun incrementWithSubcat(placeId: String, categoryId: String, subcategoryId: String, now: Long)

    @Query("UPDATE place_usage SET useCount = useCount + 1, lastUsedAt = :now, updatedAt = :now WHERE placeId = :placeId AND categoryId = :categoryId AND subcategoryId IS NULL")
    suspend fun incrementWithoutSubcat(placeId: String, categoryId: String, now: Long)
}
