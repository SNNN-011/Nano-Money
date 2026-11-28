package com.example.ui.onboarding

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingHostTest {
    @Test
    fun target_dihitung_terhadap_origin_host_bukan_layar() {
        val safeHost = Rect(24f, 40f, 384f, 680f)
        assertEquals(Rect(16f, 560f, 96f, 612f),
            onboardingLocalTarget(safeHost, Rect(40f, 600f, 120f, 652f)))
    }

    @Test
    fun anchor_hilang_atau_di_luar_area_aman_memakai_fallback() {
        val dialogHost = Rect(32f, 160f, 392f, 632f)
        assertNull(onboardingLocalTarget(dialogHost, null))
        assertNull(onboardingLocalTarget(dialogHost, Rect(52f, 640f, 350f, 682f)))
        assertNull(onboardingLocalTarget(dialogHost, Rect(52f, 608f, 350f, 642f)))
        assertEquals(Rect(20f, 392f, 318f, 434f),
            onboardingLocalTarget(dialogHost, Rect(52f, 552f, 350f, 594f)))
    }

    @Test
    fun anchor_baru_dicari_setelah_tab_tujuan_aktif() {
        assertTrue(onboardingStepTabActive(OnboardingStep.ADD_TRANSACTION, "TRANSAKSI_BARU"))
        assertTrue(onboardingStepTabActive(OnboardingStep.SEED_DATA, "BERANDA"))
        assertFalse(onboardingStepTabActive(OnboardingStep.ADD_TRANSACTION, "BERANDA"))
        assertFalse(onboardingStepTabActive(OnboardingStep.SEED_DATA, null))
        assertFalse(onboardingStepTabActive(OnboardingStep.SAVE, "EKSPOR_IMPOR_LAMA"))
    }
}
