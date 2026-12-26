package com.example.util

import android.content.Context
import com.example.data.sync.CollectionSync
import com.example.data.sync.SyncCursors
import com.example.data.sync.SyncManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException

/** Permanently removes this app's Firebase account and its app-owned Firestore data. */
object AppAccountDeletion {
    private val collections = listOf(
        SyncManager.COLLECTION_RECORDS,
        SyncManager.COLLECTION_RECURRING,
        SyncManager.COLLECTION_CATEGORIES,
        SyncManager.COLLECTION_CATEGORY_BUDGETS,
        SyncManager.COLLECTION_SETTINGS,
        SyncManager.COLLECTION_RECORD_PURGES
    )

    /** freshGoogleIdToken must come from a new Google sign-in, not Firebase's ID token. */
    suspend fun deleteAccount(context: Context, freshGoogleIdToken: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val auth = FirebaseAuth.getInstance()
            val user = auth.currentUser
                ?: return@withContext Result.failure(IllegalStateException("Belum terhubung akun Google."))
            val uid = user.uid
            if (freshGoogleIdToken.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Token Google baru tidak tersedia."))
            }

            try {
                withTimeout(CollectionSync.OP_TIMEOUT_MS) {
                    user.reauthenticate(GoogleAuthProvider.getCredential(freshGoogleIdToken, null)).await()
                }
                check(auth.currentUser?.uid == uid) { "Akun berubah saat verifikasi; penghapusan dibatalkan." }

                SyncManager.withAccountDeletionLock(context) {
                    check(auth.currentUser?.uid == uid) { "Akun berubah; penghapusan dibatalkan." }
                    if (com.example.BuildConfig.FLAVOR == "production") {
                        val prefs = SecurePrefsHelper.getEncryptedPrefs(context.applicationContext, "ai_cloud_consent_prefs")
                        check(com.example.data.remote.ConsentClient.eraseAccount(uid, prefs)) {
                            "Penghapusan bukti AI belum dikonfirmasi. Coba lagi saat online atau gunakan halaman hapus akun."
                        }
                        check(auth.currentUser?.uid == uid) { "Akun berubah. Penghapusan dibatalkan." }
                    }
                    val db = FirebaseFirestore.getInstance()
                    for (name in collections) {
                        val collection = db.collection("users").document(uid).collection(name)
                        val documents = withTimeout(CollectionSync.OP_TIMEOUT_MS) { collection.get(Source.SERVER).await() }.documents
                        documents.chunked(CollectionSync.BATCH_LIMIT).forEach { chunk ->
                            check(auth.currentUser?.uid == uid) { "Akun berubah; penghapusan dibatalkan." }
                            val batch = db.batch()
                            chunk.forEach { batch.delete(it.reference) }
                            withTimeout(CollectionSync.OP_TIMEOUT_MS) { batch.commit().await() }
                        }
                    }
                    check(auth.currentUser?.uid == uid) { "Akun berubah; penghapusan Firebase Auth dibatalkan." }
                    withTimeout(CollectionSync.OP_TIMEOUT_MS) {
                        db.collection("users").document(uid).delete().await()
                    }
                    check(auth.currentUser?.uid == uid) { "Akun berubah; penghapusan Firebase Auth dibatalkan." }
                    user.delete().await()
                    // Akun sudah tidak ada: ikatan buku lokal (uid+kursor) wajib
                    // dilepas, kalau tidak login ulang (termasuk email yang sama
                    // dengan uid Firebase baru) akan selalu ditolak "terikat ke
                    // akun Google lain" saat menyalakan sinkronisasi lagi.
                    SyncCursors.resetForAccountChange(context)
                }
                Result.success(Unit)
            } catch (_: TimeoutCancellationException) {
                Result.failure(IllegalStateException("Koneksi terputus. Penghapusan akun belum selesai. Coba lagi."))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
}
