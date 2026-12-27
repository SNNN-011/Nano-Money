package com.example.util

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RestoreFileTransactionTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun rollback_restores_database_sidecars_and_original_key_state() {
        val db = File(temp.root, "financial_tracker_database").apply { writeText("old-db") }
        File(db.path + "-journal").writeText("old-rollback")
        File(db.path + "-wal").writeText("old-wal")
        File(db.path + "-shm").writeText("old-shm")
        val key = File(temp.root, "secure_db_prefs.xml").apply { writeText("old-key-prefs") }
        val journal = File(temp.root, "recovery")

        RestoreFileTransaction.begin(db, key, journal)
        db.writeText("partial-new-db")
        File(db.path + "-journal").writeText("partial")
        File(db.path + "-wal").writeText("new-wal")
        File(db.path + "-shm").delete()
        key.writeText("new-key-prefs")
        RestoreFileTransaction.recover(db, key, journal)

        assertEquals("old-db", db.readText())
        assertEquals("old-rollback", File(db.path + "-journal").readText())
        assertEquals("old-wal", File(db.path + "-wal").readText())
        assertEquals("old-shm", File(db.path + "-shm").readText())
        assertEquals("old-key-prefs", key.readText())
        assertFalse(journal.exists())
    }

    @Test
    fun rollback_removes_database_and_key_prefs_that_did_not_exist_before() {
        val db = File(temp.root, "financial_tracker_database")
        val key = File(temp.root, "secure_db_prefs.xml")
        val journal = File(temp.root, "recovery")
        RestoreFileTransaction.begin(db, key, journal)
        db.writeText("partial-new-db")
        File(db.path + "-journal").writeText("partial")
        key.writeText("new-key-prefs")

        RestoreFileTransaction.recover(db, key, journal)

        assertFalse(db.exists())
        assertFalse(File(db.path + "-journal").exists())
        assertFalse(key.exists())
    }
}
