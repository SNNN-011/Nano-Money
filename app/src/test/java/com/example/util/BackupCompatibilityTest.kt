package com.example.util

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupCompatibilityTest {
    @get:Rule val dir = TemporaryFolder()

    private fun book(kind: String = "book") = "Catbit_1_${kind}_${java.util.UUID.randomUUID()}.book"

    @Test fun filtersExtensionsAfterPrefixSearchAndSkipsEmptyUploads() {
        assertFalse(BackupCompatibility.listable("Cadangan_Data_NanoMoney.db", 100))
        assertFalse(BackupCompatibility.listable(book(), 0))
        assertTrue(BackupCompatibility.listable(book(), 123))
        assertTrue(BackupCompatibility.listable(book("safety"), 123))
    }

    @Test fun ignoresOtherVersions() {
        assertFalse(BackupCompatibility.listable(book().replace("_1_", "_2_"), 100))
    }

    @Test fun checksLegacyHeaderIndependentlyOfFileExtension() {
        val file = dir.newFile("restore.zip")
        file.writeBytes("SQLite format 3\u0000".toByteArray() + ByteArray(84))
        assertTrue(BackupCompatibility.isLegacyDatabase(file))
        file.writeBytes("SQLite format 3\u0000".toByteArray())
        assertFalse(BackupCompatibility.isLegacyDatabase(file))
        file.writeBytes("PK".toByteArray() + ByteArray(100))
        assertFalse(BackupCompatibility.isLegacyDatabase(file))
    }

    @Test fun keepsFiveRegularBackupsAndAllLegacyAndSafetyCopies() {
        val ordinary = (1..7).map { "$it" to book() }
        val excluded = listOf("old" to "Cadangan_Data_NanoMoney.db",
            "safety" to book("safety"),
            "manual" to "backup_other.zip", "zip" to "NanoMoney_backup_20261214_120000.zip")
        assertEquals(listOf("6"), BackupCompatibility.rotationCandidates(excluded + ordinary, "7"))
        assertEquals(listOf("6", "7"), BackupCompatibility.rotationCandidates(ordinary + excluded, "1"))
    }

    @Test fun failedSafetyCopyCannotReplaceCurrentBook() = runBlocking {
        var calls = 0
        val run: suspend () -> BackupHelper.RestoreResult = {
            calls++
            BackupHelper.RestoreResult(true, "ok")
        }
        assertFalse(BackupCompatibility.withSafetyCopy({ false }, run).success)
        assertFalse(BackupCompatibility.withSafetyCopy({ error("offline") }, run).success)
        assertEquals(0, calls)
        assertTrue(BackupCompatibility.withSafetyCopy({ true }, run).success)
        assertEquals(1, calls)
    }
}
