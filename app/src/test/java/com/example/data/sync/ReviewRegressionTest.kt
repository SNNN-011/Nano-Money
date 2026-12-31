package com.example.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.*
import com.example.util.AutoBackupConsent
import com.example.util.RestoreSyncMarker
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.firebase.Timestamp
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewRegressionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries().build()
    private val dao = db.financialRecordDao()
    private val repo = FinancialRecordRepository.create(db)
    private val initial = FinancialRecord(1, "Buku", 10000, "expense", "Belanja", 1000, "",
        categoryId = "x", syncKey = "test", updatedAt = 10999, syncStatus = SyncStatus.SYNCED)

    @After fun close() = db.close()

    @Test fun staleDraftCannotReplaceNewerAmount() = runBlocking {
        dao.insertRecord(initial)
        val draft = initial.copy(notes = "Tunai")
        val remote = initial.copy(amount = 25000, updatedAt = 11000)
        assertTrue(repo.applyRemote(remote))
        val error = runCatching { repo.update(draft) }.exceptionOrNull()
        assertTrue(error is IllegalStateException && error.message!!.contains("buka kembali"))
        assertEquals(remote, dao.findById(1))
        repo.update(remote.copy(notes = draft.notes))
        assertEquals(25000L, dao.findById(1)!!.amount)
    }

    @Test fun lateAcknowledgementCannotConsumeRestoreBulkDeleteOrPurge() = runBlocking {
        dao.insertRecord(initial)
        dao.moveToTrash(1, "test", "unused", 10000)
        suspend fun checkRevision(old: Long, expected: SyncStatus) {
            dao.markSyncedIfUnchanged("test", old)
            val row = dao.findById(1)!!
            assertEquals(old + 1, row.updatedAt)
            assertEquals(expected, row.syncStatus)
        }
        dao.restoreRecords(listOf(1), 11000)
        checkRevision(11000, SyncStatus.PENDING)
        dao.softDeleteAllActiveRecords(100)
        checkRevision(11001, SyncStatus.PENDING)
        dao.markDeletedRecordsForPurge(100)
        checkRevision(11002, SyncStatus.PURGE_PENDING)
        dao.markSyncedIfUnchanged("test", 11003)
        assertEquals(SyncStatus.PURGE_PENDING, dao.findById(1)!!.syncStatus)
    }

    @Test fun revocationDuringFirstCommitStopsNextBatch() = runBlocking {
        val first = TaskCompletionSource<Void>()
        var enabled = true
        val pending = (1..41).toMutableSet()
        var commits = 0
        val session = SyncSession(Any()) { enabled }
        val result = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching {
                sendPendingBatches(pending.toList(), 20, session, { _ ->
                    { commits++; first.task }
                }) { pending.removeAll(it.toSet()) }
            }
        }
        assertEquals(1, commits)
        enabled = false
        first.setResult(null)
        assertTrue(result.await().isFailure)
        assertEquals(1, commits)
        assertEquals((21..41).toSet(), pending)
    }

    @Test fun backupRequiresFreshOptInOnAccountChangeAndRetry() {
        val prefs = context.getSharedPreferences("test-grant", 0)
        prefs.edit().clear().putBoolean("auto_backup_enabled", true).commit()
        assertNull(AutoBackupConsent.active(prefs, "A"))
        AutoBackupConsent.set(prefs, "A")
        val upload = AutoBackupConsent.active(prefs, "A")
        assertEquals("A", upload)
        assertNull(AutoBackupConsent.active(prefs, "B"))
        assertNull(AutoBackupConsent.active(prefs, "A"))
        AutoBackupConsent.set(prefs, "B")
        assertNotEquals(upload, AutoBackupConsent.active(prefs, "B"))
        assertNull(AutoBackupConsent.active(prefs, null))
    }

    @Test fun malformedDocumentDoesNotDiscardNeighbours() {
        val docs = listOf(Timestamp(20, 0), "bad", 31000L, Long.MAX_VALUE, null)
        val times = docs.mapNotNull { value -> decodeDocument {
            if (value == "bad") throw RuntimeException("wrong field type")
            remoteMillis(value)
        } }
        assertEquals(listOf(20000L, 31000L), times)
        assertThrows(CancellationException::class.java) { decodeDocument<Unit> { throw CancellationException() } }
    }

    @Test fun permanentCloudPurgeWinsOverRestoredPendingRow() = runBlocking {
        dao.insertRecord(initial)
        dao.insertRecord(initial.copy(id = 2, syncKey = "other"))
        RestoreSyncMarker.markPendingRows(db)
        dao.deleteBySyncKeys(listOf("test"))
        assertNull(dao.findById(1))
        assertEquals(listOf("other"), dao.getPendingSync().map { it.syncKey })
    }

    @Test fun thirdTableFailureRollsBackAndKeepsMarkerForNextStart() = runBlocking {
        dao.insertRecord(initial)
        val r = db.recurringTransactionDao()
        r.insertRecurring(RecurringTransaction(1, "Buku", 1, "expense", "Belanja", 3,
            updatedAt = 11, syncKey = "r", syncStatus = SyncStatus.SYNCED))
        db.categoryDao().upsertAll(listOf(Category("x", "Belanja", "expense", syncStatus = SyncStatus.SYNCED)))
        db.categoryBudgetDao().upsert(CategoryBudget("x", syncStatus = SyncStatus.SYNCED))
        db.appSettingDao().upsert(AppSetting("budget", syncStatus = SyncStatus.SYNCED))
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER fail_third BEFORE UPDATE ON categories BEGIN SELECT RAISE(ABORT, 'test'); END")
        assertTrue(RestoreSyncMarker.markPending(context))
        assertFalse(RestoreSyncMarker.prepare(context) { db })
        assertTrue(RestoreSyncMarker.isPending(context))
        assertEquals(initial, dao.findById(1))
        assertEquals(11L, r.findBySyncKey("r")!!.updatedAt)
        sql.execSQL("DROP TRIGGER fail_third")
        assertTrue(RestoreSyncMarker.prepare(context) { db })
        assertFalse(RestoreSyncMarker.isPending(context))
        assertEquals(5, dao.getPendingSync().size + r.getPendingSync().size +
            db.categoryDao().getPendingSync().size + db.categoryBudgetDao().getPendingSync().size +
            db.appSettingDao().getPendingSync().size)
    }

    @Test fun repeatedPullKeepsLocalChangesAndDistinctIdenticalPurchases() = runBlocking {
        val first = initial.copy(id = 0, syncKey = "tx:1")
        val second = first.copy(syncKey = "tx:2")
        suspend fun pull(vararg rows: FinancialRecord) =
            mergeRemoteBatch(db, rows.toList(), repo::findBySyncKey) { check(repo.applyRemote(it)) }
        assertEquals(2, pull(first, second, first))
        assertEquals(0, pull(first, second))
        val local = repo.findBySyncKey(first.syncKey)!!
        repo.update(local.copy(amount = 25000))
        val edited = repo.findBySyncKey(first.syncKey)!!
        val deleted = second.copy(isDeleted = true, updatedAt = second.updatedAt + 1)
        val stale = first.copy(updatedAt = edited.updatedAt + 1)
        assertEquals(1, pull(stale, deleted))
        assertEquals(0, pull(stale, deleted))
        assertEquals(edited, repo.findBySyncKey(first.syncKey))
        assertEquals(SyncStatus.PENDING, edited.syncStatus)
        assertEquals(25000L, edited.amount)
        assertEquals(deleted, repo.findBySyncKey(second.syncKey)!!.copy(id = 0))
        assertEquals(1, dao.getRecordCount())
    }

    @Test fun staleScheduleCannotOverwriteRestoredRowOrNewerRevision() = runBlocking {
        val schedules = db.recurringTransactionDao()
        val repository = RecurringTransactionRepository(schedules)
        val old = RecurringTransaction(1, "Sewa", 15000, "expense", "Rumah", 3,
            updatedAt = 10, syncKey = "r:old")
        val restored = old.copy(description = "Air", syncKey = "r:restored")
        schedules.insertRecurring(restored)
        assertTrue(runCatching { repository.softDelete(old) }.exceptionOrNull() is IllegalStateException)
        assertEquals(restored, schedules.findBySyncKey(restored.syncKey))
        repository.update(restored.copy(amount = 22000))
        val latest = schedules.findBySyncKey(restored.syncKey)!!
        assertEquals(22000L, latest.amount)
        assertTrue(runCatching { repository.softDelete(restored) }.exceptionOrNull() is IllegalStateException)
        assertEquals(latest, schedules.findBySyncKey(restored.syncKey))
        repository.softDelete(latest)
        assertTrue(repository.getActive().isEmpty())
        assertTrue(repository.getPendingSync().single().isDeleted)
    }

    @Test fun sameClockCannotReuseOtherCollectionsRevisions() = runBlocking {
        val settings = db.appSettingDao()
        val budgets = db.categoryBudgetDao()
        val categories = db.categoryDao()
        val recurring = db.recurringTransactionDao()
        val setting = AppSetting("budget", updatedAt = 10, syncKey = "budget")
        val budget = CategoryBudget("cat", updatedAt = 10, syncKey = "cat")
        val category = Category("cat", "Buku", "expense", updatedAt = 10, syncKey = "cat")
        val repeat = RecurringTransaction(1, "Buku", 1, "expense", "Belanja", 3,
            updatedAt = 10, syncKey = "r")
        recurring.insertRecurring(repeat)
        settings.upsert(setting)
        categories.upsertAll(listOf(category))
        budgets.upsert(budget)
        settings.writePending(setting.copy(valueLong = 4))
        categories.writePending(category.copy(name = "Baru"))
        budgets.writePending(budget.copy(budgetLimit = 11))
        recurring.writePending(repeat.copy(amount = 9))
        settings.markSyncedIfUnchanged("budget", 10)
        categories.markSyncedIfUnchanged("cat", 10)
        budgets.markSyncedIfUnchanged("cat", 10)
        recurring.markSyncedIfUnchanged("r", 10)
        assertEquals(listOf(11L, 11L, 11L, 11L), listOf(settings.getPendingSync().single(),
            categories.getPendingSync().single(), budgets.getPendingSync().single(),
            recurring.getPendingSync().single()).map { it.updatedAt })
    }
}
