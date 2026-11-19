package com.example.data.local

import android.content.Context
import android.util.Log
import com.example.ui.config.Qwen3Config
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun initialState(): ModelState =
        if (modelFile.exists() && modelFile.length() > 0) ModelState.Ready else ModelState.NotDownloaded

    suspend fun download() = withContext(Dispatchers.IO) {
        if (_state.value is ModelState.Ready) return@withContext
        if (Qwen3Config.MODEL_SHA256 == "PENDING_RELEASE" || Qwen3Config.MODEL_SIZE_BYTES <= 0L) {
            _state.value = ModelState.Failed("Konfigurasi model belum lengkap (checksum/ukuran).")
            return@withContext
        }
        modelFile.parentFile?.mkdirs()
        val existing = if (partFile.exists()) partFile.length() else 0L
        _state.value = ModelState.Downloading(0f, existing)

        try {
            val builder = Request.Builder().url(Qwen3Config.MODEL_URL)
            if (existing > 0L) builder.header("Range", "bytes=$existing-")
            client.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) {
                    _state.value = ModelState.Failed("Server menolak unduhan (HTTP ${resp.code}).")
                    return@withContext
                }
                val body = resp.body ?: run {
                    _state.value = ModelState.Failed("Respons server kosong.")
                    return@withContext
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
                            val n = input.read(buf)
                            if (n == -1) break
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

            _state.value = ModelState.Verifying
            val sha = sha256(partFile)
            if (!sha.equals(Qwen3Config.MODEL_SHA256, ignoreCase = true)) {
                partFile.delete()
                _state.value = ModelState.Failed("Checksum tidak cocok — unduhan rusak. Silakan unduh ulang.")
                return@withContext
            }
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
            Log.w(TAG, "unduhan terputus", e)
            _state.value = ModelState.Failed("Koneksi terputus. Coba lagi — unduhan dilanjutkan dari bagian terakhir.")
        } catch (e: Exception) {
            Log.e(TAG, "unduhan gagal", e)
            _state.value = ModelState.Failed("Unduhan gagal: ${e.message ?: "kesalahan tak dikenal"}")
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
