package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface RecurringTransactionDao {

    /** [isDeleted = 0] wajib: recurring yang dihapus user adalah soft delete. */
    @Query("SELECT * FROM recurring_transactions WHERE isDeleted = 0 ORDER BY id DESC")
    fun getAllRecurring(): Flow<List<RecurringTransaction>>

    @Query("SELECT * FROM recurring_transactions WHERE isActive = 1 AND isDeleted = 0")
    suspend fun getActiveRecurring(): List<RecurringTransaction>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecurring(recurring: RecurringTransaction): Long

    @Update
    suspend fun updateRecurring(recurring: RecurringTransaction)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(recurringTransactions: List<RecurringTransaction>)

    // ---- Jalur sinkronisasi ----

    @Query("SELECT * FROM recurring_transactions WHERE syncKey = :syncKey LIMIT 1")
    suspend fun findBySyncKey(syncKey: String): RecurringTransaction?

    @Query("SELECT * FROM recurring_transactions WHERE syncStatus = 1")
    suspend fun getPendingSync(): List<RecurringTransaction>

    @Query("UPDATE recurring_transactions SET syncStatus = 0 WHERE syncStatus = 1 AND syncKey IN (:syncKeys)")
    suspend fun markSynced(syncKeys: List<String>)

    /** H1: tandai SYNCED hanya bila updatedAt baris belum berubah sejak dibaca untuk push. */
    @Query("UPDATE recurring_transactions SET syncStatus = 0 WHERE syncStatus = 1 AND syncKey = :syncKey AND updatedAt = :pushedUpdatedAt")
    suspend fun markSyncedIfUnchanged(syncKey: String, pushedUpdatedAt: Long)

    /** Ganti akun (K5): kosongkan tabel; hanya isi yang dibuang, bukan skema/DB-nya. */
    @Query("DELETE FROM recurring_transactions")
    suspend fun deleteAllHard()

    /** Restore backup: seluruh baris dianggap perubahan terbaru (menang atas versi cloud). */
    @Query("UPDATE recurring_transactions SET syncStatus = 1, updatedAt = MAX(:now, updatedAt + 1)")
    suspend fun markAllPendingForRestore(now: Long)

    // Read the stored revision inside the write transaction, even for a stale caller.
    @androidx.room.Transaction
    suspend fun writePending(item: RecurringTransaction, now: Long = item.updatedAt) {
        val previous = findBySyncKey(item.syncKey)
        check(previous != null && previous.id == item.id && !previous.isDeleted &&
            previous.updatedAt == item.updatedAt) { "Jadwal berubah. Buka kembali jadwal." }
        val next = item.copy(
            updatedAt = maxOf(now, previous.updatedAt + 1),
            syncStatus = SyncStatus.PENDING
        )
        updateRecurring(next)
    }
}
