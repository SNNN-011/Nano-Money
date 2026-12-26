package com.example.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCloudConsentTest {
    private val baseUrl = "https://ai.example.net/"

    @Test
    fun legacy_consent_is_invalid_after_policy_change() {
        val legacy = "v1:uid-1:${baseUrl}:DeepSeek"
        assertFalse(AiCloudConsent.isGranted(legacy, "uid-1", "DeepSeek", baseUrl))
        assertFalse(AiCloudConsent.isGranted(legacy, null, "DeepSeek", baseUrl))
        val current = AiCloudConsent.identity("uid-1", "DeepSeek", baseUrl)
        assertFalse(AiCloudConsent.isGranted(current, "uid-1", "Google Gemini", baseUrl))
    }

    @Test
    fun consent_is_scoped_to_uid_and_provider_set() {
        val consent = AiCloudConsent.identity("uid-1", "Provider A, Provider B", baseUrl)

        assertTrue(AiCloudConsent.isGranted(consent, "uid-1", "Provider B,Provider A", baseUrl))
        assertFalse(AiCloudConsent.isGranted(consent, "uid-2", "Provider A,Provider B", baseUrl))
        assertFalse(AiCloudConsent.isGranted(consent, "uid-1", "Provider A", baseUrl))
        assertFalse(AiCloudConsent.isGranted(consent, "uid-1", "Provider A, Provider B", "https://other.example.net/"))
        assertNotEquals(
            AiCloudConsent.identity("uid-1", "Provider A", baseUrl),
            AiCloudConsent.identity("uid-1", "Provider B", baseUrl)
        )
    }

    @Test
    fun cloud_is_unavailable_without_disclosure_or_safe_proxy_url() {
        assertNull(AiCloudConsent.identity("uid-1", "", baseUrl))
        assertNull(AiCloudConsent.identity("uid-1", "Provider A", "https://generativelanguage.googleapis.com/"))
        assertNull(AiCloudConsent.identity("uid-1", "Provider A", "not a url"))
        assertNull(AiCloudConsent.identity("uid-1", "Provider A", "https://your-cloudflare-worker-url/"))
    }
}
