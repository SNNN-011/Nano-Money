package com.example.util

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupCompatibilityTest {
    @get:Rule val dir = TemporaryFolder()

    @Test fun filtersExtensionsAfterPrefixSearchAndSkipsEmptyUploads() {
        assertTrue(BackupCompatibility.listable("Cadangan_Data_NanoMoney.db", 100))
        assertTrue(BackupCompatibility.listable("NanoMoney_backup_safety_synthetic.zip.nmbackup", 123))
        assertTrue(BackupCompatibility.listable("DataNanoMoney_1.zip", 23))
        assertFalse(BackupCompatibility.listable("backup_unknown.zip.tmp", 20))
        assertFalse(BackupCompatibility.listable("NanoMoney_backup_1.zip.nmbackup", 0))
    }

    @Test fun bothGenerationsRemainDiscoverable() {
        assertTrue(BackupHelper.newBackupFileName().startsWith("Catbit_backup_"))
        val files = (1..7).map {
            val prefix = if (it % 2 == 0) "NanoMoney" else "Catbit"
            "$it" to ("$prefix" + "_backup_20261225_12000$it.zip.nmbackup")
        }
        assertTrue(files.all { BackupCompatibility.listable(it.second, 123) })
        val safety = "safe" to "Catbit_backup_safety_abc.zip.nmbackup"
        assertTrue(BackupCompatibility.listable(safety.second, 123))
        assertEquals(listOf("6"), BackupCompatibility.rotationCandidates(files + safety, "7"))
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
        val ordinary = (1..7).map { "$it" to "NanoMoney_backup_20261214_12000$it.zip.nmbackup" }
        val excluded = listOf("old" to "Cadangan_Data_NanoMoney.db",
            "safety" to "NanoMoney_backup_safety_abc.zip.nmbackup",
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
