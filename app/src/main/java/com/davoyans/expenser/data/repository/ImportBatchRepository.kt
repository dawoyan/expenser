package com.davoyans.expenser.data.repository

import com.davoyans.expenser.data.dao.ImportBatchDao
import com.davoyans.expenser.data.dao.ImportRowDao
import com.davoyans.expenser.data.entity.ImportBatchEntity
import com.davoyans.expenser.data.entity.ImportRowEntity
import kotlinx.coroutines.flow.Flow

class ImportBatchRepository(
    private val batchDao: ImportBatchDao,
    private val rowDao: ImportRowDao
) {
    fun getAllBatches(): Flow<List<ImportBatchEntity>> = batchDao.getAll()
    suspend fun getAllBatchesOnce(): List<ImportBatchEntity> = batchDao.getAllOnce()
    suspend fun getBatchById(id: Long): ImportBatchEntity? = batchDao.getById(id)

    suspend fun isFileDuplicate(hash: String): Boolean = batchDao.countByFileHash(hash) > 0
    suspend fun isRowDuplicate(hash: String): Boolean = rowDao.countByRowHash(hash) > 0

    suspend fun saveBatch(batch: ImportBatchEntity): Long = batchDao.insert(batch)
    suspend fun updateBatch(batch: ImportBatchEntity) = batchDao.update(batch)

    suspend fun saveRows(rows: List<ImportRowEntity>) = rowDao.insertAll(rows)
    suspend fun saveRow(row: ImportRowEntity): Long = rowDao.insert(row)
    suspend fun getRowsByBatch(batchId: Long): List<ImportRowEntity> = rowDao.getByBatchOnce(batchId)

    suspend fun markRowApplied(rowId: Long, action: String, createdExpenseId: String?) {
        rowDao.markApplied(rowId, action, createdExpenseId, System.currentTimeMillis())
    }

    suspend fun markRowSkipped(rowId: Long) {
        rowDao.markSkipped(rowId, System.currentTimeMillis())
    }

    suspend fun markBatchApplied(batchId: Long, ins: Int, upd: Int, matched: Int, suggested: Int, skipped: Int) {
        batchDao.updateApplied(batchId, "APPLIED", System.currentTimeMillis(), ins, upd, matched, suggested, skipped)
    }

    suspend fun getAppliedRows(batchId: Long): List<ImportRowEntity> = rowDao.getAppliedByBatch(batchId)

    suspend fun rollbackBatch(batchId: Long) {
        val batch = batchDao.getById(batchId) ?: return
        batchDao.update(batch.copy(status = "ROLLED_BACK"))
        rowDao.deleteByBatch(batchId)
    }
}
