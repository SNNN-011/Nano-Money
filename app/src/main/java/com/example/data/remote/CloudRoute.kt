package com.example.data.remote

import com.example.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal data class CloudRoute(val uid: String, val provider: String, val model: String, val revision: String,
    val notice: List<String>) {
    val policy get() = "${BuildConfig.AI_POLICY}:$provider:$model:$revision"
    val label get() = (if (provider == "vikey") "Vikey → DeepSeek" else "DeepSeek langsung") + " · " + model

    companion object {
        fun parse(uid: String, json: JSONObject): CloudRoute {
            val provider = json.getString("provider")
            val model = json.getString("model")
            require(uid.isNotBlank() && provider in setOf("vikey", "deepseek"))
            val prefix = if (provider == "vikey") "deepseek/" else ""
            require(model.startsWith(prefix) && model.removePrefix(prefix).matches(Regex("deepseek-[a-z0-9.-]{1,64}")))
            val revision = json.getString("revision")
            require(revision.matches(Regex("[a-zA-Z0-9_-]{1,32}")))
            val notice = if (BuildConfig.FLAVOR == "staging" && !json.has("profile")) {
                listOf("Pengujian dengan data sintetis saja.")
            } else {
                val profile = json.getJSONObject("profile")
                val name = if (provider == "vikey") "Vikey → DeepSeek" else "DeepSeek langsung"
                require(profile.get("name") == name)
                require(revision.matches(Regex("[a-zA-Z0-9_-]{1,11}_[a-f0-9]{20}")))
                val fields = listOf("processing", "retention", "training", "deletion")
                val required = if (BuildConfig.FLAVOR == "production") fields + "consent" else fields
                required.map { field ->
                    val text = profile.get(field)
                    require(text is String && text.isNotBlank() && text.none(Char::isISOControl))
                    text
                }
            }
            return CloudRoute(uid, provider, model, revision, notice).also {
                require(json.get("policy") == it.policy)
            }
        }
    }
}

internal object CloudRoutes {
    @Volatile private var active: CloudRoute? = null
    fun current(uid: String?) = active?.takeIf { it.uid == uid }
    fun identity(uid: String?) = current(uid)?.policy.orEmpty()

    internal val connectionPool = okhttp3.ConnectionPool()
    private val client = OkHttpClient.Builder().connectionPool(connectionPool).callTimeout(10, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()

    suspend fun refresh(uid: String): Boolean {
        val user = FirebaseAuth.getInstance().currentUser?.takeIf { it.uid == uid } ?: return false
        val next = withContext(Dispatchers.IO) {
            try {
                val token = com.google.android.gms.tasks.Tasks.await(user.getIdToken(false), 10, TimeUnit.SECONDS).token
                require(!token.isNullOrBlank())
                val url = requireNotNull(aiWorkerUri(BuildConfig.GEMINI_BASE_URL)).resolve("v1/ai-policy")
                val req = Request.Builder().url(url.toString()).header("Authorization", "Bearer $token")
                    .header("Cache-Control","no-store").build()
                client.newCall(req).execute().use {
                    if (it.code != 200) return@withContext null
                    CloudRoute.parse(uid, JSONObject(it.peekBody(2048).string()))
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { null }
        }
        if (FirebaseAuth.getInstance().currentUser?.uid != uid) return false
        active = next
        return next != null
    }
}
