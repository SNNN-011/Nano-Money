package com.example.data.sync

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.AppDatabase
import com.example.data.AppSetting
import com.example.data.AppSettingsRepository
import com.example.data.Category
import com.example.data.CategoryBudget
import com.example.data.CategoryBudgetRepository
import com.example.data.CategoryMigration
import com.example.data.CategoryRepository
import com.example.data.FinancialRecord
import com.example.data.FinancialRecordRepository
import com.example.data.RecurringTransaction
import com.example.data.RecurringTransactionRepository
import com.example.data.SyncStatus
import com.example.data.SyncableSettings
import com.example.util.SecurePrefsHelper
import com.example.worker.SyncWorker
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Otak sinkronisasi: push + pull tiap koleksi secara terpisah, plus adopsi sekali
 * untuk dokumen cloud yang masih memakai skema lama.
 *
 * Koleksi berjalan independen: kegagalan satu tidak menghentikan yang lain, dan
 * kursor hanya maju bila pull koleksi itu sukses.
 */
object SyncManager {

    private const val TAG = "SyncManager"
    const val COLLECTION_RECORDS = "financial_records"
    const val COLLECTION_RECURRING = "recurring_transactions"
    const val COLLECTION_CATEGORIES = "categories"
    const val COLLECTION_CATEGORY_BUDGETS = "category_budgets"
    const val COLLECTION_SETTINGS = "settings"
    const val COLLECTION_RECORD_PURGES = "record_purges"

    /** Awalan kunci yang pernah dipakai migrasi v6 dan menyisakan dokumen duplikat. */
    const val LEGACY_KEY_PREFIX = "t:legacy:"

    /** Penanda pembersihan dokumen duplikat, dipakai sekali seumur device. */
    const val CLEANUP_RENAMED_FLAG = "cleanup_renamed_v1"

    /** Penanda impor dokumen preferensi lawas, dipakai sekali seumur device. */
    const val LEGACY_SETTINGS_FLAG = "legacy_settings_v1"

    /** Nama unik pekerjaan sinkronisasi periodik (L6); dipakai juga oleh SyncWorker. */
    const val PERIODIC_SYNC_WORK = "firestore_periodic_sync"

    /** Serialisasi pemeriksaan ganti akun (K5) supaya tidak ada dua wipe/dua push bersamaan. */
    private val accountChangeMutex = Mutex()
    private val syncOperationMutex = Mutex()
    private val accountDeletionInProgress = AtomicBoolean(false)

    data class Report(
        val recordsPushed: Int = 0,
        val recordsApplied: Int = 0,
        val recurringPushed: Int = 0,
        val recurringApplied: Int = 0,
        val categoriesPushed: Int = 0,
        val categoriesApplied: Int = 0,
        val budgetsPushed: Int = 0,
        val budgetsApplied: Int = 0,
        val settingsPushed: Int = 0,
        val settingsApplied: Int = 0,
        val legacyAdopted: Int = 0,
        val errors: List<String> = emptyList()
    ) {
        val isFailure: Boolean get() = errors.isNotEmpty()
    }

    private fun trackerPrefs(context: Context) =
        SecurePrefsHelper.getEncryptedPrefs(context, "financial_tracker_prefs")

    private val dispatchLock = Any()

    private fun session(context: Context, uid: String): SyncSession {
        val generation = listenerGeneration.get()
        return SyncSession(dispatchLock) {
            generation == listenerGeneration.get() && !accountDeletionInProgress.get() &&
                SyncCursors.isSyncEnabled(context) && SyncCursors.isAccountAllowed(context, uid) &&
                FirebaseAuth.getInstance().currentUser?.uid == uid &&
                !com.example.util.RestoreSyncMarker.isPending(context)
        }
    }

    /**
     * Dipanggil setelah setiap tulis lokal (tambah/edit/hapus transaksi, recurring,
     * kategori, anggaran, atau pengaturan). Kegagalan diamkan karena baris tetap PENDING.
     *
     * Sebelum push, dipastikan dulu tidak terjadi ganti akun (K5): data akun lama
     * tidak boleh terkirim ke uid baru.
     */
    private suspend fun pushPending(context: Context, expectedUid: String, session: SyncSession) = syncOperationMutex.withLock {
        if (accountDeletionInProgress.get() || !SyncCursors.isSyncEnabled(context)) return@withLock
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return@withLock
        if (uid != expectedUid || !SyncCursors.isAccountAllowed(context, uid)) return@withLock
        session.dispatch { Unit }
        runCatching { purgePendingRecordsSerialized(context, uid, session) }
            .onFailure { Log.w(TAG, "Purge transaksi permanen tertunda: ${it.message}") }
        pushPendingSerialized(context, uid, session)
    }

    /** Permanently removes queued records and clears their local rows only after commit. */
    suspend fun purgePendingRecords(context: Context) = syncOperationMutex.withLock {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
            ?: throw IllegalStateException("Masuk ke akun Google untuk menyelesaikan penghapusan cloud.")
        check(SyncCursors.isAccountAllowed(context, uid)) {
            "Buku lokal terikat ke akun Google lain. Masuk kembali ke akun tersebut untuk menyelesaikan penghapusan."
        }
        purgePendingRecordsSerialized(context, uid, session(context, uid))
    }

    private suspend fun purgePendingRecordsSerialized(context: Context, uid: String, session: SyncSession): Int {
        val dao = AppDatabase.getDatabase(context).financialRecordDao()
        val pending = dao.getPurgePending()
        if (pending.isEmpty()) return 0
        val db = FirebaseFirestore.getInstance()
        val collection = db.collection("users").document(uid).collection(COLLECTION_RECORDS)
        var purged = 0
        pending.chunked(CollectionSync.BATCH_LIMIT / 2).forEach { chunk ->
            check(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Akun berubah; purge dibatalkan dan akan dicoba lagi." }
            val batch = db.batch()
            chunk.forEach { record ->
                val docId = record.syncKey.ifBlank { record.id.toString() }
                require(!docId.contains('/')) { "Kunci transaksi tidak valid; purge dibatalkan." }
                batch.set(
                    db.collection("users").document(uid).collection(COLLECTION_RECORD_PURGES).document(docId),
                    mapOf("deletedAt" to FieldValue.serverTimestamp())
                )
                batch.delete(collection.document(docId))
            }
            withTimeout(CollectionSync.OP_TIMEOUT_MS) { session.dispatch { batch.commit() }.await() }
            dao.deletePurged(chunk.map { it.id })
            purged += chunk.size
        }
        return purged
    }

    private suspend fun reconcileRemoteRecordPurges(context: Context, uid: String, session: SyncSession) {
        val marks = withTimeout(CollectionSync.OP_TIMEOUT_MS) {
            session.dispatch { userCollection(COLLECTION_RECORD_PURGES, uid).get(Source.SERVER) }.await()
        }
        session.dispatch { Unit }
        val dao = AppDatabase.getDatabase(context).financialRecordDao()
        marks.documents.map { it.id }.chunked(CollectionSync.BATCH_LIMIT).forEach { dao.deleteBySyncKeys(it) }
    }

    private suspend fun pushPendingSerialized(context: Context, expectedUid: String, session: SyncSession) = withContext(Dispatchers.IO) {
        // Toggle default MATI: tanpa izin eksplisit, tidak ada data ke cloud.
        if (!SyncCursors.isSyncEnabled(context)) return@withContext
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return@withContext
        if (uid != expectedUid || !SyncCursors.isAccountAllowed(context, uid)) return@withContext
        if (SyncCursors.getLastUid(context) == null) SyncCursors.setLastUid(context, uid)
        if (runCatching { reconcileRemoteRecordPurges(context, uid, session) }.isFailure) return@withContext
        val db = AppDatabase.getDatabase(context)
        val prefs = trackerPrefs(context)
        val syncs = allSyncs(
            context,
            uid,
            FinancialRecordRepository(db.financialRecordDao()),
            RecurringTransactionRepository(db.recurringTransactionDao()),
            CategoryRepository(db.categoryDao(), prefs),
            CategoryBudgetRepository(db.categoryBudgetDao()),
            AppSettingsRepository(db.appSettingDao())
        )

        syncs.forEach { sync ->
            if (!SyncCursors.isSyncEnabled(context) ||
                FirebaseAuth.getInstance().currentUser?.uid != uid) return@withContext
            runCatching { sync.push(session) }
                .onFailure { Log.w(TAG, "Push ${sync.name} gagal: ${it.message}") }
        }
    }

    /**
     * A local book is bound to its first synced UID. A different UID is refused so
     * offline data cannot be erased or silently reassigned to another account.
     *
     * Mengembalikan true bila pembersihan benar-benar terjadi. Aman dipanggil berulang
     * dan dari beberapa korut sekaligus (dilindungi mutex).
     */
    suspend fun handleAccountChangeIfNeeded(context: Context): Boolean = withContext(Dispatchers.IO) {
        val currentUid = FirebaseAuth.getInstance().currentUser?.uid ?: return@withContext false
        accountChangeMutex.withLock {
            val storedUid = SyncCursors.getLastUid(context)
            if (storedUid == null) {
                // First-time sync binds this local book to the signed-in account.
                SyncCursors.setLastUid(context, currentUid)
                return@withLock false
            }
            if (storedUid == currentUid) return@withLock false
            Log.w(TAG, "Akun berbeda dari buku lokal ($storedUid != $currentUid); sync diblokir.")
            true
        }
    }

    /**
     * Menandai SEMUA baris lokal PENDING + updatedAt=sekarang, supaya ikut
     * diunggah penuh. Dipakai saat menyalakan toggle dan setelah hapus data cloud.
     */
    suspend fun markAllLocalPending(context: Context) = withContext(Dispatchers.IO) {
        val db = AppDatabase.getDatabase(context)
        com.example.util.RestoreSyncMarker.markPendingRows(db)
    }

    /**
     * Menyalakan sinkronisasi atas persetujuan pengguna: tandai semua data lokal
     * untuk diunggah penuh, lalu nyalakan realtime + pekerjaan periodik.
     * Unggahan sebenarnya dijalankan lewat syncAll oleh pemanggil.
     */
    internal suspend fun <T> withBookRestore(block: suspend () -> T): T =
        syncOperationMutex.withLock {
            check(!accountDeletionInProgress.get())
            block()
        }

    suspend fun enableSync(context: Context) {
        if (accountDeletionInProgress.get()) return
        syncOperationMutex.withLock {
            if (accountDeletionInProgress.get()) return@withLock
            val uid = FirebaseAuth.getInstance().currentUser?.uid
                ?: throw IllegalStateException("Masuk ke akun Google sebelum menyalakan sinkronisasi.")
            check(SyncCursors.isAccountAllowed(context, uid)) {
                "Buku lokal terikat ke akun Google lain. Data tetap tersimpan di perangkat; masuk kembali ke akun tersebut untuk menyinkronkan."
            }
            if (SyncCursors.getLastUid(context) == null) SyncCursors.setLastUid(context, uid)
            SyncCursors.setSyncEnabled(context, true)
            markAllLocalPending(context)
            startRealtime(context)
        }
    }

    /**
     * Mematikan sinkronisasi: listener realtime dilepas dan pekerjaan periodik
     * dibatalkan. Data di perangkat TIDAK disentuh sama sekali.
     */
    fun disableSync(context: Context) {
        synchronized(dispatchLock) {
            listenerGeneration.incrementAndGet()
            SyncCursors.setSyncEnabled(context, false)
        }
        stopRealtime()
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(PERIODIC_SYNC_WORK)
        }.onFailure { Log.w(TAG, "Gagal membatalkan sync periodik: ${it.message}") }
    }

    /** Runs account deletion after current sync work drains and blocks new sync work. */
    suspend fun <T> withAccountDeletionLock(context: Context, action: suspend () -> T): T =
        withContext(Dispatchers.IO) {
            check(accountDeletionInProgress.compareAndSet(false, true)) {
                "Penghapusan akun sedang berlangsung."
            }
            try {
                syncOperationMutex.withLock {
                    disableSync(context)
                    action()
                }
            } finally {
                accountDeletionInProgress.set(false)
            }
        }

    /**
     * Menghapus SELURUH dokumen cloud milik akun yang sedang login (5 koleksi).
     *
     * Data di perangkat tidak disentuh: semua baris lokal ditandai PENDING dan
     * kursor/tombstone direset, jadi kalau pengguna menyalakan sinkronisasi lagi,
     * isi perangkat diunggah ulang penuh — bukan menarik sisa data cloud.
     * Sinkronisasi dimatikan lebih dulu supaya listener tidak ikut mencatat
     * tombstone saat dokumen dihapus massal, dan agar dokumen tidak langsung
     * terunggah ulang oleh pekerja periodik berikutnya.
     */
    suspend fun deleteAllCloudData(context: Context): Report = syncOperationMutex.withLock {
        if (accountDeletionInProgress.get()) {
            return@withLock Report(errors = listOf("Penghapusan akun sedang berlangsung."))
        }
        deleteAllCloudDataSerialized(context)
    }

    private suspend fun deleteAllCloudDataSerialized(context: Context): Report = withContext(Dispatchers.IO) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
            ?: return@withContext Report(errors = listOf("Belum terhubung akun Google."))
        if (!SyncCursors.isAccountAllowed(context, uid)) {
            return@withContext Report(errors = listOf("Buku lokal terikat ke akun Google lain. Hapus data cloud dibatalkan."))
        }

        disableSync(context)

        val errors = mutableListOf<String>()
        val collections = listOf(
            COLLECTION_RECORDS,
            COLLECTION_RECURRING,
            COLLECTION_CATEGORIES,
            COLLECTION_CATEGORY_BUDGETS,
            COLLECTION_SETTINGS,
            COLLECTION_RECORD_PURGES
        )
        val db = FirebaseFirestore.getInstance()
        var deleted = 0
        for (name in collections) {
            runCatching {
                check(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Akun berubah; penghapusan dibatalkan." }
                val documents = userCollection(name, uid).get().await().documents
                documents.chunked(CollectionSync.BATCH_LIMIT).forEach { chunk ->
                    check(FirebaseAuth.getInstance().currentUser?.uid == uid) { "Akun berubah; penghapusan dibatalkan." }
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    withTimeout(CollectionSync.OP_TIMEOUT_MS) { batch.commit().await() }
                }
                deleted += documents.size
                Log.i(TAG, "Hapus cloud koleksi $name: ${documents.size} dokumen.")
            }.onFailure {
                Log.w(TAG, "Gagal menghapus koleksi $name: ${it.message}")
                errors += "$name: ${it.localizedMessage ?: it.message}"
            }
        }

        // Data perangkat tetap ada; siapkan unggah ulang penuh bila dinyalakan lagi.
        markAllLocalPending(context)
        SyncCursors.resetCursorsAndTombstones(context)

        Log.i(TAG, "Hapus data cloud selesai: $deleted dokumen terhapus (uid=$uid).")
        Report(errors = errors)
    }

    /** Sinkron penuh: push + pull tiap koleksi, plus sekali saja adopsi dokumen lama. */
    suspend fun syncAll(context: Context): Report = syncOperationMutex.withLock {
        if (accountDeletionInProgress.get()) {
            return@withLock Report(errors = listOf("Penghapusan akun sedang berlangsung."))
        }
        syncAllSerialized(context)
    }

    private suspend fun syncAllSerialized(context: Context): Report = withContext(Dispatchers.IO) {
        if (!SyncCursors.isSyncEnabled(context)) {
            return@withContext Report(errors = listOf("Sinkronisasi cloud sedang dinonaktifkan."))
        }
        val uid = FirebaseAuth.getInstance().currentUser?.uid
            ?: return@withContext Report(errors = listOf("Belum terhubung akun Google."))
        if (!SyncCursors.isAccountAllowed(context, uid)) {
            return@withContext Report(errors = listOf("Buku lokal terikat ke akun Google lain. Data tetap tersimpan; masuk kembali ke akun tersebut untuk menyinkronkan."))
        }
        val session = session(context, uid)
        if (com.example.util.RestoreSyncMarker.isPending(context)) {
            return@withContext Report(errors = listOf("Buka ulang Catbit untuk menyelesaikan pemulihan."))
        }
        if (SyncCursors.getLastUid(context) == null) SyncCursors.setLastUid(context, uid)
        try {
            purgePendingRecordsSerialized(context, uid, session)
            reconcileRemoteRecordPurges(context, uid, session)
        } catch (error: Exception) {
            return@withContext Report(errors = listOf("Hapus permanen transaksi tertunda: ${error.localizedMessage ?: error.message}"))
        }

        val db = AppDatabase.getDatabase(context)
        val prefs = trackerPrefs(context)
        val recordRepo = FinancialRecordRepository(db.financialRecordDao())
        val recurringRepo = RecurringTransactionRepository(db.recurringTransactionDao())
        val categoryRepo = CategoryRepository(db.categoryDao(), prefs)
        val budgetRepo = CategoryBudgetRepository(db.categoryBudgetDao())
        val settingsRepo = AppSettingsRepository(db.appSettingDao())
        val errors = mutableListOf<String>()

        // --- Bersihkan sisa duplikat versi 6 (HARUS sebelum pull) ---
        // MIGRATION_6_7 sudah mengembalikan kunci lokal ke "<id>", jadi dokumen
        // "t:legacy:<id>" tidak punya pasangan lokal lagi. Kalau dibiarkan sampai
        // pull, dokumen itu akan ditarik dan membuat baris duplikat yang tidak ikut
        // terhapus. Pengaman: hanya dihapus kalau baris lokal dengan kunci "<id>"
        // benar-benar ada, jadi tidak mungkin menghapus satu-satunya salinan.
        if (!SyncCursors.isAdopted(context, CLEANUP_RENAMED_FLAG)) {
            runCatching {
                val removedRecords = LegacyAdoption.deleteRenamedDuplicates(
                    collectionRef = userCollection(COLLECTION_RECORDS, uid),
                    session = session,
                    prefix = LEGACY_KEY_PREFIX
                ) { key -> recordRepo.findBySyncKey(key) != null }
                val removedRecurring = LegacyAdoption.deleteRenamedDuplicates(
                    collectionRef = userCollection(COLLECTION_RECURRING, uid),
                    session = session,
                    prefix = LEGACY_KEY_PREFIX
                ) { key -> recurringRepo.findBySyncKey(key) != null }
                Log.i(TAG, "Pembersihan duplikat: $removedRecords transaksi, $removedRecurring recurring")
            }.onFailure { Log.w(TAG, "Pembersihan dokumen duplikat gagal: ${it.message}") }
            if (session.isActive()) SyncCursors.markAdopted(context, CLEANUP_RENAMED_FLAG)
        }

        // --- Adopsi dokumen legacy (sekali per koleksi) ---
        // Flag "adopted" baru ditulis setelah push + verifikasi +
        // pembersihan selesai, supaya kegagalan tidak membuat data lama
        // terlewat selamanya.
        var adopted = 0
        val legacyRefs = mutableListOf<LegacyAdoption.Adopted>()
        var legacyPending = !SyncCursors.isAdopted(context, COLLECTION_RECORDS)
        if (legacyPending && session.isActive()) {
            runCatching {
                legacyRefs += LegacyAdoption.adopt(
                    collectionRef = userCollection(COLLECTION_RECORDS, uid),
                    fromLegacyDocument = ::mapLegacyRecord,
                    onAdopt = { entity ->
                        // Id dokumen legacy = syncKey, jadi baris yang sama bisa sudah
                        // ada di lokal. Edit lokal yang belum terkirim (PENDING) tidak
                        // boleh tertimpa data cloud; selain itu aturan konflik tetap
                        // dipakai supaya versi lokal yang lebih baru tidak kalah.
                        val local = recordRepo.findBySyncKey(entity.syncKey)
                        if (local?.syncStatus == SyncStatus.PENDING) return@adopt
                        if (!ConflictResolver.shouldApplyRemote(local?.updatedAt, entity.updatedAt)) {
                            return@adopt
                        }
                        // Kalau validasi menolak, dokumen legacy jangan dihitung
                        // teradopsi supaya tidak ikut terhapus dari cloud.
                        if (!recordRepo.applyRemote(entity)) return@adopt
                        adopted++
                    },
                    newDocIdOf = { it.syncKey }
                )
            }.onFailure { errors += "Adopsi data lama: ${it.localizedMessage ?: "gagal"}" }
        }

        // H6: dokumen recurring_transactions lama (tanpa updatedAt/syncKey) juga harus
        // diadopsi; tanpa ini data berulang hanya tersimpan di cloud dan tidak pernah
        // terbawa pull berbasis kursor.
        val legacyRecurringRefs = mutableListOf<LegacyAdoption.Adopted>()
        var legacyRecurringPending = !SyncCursors.isAdopted(context, COLLECTION_RECURRING)
        if (legacyRecurringPending && session.isActive()) {
            runCatching {
                legacyRecurringRefs += LegacyAdoption.adopt(
                    collectionRef = userCollection(COLLECTION_RECURRING, uid),
                    fromLegacyDocument = ::mapLegacyRecurring,
                    onAdopt = { entity ->
                        val local = recurringRepo.findBySyncKey(entity.syncKey)
                        if (local?.syncStatus == SyncStatus.PENDING) return@adopt
                        if (!ConflictResolver.shouldApplyRemote(local?.updatedAt, entity.updatedAt)) {
                            return@adopt
                        }
                        if (!recurringRepo.applyRemote(entity)) return@adopt
                        adopted++
                    },
                    newDocIdOf = { it.syncKey }
                )
            }.onFailure { errors += "Adopsi data berulang lama: ${it.localizedMessage ?: "gagal"}" }
        }

        var recordsPushed = 0
        var recordsApplied = 0
        var recordsPushOk = false
        runCatching { recordsPushed = recordsSync(context, recordRepo, uid).push(session).pushed }
            .onSuccess { recordsPushOk = true }
            .onFailure { errors += "Transaksi: ${it.localizedMessage ?: "gagal push"}" }
        runCatching {
            val result = recordsSync(context, recordRepo, uid).pull(SyncCursors.get(context, COLLECTION_RECORDS), db, session)
            SyncCursors.set(context, COLLECTION_RECORDS, result.newestUpdatedAt)
            recordsApplied = result.applied
        }.onFailure { errors += "Transaksi: ${it.localizedMessage ?: "gagal pull"}" }

        var recurringPushed = 0
        var recurringApplied = 0
        var recurringPushOk = false
        runCatching { recurringPushed = recurringSync(context, recurringRepo, uid).push(session).pushed }
            .onSuccess { recurringPushOk = true }
            .onFailure { errors += "Transaksi berulang: ${it.localizedMessage ?: "gagal push"}" }
        runCatching {
            val result = recurringSync(context, recurringRepo, uid).pull(SyncCursors.get(context, COLLECTION_RECURRING), db, session)
            SyncCursors.set(context, COLLECTION_RECURRING, result.newestUpdatedAt)
            recurringApplied = result.applied
        }.onFailure { errors += "Transaksi berulang: ${it.localizedMessage ?: "gagal pull"}" }

        // --- Impor sekali dari dokumen preferensi lawas ---
        // Dilakukan sebelum push kategori/anggaran supaya hasil impor ikut terkirim.
        // Dokumen lawas sendiri baru dihapus setelah push-nya benar-benar berhasil.
        var legacySettingsDoc: com.google.firebase.firestore.DocumentReference? = null
        if (session.isActive() && !SyncCursors.isAdopted(context, LEGACY_SETTINGS_FLAG)) {
            runCatching {
                legacySettingsDoc = importLegacySettings(session, context, db, categoryRepo, budgetRepo, settingsRepo)
            }.onFailure { errors += "Impor pengaturan lama: ${it.localizedMessage ?: "gagal"}" }
        }

        var categoriesPushed = 0
        var categoriesApplied = 0
        var categoriesPushOk = false
        runCatching { categoriesPushed = categoriesSync(context, categoryRepo, uid).push(session).pushed }
            .onSuccess { categoriesPushOk = true }
            .onFailure { errors += "Kategori: ${it.localizedMessage ?: "gagal push"}" }
        runCatching {
            val result = categoriesSync(context, categoryRepo, uid).pull(SyncCursors.get(context, COLLECTION_CATEGORIES), db, session)
            SyncCursors.set(context, COLLECTION_CATEGORIES, result.newestUpdatedAt)
            categoriesApplied = result.applied
        }.onFailure { errors += "Kategori: ${it.localizedMessage ?: "gagal pull"}" }

        var budgetsPushed = 0
        var budgetsApplied = 0
        var budgetsPushOk = false
        runCatching { budgetsPushed = budgetsSync(context, budgetRepo, uid).push(session).pushed }
            .onSuccess { budgetsPushOk = true }
            .onFailure { errors += "Anggaran: ${it.localizedMessage ?: "gagal push"}" }
        runCatching {
            val result = budgetsSync(context, budgetRepo, uid).pull(SyncCursors.get(context, COLLECTION_CATEGORY_BUDGETS), db, session)
            SyncCursors.set(context, COLLECTION_CATEGORY_BUDGETS, result.newestUpdatedAt)
            budgetsApplied = result.applied
        }.onFailure { errors += "Anggaran: ${it.localizedMessage ?: "gagal pull"}" }

        var settingsPushed = 0
        var settingsApplied = 0
        var settingsPushOk = false
        runCatching { settingsPushed = settingsSync(context, settingsRepo, uid).push(session).pushed }
            .onSuccess { settingsPushOk = true }
            .onFailure { errors += "Pengaturan: ${it.localizedMessage ?: "gagal push"}" }
        runCatching {
            val result = settingsSync(context, settingsRepo, uid).pull(SyncCursors.get(context, COLLECTION_SETTINGS), db, session)
            SyncCursors.set(context, COLLECTION_SETTINGS, result.newestUpdatedAt)
            settingsApplied = result.applied
        }.onFailure { errors += "Pengaturan: ${it.localizedMessage ?: "gagal pull"}" }

        // Dokumen legacy baru boleh dihapus setelah versi barunya terbukti ada di
        // cloud. Kalau push gagal, dokumen lama tetap dibiarkan sebagai cadangan.
        if (!session.isActive()) return@withContext Report(errors = listOf("Sesi sinkronisasi berakhir."))
        if (legacyPending && recordsPushOk) {
            runCatching {
                LegacyAdoption.deleteVerified(session, legacyRefs, userCollection(COLLECTION_RECORDS, uid))
            }.onFailure { Log.w(TAG, "Bersihkan dokumen legacy gagal: ${it.message}") }
            SyncCursors.markAdopted(context, COLLECTION_RECORDS)
        } else if (legacyPending) {
            Log.w(TAG, "Push transaksi gagal, adopsi legacy dicoba lagi nanti.")
        }

        if (legacyRecurringPending && recurringPushOk) {
            runCatching {
                LegacyAdoption.deleteVerified(session, legacyRecurringRefs, userCollection(COLLECTION_RECURRING, uid))
            }.onFailure { Log.w(TAG, "Bersihkan dokumen legacy recurring gagal: ${it.message}") }
            SyncCursors.markAdopted(context, COLLECTION_RECURRING)
        } else if (legacyRecurringPending) {
            Log.w(TAG, "Push transaksi berulang gagal, adopsi legacy recurring dicoba lagi nanti.")
        }

        // Dokumen preferensi lawas dihapus setelah isi nyatanya sudah ada di Room dan
        // sudah terkonfirmasi tersimpan di cloud. Kalau push kategori/anggaran gagal,
        // dokumen dibiarkan supaya bisa dicoba lagi pada sync berikutnya.
        val legacyDoc = legacySettingsDoc
        if (legacyDoc != null) {
            if (categoriesPushOk && budgetsPushOk && settingsPushOk) {
                runCatching { withTimeout(CollectionSync.OP_TIMEOUT_MS) { session.dispatch { legacyDoc.delete() }.await() } }
                    .onSuccess { SyncCursors.markAdopted(context, LEGACY_SETTINGS_FLAG) }
                    .onFailure { Log.w(TAG, "Hapus dokumen preferensi lama gagal: ${it.message}") }
            } else {
                Log.w(TAG, "Push kategori/anggaran gagal, dokumen preferensi lama belum dihapus.")
            }
        }

        Report(
            recordsPushed = recordsPushed,
            recordsApplied = recordsApplied,
            recurringPushed = recurringPushed,
            recurringApplied = recurringApplied,
            categoriesPushed = categoriesPushed,
            categoriesApplied = categoriesApplied,
            budgetsPushed = budgetsPushed,
            budgetsApplied = budgetsApplied,
            settingsPushed = settingsPushed,
            settingsApplied = settingsApplied,
            legacyAdopted = adopted,
            errors = errors
        )
    }

    private fun allSyncs(
        context: Context,
        uid: String,
        recordRepo: FinancialRecordRepository,
        recurringRepo: RecurringTransactionRepository,
        categoryRepo: CategoryRepository,
        budgetRepo: CategoryBudgetRepository,
        settingsRepo: AppSettingsRepository
    ) = listOf(
        recordsSync(context, recordRepo, uid),
        recurringSync(context, recurringRepo, uid),
        categoriesSync(context, categoryRepo, uid),
        budgetsSync(context, budgetRepo, uid),
        settingsSync(context, settingsRepo, uid)
    )

    /** M4: id dokumen yang bertombstone dibaca sekali per operasi, bukan per baris. */
    private fun tombstoneFilter(context: Context, collection: String): (String) -> Boolean {
        val tombstones = SyncCursors.getTombstones(context, collection)
        return { id -> id in tombstones }
    }

    private fun userCollection(name: String, uid: String) =
        FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .collection(name)

    private fun recordsSync(context: Context, repo: FinancialRecordRepository, uid: String): CollectionSync<FinancialRecord> {
        val ref = userCollection(COLLECTION_RECORDS, uid)

        return CollectionSync(
            name = COLLECTION_RECORDS,
            collectionRef = ref,
            pendingItems = { repo.getPendingSync() },
            findLocal = { repo.findBySyncKey(it) },
            applyRemote = { repo.applyRemote(it) },
            markSynced = { items ->
                AppDatabase.getDatabase(context).withTransaction {
                    repo.markSyncedIfUnchanged(items.map { it.syncKey to it.updatedAt })
                }
            },
            toDocument = { record ->
                mapOf(
                    CollectionSync.FIELD_SYNC_KEY to record.syncKey,
                    "description" to record.description,
                    "amount" to record.amount,
                    "type" to record.type,
                    "category" to record.category,
                    "categoryId" to record.categoryId,
                    "date" to record.date,
                    "notes" to record.notes,
                    // H12: waktu server, bukan jam perangkat.
                    CollectionSync.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                    CollectionSync.FIELD_IS_DELETED to record.isDeleted
                )
            },
            fromDocument = ::mapRemoteRecord,
            isTombstoned = tombstoneFilter(context, COLLECTION_RECORDS),
            writeBatchLimit = 20
        )
    }

    private fun recurringSync(context: Context, repo: RecurringTransactionRepository, uid: String): CollectionSync<RecurringTransaction> {
        val ref = userCollection(COLLECTION_RECURRING, uid)

        return CollectionSync(
            name = COLLECTION_RECURRING,
            collectionRef = ref,
            pendingItems = { repo.getPendingSync() },
            findLocal = { repo.findBySyncKey(it) },
            applyRemote = { repo.applyRemote(it) },
            markSynced = { items ->
                AppDatabase.getDatabase(context).withTransaction {
                    repo.markSyncedIfUnchanged(items.map { it.syncKey to it.updatedAt })
                }
            },
            toDocument = { item ->
                mapOf(
                    CollectionSync.FIELD_SYNC_KEY to item.syncKey,
                    "description" to item.description,
                    "amount" to item.amount,
                    "type" to item.type,
                    "category" to item.category,
                    "dayOfMonth" to item.dayOfMonth,
                    "notes" to item.notes,
                    "lastRunDate" to item.lastRunDate,
                    "isActive" to item.isActive,
                    CollectionSync.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                    CollectionSync.FIELD_IS_DELETED to item.isDeleted
                )
            },
            fromDocument = ::mapRemoteRecurring,
            isTombstoned = tombstoneFilter(context, COLLECTION_RECURRING)
        )
    }

    private fun categoriesSync(context: Context, repo: CategoryRepository, uid: String): CollectionSync<Category> {
        val ref = userCollection(COLLECTION_CATEGORIES, uid)

        return CollectionSync(
            name = COLLECTION_CATEGORIES,
            collectionRef = ref,
            pendingItems = { repo.getPendingSync() },
            findLocal = { repo.findById(it) },
            applyRemote = { repo.applyRemote(it) },
            markSynced = { items ->
                AppDatabase.getDatabase(context).withTransaction {
                    repo.markSyncedIfUnchanged(items.map { it.syncKey to it.updatedAt })
                }
            },
            toDocument = { category ->
                mapOf(
                    CollectionSync.FIELD_SYNC_KEY to category.syncKey,
                    "name" to category.name,
                    "type" to category.type,
                    CollectionSync.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                    CollectionSync.FIELD_IS_DELETED to category.isDeleted
                )
            },
            fromDocument = { doc ->
                val updatedAt = readUpdatedAt(doc) ?: return@CollectionSync null
                Category(
                    id = doc.id,
                    name = doc.getString("name").orEmpty(),
                    type = doc.getString("type").orEmpty(),
                    isDeleted = doc.getBoolean(CollectionSync.FIELD_IS_DELETED) ?: false,
                    updatedAt = updatedAt,
                    syncKey = readSyncKey(doc),
                    syncStatus = SyncStatus.SYNCED
                )
            },
            isTombstoned = tombstoneFilter(context, COLLECTION_CATEGORIES)
        )
    }

    private fun budgetsSync(context: Context, repo: CategoryBudgetRepository, uid: String): CollectionSync<CategoryBudget> {
        val ref = userCollection(COLLECTION_CATEGORY_BUDGETS, uid)

        return CollectionSync(
            name = COLLECTION_CATEGORY_BUDGETS,
            collectionRef = ref,
            pendingItems = { repo.getPendingSync() },
            findLocal = { repo.findByCategoryId(it) },
            applyRemote = { repo.applyRemote(it) },
            markSynced = { items ->
                AppDatabase.getDatabase(context).withTransaction {
                    repo.markSyncedIfUnchanged(items.map { it.syncKey to it.updatedAt })
                }
            },
            toDocument = { budget ->
                mapOf(
                    CollectionSync.FIELD_SYNC_KEY to budget.syncKey,
                    "budgetLimit" to budget.budgetLimit,
                    CollectionSync.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                    CollectionSync.FIELD_IS_DELETED to budget.isDeleted
                )
            },
            fromDocument = { doc ->
                val updatedAt = readUpdatedAt(doc) ?: return@CollectionSync null
                CategoryBudget(
                    categoryId = doc.id,
                    budgetLimit = (doc.get("budgetLimit") as? Number)?.toLong() ?: 0L,
                    isDeleted = doc.getBoolean(CollectionSync.FIELD_IS_DELETED) ?: false,
                    updatedAt = updatedAt,
                    syncKey = readSyncKey(doc),
                    syncStatus = SyncStatus.SYNCED
                )
            },
            isTombstoned = tombstoneFilter(context, COLLECTION_CATEGORY_BUDGETS)
        )
    }

    /** Satu dokumen per key yang ada di allow-list; kunci keamanan tidak pernah ikut. */
    private fun settingsSync(context: Context, repo: AppSettingsRepository, uid: String): CollectionSync<AppSetting> {
        val ref = userCollection(COLLECTION_SETTINGS, uid)

        return CollectionSync(
            name = COLLECTION_SETTINGS,
            collectionRef = ref,
            pendingItems = { repo.getPendingSync() },
            findLocal = { repo.find(it) },
            applyRemote = { repo.applyRemote(it) },
            markSynced = { items ->
                AppDatabase.getDatabase(context).withTransaction {
                    repo.markSyncedIfUnchanged(items.map { it.syncKey to it.updatedAt })
                }
            },
            toDocument = { setting ->
                mapOf(
                    CollectionSync.FIELD_SYNC_KEY to setting.syncKey,
                    "key" to setting.key,
                    "valueText" to setting.valueText,
                    "valueLong" to setting.valueLong,
                    "valueBool" to setting.valueBool,
                    CollectionSync.FIELD_UPDATED_AT to FieldValue.serverTimestamp()
                )
            },
            fromDocument = { doc ->
                val key = doc.getString("key") ?: return@CollectionSync null
                if (!SyncableSettings.isSyncable(key)) return@CollectionSync null
                val updatedAt = readUpdatedAt(doc) ?: return@CollectionSync null
                AppSetting(
                    key = key,
                    valueText = doc.getString("valueText"),
                    valueLong = (doc.get("valueLong") as? Number)?.toLong(),
                    valueBool = doc.getBoolean("valueBool"),
                    updatedAt = updatedAt,
                    syncKey = readSyncKey(doc),
                    syncStatus = SyncStatus.SYNCED
                )
            },
            isTombstoned = tombstoneFilter(context, COLLECTION_SETTINGS)
        )
    }

    /**
     * H12: updatedAt kini ditulis serverTimestamp (Timestamp), tapi dokumen lama masih
     * berisi angka epoch ms. Keduanya harus terbaca.
     */
    private fun readUpdatedAt(doc: DocumentSnapshot): Long? =
        remoteMillis(doc.get(CollectionSync.FIELD_UPDATED_AT))

    /** H8: syncKey kosong di dokumen dianggap tidak ada; id dokumen jadi fallback. */
    private fun readSyncKey(doc: DocumentSnapshot): String =
        doc.getString(CollectionSync.FIELD_SYNC_KEY)?.takeIf { it.isNotBlank() } ?: doc.id

    private fun mapRemoteRecord(doc: DocumentSnapshot): FinancialRecord? {
        val updatedAt = readUpdatedAt(doc) ?: return null
        return FinancialRecord(
            id = 0,
            description = doc.getString("description").orEmpty(),
            amount = (doc.get("amount") as? Number)?.toLong() ?: 0L,
            type = doc.getString("type").orEmpty(),
            category = doc.getString("category").orEmpty(),
            categoryId = doc.getString("categoryId").orEmpty(),
            date = (doc.get("date") as? Number)?.toLong() ?: 0L,
            notes = doc.getString("notes").orEmpty(),
            isDeleted = doc.getBoolean(CollectionSync.FIELD_IS_DELETED) ?: false,
            updatedAt = updatedAt,
            syncKey = readSyncKey(doc),
            syncStatus = SyncStatus.SYNCED
        )
    }

    private fun mapRemoteRecurring(doc: DocumentSnapshot): RecurringTransaction? {
        val updatedAt = readUpdatedAt(doc) ?: return null
        return RecurringTransaction(
            id = 0,
            description = doc.getString("description").orEmpty(),
            amount = (doc.get("amount") as? Number)?.toLong() ?: 0L,
            type = doc.getString("type").orEmpty(),
            category = doc.getString("category").orEmpty(),
            dayOfMonth = (doc.get("dayOfMonth") as? Number)?.toInt() ?: 1,
            notes = doc.getString("notes").orEmpty(),
            isDeleted = doc.getBoolean(CollectionSync.FIELD_IS_DELETED) ?: false,
            lastRunDate = (doc.get("lastRunDate") as? Number)?.toLong(),
            isActive = doc.getBoolean("isActive") ?: true,
            updatedAt = updatedAt,
            syncKey = readSyncKey(doc),
            syncStatus = SyncStatus.SYNCED
        )
    }

    /**
     * Dokumen legacy milik transaksi berulang (H6): tanpa updatedAt/syncKey.
     * updatedAt memakai waktu tulis server dari field updatedAt (serverTimestamp;
     * SDK Firestore 26.3.0 tidak lagi menyediakan metadata updateTime) supaya edit
     * lokal yang lebih baru tetap menang; waktu adopsi hanya dipakai sebagai
     * cadangan bila dokumen belum punya updatedAt.
     */
    private fun mapLegacyRecurring(doc: DocumentSnapshot): RecurringTransaction? {
        val amount = (doc.get("amount") as? Number)?.toLong() ?: return null
        if (amount <= 0L) return null
        return RecurringTransaction(
            id = 0,
            description = doc.getString("description").orEmpty(),
            amount = amount,
            type = doc.getString("type").orEmpty(),
            category = doc.getString("category").orEmpty(),
            dayOfMonth = (doc.get("dayOfMonth") as? Number)?.toInt() ?: 1,
            notes = doc.getString("notes").orEmpty(),
            isDeleted = doc.getBoolean(CollectionSync.FIELD_IS_DELETED) ?: false,
            lastRunDate = (doc.get("lastRunDate") as? Number)?.toLong(),
            isActive = doc.getBoolean("isActive") ?: true,
            updatedAt = readUpdatedAt(doc) ?: System.currentTimeMillis(),
            syncKey = LegacyAdoption.legacySyncKey(doc.id),
            syncStatus = SyncStatus.PENDING
        )
    }

    /**
     * Membaca dokumen `settings/financial_tracker_prefs` versi lama lalu memindahkan
     * daftar kategori, anggaran, dan anggaran bulanan (M5) ke tabel Room.
     *
     * Hanya field yang diizinkan yang dibaca; kunci keamanan yang kebetulan ada di
     * dokumen itu tidak pernah disentuh. Mengembalikan referensi dokumen itu supaya
     * pemanggil menghapusnya nanti, setelah push-nya terkonfirmasi berhasil.
     *
     * L7: bila dokumen tidak ada (atau kosong dan langsung dihapus), flag impor
     * ditulis di sini supaya tidak ada pembacaan Firestore ekstra di tiap syncAll.
     */
    private suspend fun importLegacySettings(
        session: SyncSession,
        context: Context,
        db: AppDatabase,
        categoryRepo: CategoryRepository,
        budgetRepo: CategoryBudgetRepository,
        settingsRepo: AppSettingsRepository
    ): com.google.firebase.firestore.DocumentReference? {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
            ?: error("Akun Google tidak tersedia untuk impor pengaturan lama.")
        check(SyncCursors.isAccountAllowed(context, uid)) { "Buku lokal terikat ke akun Google lain." }
        val docRef = userCollection(COLLECTION_SETTINGS, uid).document(LegacySettingsImport.DOC_ID)
        val snapshot = withTimeout(CollectionSync.OP_TIMEOUT_MS) { session.dispatch { docRef.get(Source.SERVER) }.await() }
        session.dispatch { Unit }
        if (!snapshot.exists()) {
            SyncCursors.markAdopted(context, LEGACY_SETTINGS_FLAG)
            return null
        }

        val imported = LegacySettingsImport.parse(
            docData = LegacySettingsImport.onlyAllowedFields(snapshot.data.orEmpty()),
            existingCategoryIds = db.categoryDao().getAllIds().toSet(),
            now = System.currentTimeMillis()
        )

        if (imported.categories.isNotEmpty()) db.categoryDao().upsertAll(imported.categories)
        if (imported.budgets.isNotEmpty()) db.categoryBudgetDao().upsertAll(imported.budgets)

        // M5: anggaran bulanan ikut diselamatkan sebelum dokumen lawas dihapus.
        // Nilai lokal yang sudah ada tidak boleh ditimpa data lama.
        val monthlyBudget = imported.monthlyBudgetLimit
        if (monthlyBudget != null &&
            settingsRepo.find(SyncableSettings.MONTHLY_BUDGET_LIMIT) == null
        ) {
            settingsRepo.setLong(SyncableSettings.MONTHLY_BUDGET_LIMIT, monthlyBudget)
        }

        Log.i(
            TAG,
            "Impor pengaturan lama: ${imported.categories.size} kategori, " +
                "${imported.budgets.size} anggaran, ${imported.orphanBudgets.size} anggaran yatim"
        )

        // Tidak ada yang perlu dipindahkan: dokumennya tidak berisi data yang kita pakai.
        if (imported.categories.isEmpty() && imported.budgets.isEmpty() && monthlyBudget == null) {
            withTimeout(CollectionSync.OP_TIMEOUT_MS) { session.dispatch { docRef.delete() }.await() }
            SyncCursors.markAdopted(context, LEGACY_SETTINGS_FLAG)
            return null
        }
        return docRef
    }

    /**
     * Dokumen legacy (tanpa updatedAt/syncKey) diubah jadi entitas lokal.
     *
     * H6: updatedAt memakai waktu tulis server dari field updatedAt (serverTimestamp;
     * SDK Firestore 26.3.0 tidak lagi menyediakan metadata updateTime), bukan waktu
     * adopsi. Dengan begitu edit lokal yang benar-benar lebih baru tidak kalah dari
     * dokumen cloud yang tua, dan waktu adopsi hanya dipakai sebagai cadangan.
     */
    private fun mapLegacyRecord(doc: DocumentSnapshot): FinancialRecord? {
        val amount = (doc.get("amount") as? Number)?.toLong() ?: return null
        if (amount <= 0L) return null
        return FinancialRecord(
            id = 0,
            description = doc.getString("description").orEmpty(),
            amount = amount,
            type = doc.getString("type").orEmpty(),
            category = doc.getString("category").orEmpty(),
            categoryId = doc.getString("categoryId").orEmpty(),
            date = (doc.get("date") as? Number)?.toLong() ?: 0L,
            notes = doc.getString("notes").orEmpty(),
            isDeleted = doc.getBoolean(CollectionSync.FIELD_IS_DELETED) ?: false,
            updatedAt = readUpdatedAt(doc) ?: System.currentTimeMillis(),
            syncKey = LegacyAdoption.legacySyncKey(doc.id),
            syncStatus = SyncStatus.PENDING
        )
    }

    // ---- Realtime (snapshot listener) ----

    private val realtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    // Room retains PENDING across process death. The periodic worker and next
    // launch recover unsent writes. Only wake-up signals are coalesced.
    private val pushes by lazy {
        kotlinx.coroutines.channels.Channel<Triple<Context, String, SyncSession>>(
            kotlinx.coroutines.channels.Channel.CONFLATED
        ).also { queue ->
            realtimeScope.launch(Dispatchers.IO) {
                for ((app, uid, session) in queue) {
                    try {
                        pushPending(app, uid, session)
                    } catch (e: Exception) {
                        Log.w(TAG, "Pending writes retained for next sync")
                    }
                }
            }
        }
    }

    fun requestPush(context: Context) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val app = context.applicationContext
        pushes.trySend(Triple(app, uid, session(app, uid)))
    }
    private val registrations = CopyOnWriteArrayList<com.google.firebase.firestore.ListenerRegistration>()
    private val realtimeOn = AtomicBoolean(false)
    private val listenerGeneration = java.util.concurrent.atomic.AtomicLong()

    /**
     * Menyalakan listener realtime untuk semua koleksi.
     * Aman dipanggil berulang; hanya listener pertama yang benar-benar menempel.
     *
     * K5: pemeriksaan ganti akun dijalankan lebih dulu (di background), supaya
     * listener tidak pernah menempel pada data milik uid yang salah.
     * L6: pekerjaan sinkronisasi periodik juga dinyalakan dari sini, bukan dari Activity.
     */
    fun startRealtime(context: Context) {
        if (!SyncCursors.isSyncEnabled(context) || com.example.util.RestoreSyncMarker.isPending(context)) return
        val listenerUid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        if (!SyncCursors.isAccountAllowed(context, listenerUid)) return
        val generation = listenerGeneration.get()
        if (!realtimeOn.compareAndSet(false, true)) return

        val appContext = context.applicationContext
        realtimeScope.launch(Dispatchers.IO) {
            val switched = runCatching { handleAccountChangeIfNeeded(appContext) }
                .onFailure { Log.w(TAG, "Pemeriksaan ganti akun gagal: ${it.message}") }
                .getOrDefault(false)
            if (switched) Log.i(TAG, "Ganti akun terdeteksi: data lokal lama dibersihkan.")
            if (generation != listenerGeneration.get()) return@launch
            if (FirebaseAuth.getInstance().currentUser?.uid != listenerUid || switched) {
                realtimeOn.set(false)
                return@launch
            }
            synchronized(registrations) {
                if (generation != listenerGeneration.get() || !realtimeOn.get()) return@launch
                attachRealtimeListeners(appContext, listenerUid, generation)
                enqueuePeriodicSync(appContext)
            }
        }
    }

    private fun attachRealtimeListeners(appContext: Context, listenerUid: String, generation: Long) {
        val db = AppDatabase.getDatabase(appContext)
        val prefs = trackerPrefs(appContext)
        val syncs = allSyncs(
            appContext,
            listenerUid,
            FinancialRecordRepository(db.financialRecordDao()),
            RecurringTransactionRepository(db.recurringTransactionDao()),
            CategoryRepository(db.categoryDao(), prefs),
            CategoryBudgetRepository(db.categoryBudgetDao()),
            AppSettingsRepository(db.appSettingDao())
        )

        syncs.forEach { sync ->
            // Firestore delivers callbacks in order. Queue the work in the same
            // order even if a previous snapshot is still being applied.
            val serial = Mutex()
            val registration = sync.collection().addSnapshotListener { snapshot, error ->
                if (FirebaseAuth.getInstance().currentUser?.uid != listenerUid) return@addSnapshotListener
                if (error != null) {
                    Log.w(TAG, "Realtime ${sync.name} bermasalah: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                realtimeScope.launch {
                    serial.withLock {
                        withContext(Dispatchers.IO) {
                            if (generation != listenerGeneration.get() || !realtimeOn.get() || !SyncCursors.isSyncEnabled(appContext) ||
                                FirebaseAuth.getInstance().currentUser?.uid != listenerUid ||
                                !SyncCursors.isAccountAllowed(appContext, listenerUid)) return@withContext
                            runCatching {
                                // First snapshot contains all documents as ADDED.
                                val (removed, changed) = snapshot.documentChanges.partition {
                                    it.type == com.google.firebase.firestore.DocumentChange.Type.REMOVED
                                }
                                if (removed.isNotEmpty()) SyncCursors.addTombstones(
                                    appContext, sync.name, removed.map { it.document.id }
                                )
                                // A long-lived listener must see tombstones added after it was attached.
                                val deleted = SyncCursors.getTombstones(appContext, sync.name)
                                changed.filterNot { it.document.id in deleted }.chunked(100).forEach { batch ->
                                    if (FirebaseAuth.getInstance().currentUser?.uid != listenerUid ||
                                        !realtimeOn.get() || generation != listenerGeneration.get()) return@withContext
                                    sync.applyRemoteDocuments(db, batch.map { it.document })
                                }
                            }.onFailure { Log.w(TAG, "Realtime apply failed for ${sync.name}") }
                        }
                    }
                }
            }
            if (registration != null) registrations.add(registration)
        }
    }

    private fun enqueuePeriodicSync(context: Context) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(60, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_SYNC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /** Melepas semua listener (dipakai saat logout). */
    fun stopRealtime() = synchronized(registrations) {
        synchronized(dispatchLock) { listenerGeneration.incrementAndGet() }
        registrations.forEach { runCatching { it.remove() } }
        registrations.clear()
        realtimeOn.set(false)
    }
}
