package com.davoyans.expenser.data.dao

import androidx.room.*
import com.davoyans.expenser.data.entity.AutoPayEntity
import com.davoyans.expenser.data.entity.AutoPayOccurrenceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AutoPayDao {
    @Query("SELECT * FROM auto_pay WHERE isActive = 1 ORDER BY title ASC")
    fun getActive(): Flow<List<AutoPayEntity>>

    @Query("SELECT * FROM auto_pay ORDER BY title ASC")
    fun getAll(): Flow<List<AutoPayEntity>>

    @Query("SELECT * FROM auto_pay WHERE isActive = 1 AND isPaused = 0")
    suspend fun getActiveNotPausedOnce(): List<AutoPayEntity>

    @Query("SELECT * FROM auto_pay ORDER BY title ASC")
    suspend fun getAllOnce(): List<AutoPayEntity>

    @Query("SELECT * FROM auto_pay WHERE id = :id")
    suspend fun getById(id: String): AutoPayEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AutoPayEntity)

    @Update
    suspend fun update(entity: AutoPayEntity)

    @Query("UPDATE auto_pay SET isActive = 0, updatedAt = :now WHERE id = :id")
    suspend fun deactivate(id: String, now: Long)

    @Query("UPDATE auto_pay SET isPaused = :paused, updatedAt = :now WHERE id = :id")
    suspend fun setPaused(id: String, paused: Boolean, now: Long)

    @Query("UPDATE auto_pay SET nextDueDate = :nextDate, lastGeneratedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun updateNextDue(id: String, nextDate: String, now: Long)

    // Occurrences
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOccurrence(entity: AutoPayOccurrenceEntity): Long

    @Query("SELECT * FROM auto_pay_occurrence WHERE autoPayId = :autoPayId ORDER BY dueDate DESC")
    fun getOccurrences(autoPayId: String): Flow<List<AutoPayOccurrenceEntity>>

    @Query("SELECT * FROM auto_pay_occurrence WHERE autoPayId = :autoPayId AND dueDate = :dueDate LIMIT 1")
    suspend fun getOccurrence(autoPayId: String, dueDate: String): AutoPayOccurrenceEntity?

    @Query("SELECT * FROM auto_pay_occurrence ORDER BY createdAt ASC")
    suspend fun getAllOccurrencesOnce(): List<AutoPayOccurrenceEntity>
}
