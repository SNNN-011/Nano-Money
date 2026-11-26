package com.example.domain

import com.example.data.local.LlmEngine
import com.example.data.remote.ExtractionResult
import com.example.ui.config.Qwen3Config
import com.example.ui.util.CategoryIconMapper
import org.json.JSONArray

/**
 * Parser transaksi memakai Qwen3-0.6B lokal (llama.cpp).
 *
 * Berbeda dengan jalur Gemini yang meminta SATU objek, model ini dilatih
 * menghasilkan JSON ARRAY (keputusan D1 di plan fine-tune): satu kalimat bisa
 * berisi beberapa transaksi. Hasilnya List<ExtractionResult>; ChatViewModel
 * menampilkan konfirmasi berurutan untuk elemen > 1.
 *
 * Validasi per elemen memakai jaring pengaman deterministik yang SAMA dengan
 * jalur Gemini (TransactionCorrector, isPlausibleAiDate, AI_MAX_AMOUNT) supaya
 * perilaku penyimpanan tidak bercabang antar engine.
 */
class Qwen3TransactionParser(private val engine: LlmEngine) {

    private companion object {
        /** Model dilatih maksimal ~4 transaksi per kalimat; batas longgar untuk output ngawur. */
        const val MAX_ITEMS = 8

        /** Teks user dummy untuk warm-up; isinya tidak pernah dipakai model. */
        const val WARMUP_USER_TEXT = "halo"

        /**
         * Warm-up hanya butuh prefill prompt sistem + satu token. Jatah token
         * besar di sini hanya akan membakar CPU tanpa menambah manfaat cache.
         */
        const val WARMUP_MAX_NEW_TOKENS = 1
    }

    suspend fun parse(
        userText: String,
        pendingContext: String?,
        incomeCategories: List<String>,
        expenseCategories: List<String>
    ): RequestResult<List<ExtractionResult>> {
        val inputText = InputSanitizer.sanitize(userText)
        val safeContext = pendingContext?.let { InputSanitizer.sanitize(it) }
        val userPart = if (safeContext != null) {
            "Konteks sebelumnya:\n$safeContext\n\nInput baru:\n$inputText"
        } else {
            inputText
        }

        // Nama kategori + system prompt dibangun di satu tempat supaya warm-up
        // dan parse memakai prompt sistem yang persis sama (syarat cache KV).
        val prompt = buildPrompt(userPart, incomeCategories, expenseCategories)

        val raw = try {
            engine.generate(prompt, Qwen3Config.MAX_NEW_TOKENS)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            return RequestResult.Error("Mesin AI lokal gagal menjawab. Coba lagi.", t)
        }
        if (raw.isNullOrBlank()) {
            return RequestResult.Error(
                "AI lokal tidak tersedia. Pastikan model sudah diunduh dan perangkat mendukung (arm64).",
                null
            )
        }

        val cleaned = cleanJsonArray(raw)
        val arr = try {
            JSONArray(cleaned)
        } catch (e: org.json.JSONException) {
            return RequestResult.Error("Respon AI lokal tidak sesuai format JSON array", e)
        }
        if (arr.length() == 0) {
            return RequestResult.Error("Respon AI lokal kosong", null)
        }
        if (arr.length() > MAX_ITEMS) {
            return RequestResult.Error("Terlalu banyak transaksi dalam satu jawaban AI", null)
        }

        // Model (terutama v4 compact) kadang mencampur objek transaksi dengan
        // objek error nyasar dalam satu array. Pisahkan: ambil semua transaksi;
        // error hanya dipakai bila TIDAK ada transaksi sama sekali.
        val txObjs = mutableListOf<org.json.JSONObject>()
        var firstErrorResult: ExtractionResult? = null
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val err = obj.optString("err", "").ifBlank { obj.optString("error", "") }
            if (err.isNotBlank() && err != "null") {
                if (firstErrorResult == null) {
                    val q = obj.optString("q", "").ifBlank { obj.optString("pertanyaan", "") }
                        .takeIf { it.isNotBlank() && it != "null" }
                    firstErrorResult = ExtractionResult(error = err, pertanyaan = q)
                }
            } else {
                txObjs.add(obj)
            }
        }
        if (txObjs.isEmpty()) {
            return if (firstErrorResult != null) {
                RequestResult.Success(listOf(firstErrorResult))
            } else {
                RequestResult.Error("Respon AI lokal kosong", null)
            }
        }

        val nowMs = System.currentTimeMillis()
        // v6: tanggal = hari input (12:00 WIB hari ini), ditentukan app bukan model.
        val wib = java.time.ZoneId.of("Asia/Jakarta")
        val todayNoon = java.time.Instant.ofEpochMilli(nowMs).atZone(wib).toLocalDate()
            .atTime(12, 0).atZone(wib).toInstant().toEpochMilli()
        // v6: nominal lebih tepercaya dibaca regex dari teks user (model kecil
        // kadang salah baca satuan besar, mis. "2 juta" -> 2000). Pakai regex
        // bila jumlah nominal terbaca cocok dengan jumlah transaksi; kalau
        // tidak cocok, fallback ke nominal model (aman untuk multi-transaksi).
        val regexAmounts = AmountReader.fromTextAll(inputText)
        val useRegex = regexAmounts.isNotEmpty() && regexAmounts.size == txObjs.size
        val results = mutableListOf<ExtractionResult>()
        for ((idx, obj) in txObjs.withIndex()) {

            // Kontrak v6 (a/t/c/d) dengan fallback kunci panjang v3.
            val rawDescription = obj.optString("d", "").ifBlank { obj.optString("description", "Transaksi") }.trim()
            val modelAmount = obj.optAmountLong("a", obj.optAmountLong("amount", 0L))
            val rawAmount = if (useRegex) regexAmounts[idx] else modelAmount
            val tRaw = obj.optString("t", "").ifBlank { obj.optString("type", "expense") }.trim()
            val rawType = when (tRaw) { "i" -> "income"; "e" -> "expense"; else -> tRaw }
            val rawCategory = obj.optString("c", "").ifBlank { obj.optString("category", "Lainnya") }.trim()
            val rawDate = obj.optAmountLong("dt", obj.optAmountLong("date", todayNoon))
            // v6: catatan = teks chat user mentah (diisi app), bukan dari model.
            val rawNotes = obj.optString("n", "").ifBlank { obj.optString("notes", "") }.ifBlank { inputText }.trim()
            val rawEmoji = obj.optString("e", "").ifBlank { obj.optString("emoji", "📦") }.trim()

            if (rawAmount <= 0L || rawAmount > AI_MAX_AMOUNT) {
                return RequestResult.Error("Jumlah transaksi tidak valid (harus antara Rp 1 s/d Rp 999 Miliar)", null)
            }
            if (rawDescription.length > 500) {
                return RequestResult.Error("Deskripsi terlalu panjang", null)
            }
            if (rawCategory.length > 100) {
                return RequestResult.Error("Kategori terlalu panjang", null)
            }

            val correctedType = TransactionCorrector.correctType(
                userText = inputText,
                aiType = rawType,
                aiCategory = rawCategory,
                incomeCategories = incomeCategories,
                expenseCategories = expenseCategories
            )
            val validType =
                if (correctedType == TransactionCorrector.TYPE_INCOME) "PEMASUKAN" else "PENGELUARAN"
            val safeEmoji = if (rawEmoji.length <= 4) rawEmoji else "📦"
            val safeDate = if (isPlausibleAiDate(rawDate, nowMs)) rawDate else nowMs

            results += ExtractionResult(
                description = rawDescription,
                amount = rawAmount,
                type = validType,
                category = rawCategory,
                date = safeDate,
                notes = rawNotes,
                emoji = safeEmoji
            )
        }
        return RequestResult.Success(results)
    }

    /**
     * Merakit prompt lengkap (system + user) persis format training.
     *
     * Satu jalur untuk [parse] dan [warmUp]: kalau keduanya merakit prompt
     * sendiri-sendiri, blok system bisa berbeda sedikit dan cache KV native
     * tidak nyambung.
     */
    private fun buildPrompt(
        userPart: String,
        incomeCategories: List<String>,
        expenseCategories: List<String>
    ): String {
        // Nama kategori dikirim tanpa prefix emoji, persis daftar training.
        val incomeNames = incomeCategories
            .map { CategoryIconMapper.extractEmojiAndLabel(it).second }
            .filter { it.isNotBlank() }.distinct()
        val expenseNames = expenseCategories
            .map { CategoryIconMapper.extractEmojiAndLabel(it).second }
            .filter { it.isNotBlank() }.distinct()

        val system = Qwen3Prompt.buildSystem(System.currentTimeMillis(), incomeNames, expenseNames)
        return Qwen3Prompt.wrapChat(system, userPart)
    }

    /**
     * Memanaskan mesin + cache prefix KV tanpa memakai hasilnya.
     *
     * Yang mahal di pesan pertama adalah load model (~396 MB ke heap) dan
     * prefill prompt sistem. Warm-up mengerjakan keduanya lebih awal, lalu
     * pesan user pertama hanya perlu prefill bagian pesannya sendiri.
     *
     * Best-effort: gagal warm-up tidak boleh mengganggu apa pun, jadi semua
     * kegagalan ditelan di sini.
     */
    suspend fun warmUp(incomeCategories: List<String>, expenseCategories: List<String>) {
        runCatching {
            engine.generate(
                buildPrompt(WARMUP_USER_TEXT, incomeCategories, expenseCategories),
                WARMUP_MAX_NEW_TOKENS
            )
        }
    }

    /** Model kadang membungkus array dengan prose/code fence; ambil [ ... ] terluar. */
    private fun cleanJsonArray(raw: String): String {
        val text = raw.trim()
        val first = text.indexOf('[')
        val last = text.lastIndexOf(']')
        return if (first != -1 && last > first) text.substring(first, last + 1) else text
    }
}
