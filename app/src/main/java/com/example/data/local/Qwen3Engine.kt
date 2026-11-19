package com.example.data.local

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Mesin LLM lokal (bisa di-fake di test JVM). */
interface LlmEngine {
    /** Mengembalikan teks jawaban, atau null bila mesin gagal/tidak tersedia. */
    suspend fun generate(prompt: String, maxNewTokens: Int): String?
}

/**
 * Wrapper JNI llama.cpp untuk Qwen3-0.6B GGUF.
 *
 * Satu instance memegang satu sesi native; [Mutex] menjamin tidak ada dua
 * generate bersamaan (llama_context tidak thread-safe). Model di-load malas
 * saat generate pertama dan tetap hidup sampai [unload] dipanggil (ganti engine
 * atau ViewModel cleared) supaya RAM ±0,8 GB tidak bocor.
 *
 * Library native hanya tersedia untuk arm64-v8a; di ABI lain (emulator x86)
 * load gagal dan [generate] mengembalikan null — pemanggil menampilkan pesan
 * yang jelas, bukan crash.
 */
class Qwen3Engine(private val modelFile: File) : LlmEngine {

    private companion object {
        const val TAG = "Qwen3Engine"
        const val N_CTX = 2048 // sama dengan max_seq_length training

        val nativeAvailable: Boolean = try {
            System.loadLibrary("nanomoney_llm")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "libnanomoney_llm tidak tersedia di ABI ini: ${t.message}")
            false
        }
    }

    private val mutex = Mutex()
    private var handle: Long = 0L

    val isLoaded: Boolean get() = handle != 0L

    override suspend fun generate(prompt: String, maxNewTokens: Int): String? = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!nativeAvailable) return@withContext null
            if (handle == 0L) {
                if (!modelFile.exists()) {
                    Log.w(TAG, "file model tidak ada: ${modelFile.absolutePath}")
                    return@withContext null
                }
                handle = nativeLoad(modelFile.absolutePath, N_CTX)
                if (handle == 0L) return@withContext null
            }
            try {
                nativeGenerate(handle, prompt, maxNewTokens)
            } catch (t: Throwable) {
                Log.e(TAG, "generate gagal", t)
                null
            }
        }
    }

    /** Bebaskan model + context native (±0,8 GB RAM). Aman dipanggil berkali-kali. */
    suspend fun unload() = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (handle != 0L) {
                nativeFree(handle)
                handle = 0L
            }
        }
    }

    private external fun nativeLoad(path: String, nCtx: Int): Long
    private external fun nativeGenerate(handle: Long, prompt: String, maxNewTokens: Int): String?
    private external fun nativeFree(handle: Long)
}
