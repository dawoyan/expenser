package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "bank_import_reminders",
    indices = [
        Index("moneySourceId"),
        Index(value = ["targetYearMonth", "moneySourceId"], unique = true)
    ]
)
data class BankImportReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val targetYearMonth: String,  // e.g. "2026-05"
    val moneySourceId: String,
    val status: String,           // PENDING, DONE, SKIPPED
    val doneBy: String,           // USER, IMPORT, NONE
    val doneAt: Long?,
    val importBatchId: Long?,
    val createdAt: Long,
    val updatedAt: Long
)
