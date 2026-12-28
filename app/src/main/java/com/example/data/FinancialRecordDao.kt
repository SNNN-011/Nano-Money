package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@Dao
interface FinancialRecordDao {
    // Match literal substrings, including % and _. Resolve renamed categories in the same snapshot.
    // SQLite lower() folds ASCII only. Keep the two Unicode mappings that can yield ASCII i/k.
    @Query("""
        SELECT r.* FROM financial_records r
        LEFT JOIN categories c ON c.id = r.categoryId AND c.isDeleted = 0
        WHERE r.isDeleted = 0 AND (:type IS NULL OR r.type = :type)
        AND (instr(lower(replace(replace(r.description,'K','k'),'İ','i̇')), :needle) > 0
          OR instr(lower(replace(replace(coalesce(c.name,r.category),'K','k'),'İ','i̇')), :needle) > 0
          OR instr(lower(replace(replace(r.notes,'K','k'),'İ','i̇')), :needle) > 0)
        ORDER BY CASE WHEN :ordering = 2 THEN r.amount END DESC,
                 CASE WHEN :ordering = 3 THEN r.amount END ASC,
                 CASE WHEN :ordering = 1 THEN r.date END ASC,
                 CASE WHEN :ordering = 1 THEN r.id END ASC,
                 r.date DESC, r.id DESC LIMIT :limit
    """)
    fun searchAscii(needle: String, type: String?, ordering: Int, limit: Int): Flow<List<FinancialRecord>>

    @Query("SELECT * FROM financial_records WHERE isDeleted=0 AND date>=:start AND date<:end ORDER BY date, id")
    suspend fun reportRows(start: Long, end: Long): List<FinancialRecord>

    @Query("SELECT * FROM financial_records WHERE isDeleted=0 AND (:type IS NULL OR type=:type) ORDER BY date DESC, id DESC LIMIT :limit")
    fun newest(type: String?, limit: Int): Flow<List<FinancialRecord>>

    @Query("SELECT * FROM financial_records WHERE isDeleted=0 AND (:type IS NULL OR type=:type) ORDER BY amount DESC, date DESC, id DESC LIMIT :limit")
    fun largest(type: String?, limit: Int): Flow<List<FinancialRecord>>

    @Query("SELECT * FROM financial_records WHERE isDeleted=0 AND (:type IS NULL OR type=:type) ORDER BY amount ASC, date DESC, id DESC LIMIT :limit")
    fun smallest(type: String?, limit: Int): Flow<List<FinancialRecord>>

    @Query("SELECT * FROM financial_records WHERE isDeleted=0 AND (:type IS NULL OR type=:type) ORDER BY date ASC, id ASC LIMIT :limit")
    fun oldest(type: String?, limit: Int): Flow<List<FinancialRecord>>

    @Query("SELECT COUNT(*) FROM financial_records WHERE isDeleted=1 AND syncStatus != 2")
    fun trashCount(): Flow<Int>

    @Query("SELECT * FROM financial_records WHERE isDeleted = 0 ORDER BY date DESC")
    fun getAllRecords(): Flow<List<FinancialRecord>>

    @Query("SELECT * FROM financial_records ORDER BY date DESC")
    fun getAllRecordsWithDeleted(): Flow<List<FinancialRecord>>

    // Sampah: record yang sudah dihapus tapi masih bisa dipulihkan.
    @Query("SELECT * FROM financial_records WHERE isDeleted = 1 AND syncStatus != 2 ORDER BY date DESC")
    fun getDeletedRecords(): Flow<List<FinancialRecord>>

    // Kembalikan record dari sampah ke daftar utama (perubahan lokal -> PENDING).
    @Query("UPDATE financial_records SET isDeleted = 0, updatedAt = MAX(:now, updatedAt + 1), syncStatus = 1 WHERE syncStatus != 2 AND id IN (:ids)")
    suspend fun restoreRecords(ids: List<Int>, now: Long)

    @Query("DELETE FROM financial_records WHERE isDeleted = 1")
    suspend fun deleteLocalTrash()

    // Keep a durable marker until Firestore confirms the permanent delete.
    @Query("UPDATE financial_records SET syncStatus = 2, updatedAt = MAX(:now, updatedAt + 1) WHERE isDeleted = 1")
    suspend fun markDeletedRecordsForPurge(now: Long)

    @Query("SELECT * FROM financial_records WHERE syncStatus = 2")
    suspend fun getPurgePending(): List<FinancialRecord>

    @Query("DELETE FROM financial_records WHERE syncStatus = 2 AND id IN (:ids)")
    suspend fun deletePurged(ids: List<Int>)

    @Query("DELETE FROM financial_records WHERE syncKey IN (:syncKeys)")
    suspend fun deleteBySyncKeys(syncKeys: List<String>)

    @Query("SELECT * FROM financial_records WHERE date >= :startMs AND date <= :endMs AND isDeleted = 0 ORDER BY date DESC")
    fun getTransactionsInTimeRange(startMs: Long, endMs: Long): Flow<List<FinancialRecord>>

    fun getTransactionsByMonth(year: Int, month: Int): Flow<List<FinancialRecord>> {
        val yearMonth = YearMonth.of(year, month)
        val zoneId = ZoneId.systemDefault()
        val startMs = yearMonth.atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val endMs = yearMonth.atEndOfMonth().plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1
        return getTransactionsInTimeRange(startMs, endMs)
    }

    fun getTransactionsByDate(date: LocalDate): Flow<List<FinancialRecord>> {
        val zoneId = ZoneId.systemDefault()
        val startMs = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val endMs = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1
        return getTransactionsInTimeRange(startMs, endMs)
    }

    @Query("SELECT * FROM financial_records WHERE id = :id LIMIT 1")
    suspend fun findById(id: Int): FinancialRecord?

    @Query("SELECT COUNT(*) FROM financial_records WHERE isDeleted = 0")
    suspend fun getRecordCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: FinancialRecord): Long

    @Update
    suspend fun updateRecord(record: FinancialRecord)

    // Only change deletion metadata. A stale list item must never overwrite newer content.
    @Query("""
        UPDATE financial_records SET isDeleted=1, syncStatus=1,
            updatedAt=MAX(:now, updatedAt+1),
            syncKey=CASE WHEN syncKey='' THEN :newKey ELSE syncKey END
        WHERE id=:id AND isDeleted=0 AND syncStatus!=2 AND (:expectedKey='' OR syncKey=:expectedKey)
    """)
    suspend fun moveToTrash(id: Int, expectedKey: String, newKey: String, now: Long): Int

    @Query("""
        UPDATE financial_records SET description=:description, amount=:amount, type=:type,
            category=:category, categoryId=:categoryId, date=:date, notes=:notes,
            updatedAt=MAX(:now, updatedAt+1), syncStatus=1,
            syncKey=CASE WHEN syncKey='' THEN :newKey ELSE syncKey END
        WHERE id=:id AND isDeleted=0 AND syncStatus!=2 AND syncKey=:expectedKey AND updatedAt=:expectedRevision
    """)
    suspend fun editFields(
        id: Int, expectedKey: String, expectedRevision: Long, newKey: String, now: Long, description: String,
        amount: Long, type: String, category: String, categoryId: String, date: Long, notes: String
    ): Int

    // Hapus semua transaksi yang masih aktif (tidak termasuk isi Sampah).
    @Query("UPDATE financial_records SET isDeleted = 1, updatedAt = MAX(:now, updatedAt + 1), syncStatus = 1 WHERE isDeleted = 0")
    suspend fun softDeleteAllActiveRecords(now: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(records: List<FinancialRecord>)

    @Transaction
    suspend fun replaceActiveRecords(now: Long, imported: List<FinancialRecord>) {
        softDeleteAllActiveRecords(now)
        insertAll(imported)
    }

    // ---- Jalur sinkronisasi ----

    @Query("SELECT * FROM financial_records WHERE syncKey = :syncKey LIMIT 1")
    suspend fun findBySyncKey(syncKey: String): FinancialRecord?

    @Query("SELECT * FROM financial_records WHERE syncStatus = 1")
    suspend fun getPendingSync(): List<FinancialRecord>

    @Query("UPDATE financial_records SET syncStatus = 0 WHERE syncStatus = 1 AND syncKey IN (:syncKeys)")
    suspend fun markSynced(syncKeys: List<String>)

    /**
     * H1: hanya tandai SYNCED bila baris belum berubah sejak dibaca untuk push.
     * Kalau user mengedit di tengah push, updatedAt sudah bergerak dan baris tetap
     * PENDING supaya edit barunya ikut terkirim di push berikutnya.
     */
    @Query("UPDATE financial_records SET syncStatus = 0 WHERE syncStatus = 1 AND syncKey = :syncKey AND updatedAt = :pushedUpdatedAt")
    suspend fun markSyncedIfUnchanged(syncKey: String, pushedUpdatedAt: Long)

    /** Ganti akun (K5): kosongkan tabel; hanya isi yang dibuang, bukan skema/DB-nya. */
    @Query("DELETE FROM financial_records")
    suspend fun deleteAllHard()

    /** Restore backup: seluruh baris dianggap perubahan terbaru (menang atas versi cloud). */
    @Query("UPDATE financial_records SET syncStatus = 1, updatedAt = MAX(:now, updatedAt + 1) WHERE syncStatus != 2")
    suspend fun markAllPendingForRestore(now: Long)

    /**
     * Rename kategori ikut mengubah nama yang tersimpan di transaksi.
     *
     * Baris lama yang belum punya categoryId dicocokkan lewat tipe + nama lama,
     * sekaligus diisi categoryId-nya supaya rename berikutnya tetap nyambung.
     */
    @Query(
        "UPDATE financial_records SET category = :newName, categoryId = :categoryId, " +
            "updatedAt = MAX(:now, updatedAt + 1), syncStatus = 1 " +
            "WHERE isDeleted = 0 AND (categoryId = :categoryId OR " +
            "(categoryId = '' AND type = :type AND category = :oldName COLLATE NOCASE))"
    )
    suspend fun renameCategoryOnRecords(
        categoryId: String,
        type: String,
        oldName: String,
        newName: String,
        now: Long
    ): Int

    /**
     * Perbaikan data untuk rename bawaan v8 -> v9 ("Makanan", "Tagihan") yang dulu
     * hanya mengubah tabel categories. Transaksi lama masih menyimpan nama lama
     * dan/atau categoryId kosong; tanpa perbaikan ini rename berikutnya melewatinya.
     *
     * Nama tujuan diambil dari baris kategori ber-id legacy, bukan dari nama baru
     * v9: kategori itu mungkin sudah di-rename lagi oleh user (mis. "Makanan &
     * Minuman" -> "Kuliner"). Hanya baris yang memang menunjuk id legacy tersebut
     * yang disentuh, dan hanya bila kategorinya masih aktif.
     */
    @Query(
        "UPDATE financial_records SET " +
            "category = (SELECT c.name FROM categories c WHERE c.id = :legacyId AND c.isDeleted = 0 LIMIT 1), " +
            "categoryId = :legacyId, updatedAt = MAX(:now, updatedAt + 1), syncStatus = 1 " +
            "WHERE syncStatus != 2 AND type = :type AND category = :oldName COLLATE NOCASE " +
            "AND (categoryId = '' OR categoryId = :legacyId) AND EXISTS (" +
            "SELECT 1 FROM categories c WHERE c.id = :legacyId AND c.isDeleted = 0) " +
            "AND (categoryId = '' OR category <> (" +
            "SELECT c.name FROM categories c WHERE c.id = :legacyId AND c.isDeleted = 0 LIMIT 1))"
    )
    suspend fun repairRenamedCategoryOnRecords(
        type: String,
        oldName: String,
        legacyId: String,
        now: Long
    ): Int

    /** Kategori dihapus: transaksinya pindah ke kategori pengganti (Lainnya). */
    @Query(
        "UPDATE financial_records SET categoryId = :newCategoryId, category = :newName, " +
            "updatedAt = MAX(:now, updatedAt + 1), syncStatus = 1 WHERE categoryId = :oldCategoryId AND isDeleted = 0"
    )
    suspend fun moveRecordsToCategory(
        oldCategoryId: String,
        newCategoryId: String,
        newName: String,
        now: Long
    ): Int

    // ---- Backfill referensi kategori ----

    /**
     * Transaksi hasil migrasi lama belum punya categoryId, padahal nama kategorinya
     * masih tersimpan. Baris seperti itu dikumpulkan supaya bisa diisi id-nya.
     */
    @Query("SELECT * FROM financial_records WHERE categoryId = ''")
    suspend fun getRecordsWithoutCategoryId(): List<FinancialRecord>

    @Query("UPDATE financial_records SET categoryId = :categoryId WHERE id = :id")
    suspend fun setCategoryId(id: Int, categoryId: String)

    /**
     * M20: isi categoryId satu statement SQL, bukan satu UPDATE per baris.
     * Cocokkan lewat type + nama (case-insensitive) ke kategori aktif.
     * Mengembalikan jumlah baris yang benar-benar terisi.
     */
    @Query(
        "UPDATE financial_records SET categoryId = (" +
            "SELECT c.id FROM categories c WHERE c.type = financial_records.type " +
            "AND c.name = financial_records.category COLLATE NOCASE AND c.isDeleted = 0 LIMIT 1" +
            ") WHERE categoryId = '' AND EXISTS (" +
            "SELECT 1 FROM categories c WHERE c.type = financial_records.type " +
            "AND c.name = financial_records.category COLLATE NOCASE AND c.isDeleted = 0)"
    )
    suspend fun backfillCategoryIdsFromCategories(): Int
}
