package com.davoyans.expenser.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "import_batches")
data class ImportBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceType: String,       // BANK_CSV
    val bankTemplateId: Long?,
    val bankName: String?,
    val fileName: String,
    val fileHash: String,
    val targetYearMonth: String,
    val statementStartDate: String?,
    val statementEndDate: String?,
    val moneySourceId: String?,
    val status: String,           // PREVIEWED, APPLIED, CANCELLED, ROLLED_BACK, FAILED
    val rowsTotal: Int,
    val rowsMatched: Int,
    val rowsUpdated: Int,
    val rowsSuggested: Int,
    val rowsInserted: Int,
    val rowsSkipped: Int,
    val createdAt: Long,
    val appliedAt: Long?,
    val errorMessage: String?
)
