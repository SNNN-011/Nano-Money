package com.example.util

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.DataOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalBackupCryptoTest {
    @get:Rule val dir = TemporaryFolder()

    private fun bookFile(body: String = "Catbit-buku-sintetis-transaksi-12500"): java.io.File {
        val file = dir.newFile("sumber.book")
        DataOutputStream(file.outputStream()).use { out ->
            out.writeUTF("Catbit.book/1")
            out.write(body.toByteArray())
            out.write(ByteArray(32) { 7 })
        }
        return file
    }

    @Test fun detectsPlainAndEncryptedArchives() {
        val book = bookFile()
        assertTrue(LocalBackupCrypto.isBook(book))
        assertFalse(LocalBackupCrypto.isEncrypted(book))
        val locked = dir.newFile("kunci.book")
        LocalBackupCrypto.encrypt(book, locked, "uji-sandi-11".toCharArray())
        assertTrue(LocalBackupCrypto.isEncrypted(locked))
        assertFalse(LocalBackupCrypto.isBook(locked))
        assertEquals(LocalBackup.Kind.BOOK, LocalBackup.inspect(book))
        assertEquals(LocalBackup.Kind.ENCRYPTED, LocalBackup.inspect(locked))
    }

    @Test fun passwordRoundTripHidesBookContents() {
        val book = bookFile()
        val locked = dir.newFile("rahasia.book")
        val opened = dir.newFile("buka.book")
        LocalBackupCrypto.encrypt(book, locked, "uji-sandi-11".toCharArray())
        val cipherText = locked.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(cipherText.contains("Catbit-buku-sintetis-transaksi-12500"))
        assertFalse(cipherText.contains("Catbit.book/1"))
        LocalBackupCrypto.decrypt(locked, opened, "uji-sandi-11".toCharArray())
        assertArrayEquals(book.readBytes(), opened.readBytes())
    }

    @Test fun wrongPasswordAndCorruptionAreRejected() {
        val book = bookFile()
        val locked = dir.newFile("rusak.book")
        val opened = dir.newFile("gagal.book")
        LocalBackupCrypto.encrypt(book, locked, "uji-sandi-11".toCharArray())
        try {
            LocalBackupCrypto.decrypt(locked, opened, "password-salah".toCharArray())
            fail("password salah harus ditolak")
        } catch (error: LocalBackupCrypto.WrongPasswordException) {
            assertTrue(error.message!!.contains("Password salah"))
        }
        val bytes = locked.readBytes()
        bytes[bytes.lastIndex] = bytes.last().inc()
        locked.writeBytes(bytes)
        try {
            LocalBackupCrypto.decrypt(locked, opened, "uji-sandi-11".toCharArray())
            fail("berkas rusak harus ditolak")
        } catch (error: LocalBackupCrypto.WrongPasswordException) {
            assertTrue(error.message!!.contains("rusak"))
        }
        assertFalse(opened.exists() && opened.length() > 0 && opened.readBytes().contentEquals(book.readBytes()))
    }

    @Test fun inspectKeepsLegacyZipAndUnknownSeparate() {
        val zip = dir.newFile("lama.zip")
        zip.writeBytes(byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4) + ByteArray(40))
        assertEquals(LocalBackup.Kind.ZIP, LocalBackup.inspect(zip))
        val unknown = dir.newFile("acak.bin")
        unknown.writeBytes(ByteArray(64) { 9 })
        assertEquals(LocalBackup.Kind.UNKNOWN, LocalBackup.inspect(unknown))
        val sqlite = dir.newFile("lama.db")
        sqlite.writeBytes("SQLite format 3\u0000".toByteArray() + ByteArray(90))
        assertEquals(LocalBackup.Kind.LEGACY_DB, LocalBackup.inspect(sqlite))
    }
}
