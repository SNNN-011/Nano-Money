package com.example.data.remote

import android.content.SharedPreferences
import com.example.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal object ConsentClient {
    private val lock = Mutex()
    private val client = OkHttpClient.Builder()
        .connectionPool(CloudRoutes.connectionPool)
        .callTimeout(10, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()

    private fun pendingKey(uid: String) = "revoke_pending:" + uid

    fun pending(prefs: SharedPreferences, uid: String): Boolean =
        prefs.getBoolean(pendingKey(uid), false)

    fun blockLocally(prefs: SharedPreferences, uid: String): Boolean =
        prefs.edit().remove("consent_identity").putBoolean(pendingKey(uid), true).commit()

    private suspend fun request(uid: String, action: String, policy: String? = null,
                                challenge: String? = null): JSONObject? = withContext(Dispatchers.IO) {
        try {
            val auth = FirebaseAuth.getInstance()
            val user = auth.currentUser?.takeIf { it.uid == uid } ?: return@withContext null
            val token = Tasks.await(user.getIdToken(action == "erase"), 10, TimeUnit.SECONDS).token
            if (token.isNullOrBlank() || auth.currentUser?.uid != uid) return@withContext null
            val base = requireNotNull(aiWorkerUri(BuildConfig.GEMINI_BASE_URL))
            val builder = Request.Builder().url(base.resolve("v1/ai-consent/" + action).toString())
                .header("Authorization", "Bearer " + token)
                .header("Cache-Control", "no-store")
            if (policy != null) builder.header("X-Nano-AI-Policy", policy)
            if (challenge != null) builder.header("X-Catbit-Challenge", challenge)
            if (action != "status") builder.post(ByteArray(0).toRequestBody())
            client.newCall(builder.build()).execute().use { response ->
                if (response.code != 200 || auth.currentUser?.uid != uid) return@withContext null
                JSONObject(response.peekBody(8192).string())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun syncWithdrawal(prefs: SharedPreferences, uid: String): Boolean = lock.withLock {
        if (!pending(prefs, uid)) return@withLock true
        val result = request(uid, "revoke") ?: return@withLock false
        if (result.opt("active") != false) return@withLock false
        prefs.edit().remove(pendingKey(uid)).commit()
    }

    suspend fun grant(prefs: SharedPreferences, uid: String, policy: String, identity: String): Boolean =
        lock.withLock {
            if (policy.isBlank() || pending(prefs, uid) || CloudRoutes.identity(uid) != policy)
                return@withLock false
            val nonce = request(uid, "prepare", policy)?.optString("challenge").orEmpty()
            if (nonce.isBlank() || CloudRoutes.identity(uid) != policy) return@withLock false
            // If Android closes before the response arrives, revoke the uncertain grant on next sync.
            if (!blockLocally(prefs, uid)) return@withLock false
            val result = request(uid, "grant", policy, nonce) ?: return@withLock false
            if (result.opt("active") != true || result.optString("policy") != policy ||
                CloudRoutes.identity(uid) != policy || FirebaseAuth.getInstance().currentUser?.uid != uid)
                return@withLock false
            val saved = prefs.edit().remove(pendingKey(uid)).putString("consent_identity", identity).commit()
            if (!saved) blockLocally(prefs, uid)
            saved
        }

    suspend fun status(uid: String): JSONObject? = request(uid, "status")

    suspend fun eraseAccount(uid: String, prefs: SharedPreferences): Boolean = lock.withLock {
        if (!blockLocally(prefs, uid)) return@withLock false
        if (request(uid, "erase")?.opt("erased") != true) return@withLock false
        prefs.edit().remove(pendingKey(uid)).commit()
    }
}
