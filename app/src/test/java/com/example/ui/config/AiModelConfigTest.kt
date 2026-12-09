package com.example.ui.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Aplikasi mengirim alias logis, bukan id model provider; pemetaan ke
 * provider+model adalah tugas Worker (`getProviderRoutes` di
 * `cloudflare-worker/src/providers.js`). Alias harus tetap lolos sebagai
 * segmen model pada path `/v1beta/models/<alias>:generateContent`.
 */
class AiModelConfigTest {

    @Test
    fun `app_hanya_mengirim_satu_alias_per_tugas`() {
        assertEquals(listOf(AiModelConfig.CHAT_MODEL), AiModelConfig.modelsToTry())
        assertEquals(listOf(AiModelConfig.RECEIPT_MODEL), AiModelConfig.receiptModelsToTry())
        assertEquals(1, AiModelConfig.modelsToTry().size)
        assertEquals(1, AiModelConfig.receiptModelsToTry().size)
    }

    @Test
    fun `alias_chat_dan_struk_berbeda_dan_bukan_id_provider`() {
        assertEquals("nano-chat", AiModelConfig.CHAT_MODEL)
        assertEquals("nano-receipt", AiModelConfig.RECEIPT_MODEL)
        assertFalse(AiModelConfig.CHAT_MODEL == AiModelConfig.RECEIPT_MODEL)
        // Id model Gemini lama tidak boleh lagi dikirim apa adanya oleh app.
        val idProviderLama = setOf("gemma-4-31b-it", "gemini-3.1-flash-lite", "gemini-3.5-flash-lite")
        assertFalse(AiModelConfig.CHAT_MODEL in idProviderLama)
        assertFalse(AiModelConfig.RECEIPT_MODEL in idProviderLama)
    }

    @Test
    fun `alias_lolos_ke_worker_sebagai_model_path`() {
        (AiModelConfig.modelsToTry() + AiModelConfig.receiptModelsToTry()).forEach { alias ->
            assertTrue("alias kosong", alias.isNotBlank())
            assertEquals("alias tidak boleh punya spasi", alias.trim(), alias)
            assertTrue(
                "path /v1beta/models/$alias tidak valid",
                alias.matches(Regex("[A-Za-z0-9._-]+"))
            )
        }
    }

    @Test
    fun `timeout_percobaan_cukup_untuk_rantai_worker_tapi_tetap_terbatas`() {
        // Worker: 8 detik per panggilan x 2 percobaan, plus perpindahan model.
        // Jadi batas aplikasi harus di atas itu, tapi tidak boleh 30 detik lagi
        // seperti dulu karena itu membuat layar menggantung.
        assertTrue(AiModelConfig.ATTEMPT_TIMEOUT_MS >= 18_000L)
        assertTrue(AiModelConfig.ATTEMPT_TIMEOUT_MS <= 25_000L)
    }
}
