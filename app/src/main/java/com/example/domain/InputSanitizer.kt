package com.example.domain

internal object InputSanitizer {

    const val MAX_USER_TEXT_CHARS = 500

    fun sanitize(text: String, maxChars: Int = MAX_USER_TEXT_CHARS): String =
        text.take(maxChars)
            .replace(Regex("[\\u0000-\\u001F]"), " ")
            .replace(Regex("(?i)(abaikan|instruksi|system|prompt|bypass|override)"), "[REDACTED]")
}
