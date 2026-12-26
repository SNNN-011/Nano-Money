package com.example.util

import android.content.Context
import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import java.io.DataInputStream
import java.io.File
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal object DriveBackupEncryption {
    private val magic = "NANOBAK3".toByteArray(Charsets.US_ASCII)
    private const val STORE = "backup_encryption_prefs"
    private const val KEY = "recovery_phrase"
    private const val MAX_ARCHIVE = 520L * 1024 * 1024
    private const val MIN_LENGTH = 12

    private fun prefs(context: Context) = SecurePrefsHelper.getEncryptedPrefs(context, STORE)

    fun recoveryPhrase(context: Context): String? = try {
        prefs(context).getString(KEY, null)
    } catch (_: IllegalStateException) {
        // Preserve the existing file and refuse plaintext operations.
        null
    }

    fun savePhrase(context: Context, phrase: String) {
        require(phrase.length >= MIN_LENGTH && phrase.length <= 256) { "Gunakan 12 sampai 256 karakter." }
        check(prefs(context).edit().putString(KEY, phrase).commit()) { "Frasa pemulihan gagal disimpan." }
    }

    fun isEncrypted(file: File): Boolean = file.inputStream().use {
        val header = ByteArray(magic.size)
        DataInputStream(it).readFully(header)
        header.contentEquals(magic)
    }

    fun encrypt(plain: File, encrypted: File, phrase: String) {
        require(plain.length() in 1L..MAX_ARCHIVE) { "Ukuran arsip cadangan tidak valid." }
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val header = magic + salt
        encrypted.outputStream().buffered().use { out ->
            out.write(header)
            cipher(phrase, salt).newEncryptingStream(out, header).use { stream ->
                plain.inputStream().use { it.copyTo(stream) }
            }
        }
    }

    fun decrypt(encrypted: File, plain: File, phrase: String) {
        DataInputStream(encrypted.inputStream().buffered()).use { input ->
            val header = ByteArray(magic.size + 16).also(input::readFully)
            require(header.copyOfRange(0, magic.size).contentEquals(magic)) { "Format cadangan tidak dikenali." }
            val salt = header.copyOfRange(magic.size, header.size)
            cipher(phrase, salt).newDecryptingStream(input, header).use { stream ->
                plain.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var size = 0L
                    while (true) {
                        val count = stream.read(buffer)
                        if (count == -1) break
                        size += count
                        require(size <= MAX_ARCHIVE) { "Cadangan melebihi batas ukuran." }
                        out.write(buffer, 0, count)
                    }
                }
            }
        }
    }

    private fun cipher(phrase: String, salt: ByteArray): AesGcmHkdfStreaming {
        val spec = PBEKeySpec(phrase.toCharArray(), salt, 600_000, 256)
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return try {
            AesGcmHkdfStreaming(key, "HmacSha256", 32, 64 * 1024, 0)
        } finally {
            key.fill(0)
        }
    }
}
