package com.example.ui.chat

import com.example.data.remote.CloudRoute
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MobilePolicyTest {
    private fun policy(provider: String, model: String, rev: String = "1") = JSONObject()
        .put("provider",provider).put("model",model).put("revision",rev + "_0123456789abcdef0123")
        .put("policy","${com.example.BuildConfig.AI_POLICY}:$provider:$model:${rev}_0123456789abcdef0123")
        .put("profile", JSONObject()
            .put("name", if (provider == "vikey") "Vikey → DeepSeek" else "DeepSeek langsung")
            .put("processing","Lokasi").put("retention","Retensi")
            .put("consent","Bukti izin").put("training","Pelatihan").put("deletion","Penghapusan"))

    @Test fun withdrawalBlocksImmediatelyAndIsScopedToTheSignedInAccount() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("consent-test", 0)
        prefs.edit().putString("consent_identity", "existing").commit()
        val client = com.example.data.remote.ConsentClient
        assertTrue(client.blockLocally(prefs, "user-a"))
        assertNull(prefs.getString("consent_identity", null))
        assertTrue(client.pending(prefs, "user-a"))
        assertFalse(client.pending(prefs, "user-b"))
        assertTrue(client.pending(context.getSharedPreferences("consent-test", 0), "user-a"))
    }

    @Test fun routeAndRevisionRequireFreshConsent() {
        val base = com.example.BuildConfig.GEMINI_BASE_URL
        val model = "deepseek/deepseek-v4.1-flash"
        val route = CloudRoute.parse("test",policy("vikey",model))
        val saved = AiCloudConsent.identity("test",route.policy,base)
        assertTrue(AiCloudConsent.isGranted(saved,"test",route.policy,base))
        for (other in listOf(policy("deepseek","deepseek-flash"),policy("vikey",model,"2"),policy("vikey","deepseek/deepseek-flash"))) {
            assertFalse(AiCloudConsent.isGranted(saved,"test",CloudRoute.parse("test",other).policy,base))
        }
        assertFalse(AiCloudConsent.isGranted(saved,"other",route.policy,base))
        assertFalse(AiCloudConsent.isGranted(saved,"test","Google Gemini",base))
    }
    @Test fun disclosureMustMatchRouteAndBeComplete() {
        val value = policy("deepseek","deepseek-flash")
        val base = listOf("Lokasi","Retensi","Pelatihan","Penghapusan")
        assertEquals(if (com.example.BuildConfig.FLAVOR == "production") base + "Bukti izin" else base,
            CloudRoute.parse("u",value).notice)
        val profile = value.getJSONObject("profile")
        profile.put("name","Vikey → DeepSeek")
        assertTrue(runCatching { CloudRoute.parse("u",value) }.isFailure)
        profile.put("name","DeepSeek langsung").remove("retention")
        assertTrue(runCatching { CloudRoute.parse("u",value) }.isFailure)
        if (com.example.BuildConfig.FLAVOR == "production") {
            value.remove("profile")
            assertTrue(runCatching { CloudRoute.parse("u",value) }.isFailure)
        }
    }
    @Test fun consentNoticeIsMandatoryInProduction() {
        if (com.example.BuildConfig.FLAVOR != "production") return
        for (notice in listOf(null, "  ", "bad\nnotice", 90)) {
            val data = policy("vikey","deepseek/deepseek-v4.1-flash")
            data.getJSONObject("profile").put("consent",notice)
            assertTrue(runCatching { CloudRoute.parse("u",data) }.isFailure)
        }
    }
    @Test fun rejectUnknownOrMismatchedDisclosure() {
        for (value in listOf(policy("vikey","other"),policy("auto","deepseek-flash"),
            policy("deepseek","deepseek-flash").put("policy","old"),policy("vikey","deepseek/deepseek-x",""))) {
            assertTrue(runCatching { CloudRoute.parse("test",value) }.isFailure)
        }
    }
}
