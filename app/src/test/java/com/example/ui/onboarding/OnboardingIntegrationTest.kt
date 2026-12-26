package com.example.ui.onboarding

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import com.example.util.BackupHelper
import com.example.util.RestoreSyncMarker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OnboardingIntegrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun gate_onboarding_menunggu_splash_izin_warning_dan_pin() {
        val gate = OnboardingGate(splashFinished = true, permissionResolved = true,
            pinUnlocked = true, warningResolved = true)
        assertFalse(gate.copy(splashFinished = false).ready)
        assertFalse(gate.copy(permissionResolved = false).ready)
        assertFalse(gate.copy(pinUnlocked = false).ready)
        assertFalse(gate.copy(warningResolved = false).ready)
        assertTrue(gate.ready)
    }

    @Test
    fun klasifikasi_tidak_durabel_menahan_auto_start_meski_prefs_masih_eligible() {
        val gate = OnboardingGate(true, true, true, true)
        assertFalse(gate.canAutoStart(durable = false, eligible = true))
        assertFalse(gate.canAutoStart(durable = true, eligible = false))
        assertFalse(gate.copy(permissionResolved = false).canAutoStart(durable = true, eligible = true))
        assertTrue(gate.canAutoStart(durable = true, eligible = true))
    }

    @Test
    fun install_fresh_tetap_fresh_setelah_db_terbuat_tetapi_restore_mematikan_auto_start() = runBlocking {
        val store = OnboardingPreferences(context)
        assertTrue(initializeOnboardingStore(store, existing = false, restored = false))
        assertTrue(store.shouldAutoStart())
        assertTrue(initializeOnboardingStore(store, existing = true, restored = false))
        assertTrue(store.shouldAutoStart())
        assertTrue(initializeOnboardingStore(store, existing = true, restored = true))
        assertFalse(store.shouldAutoStart())
    }

    @Test
    fun marker_restore_sudah_ada_di_xml_sebelum_antrian_apply_berjalan() = runBlocking {
        val store = OnboardingPreferences(context)
        assertTrue(store.initialize(hasExistingInstall = false))
        // Gunakan prefs dan disk asli, tetapi tunda apply supaya regresi ini tidak bergantung timing.
        var pendingApply: (() -> Unit)? = null
        val delayedApplyContext = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val prefs = super.getSharedPreferences(name, mode)
                return object : SharedPreferences by prefs {
                    override fun edit(): SharedPreferences.Editor {
                        val editor = prefs.edit()
                        return object : SharedPreferences.Editor by editor {
                            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor {
                                editor.putBoolean(key, value)
                                return this
                            }

                            override fun apply() {
                                pendingApply = editor::apply
                            }
                        }
                    }
                }
            }
        }
        try {
            RestoreSyncMarker.markPending(delayedApplyContext)
            val xml = File(context.dataDir, "shared_prefs/sync_meta.xml")
            assertTrue("Marker wajib ada di disk sebelum restart", xml.isFile)
            assertTrue(xml.readText().contains("name=\"restore_pending\" value=\"true\""))
            assertTrue(initializeOnboardingStore(store, existing = true, restored = RestoreSyncMarker.isPending(context)))
            assertFalse(store.shouldAutoStart())
            assertNull(store.outcome())
        } finally {
            pendingApply?.invoke()
        }
    }

    @Test
    fun replay_fresh_menulis_penanda_ke_disk_sebelum_sesi_selesai() = runBlocking {
        val store = OnboardingPreferences(context)
        assertTrue(store.initialize(hasExistingInstall = false))
        val controller = OnboardingController()
        controller.startReplay(store::suppressAutoStart)
        assertEquals(OnboardingSession(isReplay = true), controller.session)
        val xml = File(context.dataDir, "shared_prefs/onboarding_prefs.xml")
        assertTrue(xml.readText().contains("name=\"suppressed_auto\" value=\"true\""))
        assertNull(store.outcome())
    }

    @Test
    fun replay_fresh_yang_dilewati_tidak_auto_start_saat_store_dibuka_ulang() = runBlocking {
        val store = OnboardingPreferences(context)
        assertTrue(store.initialize(hasExistingInstall = false))
        val controller = OnboardingController()
        controller.startReplay(store::suppressAutoStart)
        controller.skip(store::finish)
        assertNull(controller.session)
        val restarted = OnboardingPreferences(context)
        assertFalse(restarted.shouldAutoStart())
        assertNull(restarted.outcome())
    }

    @Test
    fun replay_fresh_yang_selesai_tidak_auto_start_saat_store_dibuka_ulang() = runBlocking {
        val store = OnboardingPreferences(context)
        assertTrue(store.initialize(hasExistingInstall = false))
        val controller = OnboardingController()
        controller.startReplay(store::suppressAutoStart)
        val max_iterations = OnboardingStep.entries.size
        repeat(max_iterations) {
            if (controller.session == null) return@repeat
            controller.next(store::finish)
        }
        assertNull(controller.session)
        val restarted = OnboardingPreferences(context)
        assertFalse(restarted.shouldAutoStart())
        assertNull(restarted.outcome())
    }

    @Test
    fun install_lama_tidak_memulai_tur_automatis() = runBlocking {
        val store = OnboardingPreferences(context)
        assertTrue(initializeOnboardingStore(store, existing = true, restored = false))
        assertFalse(store.shouldAutoStart())
    }

    @Test
    fun langkah_dialog_hanya_aktif_di_kategori_dan_kembali_dari_chat_membukanya_lagi() {
        val controller = OnboardingController()
        val outcomes = mutableListOf<OnboardingOutcome>()
        val finish: (OnboardingOutcome, Boolean) -> Unit = { outcome, _ -> outcomes.add(outcome) }
        controller.startAuto()
        assertEquals(OnboardingStep.ADD_TRANSACTION, controller.session?.step)
        controller.next(finish)
        assertEquals(OnboardingStep.DASHBOARD, controller.session?.step)
        controller.next(finish)
        assertEquals(OnboardingStep.MONTHLY_BUDGET, controller.session?.step)
        assertFalse(controller.session.isBudgetPreview)
        controller.next(finish)
        assertTrue(controller.session.isBudgetPreview)
        controller.previous()
        assertFalse(controller.session.isBudgetPreview)
        controller.next(finish)
        controller.next(finish)
        assertEquals(OnboardingStep.RECURRING, controller.session?.step)
        assertFalse(controller.session.isBudgetPreview)
        controller.previous()
        assertTrue(controller.session.isBudgetPreview)
        controller.next(finish)
        controller.next(finish)
        assertEquals(OnboardingStep.CHAT, controller.session?.step)
        controller.next(finish)
        assertEquals(OnboardingStep.CALENDAR, controller.session?.step)
        controller.next(finish)
        assertEquals(OnboardingStep.SAVE, controller.session?.step)
        controller.next(finish)
        assertEquals(OnboardingStep.SEED_DATA, controller.session?.step)
        assertTrue(outcomes.isEmpty())
        controller.next(finish)
        controller.skip(finish)
        assertEquals(listOf(OnboardingOutcome.COMPLETED), outcomes)
        assertNull(controller.session)
    }

    @Test
    fun langkah_tanpa_anchor_dilewati_tanpa_menutup_tur() {
        val controller = OnboardingController()
        val outcomes = mutableListOf<OnboardingOutcome>()
        val finish: (OnboardingOutcome, Boolean) -> Unit = { outcome, _ -> outcomes.add(outcome) }
        controller.startAuto()
        controller.next(finish)
        assertEquals(OnboardingStep.DASHBOARD, controller.session?.step)

        controller.skipUnavailable(finish)

        assertEquals(OnboardingStep.MONTHLY_BUDGET, controller.session?.step)
        assertTrue(outcomes.isEmpty())
    }

    @Test
    fun langkah_data_contoh_tanpa_tombol_menutup_tur_sebagai_selesai() {
        val controller = OnboardingController()
        val outcomes = mutableListOf<OnboardingOutcome>()
        val finish: (OnboardingOutcome, Boolean) -> Unit = { outcome, _ -> outcomes.add(outcome) }
        controller.startAuto()
        repeat(OnboardingStep.entries.size - 1) { controller.next(finish) }
        assertEquals(OnboardingStep.SEED_DATA, controller.session?.step)
        assertEquals(emptyList<OnboardingOutcome>(), outcomes)

        // seed_data_button tidak ada: tombol data contoh hanya muncul tanpa transaksi.
        controller.skipUnavailable(finish)

        assertNull(controller.session)
        assertEquals(listOf(OnboardingOutcome.COMPLETED), outcomes)
    }

    @Test
    fun replay_skip_tidak_mengganti_hasil_awal_dan_tidak_memicu_start_kedua() = runBlocking {
        val store = OnboardingPreferences(context)
        store.finish(OnboardingOutcome.COMPLETED, isReplay = false)
        val controller = OnboardingController()
        controller.startReplay(store::suppressAutoStart)
        assertEquals(OnboardingSession(isReplay = true), controller.session)
        controller.skip(store::finish)
        controller.startAuto()
        assertNull(controller.session)
        assertEquals(OnboardingOutcome.COMPLETED, store.outcome())
    }

    @Test
    fun modal_yang_terbuka_selama_tunggu_anchor_menunda_tur_hingga_ditutup() = runBlocking {
        val controller = OnboardingController()
        var dashboardModalOpen = false
        val canStart = { !dashboardModalOpen }
        controller.startAutoWhenReady(canStart) { dashboardModalOpen = true }
        assertNull(controller.session)
        assertFalse(controller.autoStartClaimed)

        dashboardModalOpen = false
        controller.startAutoWhenReady(canStart) {}
        assertEquals(OnboardingSession(), controller.session)
    }

    @Test
    fun cadangan_tidak_membawa_prefs_onboarding_dan_masih_menerima_prefs_polos_biasa() {
        assertFalse(BackupHelper.canTransferRawPreferences("onboarding_prefs"))
        assertFalse(BackupHelper.canTransferRawPreferences("app_security_prefs"))
        assertFalse(BackupHelper.canTransferRawPreferences("example_local_prefs"))
        assertTrue(BackupHelper.canTransferRawPreferences("app_display_prefs"))
    }
}
