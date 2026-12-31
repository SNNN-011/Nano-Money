package com.example.util

import android.app.Application
import androidx.compose.ui.text.input.TextFieldValue
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.*
import com.example.domain.AmountReader
import com.example.ui.config.FormatUtils
import com.example.ui.export.SimpanTestPrefs
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [SimpanTestPrefs::class], instrumentedPackages = ["com.example.util"])
class BookIntegrityTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private val store get() = SecurePrefsHelper.getEncryptedPrefs(app, "financial_tracker_prefs")
    private val file get() = File(app.cacheDir, "source.book")
    private fun database() = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()

    @Before fun open() {
        db = database()
        AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }.set(null, db)
    }

    @After fun close() = AppDatabase.resetDatabaseInstance()

    @Test fun localBookRoundTrip() = roundTrip(false)
    @Test fun passwordBookRoundTrip() = roundTrip(true)

    private fun roundTrip(locked: Boolean) = runBlocking {
        val sql = db.openHelper.writableDatabase
        sql.execSQL("INSERT INTO categories VALUES ('food','Makan','expense',0,1,'food',0)")
        sql.execSQL("INSERT INTO category_budgets VALUES ('food',55000,0,2,'food',0)")
        sql.execSQL("INSERT INTO recurring_transactions VALUES (2,'Roti',5000,'expense','Makan',31,'',0,100,1,5,'rec',0)")
        sql.execSQL("INSERT INTO app_settings VALUES ('monthly_budget_limit',NULL,100000,NULL,7,'monthly_budget_limit',0)")
        val rows = (1..3).map { i ->
            FinancialRecord(i, "Kopi ☕", 15000, "expense", "Makan", 100, "uji\n$i",
                isDeleted = i == 3, categoryId = "food", updatedAt = 7, syncKey = "tx:$i")
        }
        val dao = db.financialRecordDao()
        rows.forEach { dao.insertRecord(it) }
        store.edit().putString("local_category_keywords:food", "kopi").commit()
        val scratch = File(app.cacheDir, "compare.book")
        val expected = AccountArchive.snapshot(db, store, scratch)
        val uri = android.net.Uri.fromFile(file)
        fun password() = if (locked) "synthetic-qa".toCharArray() else null
        val write = LocalBackup.write(app, uri, password())
        assertTrue(write.message, write.success)
        sql.execSQL("DELETE FROM financial_records")
        sql.execSQL("UPDATE category_budgets SET budgetLimit=1")
        store.edit().remove("local_category_keywords:food").commit()
        val staged = LocalBackup.stage(app, uri)
        assertEquals(if (locked) LocalBackup.Kind.ENCRYPTED else LocalBackup.Kind.BOOK, staged.kind)
        if (locked) {
            val changed = AccountArchive.snapshot(db, store, scratch)
            assertFalse(LocalBackup.restore(app, staged.staged, "wrong-test".toCharArray()).success)
            assertArrayEquals(changed, AccountArchive.snapshot(db, store, scratch))
        }
        val result = LocalBackup.restore(app, staged.staged, password())
        assertTrue(result.message, result.success)
        assertArrayEquals(expected, AccountArchive.snapshot(db, store, scratch))
        assertEquals(rows, rows.map { dao.findById(it.id) })
        assertEquals(55000L, db.categoryBudgetDao().findByCategoryId("food")!!.budgetLimit)
        assertEquals("kopi", store.getString("local_category_keywords:food", null))
        assertTrue(RestoreSyncMarker.isPending(app))
    }

    @Test fun searchKeepsLiteralCharactersAndGlobalOrdering() = runBlocking {
        val dao = db.financialRecordDao()
        val repo = FinancialRecordRepository.create(db)
        repo.insertAll((1..151).map { i ->
            FinancialRecord(description = "Uji $i", amount = i.toLong(),
                type = if (i == 1) "income" else "expense", category = "Buku",
                date = 1234, notes = if (i == 1) "Kopi İstanbul 10%_á" else "")
        })
        suspend fun rows(q: String, order: Int = 0, type: String? = null, limit: Int = 75) =
            dao.searchAscii(q, type, order, limit).first()
        assertEquals(75, rows("uji").size)
        assertEquals(150, rows("uji", limit = 150).size)
        assertEquals(151L, rows("uji").first().amount)
        assertEquals(1L, rows("uji", 1).first().amount)
        assertEquals(151L, rows("uji", 2).first().amount)
        assertEquals(2L, rows("uji", 3, "expense").first().amount)
        for (term in listOf("kopi", "i", "%_", "10%", "_")) {
            assertEquals(1L, rows(term, type = "income").single().amount)
        }
        assertEquals(1, rows("%_").size)
        assertTrue(rows("kopi", type = "expense").isEmpty())
    }

    @Test fun shorthandIsForChatOnly() {
        assertEquals(15000L, AmountReader.fromText("beli bakso 15k"))
        assertNull(AmountReader.fromText("beli bakso"))
        for (raw in listOf("15k", "1,5", "-1000", "3.14", "1e6")) {
            assertNull(FormatUtils.formatAmountInput(TextFieldValue(raw)))
        }
    }

    @Test fun portableAliasesDoNotDisappearFromTotals() = runBlocking {
        val sql = db.openHelper.writableDatabase
        sql.execSQL("INSERT INTO categories VALUES ('food','Makan','Pengeluaran',0,1,'food',0)")
        sql.execSQL("INSERT INTO financial_records VALUES (1,'Bakso',15000,'Pengeluaran','Makan',100,'',0,'food',7,'tx',0)")
        sql.execSQL("INSERT INTO recurring_transactions VALUES (2,'Roti',5000,'PENGELUARAN','Makan',31,'',0,NULL,1,5,'rec',0)")
        val markers = listOf("oauth_token", "pin_hash", "db_key", "consent_identity", "auto_backup_owner", "sync_enabled")
        for (key in markers) store.edit().putString(key, "synthetic_$key").commit()
        AccountArchive.snapshot(db, store, file)
        val encoded = file.readBytes().toString(Charsets.UTF_8)
        for (key in markers) assertFalse(encoded.contains("synthetic_$key"))
        val target = database()
        try {
            val before = AccountArchive.snapshot(target, store, File(app.cacheDir, "empty.book"))
            AccountArchive.replace(target, store, file, before) { true }
            val restored = target.openHelper.writableDatabase
            AccountArchive.finish(app, restored)
            assertEquals(BookTotals(0, 15000, 1), target.analysisDao().bookTotals().first())
            for (table in listOf("categories", "financial_records", "recurring_transactions")) {
                restored.query("SELECT type, syncStatus FROM $table").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("expense", it.getString(0))
                    assertEquals(1, it.getInt(1))
                }
            }
        } finally { target.close() }
    }

    @Test fun manualBackupAndQuotaNeverDeleteUnverifiedCopies() = runBlocking {
        val deleted = mutableListOf<String>()
        var quota = true
        var payload = byteArrayOf()
        val session = GoogleDriveHelper.Session(app, "owner", { true },
            { GoogleDriveHelper.DriveResult.Success("test") }) { request ->
            var code = 200
            val bytes = when {
                request.method == "POST" -> {
                    val parts = (request.body as okhttp3.MultipartBody).parts
                    val metadata = okio.Buffer().apply { parts.first().body.writeTo(this) }.readUtf8()
                    check("appDataFolder" in metadata && "_book_" in metadata)
                    payload = okio.Buffer().apply { parts.last().body.writeTo(this) }.readByteArray()
                    if (quota) code = 403
                    """{"id":"f0"}""".toByteArray()
                }
                request.method == "DELETE" -> {
                    deleted.add(request.url.pathSegments.last())
                    byteArrayOf()
                }
                request.url.queryParameter("alt") == "media" -> payload
                else -> {
                    val rows = (0..7).joinToString { i ->
                        val kind = if (i == 4) "safety" else "book"
                        val name = "Catbit_1_${kind}_${java.util.UUID.randomUUID()}.book"
                        """{"id":"f$i","name":"$name","size":"234"}"""
                    }
                    """{"files":[$rows]}""".toByteArray()
                }
            }
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .message("synthetic").code(code).body(bytes.toResponseBody()).build()
        }
        assertTrue(runCatching { session.save(false) }.isFailure)
        assertTrue(deleted.isEmpty())
        quota = false
        assertEquals(32, session.save(false).size)
        assertEquals(listOf("f6", "f7"), deleted)
        assertFalse(app.cacheDir.listFiles().orEmpty().any { it.name.startsWith("catbit-drive-") })
    }
}
