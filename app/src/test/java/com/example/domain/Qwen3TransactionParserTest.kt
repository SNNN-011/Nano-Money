package com.example.domain

import com.example.data.local.LlmEngine
import com.example.data.remote.ExtractionResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Test parser Qwen3 dengan engine fake (tanpa model/native). org.json butuh
 * Robolectric karena stub android.jar tidak mengimplementasikannya di JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Qwen3TransactionParserTest {

    private class FakeEngine(var response: String?) : LlmEngine {
        var lastPrompt: String? = null
        var lastMaxNewTokens: Int? = null
        override suspend fun generate(prompt: String, maxNewTokens: Int): String? {
            lastPrompt = prompt
            lastMaxNewTokens = maxNewTokens
            return response
        }
    }

    private val income = listOf("Gaji", "Bonus")
    private val expense = listOf("Makanan & Minuman", "Transportasi", "Tagihan & Utilitas")

    private fun parser(engine: FakeEngine) = Qwen3TransactionParser(engine)

    @Test
    fun `multi transaksi jadi list dua elemen`() = runTest {
        val engine = FakeEngine(
            """[{"description":"Makan Siang","amount":25000,"type":"expense","category":"Makanan & Minuman","date":1795064400000,"notes":"Makan siang warteg","emoji":"🍔"},
                {"description":"Ojek","amount":18000,"type":"expense","category":"Transportasi","date":1795064400000,"notes":"Ojek online","emoji":"🛵"}]"""
        )
        val result = parser(engine).parse("tadi makan siang di warteg 25rb, ojek 18 ribu", null, income, expense)
        assertTrue(result is RequestResult.Success)
        val items = (result as RequestResult.Success).data
        assertEquals(2, items.size)
        assertEquals(25000L, items[0].amount)
        assertEquals("PENGELUARAN", items[0].type)
        assertEquals("Makanan & Minuman", items[0].category)
        assertEquals(18000L, items[1].amount)
        assertEquals("Transportasi", items[1].category)
    }

    @Test
    fun `income dipetakan ke PEMASUKAN`() = runTest {
        val engine = FakeEngine(
            """[{"description":"Gaji","amount":5000000,"type":"income","category":"Gaji","date":1794978000000,"notes":"Gaji bulanan","emoji":"💵"}]"""
        )
        val result = parser(engine).parse("kemarin gajian 5 juta", null, income, expense)
        val items = (result as RequestResult.Success).data
        assertEquals("PEMASUKAN", items[0].type)
        assertEquals(5000000L, items[0].amount)
    }

    @Test
    fun `bukan_transaksi berdiri sendiri`() = runTest {
        val engine = FakeEngine("""[{"error":"bukan_transaksi"}]""")
        val result = parser(engine).parse("halo bot apa kabar", null, income, expense)
        val items = (result as RequestResult.Success).data
        assertEquals(1, items.size)
        assertEquals("bukan_transaksi", items[0].error)
    }

    @Test
    fun `klarifikasi membawa pertanyaan`() = runTest {
        val engine = FakeEngine("""[{"error":"klarifikasi","pertanyaan":"Berapa nominalnya?"}]""")
        val result = parser(engine).parse("beli sesuatu", null, income, expense)
        val items = (result as RequestResult.Success).data
        assertEquals("klarifikasi", items[0].error)
        assertEquals("Berapa nominalnya?", items[0].pertanyaan)
    }

    @Test
    fun `array dibungkus prose tetap terbaca`() = runTest {
        val engine = FakeEngine(
            "Berikut hasilnya:\n```json\n[{\"description\":\"Kopi\",\"amount\":20000,\"type\":\"expense\",\"category\":\"Makanan & Minuman\",\"date\":1795064400000,\"notes\":\"Kopi pagi\",\"emoji\":\"☕\"}]\n```"
        )
        val result = parser(engine).parse("kopi 20rb", null, income, expense)
        assertTrue(result is RequestResult.Success)
        assertEquals(20000L, (result as RequestResult.Success).data[0].amount)
    }

    @Test
    fun `amount nol ditolak`() = runTest {
        val engine = FakeEngine("""[{"description":"X","amount":0,"type":"expense","category":"Lainnya","date":1795064400000,"notes":"","emoji":"📦"}]""")
        val result = parser(engine).parse("x", null, income, expense)
        assertTrue(result is RequestResult.Error)
    }

    @Test
    fun `json rusak jadi error bukan crash`() = runTest {
        val engine = FakeEngine("maaf saya tidak mengerti")
        val result = parser(engine).parse("x", null, income, expense)
        assertTrue(result is RequestResult.Error)
    }

    @Test
    fun `engine null jadi error tersedia`() = runTest {
        val engine = FakeEngine(null)
        val result = parser(engine).parse("x", null, income, expense)
        assertTrue(result is RequestResult.Error)
        assertTrue((result as RequestResult.Error).message.contains("tidak tersedia"))
    }

    @Test
    fun `tanggal ngawur diganti sekarang`() = runTest {
        val engine = FakeEngine(
            """[{"description":"Kopi","amount":20000,"type":"expense","category":"Makanan & Minuman","date":0,"notes":"Kopi","emoji":"☕"}]"""
        )
        val before = System.currentTimeMillis()
        val result = parser(engine).parse("kopi 20rb", null, income, expense)
        val date = (result as RequestResult.Success).data[0].date!!
        assertTrue(date >= before)
    }

    @Test
    fun `prompt memuat daftar kategori tanpa emoji dan prefix training`() = runTest {
        val engine = FakeEngine("""[{"error":"bukan_transaksi"}]""")
        parser(engine).parse("halo", null, listOf("💵 Gaji"), listOf("🍔 Makanan & Minuman"))
        val prompt = engine.lastPrompt!!
        assertTrue(prompt.contains("Daftar income: [Gaji]"))
        assertTrue(prompt.contains("Daftar expense: [Makanan & Minuman]"))
        assertTrue(prompt.startsWith("<|im_start|>system\nKamu adalah parser transaksi keuangan Nano Money."))
        assertTrue(prompt.endsWith("<|im_start|>assistant\n\n"))
    }

    @Test
    fun `konteks klarifikasi ikut terkirim`() = runTest {
        val engine = FakeEngine("""[{"error":"bukan_transaksi"}]""")
        parser(engine).parse("20rb", "beli kopi", income, expense)
        assertTrue(engine.lastPrompt!!.contains("Konteks sebelumnya:\nbeli kopi\n\nInput baru:\n20rb"))
    }


    @Test
    fun `compact v4 multi transaksi terbaca`() = runTest {
        val engine = FakeEngine(
            """[{"d":"Makan Siang","a":25000,"t":"e","c":"Makanan & Minuman","dt":1795064400000,"n":"Makan siang warteg","e":"🍔"},{"d":"Ojek","a":18000,"t":"e","c":"Transportasi","dt":1795064400000,"n":"Ojek online","e":"🛵"}]"""
        )
        val result = parser(engine).parse("tadi makan siang di warteg 25rb, ojek 18 ribu", null, income, expense)
        assertTrue(result is RequestResult.Success)
        val items = (result as RequestResult.Success).data
        assertEquals(2, items.size)
        assertEquals(25000L, items[0].amount)
        assertEquals("PENGELUARAN", items[0].type)
        assertEquals("Makanan & Minuman", items[0].category)
        assertEquals(18000L, items[1].amount)
        assertEquals("Transportasi", items[1].category)
    }

    @Test
    fun `compact v4 income i dipetakan ke PEMASUKAN`() = runTest {
        val engine = FakeEngine(
            """[{"d":"Gaji","a":5000000,"t":"i","c":"Gaji","dt":1794978000000,"n":"Gaji bulanan","e":"💵"}]"""
        )
        val result = parser(engine).parse("kemarin gajian 5 juta", null, income, expense)
        val items = (result as RequestResult.Success).data
        assertEquals("PEMASUKAN", items[0].type)
        assertEquals(5000000L, items[0].amount)
    }

    @Test
    fun `compact v4 err bukan_transaksi berdiri sendiri`() = runTest {
        val engine = FakeEngine("""[{"err":"bukan_transaksi"}]""")
        val result = parser(engine).parse("halo bot apa kabar", null, income, expense)
        val items = (result as RequestResult.Success).data
        assertEquals(1, items.size)
        assertEquals("bukan_transaksi", items[0].error)
    }

    @Test
    fun `compact v4 klarifikasi q membawa pertanyaan`() = runTest {
        val engine = FakeEngine("""[{"err":"klarifikasi","q":"Berapa nominalnya?"}]""")
        val result = parser(engine).parse("beli sesuatu", null, income, expense)
        val items = (result as RequestResult.Success).data
        assertEquals("klarifikasi", items[0].error)
        assertEquals("Berapa nominalnya?", items[0].pertanyaan)
    }

    @Test
    fun `v6 empat field tanggal hari ini catatan teks user`() = runTest {
        val engine = FakeEngine("""[{"a":6000,"t":"e","c":"Makanan & Minuman","d":"Es Krim"}]""")
        val result = parser(engine).parse("tadi beli es krim 6k", null, income, expense)
        val items = (result as RequestResult.Success).data
        assertEquals(1, items.size)
        assertEquals(6000L, items[0].amount)
        assertEquals("PENGELUARAN", items[0].type)
        assertEquals("Makanan & Minuman", items[0].category)
        assertEquals("Es Krim", items[0].description)
        assertEquals("tadi beli es krim 6k", items[0].notes)
        val wib = java.time.ZoneId.of("Asia/Jakarta")
        val todayNoon = java.time.Instant.now().atZone(wib).toLocalDate()
            .atTime(12, 0).atZone(wib).toInstant().toEpochMilli()
        assertEquals(todayNoon, items[0].date)
    }

    @Test
    fun `v6 nominal regex menimpa angka model yang salah`() = runTest {
        val engine = FakeEngine("""[{"a":2000,"t":"e","c":"Tagihan & Utilitas","d":"Sewa Kos"}]""")
        val result = parser(engine).parse("sewa kos 2 juta", null, income, expense)
        assertEquals(2000000L, (result as RequestResult.Success).data[0].amount)
    }

    @Test
    fun `v6 multi nominal regex cocok jumlah transaksi`() = runTest {
        val engine = FakeEngine(
            """[{"a":15000,"t":"e","c":"Makanan & Minuman","d":"Warteg"},{"a":18000,"t":"e","c":"Transportasi","d":"Ojek"}]"""
        )
        val result = parser(engine).parse("warteg 15rb ojek 18rb", null, income, expense)
        val items = (result as RequestResult.Success).data
        assertEquals(15000L, items[0].amount)
        assertEquals(18000L, items[1].amount)
    }

    /**
     * Syarat warm-up berguna: blok prompt sistem harus identik dengan yang
     * dipakai pesan asli, supaya cache KV native bisa dipakai ulang. Kalau
     * blok system berbeda, warm-up cuma memindahkan load model, bukan prefill.
     */
    @Test
    fun `warm up memakai prompt sistem yang sama dengan parse`() = runTest {
        val engine = FakeEngine(null)
        val p = parser(engine)

        p.warmUp(income, expense)
        val warmPrompt = engine.lastPrompt!!
        assertEquals(1, engine.lastMaxNewTokens)

        engine.response = """[{"a":5000,"t":"e","c":"Makanan & Minuman","d":"Es Krim"}]"""
        p.parse("es krim 5k", null, income, expense)
        val parsePrompt = engine.lastPrompt!!

        // Prefix bersama harus mencakup seluruh blok system + pembuka giliran user.
        val systemEnd = parsePrompt.indexOf("<|im_start|>user")
        assertTrue(systemEnd > 0)
        assertEquals(parsePrompt.substring(0, systemEnd), warmPrompt.substring(0, systemEnd))
    }
}
