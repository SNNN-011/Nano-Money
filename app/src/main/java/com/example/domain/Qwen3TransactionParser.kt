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

        // Nama kategori dikirim tanpa prefix emoji, persis daftar training.
        val incomeNames = incomeCategories
            .map { CategoryIconMapper.extractEmojiAndLabel(it).second }
            .filter { it.isNotBlank() }.distinct()
        val expenseNames = expenseCategories
            .map { CategoryIconMapper.extractEmojiAndLabel(it).second }
            .filter { it.isNotBlank() }.distinct()

        val anchor = System.currentTimeMillis()
        val system = Qwen3Prompt.buildSystem(anchor, incomeNames, expenseNames)
        val prompt = Qwen3Prompt.wrapChat(system, userPart)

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

        // Elemen error (bukan_transaksi / klarifikasi) berdiri sendiri.
        val first = arr.optJSONObject(0)
        val firstError = first?.optString("error", "")?.takeIf { it.isNotBlank() && it != "null" }
        if (firstError != null) {
            val p = first?.optString("pertanyaan", "")?.takeIf { it.isNotBlank() && it != "null" }
            return RequestResult.Success(listOf(ExtractionResult(error = firstError, pertanyaan = p)))
        }

        val nowMs = System.currentTimeMillis()
        val results = mutableListOf<ExtractionResult>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
                ?: return RequestResult.Error("Elemen transaksi ke-${i + 1} bukan objek JSON", null)

            val rawDescription = obj.optString("description", "Transaksi").trim()
            val rawAmount = obj.optAmountLong("amount", 0L)
            val rawType = obj.optString("type", "expense").trim()
            val rawCategory = obj.optString("category", "Lainnya").trim()
            val rawDate = obj.optAmountLong("date", nowMs)
            val rawNotes = obj.optString("notes", "").trim()
            val rawEmoji = obj.optString("emoji", "📦").trim()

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

    /** Model kadang membungkus array dengan prose/code fence; ambil [ ... ] terluar. */
    private fun cleanJsonArray(raw: String): String {
        val text = raw.trim()
        val first = text.indexOf('[')
        val last = text.lastIndexOf(']')
        return if (first != -1 && last > first) text.substring(first, last + 1) else text
    }
}
