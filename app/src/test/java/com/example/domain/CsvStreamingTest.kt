package com.example.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvStreamingTest {
    private val parser = CsvImportUseCase()
    private val source = "\uFEFFDeskripsi,Jumlah,Tipe,Kategori,Tanggal,Catatan\r\n" +
        "\"Kopi, susu\",20000,pengeluaran,Makan,2026-12-01,\"baris 1\n" +
        "é".repeat(8500) + "\"\"lanjut\"\"\"\r\n"

    @Test fun bom_multiline_quotes_and_byte_limit() {
        val bytes = source.toByteArray()
        val row = parser.parseStream(bytes.inputStream(), bytes.size.toLong()).single()
        assertEquals("Kopi, susu", row.description)
        assertEquals("baris 1\n" + "é".repeat(8500) + "\"lanjut\"", row.notes)
        assertEquals(parser.parseCsvString(source).single(), row)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejects_over_limit_before_accepting_partial_file() {
        parser.parseStream(source.byteInputStream(), source.toByteArray().size - 1L)
    }
}
