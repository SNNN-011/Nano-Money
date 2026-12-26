package com.example.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CsvImportUseCaseTest {
    private val parser = CsvImportUseCase()
    private val header = "Deskripsi,Jumlah,Tipe,Kategori,Tanggal,Catatan\n"

    @Test
    fun quotedNotesRetainMultipleLines() {
        val entry = parser.parseCsvString(header + "Nasi,10000,expense,Makanan,2026-12-01,\"baris satu\nbaris dua\"").single()
        assertEquals(10000L, entry.amount)
        assertEquals("baris satu\nbaris dua", entry.notes)
    }

    @Test
    fun malformedMoneyAndDateAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            parser.parseCsvString(header + "Nasi,1.50,expense,Makanan,2026-12-01,")
        }
        assertThrows(IllegalArgumentException::class.java) {
            parser.parseCsvString(header + "Nasi,150,expense,Makanan,2026-12-01salah,")
        }
    }
}
