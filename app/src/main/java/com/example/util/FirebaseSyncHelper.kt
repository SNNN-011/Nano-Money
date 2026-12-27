package com.example.util

import android.content.Context
import android.util.Log
import com.example.data.FinancialRecord
import com.example.data.sync.CollectionSync
import com.example.data.sync.SyncCursors
import com.example.data.sync.SyncManager
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume

/**
 * Gerbang autentikasi Google + pintu masuk tunggal ke sinkronisasi.
 *
 * Logika sinkronisasi (aturan konflik, batch, kursor, adopsi data lama) kini ada di
 * [SyncManager]; kelas ini hanya mengurus sesi login dan operasi Sampah yang perlu
 * menyentuh Firestore langsung.
 */
object FirebaseSyncHelper {

    internal fun authIfConfigured(context: Context): FirebaseAuth? = FirebaseApp.getApps(context)
        .firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
        ?.let { FirebaseAuth.getInstance(it) }

    fun isUserSignedIn(): Boolean {
        return FirebaseAuth.getInstance().currentUser != null
    }

    fun getCurrentUserEmail(): String? {
        return FirebaseAuth.getInstance().currentUser?.email
    }

    fun getCurrentUid(): String? {
        return FirebaseAuth.getInstance().currentUser?.uid
    }

    suspend fun signInWithGoogleInFirebase(context: Context, account: GoogleSignInAccount): Result<String> {
        val auth = authIfConfigured(context)
            ?: return Result.failure(IllegalStateException("Login Google belum dikonfigurasi."))
        return suspendCancellableCoroutine { continuation ->
            val idToken = account.idToken
            if (idToken == null) {
                continuation.resume(Result.failure(Exception("Google ID Token tidak ditemukan.")))
                return@suspendCancellableCoroutine
            }

            val credential = GoogleAuthProvider.getCredential(idToken, null)
            auth.signInWithCredential(credential)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        // Toggle sinkronisasi default MATI: realtime hanya menempel
                        // kalau pengguna pernah menyalakannya secara eksplisit.
                        if (SyncCursors.isSyncEnabled(context)) {
                            SyncManager.startRealtime(context)
                        }
                        val email = task.result?.user?.email ?: ""
                        continuation.resume(Result.success(email))
                    } else {
                        val errorMsg = task.exception?.localizedMessage ?: "Tidak dapat login ke Firebase."
                        continuation.resume(Result.failure(Exception(errorMsg)))
                    }
                }
        }
    }

    fun signOut() {
        SyncManager.stopRealtime()
        FirebaseAuth.getInstance().signOut()
    }

    /** Dipanggil setelah setiap tulis lokal: dorong antrean PENDING ke Firestore. */
    fun requestPush(context: Context) {
        // A queued upload is best effort. A successful Room write remains successful.
        runCatching {
            if (authIfConfigured(context)?.currentUser != null) SyncManager.requestPush(context)
        }.onFailure { SecureLog.w("Sync", "Perubahan lokal menunggu sinkronisasi berikutnya.") }
    }

    /** Retry durable local purge markers; rows are cleared only after Firestore confirms. */
    suspend fun purgeRecordsFromFirestore(context: Context) = SyncManager.purgePendingRecords(context)

    /**
     * Sinkron penuh: transaksi, transaksi berulang, kategori, anggaran, dan pengaturan
     * lewat engine. Kunci keamanan (PIN, biometrik) tidak pernah ikut karena SyncManager
     * hanya memakai allow-list SyncableSettings.
     */
    suspend fun syncFinancialRecordsWithFirestore(context: Context): Result<String> {
        val report = SyncManager.syncAll(context)

        return if (report.isFailure) {
            Result.failure(Exception(report.errors.joinToString("; ")))
        } else {
            val totalApplied =
                report.recordsApplied + report.recurringApplied + report.categoriesApplied +
                    report.budgetsApplied + report.settingsApplied
            val totalPushed =
                report.recordsPushed + report.recurringPushed + report.categoriesPushed +
                    report.budgetsPushed + report.settingsPushed
            Result.success(
                "Penyelarasan berhasil! $totalPushed data terkirim, $totalApplied pembaruan diterima" +
                    (if (report.legacyAdopted > 0) ", ${report.legacyAdopted} data lama dipulihkan" else "") +
                    "."
            )
        }
    }
}
