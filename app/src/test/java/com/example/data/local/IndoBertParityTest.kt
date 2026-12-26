package com.example.data.local
import java.io.File
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class IndoBertParityTest {
    @Test fun pythonPredictions() {
        val dir=File("src/main/assets/indobert")
        val codec=IndoBertCodec(File(dir,"tokenizer.json").readText())
        val rows=JSONArray(java.util.zip.GZIPInputStream(requireNotNull(javaClass.getResourceAsStream("/indobert-reference.json.gz"))).bufferedReader().use { it.readText() })
        assertEquals(422,rows.length())
        val errors=mutableListOf<String>()
        for (i in 0 until rows.length()) {
            val r=rows.getJSONArray(i)
            val t=r.getString(0)
            try {
                val m=Rupiah.parse(t)
                if(r.length()==1) { assertNull(m); continue }
                assertEquals(r.getLong(1),m!!.amount)
                assertEquals(r.getString(2),m.masked)
                val input=codec.encode(m)
                if(r.length()==4) { assertNull(input); continue }
                assertEquals(r.getJSONArray(3).toString(),input!!.ids.joinToString(",", "[", "]"))
                val s=r.getJSONArray(5)
                val span=Array(s.length()){j->FloatArray(2){k->s.getJSONArray(j).getDouble(k).toFloat()}}
                assertEquals(r.optJSONObject(6)?.getString("description"),if(r.getInt(4)==0) null else input.name(span))
            } catch(e:Throwable) {errors.add("$t : $e")}
        }
        assertTrue(errors.take(6).toString(),errors.isEmpty())
    }
}
