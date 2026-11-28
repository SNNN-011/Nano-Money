package com.example.ui.onboarding

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Klasifikasi instalasi disimpan sekali; status terminal tidak boleh hilang
 * hanya karena proses mati, replay, atau versi record naik.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OnboardingPreferencesTest {

    private lateinit var context: Context
    private lateinit var rawPrefs: SharedPreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        rawPrefs = context.getSharedPreferences("onboarding_prefs", Context.MODE_PRIVATE)
        rawPrefs.edit().clear().commit()
    }

    @After
    fun tearDown() {
        rawPrefs.edit().clear().commit()
    }

    @Test
    fun `sebelum_initialize_tidak_pernah_auto_start`() {
        val prefs = OnboardingPreferences(context)

        assertFalse(prefs.shouldAutoStart())
        assertNull(prefs.outcome())
    }

    @Test
    fun `instalasi_baru_belum_terminal_boleh_auto_start`() = runBlocking {
        val prefs = OnboardingPreferences(context)

        assertTrue(prefs.initialize(hasExistingInstall = false))
        assertTrue(prefs.shouldAutoStart())
        assertNull(prefs.outcome())
    }

    @Test
    fun `pengguna_lama_tidak_pernah_auto_start`() = runBlocking {
        val prefs = OnboardingPreferences(context)
        prefs.initialize(hasExistingInstall = true)

        assertFalse(prefs.shouldAutoStart())
    }

    @Test
    fun `klasifikasi_baru_bertahan_walau_initialize_dipanggil_lagi_dengan_lama`() = runBlocking {
        OnboardingPreferences(context).initialize(hasExistingInstall = false)
        OnboardingPreferences(context).initialize(hasExistingInstall = true)

        assertTrue(OnboardingPreferences(context).shouldAutoStart())
    }

    @Test
    fun `pengguna_lama_tetap_lama_walau_initialize_dipanggil_lagi_dengan_baru`() = runBlocking {
        OnboardingPreferences(context).initialize(hasExistingInstall = true)
        OnboardingPreferences(context).initialize(hasExistingInstall = false)

        assertFalse(OnboardingPreferences(context).shouldAutoStart())
    }

    @Test
    fun `selesai_mencatat_terminal_dan_menghentikan_auto_start`() = runBlocking {
        val prefs = OnboardingPreferences(context)
        prefs.initialize(hasExistingInstall = false)

        prefs.finish(OnboardingOutcome.COMPLETED, isReplay = false)

        val restarted = OnboardingPreferences(context)
        assertEquals(OnboardingOutcome.COMPLETED, restarted.outcome())
        assertFalse(restarted.shouldAutoStart())
    }

    @Test
    fun `keluar_awal_mencatat_skip_sebagai_terminal`() = runBlocking {
        val prefs = OnboardingPreferences(context)
        prefs.initialize(hasExistingInstall = false)

        prefs.finish(OnboardingOutcome.SKIPPED, isReplay = false)

        val restarted = OnboardingPreferences(context)
        assertEquals(OnboardingOutcome.SKIPPED, restarted.outcome())
        assertFalse(restarted.shouldAutoStart())
    }

    @Test
    fun `replay_tidak_menulis_status_terminal`() = runBlocking {
        val prefs = OnboardingPreferences(context)
        prefs.initialize(hasExistingInstall = false)

        prefs.finish(OnboardingOutcome.SKIPPED, isReplay = true)

        assertNull(prefs.outcome())
        assertTrue(prefs.shouldAutoStart())
    }

    @Test
    fun `replay_tidak_menimpa_hasil_pertama`() = runBlocking {
        val prefs = OnboardingPreferences(context)
        prefs.initialize(hasExistingInstall = false)
        prefs.finish(OnboardingOutcome.COMPLETED, isReplay = false)

        prefs.finish(OnboardingOutcome.SKIPPED, isReplay = true)

        assertEquals(OnboardingOutcome.COMPLETED, prefs.outcome())
    }

    @Test
    fun `finish_berulang_tidak_menimpa_hasil_pertama`() = runBlocking {
        val prefs = OnboardingPreferences(context)
        prefs.initialize(hasExistingInstall = false)
        prefs.finish(OnboardingOutcome.COMPLETED, isReplay = false)

        prefs.finish(OnboardingOutcome.SKIPPED, isReplay = false)

        assertEquals(OnboardingOutcome.COMPLETED, prefs.outcome())
    }

    @Test
    fun `instalasi_baru_yang_sudah_terminal_tidak_mulai_lagi`() = runBlocking {
        val prefs = OnboardingPreferences(context)
        prefs.initialize(hasExistingInstall = false)
        prefs.finish(OnboardingOutcome.SKIPPED, isReplay = false)

        OnboardingPreferences(context).initialize(hasExistingInstall = false)

        assertFalse(OnboardingPreferences(context).shouldAutoStart())
    }

    @Test
    fun `initialize_menulis_klasifikasi_ke_disk_sebelum_kembali`() = runBlocking {
        val prefs = OnboardingPreferences(context)

        assertTrue(prefs.initialize(hasExistingInstall = false))

        val xml = File(context.dataDir, "shared_prefs/onboarding_prefs.xml")
        assertTrue("prefs harus sudah tertulis ke disk setelah initialize", xml.exists())
        val content = xml.readText()
        assertTrue(content.contains("name=\"initialized\" value=\"true\""))
        assertTrue(content.contains("name=\"fresh_install\" value=\"true\""))
    }

    @Test
    fun `mark_existing_install_mengoreksi_klasifikasi_setelah_launch`() = runBlocking {
        val prefs = OnboardingPreferences(context)
        prefs.initialize(hasExistingInstall = false)
        assertTrue(prefs.shouldAutoStart())

        assertTrue(prefs.markExistingInstall())

        assertFalse(prefs.shouldAutoStart())
        assertNull(prefs.outcome())
    }

    @Test
    fun `mark_existing_install_tanpa_initialize_tetap_pengguna_lama`() = runBlocking {
        val prefs = OnboardingPreferences(context)

        assertTrue(prefs.markExistingInstall())

        assertFalse(prefs.shouldAutoStart())
        assertFalse(OnboardingPreferences(context).shouldAutoStart())
    }

    @Test
    fun `mark_existing_install_tidak_mengubah_outcome_terminal`() = runBlocking {
        val prefs = OnboardingPreferences(context)
        prefs.initialize(hasExistingInstall = false)
        prefs.finish(OnboardingOutcome.SKIPPED, isReplay = false)

        assertTrue(prefs.markExistingInstall())

        assertEquals(OnboardingOutcome.SKIPPED, prefs.outcome())
        assertFalse(prefs.shouldAutoStart())
    }

    @Test
    fun `status_terminal_dari_versi_record_lama_tetap_berlaku`() {
        // Mensimulasikan record yang ditulis build lama (versi 0) supaya kenaikan
        // versi record tidak dianggap "belum onboarding" dan tour tidak muncul lagi.
        rawPrefs.edit()
            .putBoolean("initialized", true)
            .putBoolean("fresh_install", true)
            .putString("outcome", OnboardingOutcome.COMPLETED.name)
            .putInt("terminal_version", 0)
            .commit()

        val prefs = OnboardingPreferences(context)

        assertEquals(OnboardingOutcome.COMPLETED, prefs.outcome())
        assertFalse(prefs.shouldAutoStart())
    }
}
