package com.example.data

import android.content.Context
import com.example.data.sync.mergeRemoteBatch
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Aturan mutasi transaksi: syncKey tidak boleh berubah saat edit (kalau berubah,
 * dokumen cloud lama jadi orphan lalu muncul balik sebagai duplikat), dan
 * categoryId harus selalu terisi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FinancialRecordRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: FinancialRecordRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = FinancialRecordRepository.create(db)
        runBlocking {
            db.categoryDao().upsertAll(
                listOf(
                    Category(id = "cat:expense:makanan", name = "Makanan", type = CategoryMigration.TYPE_EXPENSE),
                    Category(id = "cat:expense:kuliner", name = "Kuliner", type = CategoryMigration.TYPE_EXPENSE)
                )
            )
        }
    }

    @After
    fun tearDown() = db.close()

    private fun draft(category: String) = FinancialRecord(
        description = "Bakso",
        amount = 25_000L,
        type = CategoryMigration.TYPE_EXPENSE,
        category = category,
        date = 1_700_000_000_000L,
        notes = ""
    )

    @Test
    fun insert_mengisi_sync_key_dan_category_id() = runBlocking {
        val id = repo.insert(draft("Makanan")).toInt()

        val saved = db.financialRecordDao().findById(id)!!
        assertTrue(saved.syncKey.startsWith("t:"))
        assertEquals("cat:expense:makanan", saved.categoryId)
        assertEquals(SyncStatus.PENDING, saved.syncStatus)
    }

    @Test
    fun edit_mempertahankan_sync_key_lama() = runBlocking {
        val id = repo.insert(draft("Makanan")).toInt()
        val original = db.financialRecordDao().findById(id)!!

        // Form carries the original key and revision.
        repo.update(original.copy(description = "Bakso Spesial", amount = 30_000L, type = "expense", category = "Makanan", date = 1_700_000_000_000L, notes = ""))

        val updated = db.financialRecordDao().findById(id)!!
        assertEquals("syncKey harus tetap, kalau tidak dokumen cloud jadi orphan", original.syncKey, updated.syncKey)
        assertEquals("Bakso Spesial", updated.description)
        assertEquals(30_000L, updated.amount)
        assertEquals(SyncStatus.PENDING, updated.syncStatus)
    }

    @Test
    fun edit_kategori_baru_menulis_category_id_baru() = runBlocking {
        val id = repo.insert(draft("Makanan")).toInt()

        repo.update(
            db.financialRecordDao().findById(id)!!.copy(categoryId = "", description = "Nasi", amount = 20_000L, type = "expense", category = "Kuliner", date = 1_700_000_000_000L, notes = "")
        )

        assertEquals("cat:expense:kuliner", db.financialRecordDao().findById(id)!!.categoryId)
    }

    @Test
    fun edit_tidak_mengubah_status_sampah() = runBlocking {
        val id = repo.insert(draft("Makanan")).toInt()
        repo.delete(db.financialRecordDao().findById(id)!!)
        assertTrue(db.financialRecordDao().findById(id)!!.isDeleted)

        assertTrue(runCatching { repo.update(db.financialRecordDao().findById(id)!!) }.isFailure)

        val after = db.financialRecordDao().findById(id)!!
        assertTrue("baris di Sampah tidak boleh aktif lagi karena diedit", after.isDeleted)
        assertEquals(SyncStatus.PENDING, after.syncStatus)
    }

    @Test
    fun hapus_menandai_pending_dan_menjaga_sync_key() = runBlocking {
        val id = repo.insert(draft("Makanan")).toInt()
        val original = db.financialRecordDao().findById(id)!!
        // simulating "sudah pernah tersinkron", baru dihapus user.
        db.financialRecordDao().markSynced(listOf(original.syncKey))

        repo.delete(original)

        val deleted = db.financialRecordDao().findById(id)!!
        assertTrue(deleted.isDeleted)
        assertEquals(SyncStatus.PENDING, deleted.syncStatus)
        assertEquals(original.syncKey, deleted.syncKey)
    }

    @Test
    fun backfill_mengisi_kategori_transaksi_lama() = runBlocking {
        // Baris hasil migrasi DB lama: kategori ada, tapi categoryId kosong.
        db.financialRecordDao().insertAll(
            listOf(
                FinancialRecord(description = "Bakso", amount = 25_000L, type = "expense", category = "Makanan", date = 1L, notes = "", updatedAt = 1L, syncKey = "t:legacy:1", syncStatus = SyncStatus.SYNCED),
                FinancialRecord(description = "Nasi", amount = 20_000L, type = "expense", category = "Kuliner", date = 1L, notes = "", updatedAt = 1L, syncKey = "t:legacy:2", syncStatus = SyncStatus.SYNCED),
                FinancialRecord(description = "Gaji", amount = 5_000_000L, type = "income", category = "Makanan", date = 1L, notes = "", updatedAt = 1L, syncKey = "t:legacy:3", syncStatus = SyncStatus.SYNCED)
            )
        )

        val filled = repo.backfillCategoryIds()

        assertEquals("dua expense yang punya kategori cocok", 2, filled)
        assertEquals("cat:expense:makanan", db.financialRecordDao().findBySyncKey("t:legacy:1")!!.categoryId)
        assertEquals("cat:expense:kuliner", db.financialRecordDao().findBySyncKey("t:legacy:2")!!.categoryId)
        assertEquals("", db.financialRecordDao().findBySyncKey("t:legacy:3")!!.categoryId)
    }

    @Test
    fun backfill_idempoten() = runBlocking {
        db.financialRecordDao().insertAll(
            listOf(FinancialRecord(description = "Bakso", amount = 25_000L, type = "expense", category = "Makanan", date = 1L, notes = "", updatedAt = 1L, syncKey = "t:legacy:1", syncStatus = SyncStatus.SYNCED))
        )

        assertEquals(1, repo.backfillCategoryIds())
        assertEquals("sudah terisi, tidak boleh dihitung lagi", 0, repo.backfillCategoryIds())
    }

    @Test
    fun backfill_memperbaiki_nama_bawaan_lama_sebelum_v9() = runBlocking {
        // Kondisi nyata setelah migrasi v9 + user rename lagi: kategori bawaan
        // ber-id legacy sudah bernama baru, tapi transaksi lama masih menyimpan
        // nama lama dan/atau categoryId kosong.
        db.categoryDao().upsertAll(
            listOf(
                Category(id = "cat:expense:makanan", name = "Kuliner", type = CategoryMigration.TYPE_EXPENSE),
                Category(id = "cat:expense:custom", name = "Makanan", type = CategoryMigration.TYPE_EXPENSE)
            )
        )
        fun legacy(desc: String, categoryId: String, isDeleted: Boolean = false) = FinancialRecord(
            description = desc,
            amount = 25_000L,
            type = "expense",
            category = "Makanan",
            categoryId = categoryId,
            date = 1L,
            notes = "",
            isDeleted = isDeleted,
            updatedAt = 1L,
            syncKey = "t:legacy:$desc",
            syncStatus = SyncStatus.SYNCED
        )
        db.financialRecordDao().insertAll(
            listOf(
                legacy("kosong", ""),
                legacy("berid", "cat:expense:makanan"),
                legacy("sampah", "", isDeleted = true),
                legacy("custom", "cat:expense:custom")
            )
        )

        val fixed = repo.backfillCategoryIds()

        assertEquals("tiga baris bawaan lama yang diperbaiki", 3, fixed)
        listOf("kosong", "berid", "sampah").forEach { desc ->
            val row = db.financialRecordDao().findBySyncKey("t:legacy:$desc")!!
            assertEquals("Kuliner", row.category)
            assertEquals("cat:expense:makanan", row.categoryId)
        }
        // Kategori buatan user bernama sama tidak boleh ikut diambil alih.
        val custom = db.financialRecordDao().findBySyncKey("t:legacy:custom")!!
        assertEquals("Makanan", custom.category)
        assertEquals("cat:expense:custom", custom.categoryId)
    }

    @Test
    fun apply_remote_mencocokkan_lewat_sync_key_bukan_id_lokal() = runBlocking {
        val localId = repo.insert(draft("Makanan")).toInt()
        val local = db.financialRecordDao().findById(localId)!!
        db.financialRecordDao().markSynced(listOf(local.syncKey))

        repo.applyRemote(
            local.copy(description = "Dari perangkat lain", updatedAt = local.updatedAt + 1_000L, syncStatus = SyncStatus.SYNCED)
        )

        val after = db.financialRecordDao().findById(localId)!!
        assertEquals("Dari perangkat lain", after.description)
        assertEquals(1, db.financialRecordDao().getAllRecordsWithDeleted().first().size)
    }

    @Test
    fun apply_remote_menambah_baris_baru_bila_sync_key_baru() = runBlocking {
        repo.insert(draft("Makanan"))

        repo.applyRemote(
            FinancialRecord(
                id = 0,
                description = "Dari HP lain",
                amount = 15_000L,
                type = "expense",
                category = "Kuliner",
                categoryId = "cat:expense:kuliner",
                date = 1_700_000_000_000L,
                notes = "",
                updatedAt = 1_700_000_000_000L,
                syncKey = "t:dari-hp-lain",
                syncStatus = SyncStatus.SYNCED
            )
        )

        val pulled = db.financialRecordDao().findBySyncKey("t:dari-hp-lain")
        assertNotNull(pulled)
        assertEquals("Dari HP lain", pulled!!.description)
        assertEquals(2, db.financialRecordDao().getRecordCount())
    }

    @Test
    fun nominal_nol_ditolak() = runBlocking {
        val result = runCatching { repo.insert(draft("Makanan").copy(amount = 0L)) }
        assertTrue("nominal 0 harus ditolak", result.isFailure)
    }

    @Test
    fun kategori_kosong_ditolak() = runBlocking {
        val result = runCatching { repo.insert(draft("  ")) }
        assertTrue(result.isFailure)
    }

    @Test
    fun kategori_tidak_dikenal_tetap_tersimpan_tanpa_id() = runBlocking {
        val id = repo.insert(draft("Kategori Aneh")).toInt()

        val saved = db.financialRecordDao().findById(id)!!
        assertEquals("", saved.categoryId)
        assertFalse("nama kategori tetap disimpan sebagai cache", saved.category.isBlank())
    }

    @Test
    fun apply_remote_menormalisasi_tipe_pemasukan() = runBlocking {
        val applied = repo.applyRemote(
            FinancialRecord(
                id = 0,
                description = "Gaji",
                amount = 5_000_000L,
                type = "pemasukan",
                category = "Makanan",
                date = 1_700_000_000_000L,
                notes = "",
                updatedAt = 1L,
                syncKey = "t:remote-pemasukan",
                syncStatus = SyncStatus.SYNCED
            )
        )

        assertTrue(applied)
        assertEquals("income", db.financialRecordDao().findBySyncKey("t:remote-pemasukan")!!.type)
    }

    @Test
    fun apply_remote_menolak_baris_rusak() = runBlocking {
        val applied = repo.applyRemote(
            FinancialRecord(
                id = 0,
                description = "Nominal nol dari cloud",
                amount = 0L,
                type = "expense",
                category = "Makanan",
                date = 1L,
                notes = "",
                updatedAt = 1L,
                syncKey = "t:rusak",
                syncStatus = SyncStatus.SYNCED
            )
        )

        assertFalse(applied)
        assertNull("baris rusak tidak boleh masuk", db.financialRecordDao().findBySyncKey("t:rusak"))
    }

    @Test
    fun mark_synced_hanya_untuk_baris_yang_belum_berubah() = runBlocking {
        val id = repo.insert(draft("Makanan")).toInt()
        val pushed = db.financialRecordDao().findById(id)!!

        repo.markSyncedIfUnchanged(listOf(pushed.syncKey to pushed.updatedAt))
        assertEquals(SyncStatus.SYNCED, db.financialRecordDao().findById(id)!!.syncStatus)

        // Baris berubah setelah dibaca untuk push: stempel lama tidak boleh menandainya.
        db.financialRecordDao().updateRecord(
            pushed.copy(description = "Bakso edit", updatedAt = pushed.updatedAt + 1, syncStatus = SyncStatus.PENDING)
        )
        repo.markSyncedIfUnchanged(listOf(pushed.syncKey to pushed.updatedAt))
        assertEquals(SyncStatus.PENDING, db.financialRecordDao().findById(id)!!.syncStatus)
    }

    @Test
    fun pages_totals_trash_and_report_agree_for_ties_and_boundaries() = runBlocking {
        val dao = db.financialRecordDao()
        val analysis = db.analysisDao()
        assertEquals(BookTotals(0, 0, 0), analysis.bookTotals().first())
        val base = draft("Makanan")
        val start = base.date
        dao.insertAll(List(151) { i ->
            base.copy(amount = 1, syncKey = i.toString(), date = start,
                type = if (i == 0) "income" else "expense")
        } + listOf(
            base.copy(syncKey = "next", date = start + 1, amount = 2),
            base.copy(syncKey = "trash", isDeleted = true),
            base.copy(syncKey = "purge", isDeleted = true, syncStatus = SyncStatus.PURGE_PENDING)
        ))
        val first = dao.newest(null, 75).first()
        val all = dao.oldest(null, -1).first()
        assertEquals(152, all.size)
        assertEquals(all.asReversed().take(75), first)
        assertEquals(first, dao.newest(null, 150).first().take(75))
        assertEquals(listOf("0"), dao.newest("income", 75).first().map { it.syncKey })
        assertEquals(1, dao.trashCount().first())
        assertEquals(BookTotals(1, 152, 152), analysis.bookTotals().first())
        assertEquals(BookTotals(1, 150, 151), analysis.monthTotals(start, start).first())
        assertEquals(all.take(151), dao.reportRows(start, start + 1))
        assertEquals(152, analysis.categoryCounts().first().single().total)
    }

    @Test
    fun pdf_resolves_budget_by_id_per_month_and_legacy_name_only_when_id_missing() = runBlocking {
        val month = java.time.YearMonth.of(2026, 12)
        val zone = java.time.ZoneId.of("Asia/Jakarta")
        fun at(m: java.time.YearMonth) = m.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val start = at(month)
        val row = draft("Nama lama").copy(categoryId = "food", date = start, amount = 50)
        val dao = db.financialRecordDao()
        dao.insertAll(listOf(
            row.copy(syncKey = "a", date = start - 1, amount = 23),
            row.copy(syncKey = "b"),
            row.copy(syncKey = "c", category = "Kuliner", categoryId = "", amount = 7),
            row.copy(syncKey = "d", category = "Kuliner", categoryId = "other"),
            row.copy(syncKey = "e", type = "income"),
            row.copy(syncKey = "f", isDeleted = true)
        ))
        suspend fun line(m: java.time.YearMonth) = com.example.ui.common.reportBudgetLines(
            dao.reportRows(at(m), at(m.plusMonths(1))), mapOf("food" to 100L), mapOf("food" to "Kuliner")
        ).single()
        assertEquals("Kuliner", line(month).name)
        assertEquals(23L, line(month.minusMonths(1)).spent)
        assertEquals(57L, line(month).spent)
        assertEquals(0L, line(month.plusMonths(1)).spent)
    }

    @Test
    fun journal_transition_and_rollback() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "journal_test"
        context.deleteDatabase(name)
        fun open(mode: androidx.room.RoomDatabase.JournalMode) =
            Room.databaseBuilder(context, AppDatabase::class.java, name)
                .setJournalMode(mode).allowMainThreadQueries().build()
        val wal = androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING
        val truncate = androidx.room.RoomDatabase.JournalMode.TRUNCATE
        val seed = listOf(
            draft("Kuliner").copy(syncKey = "pending", id = 1),
            draft("Kuliner").copy(syncKey = "trash", id = 2, isDeleted = true),
            draft("Kuliner").copy(syncKey = "purge", id = 3, isDeleted = true, syncStatus = SyncStatus.PURGE_PENDING)
        )
        try {
            val initial = open(wal)
            try { initial.financialRecordDao().insertAll(seed) } finally { initial.close() }
            for (mode in listOf(truncate, wal, truncate)) {
                val book = open(mode)
                try {
                    val dao = book.financialRecordDao()
                    assertEquals(seed, seed.map { dao.findBySyncKey(it.syncKey) })
                    val failed = runCatching {
                        book.withTransaction {
                            dao.softDeleteAllActiveRecords(42)
                            error("rollback")
                        }
                    }
                    assertTrue(failed.isFailure)
                    assertEquals(1, dao.getRecordCount())
                    assertEquals(1, dao.trashCount().first())
                    assertEquals(seed[0], dao.findById(1))
                } finally { book.close() }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun large_book_preserves_order_totals_and_month_boundaries() = runBlocking {
        val dao = db.financialRecordDao()
        val base = draft("Kuliner")
        val start = 1767110400000L
        val day = 86_400_000L
        val expected = (0 until 50_000).map { i ->
            base.copy(
                id = i + 1, syncKey = "t:test$i", description = "Uji $i",
                amount = 10_000L + i, type = if (i % 5 == 0) "income" else "expense",
                date = start - (i % 1095) * day
            )
        }
        dao.insertAll(expected)
        val summary = db.analysisDao().bookTotals().first()
        assertEquals(50_000, summary.activeCount)
        assertEquals(expected.sumOf { if (it.type == "income") it.amount else -it.amount },
            summary.income - summary.expense)
        val order = expected.sortedWith(compareByDescending<FinancialRecord> { it.date }.thenByDescending { it.id })
        for (limit in listOf(75, 150, 225, 1500)) {
            assertEquals(order.take(limit), dao.newest(null, limit).first())
            assertEquals(order.takeLast(limit).asReversed(), dao.oldest(null, limit).first())
        }
        val month = expected.filter { it.date >= start - 30 * day }.sortedBy { it.date }
        assertEquals(month, dao.reportRows(start - 30 * day, start + 1))
        val edits = order.take(50)
        db.withTransaction { edits.forEach { dao.updateRecord(it.copy(notes = "verified")) } }
        assertEquals(summary, db.analysisDao().bookTotals().first())
        assertTrue(dao.newest(null, 50).first().all { it.notes == "verified" })
    }

    @Test
    fun staleDeletionKeepsLatestFieldsAndPendingPurge() = runBlocking {
        val dao = db.financialRecordDao()
        val id = repo.insert(draft("Kuliner")).toInt()
        val old = requireNotNull(dao.findById(id))
        repo.update(old.copy(description = "Terbaru", amount = 87654L, notes = "revisi"))
        val latest = requireNotNull(dao.findById(id))
        assertTrue(repo.delete(old))
        val deleted = requireNotNull(dao.findById(id))
        assertEquals(latest.copy(isDeleted = true, updatedAt = deleted.updatedAt), deleted)
        assertTrue(deleted.updatedAt > latest.updatedAt)
        repo.markSyncedIfUnchanged(listOf(old.syncKey to latest.updatedAt))
        assertEquals(deleted, dao.findById(id))

        repo.emptyTrash(forCloud = true)
        val purged = requireNotNull(dao.findById(id))
        assertFalse(repo.delete(old))
        assertTrue(runCatching { repo.update(old) }.isFailure)
        assertEquals(SyncStatus.PURGE_PENDING, purged.syncStatus)
        assertEquals(purged, dao.findById(id))
    }

    @Test
    fun staleKeyOrMissingRowCannotOverwriteAnotherTransaction() = runBlocking {
        val dao = db.financialRecordDao()
        val id = repo.insert(draft("Kuliner")).toInt()
        val original = requireNotNull(dao.findById(id))
        val stale = original.copy(syncKey = "different", amount = 1L)
        assertTrue(runCatching { repo.update(stale) }.isFailure)
        assertFalse(repo.delete(stale))
        assertEquals(original, dao.findById(id))
        dao.deleteBySyncKeys(listOf(original.syncKey))
        assertTrue(runCatching { repo.update(original) }.isFailure)
        assertNull(dao.findById(id))
    }

    @Test
    fun remoteBatchProtectsLocalEditsAndRollsBackOnFailure() = runBlocking {
        val dao = db.financialRecordDao()
        val remote = draft("Makanan").copy(syncKey = "t:one", updatedAt = 55L, syncStatus = SyncStatus.SYNCED)
        val other = remote.copy(syncKey = "t:two")
        suspend fun merge(items: List<FinancialRecord>, fail: Boolean = false) =
            mergeRemoteBatch(db, items, { key ->
                check(db.inTransaction())
                dao.findBySyncKey(key)
            }) {
                check(db.inTransaction())
                if (fail && it.syncKey == other.syncKey) error("simulated interruption")
                check(repo.applyRemote(it))
            }
        assertTrue(runCatching { merge(listOf(remote, other), true) }.isFailure)
        assertNull(dao.findBySyncKey(remote.syncKey))
        assertEquals(2, merge(listOf(remote, other)))
        assertEquals(0, merge(listOf(remote, other)))
        val local = dao.findBySyncKey(remote.syncKey)!!
        for (status in listOf(SyncStatus.PENDING, SyncStatus.PURGE_PENDING)) {
            dao.updateRecord(local.copy(syncStatus = status))
            assertEquals(0, merge(listOf(remote.copy(updatedAt = 99L, amount = 1L))))
            assertEquals(local.copy(syncStatus = status), dao.findBySyncKey(remote.syncKey))
        }
    }
}
