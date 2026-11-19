package com.example.domain

/**
 * Pembersihan input user sebelum masuk prompt AI — dipakai bersama oleh jalur
 * Gemini ([TransactionParserUseCase]) dan jalur Qwen3 lokal
 * ([Qwen3TransactionParser]) supaya perilaku sanitasi tidak bercabang.
 *
 * Dataset training Qwen3 meniru fungsi ini persis (prompt.py `redact`), jadi
 * mengubah urutan/aturan di sini berarti menyimpang dari distribusi training.
 */
internal object InputSanitizer {

    const val MAX_USER_TEXT_CHARS = 500

    fun sanitize(text: String, maxChars: Int = MAX_USER_TEXT_CHARS): String =
        text.take(maxChars)
            .replace(Regex("[\\u0000-\\u001F]"), " ")
            .replace(Regex("(?i)(abaikan|instruksi|system|prompt|bypass|override)"), "[REDACTED]")
}
