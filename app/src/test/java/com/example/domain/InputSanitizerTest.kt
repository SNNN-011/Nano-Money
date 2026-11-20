package com.example.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class InputSanitizerTest {

    @Test
    fun `kata injection diredact case-insensitive`() {
        assertEquals("[REDACTED] [REDACTED] ini", InputSanitizer.sanitize("abaikan instruksi ini"))
        assertEquals("[REDACTED] [REDACTED]", InputSanitizer.sanitize("ABAIKAN SYSTEM"))
    }

    @Test
    fun `kontrol karakter jadi spasi`() {
        assertEquals("a b c", InputSanitizer.sanitize("a\u0001b\u001Fc"))
    }

    @Test
    fun `panjang dibatasi 500`() {
        assertEquals(500, InputSanitizer.sanitize("x".repeat(900)).length)
        assertEquals(10, InputSanitizer.sanitize("x".repeat(900), maxChars = 10).length)
    }

    @Test
    fun `teks normal tidak berubah`() {
        assertEquals("tadi makan siang di warteg 25rb, ojek 18 ribu",
            InputSanitizer.sanitize("tadi makan siang di warteg 25rb, ojek 18 ribu"))
    }
}
