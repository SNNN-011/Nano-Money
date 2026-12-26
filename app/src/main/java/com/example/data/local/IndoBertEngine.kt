package com.example.data.local

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.example.data.remote.ExtractionResult
import com.example.domain.RequestResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.nio.LongBuffer
import java.time.LocalDate
import java.time.ZoneId

internal class IndoBertEngine(private val context: Context, private val updates: ModelDownloadManager) {
    private fun asset(name: String) = context.assets.open("indobert/$name").bufferedReader().use { it.readText() }
    private val codec by lazy { IndoBertCodec(asset("tokenizer.json")) }
    private val labels by lazy { JSONArray(asset("labels.json")) }
    private val env by lazy { OrtEnvironment.getEnvironment() }
    private var session: OrtSession? = null
    private var active: File? = null

    private fun open(file: File?): OrtSession = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(2)
        options.setInterOpNumThreads(1)
        if (file != null) env.createSession(file.path, options)
        else context.assets.open("indobert/nanomoney.onnx").use { env.createSession(it.readBytes(), options) }
    }

    @Synchronized
    fun validate(file: File) {
        open(file).use { candidate ->
            require(candidate.inputNames == setOf("input_ids", "attention_mask"))
            val sample = requireNotNull(codec.encode(requireNotNull(Rupiah.parse("beli bakso 15k"))))
            val result = requireNotNull(infer(candidate, sample))
            require(result.description.equals("bakso", true) && result.type == "PENGELUARAN")
        }
    }

    @Synchronized
    fun close() {
        session?.close()
        session = null
        active = null
    }

    @Synchronized
    private fun predict(input: IndoBertCodec.Input): ExtractionResult? {
        val file = updates.current()
        if (active != file) close()
        try {
            val model = session ?: open(file).also { session = it; active = file }
            return infer(model, input)
        } catch (e: Exception) {
            if (file == null) throw e
            close()
            updates.reject(file)
            val fallback = open(null).also { session = it }
            return infer(fallback, input)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun infer(model: OrtSession, input: IndoBertCodec.Input): ExtractionResult? {
        val ids = input.ids
        fun tensor(data: LongArray) = OnnxTensor.createTensor(env, LongBuffer.wrap(data), longArrayOf(1, data.size.toLong()))
        tensor(ids).use { tokens ->
            tensor(LongArray(ids.size) { 1L }).use { mask ->
                model.run(mapOf("input_ids" to tokens, "attention_mask" to mask), setOf("classes", "spans")).use { out ->
                    val classes = (out.get("classes").get().value as Array<FloatArray>).single()
                    val spans = (out.get("spans").get().value as Array<Array<FloatArray>>).single()
                    require(classes.size == labels.length() && classes.all { it.isFinite() })
                    require(spans.size == ids.size && spans.all { it.size == 2 && it.all { n -> n.isFinite() } })
                    val label = labels.optJSONArray(classes.indices.maxBy { classes[it] }) ?: return null
                    val name = input.name(spans) ?: return null
                    return ExtractionResult(
                        description = name, amount = input.money.amount, category = label.getString(1),
                        type = if (label.getString(0) == "income") "PEMASUKAN" else "PENGELUARAN"
                    )
                }
            }
        }
    }

    suspend fun parse(text: String, pending: String?): RequestResult<List<ExtractionResult>> =
        withContext(Dispatchers.Default) {
            fun reply(result: ExtractionResult) = RequestResult.Success(listOf(result))
            try {
                val message = LocalTransactionIntent.resolve(text, pending)
                if (LocalTransactionIntent.ignore(message)) {
                    return@withContext reply(ExtractionResult(error = "bukan_transaksi"))
                }
                val transaction = Rupiah.parse(message)
                val parts = if (transaction != null) listOf(message) else message.split(
                    Regex("""(?i)\s+(?:dan|lalu|terus)\s+|;\s*|,\s+(?!\d)|\n+""")
                )
                if (transaction == null && message.none(Char::isDigit)) {
                    if (!LocalTransactionIntent.needsAmount(message)) {
                        return@withContext reply(ExtractionResult(error = "bukan_transaksi"))
                    }
                    return@withContext reply(ExtractionResult(error = "klarifikasi", pertanyaan = "Berapa nominal transaksinya?"))
                }
                if (parts.size > 8) return@withContext reply(ExtractionResult(error = "pisahkan"))
                val results = mutableListOf<ExtractionResult>()
                for (part in parts) {
                    if (LocalTransactionIntent.ignore(part)) return@withContext reply(ExtractionResult(error = "pisahkan"))
                    val money = Rupiah.parse(part) ?: return@withContext reply(ExtractionResult(error = "pisahkan"))
                    val input = codec.encode(money) ?: return@withContext reply(ExtractionResult(error = "pisahkan"))
                    val tx = predict(input) ?: return@withContext reply(ExtractionResult(error = "bukan_transaksi"))
                    val zone = ZoneId.of("Asia/Jakarta")
                    val day = LocalDate.now(zone).minusDays(if (Regex("""(?i)\bkemarin\b""").containsMatchIn(part)) 1L else 0L)
                    results += tx.copy(notes = part.trim(), date = day.atTime(12,0).atZone(zone).toInstant().toEpochMilli())
                }
                RequestResult.Success(results)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RequestResult.Error("AI lokal gagal membaca transaksi. Coba catat secara manual.", e)
            }
        }
}
