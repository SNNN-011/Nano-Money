package com.example

import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.local.IndoBertEngine
import com.example.data.local.ModelDownloadManager
import com.example.domain.RequestResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Exercises the Android native runtime without login, network or writes to the ledger. */
class IndoBertDeviceTest {
    @Test fun localTransactions() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = IndoBertEngine(context, ModelDownloadManager(context))
        try {
            val result = engine.parse("beli bakso 15k; gajian 5jt", null)
            check(result is RequestResult.Success)
            assertEquals(listOf(15000L, 5000000L), result.data.map { it.amount })
            assertEquals(listOf("bakso", "gajian"), result.data.map { it.description })
            assertEquals(listOf("PENGELUARAN", "PEMASUKAN"), result.data.map { it.type })
            val reply = engine.parse("18 ribu", "beli kopi")
            check(reply is RequestResult.Success)
            assertEquals(18000L, reply.data.single().amount)
        } finally {
            engine.close()
        }
    }
}
