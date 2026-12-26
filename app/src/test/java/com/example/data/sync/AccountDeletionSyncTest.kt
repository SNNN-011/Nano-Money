package com.example.data.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccountDeletionSyncTest {
    @Test
    fun sync_cannot_be_enabled_while_account_deletion_is_running() = runBlocking {
        withTimeout(5_000) {
            val context = RuntimeEnvironment.getApplication()
            SyncCursors.setSyncEnabled(context, true)
            val deleting = CompletableDeferred<Unit>()
            val finishDeletion = CompletableDeferred<Unit>()
            val deletion = async {
                SyncManager.withAccountDeletionLock(context) {
                    deleting.complete(Unit)
                    finishDeletion.await()
                }
            }

            try {
                deleting.await()
                SyncManager.enableSync(context)
                assertFalse(SyncCursors.isSyncEnabled(context))
            } finally {
                finishDeletion.complete(Unit)
            }
            deletion.await()
        }
    }
}
