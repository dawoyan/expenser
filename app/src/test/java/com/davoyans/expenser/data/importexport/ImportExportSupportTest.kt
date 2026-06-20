package com.davoyans.expenser.data.importexport

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ImportExportSupportTest {

    @Test
    fun detectCsvType_identifies_expenser_export() {
        val detected = ImportExportSupport.detectCsvType(ImportExportSupport.expenserExpenseHeaders)

        assertEquals(ImportFileType.EXPENSER_EXPENSES_CSV, detected)
    }

    @Test
    fun detectCsvType_identifies_money_manager_format() {
        val detected = ImportExportSupport.detectCsvType(
            listOf("datetime", "amount", "currency", "money_source", "category", "place", "note")
        )

        assertEquals(ImportFileType.MONEY_MANAGER_CSV, detected)
    }

    @Test
    fun detectCsvType_identifies_bank_statement_format() {
        val detected = ImportExportSupport.detectCsvType(
            listOf("Transaction Date", "Posting Date", "Counterparty", "Transaction Amount")
        )

        assertEquals(ImportFileType.BANK_STATEMENT_CSV, detected)
    }

    @Test
    fun detectCsvType_falls_back_to_generic_manual() {
        val detected = ImportExportSupport.detectCsvType(
            listOf("date", "amount", "memo")
        )

        assertEquals(ImportFileType.GENERIC_MANUAL_CSV, detected)
    }

    @Test
    fun createBackupManifest_contains_required_fields() {
        val manifest = ImportExportSupport.createBackupManifest(
            createdAt = Instant.parse("2026-06-20T10:00:00Z"),
            files = listOf("expenses.csv", "categories.csv"),
            omittedFiles = listOf("review_items.csv")
        )

        assertEquals("Expenser", manifest["app"]?.jsonPrimitive?.content)
        assertEquals(1, manifest["formatVersion"]?.jsonPrimitive?.content?.toInt())
        assertEquals("2026-06-20T10:00:00Z", manifest["createdAt"]?.jsonPrimitive?.content)
        assertEquals("expenses.csv", manifest["files"]?.jsonArray?.get(0)?.jsonPrimitive?.content)
        assertEquals("review_items.csv", manifest["omittedFiles"]?.jsonArray?.get(0)?.jsonPrimitive?.content)
    }

    @Test
    fun backupPreview_reads_manifest_and_expense_count() = runBlocking {
        val manifest = """
            {
              "app": "Expenser",
              "formatVersion": 1,
              "createdAt": "2026-06-20T10:00:00Z",
              "files": ["expenses.csv", "categories.csv"],
              "omittedFiles": ["review_items.csv"]
            }
        """.trimIndent()
        val expensesCsv = buildString {
            appendLine(ImportExportSupport.buildCsvRow(ImportExportSupport.expenserExpenseHeaders))
            appendLine(
                ImportExportSupport.buildCsvRow(
                    listOf(
                        "expense-1", "client-1", "2026-06-20T10:00:00Z", "1000", "AMD",
                        "cat-1", "Food", "", "", "", "", "src-1", "Cash", "Note",
                        "IMPORT", "", "", "2026-06-20T10:00:00Z", "2026-06-20T10:00:00Z"
                    )
                )
            )
        }
        val zipBytes = ByteArrayOutputStream().use { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry(ImportExportSupport.BACKUP_MANIFEST_FILE))
                zip.write(manifest.toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(ImportExportSupport.EXPENSES_FILE))
                zip.write(expensesCsv.toByteArray())
                zip.closeEntry()
            }
            output.toByteArray()
        }

        val preview = ExpenserBackupZip.preview("backup.zip", zipBytes)

        assertEquals("backup.zip", preview.fileName)
        assertEquals(2, preview.entryCount)
        assertEquals(1, preview.importSummary.rowsTotal)
        assertTrue(preview.files.contains("expenses.csv"))
        assertTrue(preview.omittedFiles.contains("review_items.csv"))
    }
}
