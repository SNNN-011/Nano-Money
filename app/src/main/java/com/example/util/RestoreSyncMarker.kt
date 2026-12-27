package com.example.util

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.example.data.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Penanda hasil restore backup.
 *
 * Restore menimpa database lokal dengan versi lama. Supaya hasil restore tidak kalah
 * oleh versi di Firestore, seluruh baris ditandai PENDING + updatedAt = sekarang pada
 * start berikutnya, lalu penanda dibersihkan.
 *
 * Penanda ditaruh di SharedPreferences biasa (bukan encrypted) karena hanya berisi
 * boolean dan harus terbaca meski keystore bermasalah.
 */
object RestoreSyncMarker {

    private const val PREFS_NAME = "sync_meta"
    private const val KEY_RESTORE_PENDING = "restore_pending"

    /** Tunggu penulisan disk sebelum proses yang melakukan restore boleh dimatikan. */
    suspend fun markPending(context: Context): Boolean = withContext(Dispatchers.IO) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_RESTORE_PENDING, true)
            .commit()
    }

    fun isPending(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_RESTORE_PENDING, false)

    /** Dipanggil sekali saat app start. Tidak melakukan apa-apa kalau tak ada restore. */
    private val preparation = Mutex()

    suspend fun consumeIfPresent(context: Context): Boolean =
        prepare(context) { AppDatabase.getDatabase(context) }

    internal suspend fun prepare(context: Context, database: () -> AppDatabase): Boolean =
        preparation.withLock {
            if (!isPending(context)) return@withLock true
            withContext(Dispatchers.IO) {
                try {
                    markPendingRows(database())
                    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    val cleared = prefs.edit().remove(KEY_RESTORE_PENDING).commit()
                    // commit can modify the in-memory value even when the disk write fails.
                    if (!cleared) markPending(context)
                    cleared
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
            }
        }

    internal suspend fun markPendingRows(db: AppDatabase) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.financialRecordDao().markAllPendingForRestore(now)
            db.recurringTransactionDao().markAllPendingForRestore(now)
            db.categoryDao().markAllPendingForRestore(now)
            db.categoryBudgetDao().markAllPendingForRestore(now)
            db.appSettingDao().markAllPendingForRestore(now)
        }
    }
}