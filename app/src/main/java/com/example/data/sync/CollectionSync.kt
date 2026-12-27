package com.example.data.sync

import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.google.firebase.firestore.Source
import com.example.data.SyncEntity
import com.example.data.SyncStatus
import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.WriteBatch
import java.util.Date
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * Engine sinkronisasi untuk satu koleksi Firestore.
 *
 * Kontrak:
 * - push() hanya mengirim baris berstatus PENDING (yang tombstone-nya tidak aktif),
 *   maksimal [BATCH_LIMIT] per batch, dan menandai SYNCED secara bersyarat: hanya
 *   baris yang updatedAt-nya belum berubah sejak dibaca (lihat H1).
 * - pull() hanya mengambil dokumen dengan updatedAt > cursor, lalu menerapkannya
 *   memakai [ConflictResolver]. updatedAt dari remote tidak pernah ditimpa.
 * - Baris lokal PENDING tidak pernah ditimpa remote: edit lokal yang belum terkirim
 *   harus menang, sekaligus mencegah loop dengan dokumen echo serverTimestamp.
 * - Kegagalan dilempar sebagai exception; baris lokal tetap PENDING agar dicoba lagi.
 */
class CollectionSync<T : SyncEntity>(
    val name: String,
    private val collectionRef: CollectionReference,
    private val pendingItems: suspend () -> List<T>,
    private val findLocal: suspend (String) -> T?,
    private val applyRemote: suspend (T) -> Unit,
    private val markSynced: suspend (List<T>) -> Unit,
    private val toDocument: (T) -> Map<String, Any?>,
    private val fromDocument: (DocumentSnapshot) -> T?,
    private val isTombstoned: (String) -> Boolean = { false },
    private val writeBatchLimit: Int = BATCH_LIMIT
) {

    data class PushResult(val pushed: Int)
    data class PullResult(val applied: Int, val newestUpdatedAt: Long)

    internal suspend fun push(session: SyncSession): PushResult {
        session.dispatch { Unit }
        val items = pendingItems().filterNot { isTombstoned(it.syncKey) }
        if (items.isEmpty()) return PushResult(0)

        return PushResult(sendPendingBatches(items, writeBatchLimit, session, { chunk ->
            val batch: WriteBatch = FirebaseFirestore.getInstance().batch()
            chunk.forEach { item ->
                batch.set(collectionRef.document(item.syncKey), toDocument(item))
            }
            batch::commit
        }, markSynced))
    }

    internal suspend fun pull(lastSync: Long, db: RoomDatabase, session: SyncSession): PullResult {
        // updatedAt ditulis sebagai serverTimestamp (Timestamp), jadi batas query juga
        // harus Timestamp; Long lama tetap terbaca lewat fromDocument masing-masing.
        val snapshot = withTimeout(OP_TIMEOUT_MS) {
            // A Timestamp lower bound excludes numeric timestamps on first import.
            val query = if (lastSync == 0L) collectionRef.orderBy(FIELD_UPDATED_AT)
                else collectionRef.whereGreaterThan(FIELD_UPDATED_AT, Timestamp(Date(lastSync)))
                    .orderBy(FIELD_UPDATED_AT)
            session.dispatch { query.get(Source.SERVER) }
                .await()
        }

        var applied = 0
        var newest = lastSync
        // Keep network waits outside Room. Commit bounded units so local writers
        // can run between batches. A failed pull leaves the old cursor for replay.
        for (batch in snapshot.documents.chunked(100)) {
            session.dispatch { Unit }
            val remote = batch.mapNotNull { doc ->
                val item = decode(doc) ?: return@mapNotNull null
                // Device clocks in legacy documents cannot advance a server cursor.
                if (doc.get(FIELD_UPDATED_AT) is Timestamp) newest = maxOf(newest, item.updatedAt)
                item
            }
            if (remote.isEmpty()) continue
            applied += mergeRemoteBatch(db, remote, findLocal, applyRemote)
        }
        return PullResult(applied, newest)
    }

    private fun decode(doc: DocumentSnapshot): T? =
        if (doc.metadata.hasPendingWrites() || isTombstoned(doc.id)) null
        else decodeDocument { fromDocument(doc) }

    suspend fun applyRemoteDocuments(db: RoomDatabase, documents: List<DocumentSnapshot>): Int =
        mergeRemoteBatch(db, documents.mapNotNull(::decode), findLocal, applyRemote)

    fun collection(): CollectionReference = collectionRef

    companion object {
        const val BATCH_LIMIT = 500
        const val FIELD_UPDATED_AT = "updatedAt"
        const val FIELD_IS_DELETED = "isDeleted"
        const val FIELD_SYNC_KEY = "syncKey"

        /** Batas tunggu satu operasi jaringan, supaya sync tidak menggantung selamanya. */
        const val OP_TIMEOUT_MS = 30_000L
    }
}

/** The revision check and write must share a transaction, even during manual sync. */
internal suspend fun <T : SyncEntity> mergeRemoteBatch(
    db: RoomDatabase,
    items: List<T>,
    findLocal: suspend (String) -> T?,
    applyRemote: suspend (T) -> Unit
): Int = db.withTransaction {
    var applied = 0
    for (remote in items) {
        val local = findLocal(remote.syncKey)
        if (local != null && local.syncStatus != SyncStatus.SYNCED) continue
        if (ConflictResolver.shouldApplyRemote(local?.updatedAt, remote.updatedAt)) {
            applyRemote(remote)
            applied++
        }
    }
    applied
}
