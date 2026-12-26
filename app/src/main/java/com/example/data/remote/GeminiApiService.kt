package com.example.data.remote

import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Path
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import com.google.firebase.auth.FirebaseAuth
import com.google.android.gms.tasks.Tasks

@JsonClass(generateAdapter = true)
data class InlineData(
    val mimeType: String,
    val data: String
)

@JsonClass(generateAdapter = true)
data class GeminiPart(
    val text: String? = null,
    val inlineData: InlineData? = null
)

@JsonClass(generateAdapter = true)
data class GeminiContent(
    val role: String? = null,
    val parts: List<GeminiPart>
)

@JsonClass(generateAdapter = true)
data class GeminiSchemaItem(
    val type: String,
    val description: String? = null,
    val nullable: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class GeminiSchemaOptions(
    val type: String,
    val description: String? = null,
    val properties: Map<String, GeminiSchemaItem>? = null,
    val required: List<String>? = null,
    val nullable: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class GeminiGenerationConfig(
    val responseMimeType: String? = null,
    val responseSchema: GeminiSchemaOptions? = null,
    val temperature: Double? = null
)

@JsonClass(generateAdapter = true)
data class GeminiRequest(
    val contents: List<GeminiContent>,
    val systemInstruction: GeminiContent? = null,
    val generationConfig: GeminiGenerationConfig? = null
)

@JsonClass(generateAdapter = true)
data class GeminiCandidateContent(
    val parts: List<GeminiPart>?
)

@JsonClass(generateAdapter = true)
data class GeminiCandidate(
    val content: GeminiCandidateContent?
)

@JsonClass(generateAdapter = true)
data class GeminiResponse(
    val candidates: List<GeminiCandidate>?
)

@JsonClass(generateAdapter = true)
data class ExtractionResult(
    val description: String? = null,
    val amount: Long? = null,
    val type: String? = null,
    val category: String? = null,
    val date: Long? = null,
    val notes: String? = null,
    val error: String? = null,
    val pertanyaan: String? = null,
    val emoji: String? = null
)

internal fun aiWorkerUri(value: String): URI? {
    val uri = runCatching { URI(value.trim().trim('"')) }.getOrNull() ?: return null
    val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true) || uri.userInfo != null ||
        uri.query != null || uri.fragment != null || host == "googleapis.com" ||
        host.endsWith(".googleapis.com") || host in setOf("example.com", "localhost") ||
        host.contains("your-cloudflare-worker-url")
    ) return null
    return uri.normalize()
}

interface GeminiApiService {
    @POST("v1beta/models/{alias}:generateContent")
    suspend fun generateContent(
        @Path("alias") alias: String,
        @Body request: GeminiRequest
    ): GeminiResponse
}

object GeminiClient {
    val service: GeminiApiService by lazy {
        val endpoint = requireNotNull(aiWorkerUri(com.example.BuildConfig.GEMINI_BASE_URL)) {
            "AI Cloud belum memiliki alamat Worker HTTPS yang valid."
        }
        val client = OkHttpClient.Builder()
            .connectionPool(CloudRoutes.connectionPool)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor { chain ->
                val auth = FirebaseAuth.getInstance()
                val user = auth.currentUser ?: throw IOException("Sesi Firebase tidak tersedia.")
                val token = try {
                    Tasks.await(user.getIdToken(false), 10, TimeUnit.SECONDS).token
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("Autentikasi dibatalkan.", e)
                } catch (e: Exception) {
                    throw IOException("Token Firebase tidak tersedia.", e)
                }
                if (token.isNullOrBlank() || auth.currentUser?.uid != user.uid) {
                    throw IOException("Sesi Firebase berubah.")
                }
                val policy = CloudRoutes.identity(user.uid)
                val prefs = com.example.util.SecurePrefsHelper.getEncryptedPrefs(
                    com.google.firebase.FirebaseApp.getInstance().applicationContext, "ai_cloud_consent_prefs"
                )
                if (policy.isBlank() || ConsentClient.pending(prefs, user.uid) || !com.example.ui.chat.AiCloudConsent.isGranted(
                    prefs.getString("consent_identity", null), user.uid,
                    policy, com.example.BuildConfig.GEMINI_BASE_URL
                )) throw IOException("Izin AI Cloud belum tersedia atau sudah dicabut.")
                val request = chain.request().newBuilder()
                    .header("X-Nano-AI-Policy", policy)
                    .header("Authorization", "Bearer $token")
                    .build()
                chain.proceed(request)
            }
            .build()

        Retrofit.Builder()
            .baseUrl(endpoint.toASCIIString().trimEnd('/') + "/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(GeminiApiService::class.java)
    }
}
