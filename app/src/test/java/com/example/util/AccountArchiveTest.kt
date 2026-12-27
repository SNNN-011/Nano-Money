package com.example.util

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.ui.export.SimpanTestPrefs
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import okhttp3.ResponseBody.Companion.toResponseBody

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [SimpanTestPrefs::class], instrumentedPackages = ["com.example.util"])
class AccountArchiveTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private fun database() = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
    private suspend fun withDatabase(block: suspend (AppDatabase) -> Unit) {
        val db = database()
        try { block(db) } finally { db.close() }
    }
    private val file get() = File(app.cacheDir, "test.book")
    private val prefs get() = SecurePrefsHelper.getEncryptedPrefs(app, "financial_tracker_prefs")

    private suspend fun seed() {
        withDatabase { db ->
            val sql = db.openHelper.writableDatabase
            sql.execSQL("INSERT INTO categories VALUES ('food','Makan','expense',0,1,'food',0)")
            sql.execSQL("INSERT INTO category_budgets VALUES ('food',55000,0,2,'food',0)")
            sql.execSQL("INSERT INTO financial_records VALUES (1,'Kopi',15000,'expense','Makanan',100,'catatan',0,'food',7,'tx',0)")
            sql.execSQL("INSERT INTO recurring_transactions VALUES (2,'Roti',5000,'expense','Makan',31,'',0,NULL,1,5,'rec',0)")
            sql.execSQL("INSERT INTO app_settings VALUES ('monthly_budget_limit',NULL,100000,NULL,7,'monthly_budget_limit',0)")
            sql.execSQL("INSERT INTO app_settings VALUES ('saved_pin','private-token',NULL,NULL,7,'secret',0)")
            prefs.edit().putString("saved_pin","private-token").putString("local_category_keywords:food","kopi")
                .putStringSet("local_category_choices:food",setOf("roti")).commit()
            AccountArchive.snapshot(db, prefs, file)
        }
    }

    @Test fun portableOnFreshInstallAndReplaysRules() = runBlocking {
        seed()
        assertFalse(file.readBytes().toString(Charsets.UTF_8).contains("private-token"))
        prefs.edit().clear().putString("saved_pin","new").commit()
        withDatabase { db ->
            val before = AccountArchive.snapshot(db, prefs, File(app.cacheDir, "before"))
            AccountArchive.replace(db, prefs, file, before) { true }
            val sql = db.openHelper.writableDatabase
            AccountArchive.finish(app, sql)
            AccountArchive.finish(app, sql)
            assertEquals("new",prefs.getString("saved_pin",null))
            assertEquals("kopi",prefs.getString("local_category_keywords:food",null))
            assertEquals(setOf("roti"),prefs.getStringSet("local_category_choices:food",null))
            assertArrayEquals(AccountArchive.verify(file), AccountArchive.snapshot(db,prefs,File(app.cacheDir,"after")))
        }
    }

    @Test fun corruptionAndInterruptionAreRejected() = runBlocking {
        seed()
        val original = file.readBytes()
        file.writeBytes(original.copyOf(original.size - 2))
        assertTrue(runCatching { AccountArchive.verify(file) }.isFailure)
        original[original.lastIndex] = original.last().inc()
        file.writeBytes(original)
        assertTrue(runCatching { AccountArchive.verify(file) }.isFailure)
    }

    @Test fun accountSwitchBeforeCommitRollsBack() = runBlocking {
        seed()
        withDatabase { db ->
            val before = AccountArchive.snapshot(db,prefs,File(app.cacheDir,"before"))
            var checks = 0
            assertTrue(runCatching { AccountArchive.replace(db,prefs,file,before) { ++checks == 1 } }.isFailure)
            assertEquals(2,checks)
            assertArrayEquals(before, AccountArchive.snapshot(db,prefs,File(app.cacheDir,"after")))
        }
    }

    @Test fun refreshOnceAndNeverRetryUnderAnotherAccount() = runBlocking {
        val calls = mutableListOf<Boolean>()
        GoogleDriveHelper.retryAuthorized({ true }) {
            calls.add(it)
            if (!it) throw GoogleDriveHelper.UnauthorizedException("expired")
        }
        assertEquals(listOf(false,true),calls)
        var active = true
        assertTrue(runCatching {
            GoogleDriveHelper.retryAuthorized<Unit>({active}) {
                active = false
                throw GoogleDriveHelper.UnauthorizedException("expired")
            }
        }.isFailure)
        var attempts = 0
        assertTrue(runCatching {
            GoogleDriveHelper.retryAuthorized<Unit>({true}) { attempts++; throw java.io.IOException() }
        }.isFailure)
        assertEquals(1,attempts)
    }

    @Test fun changesAfterSafetyCopyBlockRestore() = runBlocking {
        seed()
        withDatabase { db ->
            val before = AccountArchive.snapshot(db,prefs,File(app.cacheDir,"before"))
            val sql = db.openHelper.writableDatabase
            sql.execSQL("INSERT INTO categories VALUES ('fresh','Baru','expense',0,5,'fresh',1)")
            assertTrue(runCatching { AccountArchive.replace(db,prefs,file,before) { true } }.isFailure)
            assertTrue(sql.query("SELECT id FROM categories WHERE id='fresh'").use { it.moveToFirst() })
        }
    }

    @Test fun rejectsLocalZipAndUnknownVersion() {
        file.writeBytes("PK".toByteArray() + ByteArray(120))
        assertTrue(runCatching { AccountArchive.verify(file) }.isFailure)
        file.writeBytes(byteArrayOf(0,13) + "Catbit.book/2".toByteArray() + ByteArray(80))
        assertTrue(runCatching { AccountArchive.verify(file) }.isFailure)
    }

    private fun reply(request: okhttp3.Request, code: Int, bytes: ByteArray) =
        okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
            .message("synthetic").code(code).body(bytes.toResponseBody()).build()

    @Test fun paginatesPrivateSpaceAndRefreshesExpiredToken() = runBlocking {
        val requests = mutableListOf<String>()
        val name = "Catbit_1_book_${java.util.UUID.randomUUID()}.book"
        val session = GoogleDriveHelper.Session(app, "owner", { true },
            { GoogleDriveHelper.DriveResult.Success(if (it) "fresh" else "expired") }) { request ->
            check(request.url.queryParameter("spaces") == "appDataFolder")
            val page = request.url.queryParameter("pageToken").orEmpty()
            requests.add(page)
            when {
                request.header("Authorization") == "Bearer expired" -> reply(request,401,byteArrayOf())
                page == "" -> reply(request,200,"""{"files":[],"nextPageToken":"a + b"}""".toByteArray())
                else -> reply(request,200,"""{"files":[{"id":"f","name":"$name","size":"234"}]}""".toByteArray())
            }
        }
        val found = session.list().single()
        assertEquals("owner",found.owner)
        assertEquals("f",found.id)
        assertEquals(listOf("","","a + b"),requests)
    }

    @Test fun safetyUploadRequiresMatchingDownloadAndCleansCache() = runBlocking {
        withDatabase { db ->
            val instance = AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }
            val old = instance.get(null)
            instance.set(null,db)
            try {
                var payload = byteArrayOf()
                var damage = true
                val session = GoogleDriveHelper.Session(app,"owner",{ true },
                    { GoogleDriveHelper.DriveResult.Success("test") }) { request ->
                    if (request.method == "POST") {
                        val parts = (request.body as okhttp3.MultipartBody).parts
                        val metadata = okio.Buffer().apply { parts.first().body.writeTo(this) }.readUtf8()
                        check("appDataFolder" in metadata && "_safety_" in metadata)
                        payload = okio.Buffer().apply { parts.last().body.writeTo(this) }.readByteArray()
                        reply(request,200,"""{"id":"copy"}""".toByteArray())
                    } else {
                        check(request.url.queryParameter("alt") == "media")
                        reply(request,200,if (damage) payload.copyOf(10) else payload)
                    }
                }
                assertTrue(runCatching { session.save(true) }.isFailure)
                damage = false
                assertEquals(32,session.save(true).size)
                assertFalse(app.cacheDir.listFiles().orEmpty().any { it.name.startsWith("catbit-drive-") })
            } finally { instance.set(null,old) }
        }
    }
}
