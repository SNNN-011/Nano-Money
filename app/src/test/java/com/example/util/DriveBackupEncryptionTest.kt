package com.example.util

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DriveBackupEncryptionTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun encryptedArchiveRoundTripsAndRejectsWrongPhrase() {
        val plain = files.newFile()
        val encrypted = files.newFile()
        val restored = files.newFile()
        val data = ByteArray(130_000) { (it % 251).toByte() }
        plain.writeBytes(data)
        DriveBackupEncryption.encrypt(plain, encrypted, "synthetic test phrase")
        assertTrue(DriveBackupEncryption.isEncrypted(encrypted))
        DriveBackupEncryption.decrypt(encrypted, restored, "synthetic test phrase")
        assertArrayEquals(data, restored.readBytes())
        assertThrows(Exception::class.java) {
            DriveBackupEncryption.decrypt(encrypted, restored, "wrong recovery phrase")
        }
    }

    @Test fun rejectsTruncatedArchiveAndDistinguishesLegacyZip() {
        val source = files.newFile()
        java.util.zip.ZipOutputStream(source.outputStream()).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry("financial_tracker_database"))
            zip.write("synthetic-db".toByteArray())
            zip.closeEntry()
        }
        org.junit.Assert.assertFalse(DriveBackupEncryption.isEncrypted(source))
        val encrypted = files.newFile()
        val restored = files.newFile()
        val synthetic = java.util.UUID.randomUUID().toString()
        DriveBackupEncryption.encrypt(source, encrypted, synthetic)
        DriveBackupEncryption.decrypt(encrypted, restored, synthetic)
        assertArrayEquals(source.readBytes(), restored.readBytes())
        java.io.RandomAccessFile(encrypted, "rw").use { it.setLength(it.length() - 1) }
        assertThrows(Exception::class.java) {
            DriveBackupEncryption.decrypt(encrypted, restored, synthetic)
        }
    }
}
