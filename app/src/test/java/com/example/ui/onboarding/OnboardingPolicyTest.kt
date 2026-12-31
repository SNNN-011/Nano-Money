package com.example.ui.onboarding

import com.example.ui.common.TrackerTab
import com.example.ui.onboarding.OnboardingStep.ADD_TRANSACTION
import com.example.ui.onboarding.OnboardingStep.CALENDAR
import com.example.ui.onboarding.OnboardingStep.CATEGORY_BUDGET
import com.example.ui.onboarding.OnboardingStep.CHAT
import com.example.ui.onboarding.OnboardingStep.DASHBOARD
import com.example.ui.onboarding.OnboardingStep.MONTHLY_BUDGET
import com.example.ui.onboarding.OnboardingStep.RECURRING
import com.example.ui.onboarding.OnboardingStep.SAVE
import com.example.ui.onboarding.OnboardingStep.SEED_DATA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Urutan tur onboarding adalah kontrak produk: dua langkah anggaran
 * (bulanan lalu per kategori) harus tetap ada dan tidak boleh tertukar, dan
 * langkah rutin serta data contoh mengapit perpindahan tab.
 */
class OnboardingPolicyTest {

    @Test
    fun `urutan_langkah_persis_termasuk_dua_anggaran`() {
        val expected = listOf(
            ADD_TRANSACTION,
            DASHBOARD,
            MONTHLY_BUDGET,
            CATEGORY_BUDGET,
            RECURRING,
            CHAT,
            CALENDAR,
            SAVE,
            SEED_DATA
        )

        var session = OnboardingSession()
        val seen = mutableListOf(session.step)
        repeat(expected.size - 1) {
            session = session.next()
            seen += session.step
        }

        assertEquals(expected, seen)
    }

    @Test
    fun `next_di_langkah_terakhir_tidak_melewati_akhir`() {
        val after = OnboardingSession(step = SEED_DATA).next()

        assertEquals(SEED_DATA, after.step)
        assertFalse(after.isReplay)
    }

    @Test
    fun `previous_di_langkah_pertama_tidak_melewati_awal`() {
        val before = OnboardingSession(step = ADD_TRANSACTION).previous()

        assertEquals(ADD_TRANSACTION, before.step)
        assertFalse(before.isReplay)
    }

    @Test
    fun `previous_mundur_satu_langkah`() {
        assertEquals(DASHBOARD, OnboardingSession(step = MONTHLY_BUDGET).previous().step)
        assertEquals(RECURRING, OnboardingSession(step = CHAT).previous().step)
        assertEquals(SAVE, OnboardingSession(step = SEED_DATA).previous().step)
    }

    @Test
    fun `replay_tetap_replay_saat_maju_dan_mundur`() {
        val replay = OnboardingSession(step = CATEGORY_BUDGET, isReplay = true)

        assertTrue(replay.next().isReplay)
        assertTrue(replay.previous().isReplay)
        assertTrue(replay.next().next().isReplay)
    }

    @Test
    fun `sesi_biasa_tetap_bukan_replay_saat_navigasi`() {
        assertFalse(OnboardingSession(step = DASHBOARD).next().isReplay)
        assertFalse(OnboardingSession(step = DASHBOARD).previous().isReplay)
    }

    @Test
    fun `default_mulai_dari_tambah_transaksi_bukan_replay`() {
        val session = OnboardingSession()

        assertEquals(ADD_TRANSACTION, session.step)
        assertFalse(session.isReplay)
    }

    @Test
    fun `setiap_langkah_menunjuk_tab_yang_benar`() {
        assertEquals(TrackerTab.BERANDA, ADD_TRANSACTION.requiredTab())
        assertEquals(TrackerTab.BERANDA, DASHBOARD.requiredTab())
        assertEquals(TrackerTab.BERANDA, MONTHLY_BUDGET.requiredTab())
        assertEquals(TrackerTab.BERANDA, CATEGORY_BUDGET.requiredTab())
        assertEquals(TrackerTab.BERANDA, RECURRING.requiredTab())
        assertEquals(TrackerTab.CHAT, CHAT.requiredTab())
        assertEquals(TrackerTab.KALENDER, CALENDAR.requiredTab())
        assertEquals(TrackerTab.KALENDER, SAVE.requiredTab())
        assertEquals(TrackerTab.AKUN, SEED_DATA.requiredTab())
    }

    @Test
    fun `langkah_rutin_tepat_setelah_pratinjau_kategori_di_dashboard`() {
        assertEquals(RECURRING, OnboardingSession(step = CATEGORY_BUDGET).next().step)
        assertEquals(CATEGORY_BUDGET, OnboardingSession(step = RECURRING).previous().step)
        assertEquals(TrackerTab.BERANDA, RECURRING.requiredTab())
        assertEquals(OnboardingAnchorTarget.RECURRING, RECURRING.anchorTarget())

        val copy = onboardingCopy(RECURRING)
        assertEquals("Transaksi rutin", copy.title)
        assertTrue(copy.body.contains("setiap bulan sesuai jadwal"))
    }

    @Test
    fun `langkah_isi_data_contoh_dilewati_bila_tombolnya_tidak_ada`() {
        // Langkah 9 hanya tampil kalau tombol Isi Data Contoh benar-benar terpasang.
        assertTrue(SEED_DATA.isAvailable { it == OnboardingAnchorTarget.SEED_DATA })
        assertFalse(SEED_DATA.isAvailable { false })

        // Langkah dialog tidak butuh anchor layar dasar, jadi selalu boleh tampil.
        assertTrue(CATEGORY_BUDGET.isAvailable { false })

        // Langkah rutin juga wajib punya anchor; jangan tampil tanpa pil Rutin.
        assertTrue(RECURRING.isAvailable { it == OnboardingAnchorTarget.RECURRING })
        assertFalse(RECURRING.isAvailable { false })
    }
}
