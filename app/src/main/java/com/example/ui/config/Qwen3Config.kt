package com.example.ui.config

/**
 * Konfigurasi engine AI lokal Qwen3-0.6B (fine-tune Nano Money, GGUF Q4_K_M).
 *
 * Model TIDAK dibundel di APK — diunduh on-demand saat user menekan tombol
 * (keputusan user). Hosting: GitHub Releases publik terpisah (asset release, bukan
 * file git, jadi tidak membengkakkan clone).
 */
object Qwen3Config {

    const val MODEL_FILENAME = "qwen3-0.6b-q4_k_m.gguf"

    /** URL asset release — tag dan nama file dikontrol saat publikasi. */
    val MODEL_URL = if (com.example.BuildConfig.FLAVOR == "production")
        "https://github.com/SNNN-011/nano-money-site/releases/download/model-qwen3-v6/Qwen3-0.6B.Q4_K_M.gguf"
    else
        "https://github.com/SNNN-011/Nano-Money/releases/download/model-qwen3-v6/Qwen3-0.6B.Q4_K_M.gguf"

    /** SHA-256 GGUF v6 4-field (diverifikasi dari file hasil training Kaggle). */
    const val MODEL_SHA256 = "485b5c9f322e104520251ce0fa1f36eb8d673697804ae46840c776f61236b388"

    /** Ukuran tepat file model (byte), untuk progress unduhan. */
    const val MODEL_SIZE_BYTES = 396_705_408L

    /** Sama dengan max_new_tokens eval Kaggle. */
    const val MAX_NEW_TOKENS = 320

    // Preferensi engine (SecurePrefs "financial_tracker_prefs").
    const val PREF_ENGINE = "ai_engine"
    const val ENGINE_GEMINI = "gemini"
    const val ENGINE_QWEN3 = "qwen3"
}
