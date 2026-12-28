package com.example.util

import com.example.BuildConfig
import com.example.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReleaseFlavorTest {
    @Test fun releaseIncludesNoticesAndProtectsDeviceData() {
        val context = RuntimeEnvironment.getApplication()
        val asset = context.assets.open("third-party-notices.txt").bufferedReader().use { it.readText() }
        assertTrue(listOf("SQLCipher", "Fraunces", "LLVM", "Apache License", "ONNX Runtime").all { it in asset })
        val flags = context.applicationInfo.flags
        assertEquals(0, flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test fun firebaseProjectMatchesInstalledPackage() {
        val context = RuntimeEnvironment.getApplication()
        val project = context.getString(R.string.project_id)
        val base = "com.aistudio.pencatatkeuangan.nnomny"
        when (BuildConfig.FLAVOR) {
            "production" -> {
                assertEquals(base, BuildConfig.APPLICATION_ID)
                assertEquals("nano-money-a44b0", project)
                val declared = context.packageManager.getPackageInfo(
                    context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS
                ).requestedPermissions.orEmpty()
                assertFalse(declared.contains(android.Manifest.permission.CAMERA))
                assertFalse(declared.contains("com.google.android.gms.permission.AD_ID"))
                assertTrue(ReleasePrivacy.hasPrivacyPolicy)
                assertTrue(ReleasePrivacy.hasAccountDeletionPage)
                assertNotEquals(BuildConfig.PRIVACY_POLICY_URL, BuildConfig.ACCOUNT_DELETION_URL)
                assertEquals("prod-v4", BuildConfig.AI_POLICY)
                assertEquals(11, BuildConfig.VERSION_CODE)
                assertEquals("https://catbit.yasin-anr.my.id/privasi/", BuildConfig.PRIVACY_POLICY_URL)
                assertEquals("https://nano-money.yasinhacker135.workers.dev/", BuildConfig.GEMINI_BASE_URL)
            }
            "staging" -> {
                assertEquals("$base.staging", BuildConfig.APPLICATION_ID)
                assertEquals("project-9e61ee1c-c3c3-4ade-b9e", project)
                assertEquals("stage-v1", BuildConfig.AI_POLICY)
                assertTrue(BuildConfig.GEMINI_BASE_URL.startsWith("https://nano-money-deepseek-staging."))
            }
            else -> fail("Unknown flavor")
        }
    }
}
