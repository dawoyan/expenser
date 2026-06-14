package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.CalendarSyncRuleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CalendarSyncRuleDao {
    @Query("SELECT * FROM calendar_sync_rules ORDER BY sortOrder ASC, name ASC")
    fun getAll(): Flow<List<CalendarSyncRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CalendarSyncRuleEntity)

    @Update
    suspend fun update(entity: CalendarSyncRuleEntity)

    @Query("DELETE FROM calendar_sync_rules WHERE id = :id")
    suspend fun delete(id: String)
}
