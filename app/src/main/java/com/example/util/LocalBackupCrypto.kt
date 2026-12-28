package com.example.util

import com.google.crypto.tink.subtle.AesGcmJce
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Password-optional wrapping for a portable Catbit.book/1 archive.
 * Drive backups stay on the existing Google-protected path.
 */
internal object LocalBackupCrypto {
    const val MAGIC = "Catbit.lock/1"
    const val MIN_PASSWORD_LENGTH = 8
    const val ITERATIONS = 600_000
    private const val FORMAT = 1
    private const val SALT_BYTES = 16
    private const val KEY_BITS = 256
    private const val MAX_ITERATIONS = 2_000_000
    private const val MIN_ITERATIONS = 100_000
    private val random = SecureRandom()

    class WrongPasswordException : Exception("Password salah atau berkas cadangan rusak.")

    fun isEncrypted(file: File): Boolean = magicOf(file) == MAGIC

    fun isBook(file: File): Boolean = magicOf(file) == "Catbit.book/1"

    fun encrypt(source: File, target: File, password: CharArray) {
        require(password.size >= MIN_PASSWORD_LENGTH) { "Password cadangan terlalu pendek." }
        require(source.isFile && source.length() in 40..AccountArchive.MAX_BYTES) {
            "Isi cadangan tidak sah."
        }
        val plaintext = source.readBytes()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val key = derive(password, salt, ITERATIONS)
        try {
            val payload = AesGcmJce(key).encrypt(plaintext, associatedData(salt, ITERATIONS))
            DataOutputStream(target.outputStream().buffered()).use { out ->
                out.writeUTF(MAGIC)
                out.writeInt(FORMAT)
                out.writeInt(ITERATIONS)
                out.writeByte(salt.size)
                out.write(salt)
                out.writeInt(payload.size)
                out.write(payload)
            }
        } finally {
            key.fill(0)
            plaintext.fill(0)
        }
    }

    fun decrypt(source: File, target: File, password: CharArray) {
        require(password.isNotEmpty()) { "Masukkan password cadangan." }
        val parsed = readLocked(source)
        val key = derive(password, parsed.salt, parsed.iterations)
        try {
            val plaintext = try {
                AesGcmJce(key).decrypt(parsed.payload, associatedData(parsed.salt, parsed.iterations))
            } catch (_: GeneralSecurityException) {
                throw WrongPasswordException()
            }
            try {
                target.writeBytes(plaintext)
            } finally {
                plaintext.fill(0)
            }
        } finally {
            key.fill(0)
            parsed.payload.fill(0)
        }
    }

    private data class LockedArchive(
        val iterations: Int,
        val salt: ByteArray,
        val payload: ByteArray
    )

    private fun readLocked(file: File): LockedArchive {
        require(file.isFile && file.length() in 40..(AccountArchive.MAX_BYTES + 64 * 1024)) {
            "Ukuran berkas cadangan tidak sah."
        }
        DataInputStream(file.inputStream().buffered()).use { input ->
            require(input.readUTF() == MAGIC) { "Berkas cadangan terenkripsi tidak dikenali." }
            require(input.readInt() == FORMAT) { "Versi cadangan terenkripsi tidak didukung." }
            val iterations = input.readInt()
            require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "Parameter enkripsi cadangan tidak sah." }
            val saltSize = input.readUnsignedByte()
            require(saltSize == SALT_BYTES) { "Parameter enkripsi cadangan tidak sah." }
            val salt = ByteArray(saltSize).also(input::readFully)
            val payloadSize = input.readInt()
            require(payloadSize in 28..(AccountArchive.MAX_BYTES + 32).toInt()) {
                "Isi cadangan terenkripsi tidak sah."
            }
            val payload = ByteArray(payloadSize).also(input::readFully)
            require(input.read() == -1) { "Berkas cadangan terenkripsi rusak." }
            return LockedArchive(iterations, salt, payload)
        }
    }

    private fun derive(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun associatedData(salt: ByteArray, iterations: Int): ByteArray {
        val magic = MAGIC.toByteArray(Charsets.UTF_8)
        return magic + byteArrayOf(
            (iterations ushr 24).toByte(),
            (iterations ushr 16).toByte(),
            (iterations ushr 8).toByte(),
            iterations.toByte()
        ) + salt
    }

    private fun magicOf(file: File): String? {
        if (!file.isFile || file.length() < 8) return null
        return try {
            DataInputStream(file.inputStream().buffered()).use { it.readUTF() }
        } catch (_: Exception) {
            null
        }
    }
}
