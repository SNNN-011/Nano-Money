package com.example.util

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PinUpgradeTest {
    @Test
    fun legacyHashWithoutIterationsSurvivesUpgradeAndChange() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("pin_prefs", Context.MODE_PRIVATE)
        val salt = PinUtils.generateSalt()
        val old = (100000..499999).random().toString()
        val next = (500000..999999).random().toString()
        prefs.edit().clear().putBoolean("pin_enabled", true)
            .putString("pin_salt", salt)
            .putString("pin_hash", PinUtils.hashPin(old, salt, 310_000)).commit()
        assertTrue(PinUtils.isPinEnabled(ctx))
        assertFalse(PinUtils.verifyPin(ctx, next))
        assertTrue(PinUtils.verifyPin(ctx, old))
        assertFalse(prefs.contains("pin_iterations"))
        PinUtils.changePin(ctx, next)
        assertEquals(100_000, prefs.getInt("pin_iterations", 0))
        assertFalse(PinUtils.verifyPin(ctx, old))
        assertTrue(PinUtils.verifyPin(ctx, next))
    }
}
