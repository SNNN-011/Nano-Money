package com.example.data.sync

import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Serialize only the permission check and SDK dispatch, never the network wait. */
internal class SyncSession(private val lock: Any, private val allowed: () -> Boolean) {
    fun isActive(): Boolean = synchronized(lock) { allowed() }

    fun <T> dispatch(start: () -> T): T = synchronized(lock) {
        check(allowed()) { "Sesi sinkronisasi berakhir. Perubahan lokal tetap tersimpan." }
        start()
    }
}

internal suspend fun <T> sendPendingBatches(
    items: List<T>, limit: Int, session: SyncSession,
    prepare: (List<T>) -> (() -> com.google.android.gms.tasks.Task<Void>),
    acknowledge: suspend (List<T>) -> Unit
): Int {
    var count = 0
    for (chunk in items.chunked(limit)) {
        val start = prepare(chunk)
        kotlinx.coroutines.withTimeout(CollectionSync.OP_TIMEOUT_MS) {
            session.dispatch(start).await()
        }
        acknowledge(chunk)
        count += chunk.size
    }
    return count
}

internal fun remoteMillis(value: Any?): Long? = when (value) {
    is Timestamp -> value.toDate().time
    is Long -> value
    is Int -> value.toLong()
    else -> null
}?.takeIf { it in 1L..253402300799999L }

internal inline fun <T> decodeDocument(read: () -> T?): T? = try {
    read()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: RuntimeException) {
    // A field with the wrong Firestore type must not discard its valid neighbours.
    null
}
