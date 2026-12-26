package com.example.data.local

import org.junit.Assert.*
import org.junit.Test

class IndoBertIntentTest {
    private val intent = LocalTransactionIntent

    @Test fun reportsAndQuestionsDoNotStartClarification() {
        for (text in listOf("saldo setelah belanja 500k", "berapa total makan hari ini",
                "sisa saldo 120rb", "beli kopi 10rb?", "cek pengeluaran hari ini")) {
            assertTrue(text, intent.ignore(text))
            assertFalse(intent.needsAmount(text))
        }
        assertFalse(intent.needsAmount("halo"))
        assertFalse(intent.ignore("isi saldo gopay 50rb"))
    }

    @Test fun onlyAmountRepliesContinueAnIntent() {
        assertTrue(intent.needsAmount("beli kopi"))
        assertEquals("beli kopi 18 ribu", intent.resolve("18 ribu", "beli kopi"))
        assertEquals("beli kopi 18rb", intent.resolve("harganya 18rb", "beli kopi"))
        assertEquals("beli kopi", intent.resolve("beli kopi", "berapa total makan hari ini"))
        assertEquals("18rb", intent.resolve("18rb", "berapa total makan hari ini"))
        assertEquals("jual buku 20rb", intent.resolve("jual buku 20rb", "beli kopi"))
    }
}
