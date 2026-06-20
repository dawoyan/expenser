package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.PlaceAliasEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaceAliasDao {

    @Query("SELECT * FROM place_aliases WHERE placeId = :placeId ORDER BY useCount DESC")
    suspend fun getByPlaceIdOnce(placeId: String): List<PlaceAliasEntity>

    @Query("SELECT * FROM place_aliases ORDER BY useCount DESC")
    suspend fun getAllOnce(): List<PlaceAliasEntity>

    @Query("SELECT * FROM place_aliases WHERE normalizedAliasKey = :key LIMIT 1")
    suspend fun findByNormalizedKey(key: String): PlaceAliasEntity?

    @Query("SELECT * FROM place_aliases WHERE aliasText LIKE '%' || :query || '%' OR normalizedAliasKey LIKE '%' || :query || '%' LIMIT 20")
    suspend fun searchByText(query: String): List<PlaceAliasEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: PlaceAliasEntity)

    @Query("UPDATE place_aliases SET useCount = useCount + 1, lastUsedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun incrementUseCount(id: String, now: Long)

    @Query("UPDATE place_aliases SET placeId = :newPlaceId, updatedAt = :now WHERE placeId = :oldPlaceId")
    suspend fun reassignToPlace(oldPlaceId: String, newPlaceId: String, now: Long)

    @Query("DELETE FROM place_aliases WHERE placeId = :placeId")
    suspend fun deleteForPlace(placeId: String)

    @Query("SELECT COUNT(*) FROM place_aliases WHERE placeId = :placeId")
    suspend fun countForPlace(placeId: String): Int
}
