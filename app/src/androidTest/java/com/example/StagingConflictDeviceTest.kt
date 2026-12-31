package com.example

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.AppDatabase
import com.example.data.FinancialRecordRepository
import com.example.data.SyncStatus
import com.example.data.sync.SyncCursors
import com.example.data.sync.SyncManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test

class StagingConflictDeviceTest {
    @Test fun pendingEditThenNewerServerEdit() = runBlocking<Unit> {
        val account = InstrumentationRegistry.getArguments().getString("catbitQaAccount")
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(!account.isNullOrBlank() && app.packageName == "com.aistudio.pencatatkeuangan.nnomny.staging")
        val user = checkNotNull(FirebaseAuth.getInstance().currentUser)
        check(user.email?.substringBefore('@').equals(account, ignoreCase = true))
        check(SyncCursors.isSyncEnabled(app) && SyncCursors.isAccountAllowed(app, user.uid))

        val db = AppDatabase.getDatabase(app)
        val dao = db.financialRecordDao()
        val repo = FinancialRecordRepository.create(db)
        val marker = "QA G11 Antrean 17893"
        val original = dao.reportRows(0, Long.MAX_VALUE).single { it.description == marker }
        check(original.amount == 18794L && original.syncStatus == SyncStatus.SYNCED)
        val doc = FirebaseFirestore.getInstance().collection("users").document(user.uid)
            .collection(SyncManager.COLLECTION_RECORDS).document(original.syncKey)
        suspend fun serverAmount() = withTimeout(30_000) {
            val record = doc.get(Source.SERVER).await()
            check(record.getString("description") == marker && record.getString("syncKey") == original.syncKey)
            record.getLong("amount")
        }
        suspend fun serverEdit(amount: Long) = withTimeout(30_000) {
            doc.update("amount", amount, "updatedAt", FieldValue.serverTimestamp()).await()
        }
        suspend fun sync() {
            check(!SyncManager.syncAll(app).isFailure) { "Sinkronisasi staging gagal" }
        }

        SyncManager.stopRealtime()
        check(serverAmount() == original.amount)
        try {
            repo.update(original.copy(amount = 18011))
            serverEdit(18022)
            check(serverAmount() == 18022L)
            val pending = checkNotNull(repo.findBySyncKey(original.syncKey))
            check(pending.amount == 18011L && pending.syncStatus == SyncStatus.PENDING)
            sync()
            check(repo.findBySyncKey(original.syncKey)?.amount == 18011L && serverAmount() == 18011L)
            Log.i("CatbitConflict", "PASS pending local edit survives competing server edit")

            serverEdit(18033)
            sync()
            val pulled = checkNotNull(repo.findBySyncKey(original.syncKey))
            check(pulled.amount == 18033L && pulled.syncStatus == SyncStatus.SYNCED)
            Log.i("CatbitConflict", "PASS synced local row accepts newer server edit")
        } finally {
            val current = checkNotNull(repo.findBySyncKey(original.syncKey))
            repo.update(current.copy(amount = original.amount))
            sync()
            check(serverAmount() == original.amount)
            Log.i("CatbitConflict", "Synthetic transaction restored to baseline amount")
        }
    }
}
