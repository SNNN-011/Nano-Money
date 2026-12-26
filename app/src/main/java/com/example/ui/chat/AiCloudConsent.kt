package com.example.ui.chat

import com.example.data.remote.aiWorkerUri
import java.util.Locale

internal object AiCloudConsent {
    fun providers(raw: String): List<String> = raw.split(',')
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinctBy { it.lowercase(Locale.ROOT) }

    fun identity(uid: String?, rawProviders: String, rawBaseUrl: String): String? {
        val userId = uid?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val providers = providers(rawProviders)
        if (providers.isEmpty()) return null

        val uri = aiWorkerUri(rawBaseUrl) ?: return null

        val versionedProviders = providers.sortedBy { it.lowercase(Locale.ROOT) }.joinToString("\u0000")
        return "v2:${com.example.BuildConfig.AI_POLICY}:$userId:${uri.normalize()}:$versionedProviders"
    }

    fun isGranted(storedIdentity: String?, uid: String?, rawProviders: String, rawBaseUrl: String): Boolean =
        identity(uid, rawProviders, rawBaseUrl)?.let { it == storedIdentity } == true
}
