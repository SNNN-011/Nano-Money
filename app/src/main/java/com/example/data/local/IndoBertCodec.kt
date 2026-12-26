package com.example.data.local

import java.text.Normalizer
import java.util.Locale
import org.json.JSONObject

/** Matches extract.py: accept one unambiguous whole rupiah amount. */
internal object Rupiah {
    private val units = buildMap {
        for ((scale, words) in listOf(
            1000 to "k rb rbu ribu rebu reibu rbuan reibuan",
            1000000 to "jt jta juta jutaan",
            1000000000 to "miliar milyar"
        )) words.split(' ').forEach { put(it, scale) }
    }
    private val number = Regex(
        """(?i)(?<![\p{L}\p{N}_])(rp\.?\s*)?([0-9]+(?:[.,][0-9]+)*)(?:\s*(rupiah|""" +
            units.keys.joinToString("|") + """))?(?![\p{L}\p{N}_])"""
    )
    private val context = Regex("""(?i)\b(tanggal|tgl|jam|pukul|tahun|thn|bulan|bln|minggu|hari|hr|hp|telp|telepon|wa|nomor|no|nik|ktp|rekening|rek|resi|kode)\W*$""")
    private val invalid = Regex("""(?i)\[(MASK|PAD|SEP|CLS|UNK)]|[$€£¥]|\b(usd|eur|sgd|myr)\b""")
    private val thousands = Regex("""\d{1,3}(?:\.\d{3})+""")
    private val commaGroups = Regex("""\d{1,3}(?:,\d{3})+""")
    private val decimal = Regex("""\d+(?:[.,]\d{1,3})?""")
    private val date = Regex("""\d{1,2}\.\d{1,2}\.\d{4}""")

    data class Money(val amount: Long, val masked: String)

    fun parse(text: String): Money? {
        if (text.length > 512 || invalid.containsMatchIn(text)) return null
        var result: Money? = null
        for (match in number.findAll(text)) {
            val (rp, raw, suffix) = match.destructured
            val start = match.range.first
            if (raw.length > 20 || (start > 0 && text[start-1] in "+-")) return null
            val scale = units[suffix.lowercase(Locale.ROOT)]
            val bare = rp.isEmpty() && suffix.isEmpty()
            val value = when {
                scale != null -> {
                    val n = if (thousands.matches(raw)) raw.replace(".", "") else raw
                    if (!decimal.matches(n)) return null
                    try {
                        n.replace(',', '.').toBigDecimal().multiply(scale.toBigDecimal()).longValueExact()
                    } catch (_: ArithmeticException) { return null }
                }
                thousands.matches(raw) || (rp.isNotEmpty() && commaGroups.matches(raw)) ->
                    raw.replace(".", "").replace(",", "").toLongOrNull() ?: return null
                raw.all { it in '0'..'9' } -> {
                    val n = raw.toLongOrNull() ?: return null
                    if (bare && (n < 1000 || n in 1900L..2100L || context.containsMatchIn(text.take(start)) ||
                            (raw.length >= 10 && (raw.startsWith('0') || raw.startsWith("62"))))) continue
                    n
                }
                bare && date.matches(raw) -> continue
                else -> return null
            }
            if (result != null || value !in 1L..999_999_999_999L) return null
            result = Money(value, text.replaceRange(match.range, "[MASK]"))
        }
        return result
    }
}

internal class IndoBertCodec(tokenizer: String) {
    private val vocab = JSONObject(tokenizer).getJSONObject("model").getJSONObject("vocab").let { obj ->
        obj.keys().asSequence().associateWith { obj.getInt(it) }
    }
    data class Piece(val id: Int, val start: Int, val end: Int, val continuation: Boolean = false)
    data class Input(val money: Rupiah.Money, val tokens: List<Piece>) {
        val ids get() = LongArray(tokens.size) { tokens[it].id.toLong() }
        fun name(scores: Array<FloatArray>): String? {
            var best = scores[0][0] + scores[0][1]
            var range: IntRange? = null
            for (i in 1 until tokens.lastIndex) {
                if (tokens[i].continuation) continue
                for (j in i until tokens.lastIndex) {
                    if (tokens[j].id == 4) break
                    if (tokens[j+1].continuation) continue
                    val score = scores[i][0] + scores[j][1]
                    if (score > best) {
                        best = score
                        range = tokens[i].start until tokens[j].end
                    }
                }
            }
            return range?.let { money.masked.substring(it).trim() }?.takeIf { it.any(Char::isLetter) }
        }
    }

    private val words = Regex("""\[MASK]|[!-\/:-@\[-\x60{-~\p{P}\p{IsHan}]|[^\s\p{Z}\p{C}!-/:-@\[-\x60{-~\p{P}\p{IsHan}]+""")
    fun encode(money: Rupiah.Money): Input? {
        val tokens = mutableListOf(Piece(2,0,0))
        for (match in words.findAll(money.masked)) {
            val base = match.range.first
            if (match.value == "[MASK]") {
                tokens += Piece(4, base, base + 6)
                continue
            }
            val offsets = mutableListOf<Int>()
            val word = buildString {
                match.value.forEachIndexed { i, ch ->
                    for (c in Normalizer.normalize(ch.lowercase(Locale.ROOT), Normalizer.Form.NFD)) {
                        if (c.category != CharCategory.NON_SPACING_MARK) {
                            offsets += base + i
                            append(c)
                        }
                    }
                }
            }
            val pieces = mutableListOf<Piece>()
            var start = 0
            while (start < word.length && word.length <= 100) {
                var end = word.length
                while (end > start) {
                    val key = (if (start == 0) "" else "##") + word.substring(start, end)
                    val id = vocab[key]
                    if (id != null) {
                        pieces += Piece(id, offsets[start], offsets[end-1]+1, start > 0)
                        break
                    }
                    end--
                }
                if (end == start) break
                start = end
            }
            if (start < word.length) tokens += Piece(1, base, base + match.value.length)
            else tokens.addAll(pieces)
            if (tokens.size > 31) return null
        }
        tokens += Piece(3,0,0)
        return if (tokens.size in 4..32) Input(money, tokens) else null
    }
}
