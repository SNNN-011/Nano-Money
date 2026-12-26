package com.example.data.local

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class IndoBertTest {
    private val assets = File("src/main/assets/indobert")
    private val codec = IndoBertCodec(File(assets, "tokenizer.json").readText())

    @Test fun singleAmount() {
        assertEquals(17500L, Rupiah.parse("roti Rp17.500")?.amount)
        assertEquals(4200000L, Rupiah.parse("gaji 4,2jt")?.amount)
        assertEquals("bayar [MASK]", Rupiah.parse("bayar 18 ribu")?.masked)
        for (text in listOf("saldo", "tanggal 2026", "roti 5rb susu 4rb", "[MASK] 3k", "USD 5000", "beli -50k")) {
            assertNull(text, Rupiah.parse(text))
        }
    }

    @Test fun wordPiecesAndMask() {
        val input = codec.encode(Rupiah.parse("Beli roti 15rb")!!)!!
        assertEquals(2L, input.ids.first())
        assertEquals(3L, input.ids.last())
        assertEquals(4L, input.ids[input.ids.lastIndex-1])
        val scores = Array(input.ids.size) { FloatArray(2) }
        scores[input.tokens.indexOfFirst { it.start == 5 }][0] = 1f
        scores[input.tokens.indexOfFirst { it.end == 9 }][1] = 1f
        assertEquals("roti",input.name(scores))
        assertNull(codec.encode(Rupiah.parse("beli ".repeat(40)+"15rb")!!))
    }

    @Test fun manifestValidation() {
        val obj = JSONObject().put("format","catbit-indobert-lite-v1").put("version",2)
            .put("bytes",44749027).put("sha256","a".repeat(64))
        assertEquals(2, ModelUpdate.parse(obj).version)
        for ((key,value) in listOf("format" to "other", "bytes" to 999999999, "version" to -1, "sha256" to "x")) {
            assertThrows(IllegalArgumentException::class.java) { ModelUpdate.parse(JSONObject(obj.toString()).put(key,value)) }
        }
    }
}
