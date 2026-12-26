package com.example.data.local

import android.content.Context
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

sealed class ModelState {
    data class Ready(val version: Int, val message: String = "") : ModelState()
    data class Available(val update: ModelUpdate) : ModelState()
    data class Downloading(val fraction: Float) : ModelState()
    object Verifying : ModelState()
}

data class ModelUpdate(val version: Int, val bytes: Long, val sha256: String) {
    companion object {
        const val BUNDLED_VERSION = 2

        fun parse(json: JSONObject): ModelUpdate {
            require(json.getString("format") == "catbit-indobert-lite-v1")
            val update = ModelUpdate(json.getInt("version"), json.getLong("bytes"), json.getString("sha256"))
            require(update.version > 0 && update.bytes in 1..80_000_000 &&
                update.sha256.matches(Regex("[0-9a-f]{64}")))
            return update
        }
    }
}

/** Only a user action checks for updates. v1 fixes tokenizer, labels and tensor schema. */
class ModelDownloadManager(context: Context, private val http: okhttp3.Call.Factory? = null) {
    private val dir = File(context.noBackupFilesDir, "indobert")
    private val client by lazy {
        OkHttpClient.Builder().followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(3,TimeUnit.MINUTES).build()
    }
    private val base = "https://github.com/SNNN-011/nano-money-site/releases/download/"
    private val manifest = base + "indobert-channel-v1/manifest.json"
    private val pattern = Regex("""v([1-9]\d*)-([a-f0-9]{64})\.onnx""")
    private fun version(file: File?) = file?.name?.let { pattern.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() } ?: ModelUpdate.BUNDLED_VERSION
    @Volatile private var installed = dir.listFiles()?.filter { version(it) > ModelUpdate.BUNDLED_VERSION }?.maxByOrNull(::version)
    private var verified = false
    private val mutable = MutableStateFlow<ModelState>(ModelState.Ready(version(installed)))
    val state = mutable.asStateFlow()

    @Synchronized
    fun current(): File? {
        val file = installed ?: return null
        if (!verified) {
            val expected = pattern.matchEntire(file.name)!!.groupValues[2]
            if (runCatching { file.inputStream().use { hash(it) } }.getOrNull() != expected) {
                reject(file)
                return null
            }
            verified = true
        }
        return file
    }

    @Synchronized
    fun reject(file: File) {
        if (file != installed) return
        file.delete()
        installed = null
        verified = false
        mutable.value = ModelState.Ready(ModelUpdate.BUNDLED_VERSION, "Pembaruan rusak. Menggunakan model bawaan.")
    }

    private fun hash(input: java.io.InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private suspend fun fetch(url: String, consume: suspend (okhttp3.Response) -> Unit) = coroutineScope {
        val call = (http ?: client).newCall(Request.Builder().url(url).build())
        val cancel = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            call.execute().use { response ->
                ensureActive()
                if (!response.isSuccessful) throw IOException()
                consume(response)
            }
        } finally { cancel.cancel() }
    }

    suspend fun download(validate: (File) -> Unit) = withContext(Dispatchers.IO) {
        val update = (state.value as? ModelState.Available)?.update
        mutable.value = ModelState.Verifying
        var temporary: File? = null
        try {
            if (update == null) {
                fetch(manifest) { response ->
                    val source = requireNotNull(response.body).source()
                    require(!source.request(8193))
                    val next = ModelUpdate.parse(JSONObject(source.readUtf8()))
                    mutable.value = if (next.version > version(installed)) ModelState.Available(next)
                        else ModelState.Ready(version(installed), "Model sudah terbaru.")
                }
            } else {
                dir.mkdirs()
                val tmp = File.createTempFile("model-", ".part", dir)
                temporary = tmp
                fetch(base + "indobert-v" + update.version + "/nanomoney.onnx") { response ->
                    val input = requireNotNull(response.body).byteStream()
                    tmp.outputStream().use { output ->
                        val buffer = ByteArray(65536)
                        var written = 0L
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            written += n
                            require(written <= update.bytes)
                            output.write(buffer, 0, n)
                            mutable.value = ModelState.Downloading(written.toFloat()/update.bytes)
                        }
                        require(written == update.bytes)
                        output.fd.sync()
                    }
                }
                mutable.value = ModelState.Verifying
                require(tmp.inputStream().use { hash(it) } == update.sha256)
                validate(tmp)
                ensureActive()
                synchronized(this@ModelDownloadManager) {
                    val target = File(dir, "v" + update.version + "-" + update.sha256 + ".onnx")
                    check(tmp.renameTo(target))
                    val previous = installed
                    installed = target
                    verified = true
                    mutable.value = ModelState.Ready(update.version, "Pembaruan berhasil.")
                    previous?.delete()
                }
            }
        } catch (e: Exception) {
            val message = if (isActive) "Pembaruan belum tersedia atau gagal. Model saat ini tetap bisa dipakai." else "Unduhan dibatalkan."
            mutable.value = ModelState.Ready(version(installed), message)
            ensureActive()
        } finally {
            temporary?.delete()
        }
    }
}
