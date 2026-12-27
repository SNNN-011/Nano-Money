package com.example.ui.config

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Format ringkas nominal: "Rp 5 jt", bukan "Rp 5,0 jt".
 *
 * Bug lama: `String.format("%.1f")` dengan locale id-ID menghasilkan "5,0",
 * sementara kode hanya membuang suffix ".0" (titik), jadi ",0" selalu tersisa.
 */
class FormatUtilsTest {

    @Test
    fun `nominal_bulat_tidak_menampilkan_desimal_nol`() {
        assertEquals("Rp 5 jt", FormatUtils.formatRupiahCompact(5_000_000L))
        assertEquals("Rp 1 rb", FormatUtils.formatRupiahCompact(1_000L))
        assertEquals("Rp 2 M", FormatUtils.formatRupiahCompact(2_000_000_000L))
    }

    @Test
    fun `nominal_pecahan_tetap_menampilkan_satu_desimal`() {
        assertEquals("Rp 1,2 jt", FormatUtils.formatRupiahCompact(1_200_000L))
        assertEquals("Rp 1,5 M", FormatUtils.formatRupiahCompact(1_500_000_000L))
    }

    @Test
    fun `di_bawah_seribu_memakai_format_rupiah_biasa`() {
        assertEquals("Rp 500", FormatUtils.formatRupiahCompact(500L))
    }

    @Test
    fun `kursor_diletakkan_setelah_digit_yang_diedit_bukan_setelah_pemisah`() {
        // Hasil backspace digit "4" dari 1.234.567: kursor harus berhenti setelah
        // digit "3", bukan setelah titik. Kalau setelah titik, backspace berikutnya
        // hanya menghapus titik dan formatter menambahkannya lagi.
        val result = FormatUtils.formatInputNumberPreserveCursor(
            TextFieldValue("1.23.567", TextRange(4))
        )

        assertEquals(FormatUtils.formatInputNumber("123567"), result.text)
        assertEquals(3, result.selection.start)
    }

    @Test
    fun `sisip_di_tengah_menaruh_kursor_setelah_digit_baru`() {
        // Menyisipkan "9" setelah titik pada 1.234.
        val result = FormatUtils.formatInputNumberPreserveCursor(
            TextFieldValue("1.9234", TextRange(3))
        )

        assertEquals(FormatUtils.formatInputNumber("19234"), result.text)
        assertEquals(2, result.selection.start)
    }

    @Test
    fun `mengetik_di_akhir_kursor_tetap_di_akhir`() {
        val result = FormatUtils.formatInputNumberPreserveCursor(
            TextFieldValue("1234567", TextRange(7))
        )

        assertEquals(FormatUtils.formatInputNumber("1234567"), result.text)
        assertEquals(result.text.length, result.selection.start)
    }

    @Test
    fun `batas_digit_isian_mengikuti_nominal_maksimum`() {
        assertEquals(12, FormatUtils.MAX_AMOUNT_DIGITS)
    }

    @Test
    fun `karakter_selain_digit_dibuang_bukan_dibiarkan`() {
        val result = FormatUtils.formatInputNumberPreserveCursor(
            TextFieldValue("Rp 50.000", TextRange(9))
        )

        assertEquals(FormatUtils.formatInputNumber("50000"), result.text)
        assertEquals(FormatUtils.amountDigits("Rp 50.000"), "50000")
    }

    @Test
    fun `format_amount_input_menolak_lebih_dari_batas_digit`() {
        val duaBelas = "9".repeat(FormatUtils.MAX_AMOUNT_DIGITS)
        val tigaBelas = "9".repeat(FormatUtils.MAX_AMOUNT_DIGITS + 1)

        assertEquals(
            FormatUtils.formatInputNumber(duaBelas),
            FormatUtils.formatAmountInput(TextFieldValue(duaBelas, TextRange(duaBelas.length)))?.text
        )
        assertNull(
            FormatUtils.formatAmountInput(TextFieldValue(tigaBelas, TextRange(tigaBelas.length)))
        )
    }

    @Test fun rejectAmbiguousAmountsEvenOverPreviousValue() {
        for (bad in listOf("15k", "15.000,00", "-150", "1.50", "1 000", "3e4", "9999999999999")) {
            assertNull(FormatUtils.formatAmountInput(TextFieldValue(bad), previous = TextFieldValue("5.000")))
        }
        assertEquals("15.000", FormatUtils.formatAmountInput(TextFieldValue("Rp 15.000"))?.text)
        assertEquals("50.000", FormatUtils.formatAmountInput(TextFieldValue("5.0000"), previous = TextFieldValue("5.000"))?.text)
    }
}
