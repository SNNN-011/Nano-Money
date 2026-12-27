package com.example.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AppSettingDao {

    @Query("SELECT * FROM app_settings WHERE key = :key LIMIT 1")
    suspend fun find(key: String): AppSetting?

    @Query("SELECT * FROM app_settings WHERE key IN (:keys)")
    suspend fun find(keys: List<String>): List<AppSetting>

    @Query("SELECT * FROM app_settings")
    fun observeAll(): Flow<List<AppSetting>>

    @Query("SELECT * FROM app_settings WHERE key = :key LIMIT 1")
    fun observe(key: String): Flow<AppSetting?>

    @Upsert
    suspend fun upsert(setting: AppSetting)

    @Upsert
    suspend fun upsertAll(settings: List<AppSetting>)

    @Upsert
    suspend fun upsertRemote(settings: List<AppSetting>)

    @Query("SELECT * FROM app_settings WHERE syncStatus = 1")
    suspend fun getPendingSync(): List<AppSetting>

    @Query("UPDATE app_settings SET syncStatus = 0 WHERE syncStatus = 1 AND syncKey IN (:syncKeys)")
    suspend fun markSynced(syncKeys: List<String>)

    /** H1: tandai SYNCED hanya bila updatedAt baris belum berubah sejak dibaca untuk push. */
    @Query("UPDATE app_settings SET syncStatus = 0 WHERE syncStatus = 1 AND syncKey = :syncKey AND updatedAt = :pushedUpdatedAt")
    suspend fun markSyncedIfUnchanged(syncKey: String, pushedUpdatedAt: Long)

    /** Ganti akun (K5): kosongkan tabel; hanya isi yang dibuang, bukan skema/DB-nya. */
    @Query("DELETE FROM app_settings")
    suspend fun deleteAllHard()

    @Query("UPDATE app_settings SET syncStatus = 1, updatedAt = MAX(:now, updatedAt + 1)")
    suspend fun markAllPendingForRestore(now: Long)

    // Read the stored revision inside the write transaction, even for a stale caller.
    @androidx.room.Transaction
    suspend fun writePending(item: AppSetting) {
        val previous = find(item.key)
        val next = item.copy(
            updatedAt = maxOf(item.updatedAt, (previous?.updatedAt ?: 0L) + 1),
            syncStatus = SyncStatus.PENDING
        )
        upsert(next)
    }
}
