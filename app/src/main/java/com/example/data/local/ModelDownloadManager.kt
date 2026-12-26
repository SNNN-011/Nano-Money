package com.example.data.local

import android.content.Context
import com.example.util.SecureLog
import com.example.ui.config.Qwen3Config
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed class ModelState {
    object NotDownloaded : ModelState()
    data class Downloading(val fraction: Float, val doneBytes: Long) : ModelState()
    object Verifying : ModelState()
    object Ready : ModelState()
    data class Failed(val message: String) : ModelState()
}

/**
 * Unduhan model GGUF on-demand: streaming ke file .part, resume lewat HTTP
 * Range, verifikasi SHA-256 sebelum di-rename ke nama final. File final hanya
 * ada bila checksum pernah cocok, jadi inisialisasi cukup cek ukuran.
 *
 * Sengaja tanpa WorkManager: unduhan hidup selama layar chat terbuka dan
 * bisa dilanjutkan manual (file .part dipertahankan saat gagal/batal).
 */
class ModelDownloadManager(context: Context) {

    private companion object {
        const val TAG = "ModelDownload"
    }

    val modelFile: File = File(context.filesDir, "models/${Qwen3Config.MODEL_FILENAME}")
    private val partFile: File = File(modelFile.parentFile, "${Qwen3Config.MODEL_FILENAME}.part")

    private val _state = MutableStateFlow<ModelState>(initialState())
    val state: StateFlow<ModelState> = _state.asStateFlow()

    private val client = OkHttpClient.Builder()
        .followSslRedirects(false)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun initialState(): ModelState =
        if (modelFile.isFile && modelFile.length() == Qwen3Config.MODEL_SIZE_BYTES) ModelState.Ready else ModelState.NotDownloaded

    suspend fun download() = withContext(Dispatchers.IO) {
        if (_state.value is ModelState.Ready) return@withContext
        if (Qwen3Config.MODEL_SHA256 == "PENDING_RELEASE" || Qwen3Config.MODEL_SIZE_BYTES <= 0L) {
            _state.value = ModelState.Failed("Konfigurasi model belum lengkap (checksum/ukuran).")
            return@withContext
        }
        modelFile.parentFile?.mkdirs()
        val existing = partFile.length().takeIf { it in 1 until Qwen3Config.MODEL_SIZE_BYTES } ?: 0L
        _state.value = ModelState.Downloading(0f, existing)

        try {
            if (partFile.length() != Qwen3Config.MODEL_SIZE_BYTES) {
                val builder = Request.Builder().url(Qwen3Config.MODEL_URL)
                if (existing > 0L) builder.header("Range", "bytes=$existing-")
                val call = client.newCall(builder.build())
                val cancelCall = launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        call.cancel()
                    }
                }
                try {
                    call.execute().use { resp ->
                        if (!resp.isSuccessful && resp.code != 206) {
                            _state.value = ModelState.Failed("Server menolak unduhan (HTTP ${resp.code}).")
                            return@withContext
                        }
                        val body = resp.body ?: run {
                            _state.value = ModelState.Failed("Respons server kosong.")
                            return@withContext
                        }
                        if (resp.code == 206 && !resp.header("Content-Range").orEmpty().startsWith("bytes $existing-")) {
                            throw IOException("Posisi unduhan tidak sesuai.")
                        }
                        val append = resp.code == 206 && existing > 0L
                        val start = if (append) existing else 0L
                        val total = Qwen3Config.MODEL_SIZE_BYTES
                        var done = start
                        var lastReport = start
                        body.byteStream().use { input ->
                            FileOutputStream(partFile, append).use { out ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    ensureActive()
                                    val n = input.read(buf)
                                    if (n == -1) break
                                    if (done + n > total) throw IOException("Ukuran model melebihi batas.")
                                    out.write(buf, 0, n)
                                    done += n
                                    // Update flow tiap 256 KB supaya tidak membanjiri recomposition.
                                    if (done - lastReport >= 256 * 1024) {
                                        lastReport = done
                                        _state.value = ModelState.Downloading(
                                            (done.toFloat() / total).coerceIn(0f, 1f), done
                                        )
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    cancelCall.cancel()
                }
            }

            ensureActive()
            if (partFile.length() != Qwen3Config.MODEL_SIZE_BYTES) {
                throw IOException("Unduhan model belum lengkap.")
            }
            _state.value = ModelState.Verifying
            val sha = sha256(partFile)
            if (!sha.equals(Qwen3Config.MODEL_SHA256, ignoreCase = true)) {
                partFile.delete()
                _state.value = ModelState.Failed("Checksum tidak cocok — unduhan rusak. Silakan unduh ulang.")
                return@withContext
            }
            ensureActive()
            if (modelFile.exists()) modelFile.delete()
            if (!partFile.renameTo(modelFile)) {
                _state.value = ModelState.Failed("Gagal memindahkan file model.")
                return@withContext
            }
            _state.value = ModelState.Ready
        } catch (e: CancellationException) {
            // Batal dari user: .part dipertahankan supaya bisa resume.
            _state.value = ModelState.NotDownloaded
            throw e
        } catch (e: IOException) {
            if (!coroutineContext.isActive) {
                _state.value = ModelState.NotDownloaded
                throw CancellationException("Unduhan dibatalkan.")
            }
            SecureLog.w(TAG, "Unduhan terputus.")
            _state.value = ModelState.Failed("Koneksi terputus. Coba lagi — unduhan dilanjutkan dari bagian terakhir.")
        } catch (e: Exception) {
            SecureLog.e(TAG, "Unduhan model gagal.")
            _state.value = ModelState.Failed("Unduhan model gagal. Periksa jaringan dan penyimpanan.")
        }
    }

    fun deleteModel() {
        modelFile.delete()
        partFile.delete()
        _state.value = ModelState.NotDownloaded
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n == -1) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
