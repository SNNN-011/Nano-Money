package com.example.data.local

/** Filter questions and balance reports before the amount extractor sees them. */
internal object LocalTransactionIntent {
    private val question = Regex(
        """(?i)^(?:tolong\s+)?(?:berapa\w*|apa(?:kah)?|kenapa|kok|gimana|bagaimana|kapan|bisa(?:kah)?|hitung(?:kan)?|cek|lihat|tampilkan|tunjukkan|rekap|laporan|total\s+(?:belanja|pengeluaran|pemasukan))\b|\bberapa\w*\b|\?\s*$"""
    )
    private val balance = Regex(
        """(?i)^(?:(?:info|sisa|cek|jumlah|posisi)\s+)?saldo(?:ku|nya)?\b|^(?:sisa\s+)?uang(?:ku)?\s+(?:tersisa|tinggal|sisa)\b|\b(?:sisa\s+saldo|saldo\s+(?:akhir|setelah|sekarang|tersisa|tinggal))\b"""
    )
    private val transaction = Regex(
        """(?i)\b(?:beli|membeli|belanja|bayar|membayar|jual|menjual|gaji|gajian|terima|menerima|dapet|dapat|isi|top\s*up|transfer|catat|pesan|makan|jajan|naik|sewa|kirim|pengeluaran|pemasukan|ongkos|biaya|donasi|bensin|parkir)\b"""
    )
    private val replyPrefix = Regex("""(?i)^(?:(?:nominal|harga|jumlah|total)(?:nya)?|sebesar)\s*[:=]?\s*""")
    fun ignore(text: String): Boolean {
        val trimmed = text.trim()
        return question.containsMatchIn(trimmed) || balance.containsMatchIn(trimmed)
    }

    fun needsAmount(text: String) = !ignore(text) && text.none(Char::isDigit) && transaction.containsMatchIn(text)

    fun resolve(text: String, pending: String?): String {
        if (pending == null || !needsAmount(pending)) return text
        val answer = text.trim().replaceFirst(replyPrefix, "")
        return if (Rupiah.parse(answer)?.masked?.trim() == "[MASK]") "$pending $answer" else text
    }
}
