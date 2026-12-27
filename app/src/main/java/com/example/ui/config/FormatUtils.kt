package com.example.ui.config

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

object FormatUtils {

    private val ID_LOCALE: Locale = Locale.forLanguageTag("id-ID")

    /**
     * Formatter yang dipakai ulang, bukan dibuat per pemanggilan.
     *
     * NumberFormat.getCurrencyInstance() cukup mahal karena membangun symbol dan
     * pattern dari nol. Dipanggil dari dalam item daftar yang terus recomposition
     * saat scroll, jadi harus dibuat sekali saja.
     *
     * SimpleDateFormat tidak thread-safe, jadi satu instance per thread lewat ThreadLocal.
     */
    private val currencyFormat = ThreadLocal.withInitial {
        NumberFormat.getCurrencyInstance(ID_LOCALE)
    }

    private val numberFormat = ThreadLocal.withInitial {
        NumberFormat.getNumberInstance(ID_LOCALE)
    }

    private val dateFormat = ThreadLocal.withInitial {
        SimpleDateFormat("dd MMM yyyy", ID_LOCALE)
    }

    fun formatInputNumber(input: String): String {
        val cleanString = input.replace(".", "").replace(",", "")
        if (cleanString.isEmpty()) return ""
        val parsed = cleanString.toLongOrNull() ?: return input
        return numberFormat.get().format(parsed)
    }

    /**
     * Batas digit isian nominal. Diturunkan dari [FinancialRecordRepository.MAX_AMOUNT]
     * supaya form tidak menolak nominal yang sebenarnya masih valid (12 digit).
     */
    val MAX_AMOUNT_DIGITS: Int = com.example.data.FinancialRecordRepository.MAX_AMOUNT.toString().length

    /**
     * Format number input while preserving cursor position.
     *
     * Kursor diletakkan tepat SETELAH digit ke-N yang sedang diedit, bukan di
     * posisi digit berikutnya. Kalau diletakkan di digit berikutnya, kursor
     * mendarat setelah pemisah ribuan; backspace berikutnya hanya menghapus
     * pemisah itu dan formatter menambahkannya lagi, sehingga digit sebelumnya
     * seolah-olah tidak bisa dihapus.
     */
    fun formatInputNumberPreserveCursor(fieldValue: TextFieldValue): TextFieldValue {
        val oldText = fieldValue.text
        val cursorPos = fieldValue.selection.start.coerceIn(0, oldText.length)
        val digitsBeforeCursor = oldText.substring(0, cursorPos).count { it.isDigit() }
        // Buang semua karakter selain digit: tempel "Rp 50.000" atau koma tidak
        // boleh menyisakan huruf di isian yang hanya menerima nominal bulat.
        val cleanInput = oldText.filter { it.isDigit() }
        if (cleanInput.isEmpty()) return TextFieldValue("", TextRange(0))
        val formatted = formatInputNumber(cleanInput)
        var digitCount = 0
        var newCursorPos = if (digitsBeforeCursor == 0) 0 else formatted.length
        for (i in formatted.indices) {
            if (formatted[i].isDigit()) {
                digitCount++
                if (digitCount == digitsBeforeCursor) {
                    newCursorPos = i + 1
                    break
                }
            }
        }
        return TextFieldValue(formatted, TextRange(newCursorPos))
    }

    /**
     * Format + validasi isian nominal dalam satu langkah.
     *
     * Mengembalikan null bila jumlah digit melebihi batas, supaya pemanggil tidak
     * perlu mengulang logika "hitung digit, tolak kalau kebanyakan" di tiap form.
     */
    fun formatAmountInput(
        fieldValue: TextFieldValue,
        maxDigits: Int = MAX_AMOUNT_DIGITS,
        previous: TextFieldValue? = null
    ): TextFieldValue? {
        val raw = fieldValue.text.trim()
        val amount = raw.removePrefix("Rp").trimStart()
        if (raw.isNotEmpty() && !rupiahInput.matches(amount)) {
            val old = previous?.text ?: return null
            if (!rupiahInput.matches(old) || raw.any { it !in '0'..'9' && it != '.' }) return null
            val start = old.commonPrefixWith(raw).length
            val end = old.drop(start).commonSuffixWith(raw.drop(start)).length
            if (raw.substring(start, raw.length - end).contains('.')) return null
        }
        val next = formatInputNumberPreserveCursor(fieldValue)
        return if (next.text.count { it.isDigit() } <= maxDigits) next else null
    }

    private val rupiahInput = Regex("""(?:[0-9]+|[0-9]{1,3}(?:\.[0-9]{3})+)""")

    /** Digit mentah dari isian nominal, tanpa pemisah ribuan. */
    fun amountDigits(text: String): String = text.filter { it.isDigit() }

    fun formatRupiah(amount: Long): String {
        return try {
            val formatted = currencyFormat.get().format(amount)
            if (formatted.startsWith("Rp")) {
                formatted.replace("Rp", "Rp ").substringBefore(",")
            } else {
                "Rp " + numberFormat.get().format(amount)
            }
        } catch (e: Exception) {
            "Rp " + numberFormat.get().format(amount)
        }
    }

    fun formatRupiahCompact(amount: Long): String {
        // Locale id-ID memakai koma sebagai pemisah desimal, jadi angka bulat
        // menghasilkan "5,0" — sisa ",0" (bukan ".0") yang harus dibuang supaya
        // kartu anggaran tidak menampilkan "Rp 5,0 jt". Keduanya tetap dibuang
        // untuk jaga-jaga bila data locale berubah.
        fun formatSatuan(value: Double, satuan: String): String {
            val formatted = String.format(ID_LOCALE, "%.1f", value)
                .removeSuffix(",0")
                .removeSuffix(".0")
            return "Rp $formatted $satuan"
        }
        if (amount >= 1_000_000_000) return formatSatuan(amount / 1_000_000_000.0, "M")
        if (amount >= 1_000_000) return formatSatuan(amount / 1_000_000.0, "jt")
        if (amount >= 1_000) return formatSatuan(amount / 1_000.0, "rb")
        return formatRupiah(amount)
    }

    fun formatDate(timestamp: Long): String = dateFormat.get().format(Date(timestamp))

    /**
     * Format stempel waktu ISO dari Google Drive (mis. "2026-10-13T07:45:00.000Z").
     * String yang tidak bisa diparse dikembalikan apa adanya, bukan string kosong,
     * supaya daftar cadangan tidak pernah tampil tanpa tanggal tanpa penjelasan.
     */
        /** Ukuran berkas dalam satuan yang enak dibaca. */
    fun formatFileSize(bytes: Long): String = when {
        bytes <= 0L -> "0 B"
        bytes < 1_024L -> "$bytes B"
        bytes < 1_048_576L -> String.format(ID_LOCALE, "%.0f KB", bytes / 1_024.0)
        bytes < 1_073_741_824L -> String.format(ID_LOCALE, "%.1f MB", bytes / 1_048_576.0)
        else -> String.format(ID_LOCALE, "%.2f GB", bytes / 1_073_741_824.0)
    }

    fun formatDriveTimestamp(iso: String?): String {
        if (iso.isNullOrBlank()) return "Waktu tidak diketahui"
        return try {
            val parsed = java.time.Instant.parse(iso)
            dateFormat.get().format(Date.from(parsed))
        } catch (e: Exception) {
            try {
                val parsed = java.time.OffsetDateTime.parse(iso).toInstant()
                dateFormat.get().format(Date.from(parsed))
            } catch (e2: Exception) {
                iso
            }
        }
    }
}
