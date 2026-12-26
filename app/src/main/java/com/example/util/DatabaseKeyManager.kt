package com.example.util

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object DatabaseKeyManager {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "financial_tracker_keystore_key"
    private const val PREFS_NAME = "secure_db_prefs"
    private const val KEY_ENCRYPTED_PASSPHRASE = "encrypted_db_passphrase"
    private const val KEY_IV = "db_passphrase_iv"
    private const val KEY_FALLBACK_PASSPHRASE = "db_passphrase_fallback_b64"
    private const val AES_GCM_NOPADDING = "AES/GCM/NoPadding"

    private const val TAG = "DatabaseKeyManager"

    @Synchronized
    fun getOrCreatePassphrase(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encryptedBase64 = prefs.getString(KEY_ENCRYPTED_PASSPHRASE, null)
        val ivBase64 = prefs.getString(KEY_IV, null)

        check((encryptedBase64 == null) == (ivBase64 == null)) {
            "Metadata kunci tidak lengkap. Database tidak diubah."
        }
        if (encryptedBase64 != null && ivBase64 != null) {
            try {
                val encryptedBytes = Base64.decode(encryptedBase64, Base64.DEFAULT)
                val ivBytes = Base64.decode(ivBase64, Base64.DEFAULT)
                val secretKey = getKeystoreKey() ?: throw IllegalStateException("Key not found in KeyStore")

                val cipher = Cipher.getInstance(AES_GCM_NOPADDING)
                val spec = GCMParameterSpec(128, ivBytes)
                cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
                return cipher.doFinal(encryptedBytes)
            } catch (e: Exception) {
                SecureLog.e(TAG, "Gagal mendekripsi passphrase database dari KeyStore.", e)
                throw IllegalStateException("Gagal mendekripsi kunci database terenkripsi. Keystore perangkat mungkin telah di-reset.", e)
            }
        }

        // Compatibility read only. Never overwrite an old key or create a new
        // unprotected one if Keystore or storage is unavailable.
        prefs.getString(KEY_FALLBACK_PASSPHRASE, null)?.let { legacy ->
            return Base64.decode(legacy, Base64.DEFAULT).also {
                check(it.size == 32) { "Kunci lama rusak. Database tidak diubah." }
            }
        }

        val existing = context.getDatabasePath("financial_tracker_database")
        if (needsLegacyKey(existing)) return getFallbackPassphrase(context)

        val secureRandom = SecureRandom()
        val passphraseBytes = ByteArray(32)
        secureRandom.nextBytes(passphraseBytes)

        try {
            val cipher = Cipher.getInstance(AES_GCM_NOPADDING)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeystoreKey())
            val encrypted = cipher.doFinal(passphraseBytes)
            val committed = prefs.edit()
                .putString(KEY_ENCRYPTED_PASSPHRASE, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .commit()
            check(committed) { "Kunci database belum tersimpan." }
            return passphraseBytes
        } catch (error: Exception) {
            passphraseBytes.fill(0)
            throw IllegalStateException("Penyimpanan kunci aman tidak tersedia. Database tidak diubah.", error)
        }
    }

    internal fun needsLegacyKey(database: java.io.File): Boolean {
        if (!database.exists() || database.length() == 0L) return false
        check(database.isFile && database.length() >= 100L) { "Database lama tidak lengkap." }
        return !BackupCompatibility.isLegacyDatabase(database)
    }

    private fun getKeystoreKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateKeystoreKey(): SecretKey {
        getKeystoreKey()?.let { return it }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val keyGenParameterSpec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()

        keyGenerator.init(keyGenParameterSpec)
        return keyGenerator.generateKey()
    }

    // Existing encrypted books created before secure key storage may depend on
    // this device-bound derivation. No new book uses it. Never sent off-device.
    private fun getFallbackPassphrase(context: Context): ByteArray {
        val androidId = android.provider.Settings.Secure.getString(
            context.contentResolver,
            android.provider.Settings.Secure.ANDROID_ID
        ) ?: "fallback_secure_key_financial_tracker"

        val obfuscatedSalt = byteArrayOf(
            (0x5F xor 0x1C).toByte(),
            (0x3B xor 0x2A).toByte(),
            (0x7D xor 0x34).toByte(),
            (0x1E xor 0x48).toByte(),
            (0x43 xor 0x56).toByte(),
            (0x69 xor 0x21).toByte(),
            (0x28 xor 0x7E).toByte(),
            (0x0A xor 0x1B).toByte(),
            (0x56 or 0x10).toByte(),
            (0x2E xor 0x0A).toByte(),
            (0x6B xor 0x0B).toByte(),
            (0x1F xor 0x1C).toByte(),
            (0x35 xor 0x0D).toByte(),
            (0x4E xor 0x3E).toByte(),
            (0x7A xor 0x5F).toByte(),
            (0x11 xor 0x10).toByte()
        )

        return try {
            val messageDigest = java.security.MessageDigest.getInstance("SHA-256")
            messageDigest.update(androidId.toByteArray(Charsets.UTF_8))
            messageDigest.update(obfuscatedSalt)
            val digest = messageDigest.digest()
            java.util.Arrays.fill(obfuscatedSalt, 0.toByte())
            digest
        } catch (e: Exception) {
            val fallbackBytes = androidId.toByteArray(Charsets.UTF_8).copyOf(32)
            java.util.Arrays.fill(obfuscatedSalt, 0.toByte())
            fallbackBytes
        }
    }
}
