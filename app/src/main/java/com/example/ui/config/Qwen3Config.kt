package com.example.ui.config

/**
 * Konfigurasi engine AI lokal Qwen3-0.6B (fine-tune Nano Money, GGUF Q4_K_M).
 *
 * Model TIDAK dibundel di APK — diunduh on-demand saat user menekan tombol
 * (keputusan user). Hosting: GitHub Releases repo ini (asset release, bukan
 * file git, jadi tidak membengkakkan clone).
 */
object Qwen3Config {

    const val MODEL_FILENAME = "qwen3-0.6b-q4_k_m.gguf"

    /** URL asset release — tag dan nama file dikontrol saat publikasi. */
    const val MODEL_URL =
        "https://github.com/SNNN-011/Nano-Money/releases/download/model-qwen3-v5/qwen3-0.6b-q4_k_m.gguf"

    /** SHA-256 GGUF v5 compact (diverifikasi dari file hasil training Kaggle). */
    const val MODEL_SHA256 = "b75af6aee54a10c8b243946b77c033a5ef43885c57340f6579c1cbe1f8132dbb"

    /** Ukuran tepat file model (byte), untuk progress unduhan. */
    const val MODEL_SIZE_BYTES = 396_705_408L

    /** Sama dengan max_new_tokens eval Kaggle. */
    const val MAX_NEW_TOKENS = 320

    // Preferensi engine (SecurePrefs "financial_tracker_prefs").
    const val PREF_ENGINE = "ai_engine"
    const val ENGINE_GEMINI = "gemini"
    const val ENGINE_QWEN3 = "qwen3"
}
