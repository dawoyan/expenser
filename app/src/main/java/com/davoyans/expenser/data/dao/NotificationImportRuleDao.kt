package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.NotificationImportRuleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationImportRuleDao {
    @Query("SELECT * FROM notification_import_rules ORDER BY sortOrder ASC, name ASC")
    fun getAll(): Flow<List<NotificationImportRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: NotificationImportRuleEntity)

    @Update
    suspend fun update(entity: NotificationImportRuleEntity)

    @Query("DELETE FROM notification_import_rules WHERE id = :id")
    suspend fun delete(id: String)
}
