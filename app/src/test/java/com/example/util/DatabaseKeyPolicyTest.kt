package com.example.util

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DatabaseKeyPolicyTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun newOrPlaintextBooksNeverUseOldKeyDerivation() {
        val db = java.io.File(files.root, "synthetic")
        assertFalse(DatabaseKeyManager.needsLegacyKey(db))
        db.createNewFile()
        assertFalse(DatabaseKeyManager.needsLegacyKey(db))
        db.writeBytes("SQLite format 3\u0000".toByteArray() + ByteArray(84))
        assertFalse(DatabaseKeyManager.needsLegacyKey(db))
    }

    @Test fun onlyExistingEncryptedDatabaseIsLegacyCandidate() {
        val db = files.newFile()
        db.writeBytes(ByteArray(512) { 42 })
        assertTrue(DatabaseKeyManager.needsLegacyKey(db))
        db.writeBytes(ByteArray(15))
        assertThrows(IllegalStateException::class.java) { DatabaseKeyManager.needsLegacyKey(db) }
    }
}
