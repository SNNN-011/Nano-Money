package com.example.ui.onboarding

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * Tes komposisi overlay lewat Robolectric, tanpa perangkat/emulator.
 *
 * Target selalu dihitung dari ukuran host tes (koordinat relatif), bukan
 * koordinat perangkat tertentu.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class OnboardingOverlayTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun langkah_pertama_menampilkan_progress_dan_tanpa_tombol_kembali() {
        compose.setContent {
            MaterialTheme {
                OnboardingOverlay(
                    step = OnboardingStep.ADD_TRANSACTION,
                    target = null,
                    onPrevious = {},
                    onNext = {},
                    onSkip = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        compose.onNodeWithTag(OnboardingOverlayTags.TITLE).assertTextEquals("Isi sendiri")
        compose.onNodeWithTag(OnboardingOverlayTags.PROGRESS).assertTextEquals("1 dari 9")
        compose.onNodeWithTag(OnboardingOverlayTags.SKIP).assertIsDisplayed()
        compose.onNodeWithTag(OnboardingOverlayTags.NEXT).assertTextEquals("Lanjut")
        compose.onNodeWithTag(OnboardingOverlayTags.PREVIOUS).assertDoesNotExist()
    }

    @Test
    fun langkah_terakhir_menampilkan_progress_selesai_dan_kembali() {
        compose.setContent {
            MaterialTheme {
                OnboardingOverlay(
                    step = OnboardingStep.SEED_DATA,
                    target = null,
                    onPrevious = {},
                    onNext = {},
                    onSkip = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        compose.onNodeWithTag(OnboardingOverlayTags.PROGRESS).assertTextEquals("9 dari 9")
        compose.onNodeWithTag(OnboardingOverlayTags.NEXT).assertTextEquals("Selesai")
        compose.onNodeWithTag(OnboardingOverlayTags.PREVIOUS).assertIsDisplayed()
    }

    @Test
    fun tombol_next_dan_previous_memanggil_callback_masing_masing() {
        val previous = AtomicInteger()
        val next = AtomicInteger()

        compose.setContent {
            MaterialTheme {
                OnboardingOverlay(
                    step = OnboardingStep.DASHBOARD,
                    target = null,
                    onPrevious = { previous.incrementAndGet() },
                    onNext = { next.incrementAndGet() },
                    onSkip = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        compose.onNodeWithTag(OnboardingOverlayTags.PREVIOUS).performClick()
        compose.onNodeWithTag(OnboardingOverlayTags.NEXT).performClick()
        compose.waitForIdle()

        assertEquals(1, previous.get())
        assertEquals(1, next.get())
    }

    @Test
    fun tombol_lewati_memanggil_callback_skip() {
        val skip = AtomicInteger()

        compose.setContent {
            MaterialTheme {
                OnboardingOverlay(
                    step = OnboardingStep.MONTHLY_BUDGET,
                    target = null,
                    onPrevious = {},
                    onNext = {},
                    onSkip = { skip.incrementAndGet() },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        compose.onNodeWithTag(OnboardingOverlayTags.SKIP).performClick()
        compose.waitForIdle()

        assertEquals(1, skip.get())
    }

    @Test
    fun target_null_tetap_operabel() {
        val next = AtomicInteger()
        setHostContent(step = OnboardingStep.CHAT, target = { null }, onNext = { next.incrementAndGet() })

        compose.onNodeWithTag(OnboardingOverlayTags.BALLOON).assertIsDisplayed()
        compose.onNodeWithTag(OnboardingOverlayTags.NEXT).assertIsDisplayed().performClick()
        compose.waitForIdle()

        assertEquals(1, next.get())
    }

    @Test
    fun tap_di_dalam_lubang_tidak_menembus_ke_layar_dasar() {
        val screenClicks = AtomicInteger()
        val next = AtomicInteger()
        setHostContent(
            step = OnboardingStep.ADD_TRANSACTION,
            onClickUnderlying = { screenClicks.incrementAndGet() },
            onNext = { next.incrementAndGet() }
        )

        compose.onNodeWithTag(HOST).performTouchInput { click(center) }
        compose.waitForIdle()

        assertEquals("tap dalam lubang tidak boleh sampai ke layar dasar", 0, screenClicks.get())

        compose.onNodeWithTag(OnboardingOverlayTags.NEXT).performClick()
        compose.waitForIdle()
        assertEquals(1, next.get())
    }

    @Test
    fun kontrol_utama_memiliki_target_sentuh_minimal_48dp_dan_tetap_terlihat_pada_font_besar() {
        setHostContent(step = OnboardingStep.CATEGORY_BUDGET, fontScale = 2f)

        compose.onNodeWithTag(OnboardingOverlayTags.SKIP)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(OnboardingOverlayTags.PREVIOUS)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(OnboardingOverlayTags.NEXT)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)

        val hostBounds = compose.onNodeWithTag(HOST).fetchSemanticsNode().boundsInRoot
        val balloonBounds = compose.onNodeWithTag(OnboardingOverlayTags.BALLOON)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(balloonBounds.top >= hostBounds.top - 1f)
        assertTrue(balloonBounds.bottom <= hostBounds.bottom + 1f)
    }

    @Test
    fun kartu_ringkas_menyisakan_ruang_dan_tidak_menutupi_sorotan() {
        setHostContent(step = OnboardingStep.CATEGORY_BUDGET)

        val balloon = compose.onNodeWithTag(OnboardingOverlayTags.BALLOON).fetchSemanticsNode().boundsInRoot
        val target = compose.onNodeWithTag(UNDERLYING).fetchSemanticsNode().boundsInRoot
        with(compose.density) {
            assertTrue(balloon.width <= 344.dp.toPx())
            assertTrue(balloon.height <= 148.dp.toPx())
            assertTrue(balloon.bottom < target.top)
        }
    }

    @Test
    fun chat_memberi_contoh_dan_meminta_tinjau_sebelum_mencatat() {
        val body = onboardingCopy(OnboardingStep.CHAT).body
        assertTrue(body.contains("Masuk dengan Google"))
        assertTrue(body.contains("beli bakso 15 ribu"))
        assertTrue(body.indexOf("Periksa usulannya").let { it >= 0 && it < body.indexOf("ketuk Catat") })
    }

    @Test
    fun tur_menyebut_tombol_kategori_sesuai_panel_anggaran() {
        val body = onboardingCopy(OnboardingStep.CATEGORY_BUDGET).body
        assertTrue(body.contains("Pilih kategori"))
        assertTrue(body.contains("mengatur batas dan memantau pengeluaran"))
    }

    @Test
    fun salinan_langkah_rutin_dan_data_contoh_tetap_singkat() {
        val rutin = onboardingCopy(OnboardingStep.RECURRING)
        assertEquals("Transaksi rutin", rutin.title)
        assertTrue(rutin.body.contains("otomatis setiap bulan sesuai jadwal"))

        val seed = onboardingCopy(OnboardingStep.SEED_DATA)
        assertEquals("Tambahkan data contoh", seed.title)
        assertTrue(seed.body.contains("Buku harus kosong"))
        assertTrue(seed.body.contains("tab Akun"))
        assertTrue(seed.body.contains(seed.title))
    }

    @Test
    fun dialog_pendek_masih_bisa_digulir_ke_tombol_lanjut_dan_diketuk() {
        val taps = AtomicInteger()
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
                    Box(Modifier.size(280.dp, 128.dp)) {
                        OnboardingOverlay(OnboardingStep.CATEGORY_BUDGET, null, {}, { taps.incrementAndGet() }, {})
                    }
                }
            }
        }
        compose.onNodeWithTag(OnboardingOverlayTags.NEXT).performScrollTo()
            .assertIsDisplayed().assertHeightIsAtLeast(48.dp).performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, taps.get()) }
    }

    private fun setHostContent(
        step: OnboardingStep,
        target: (Rect) -> Rect? = { it },
        fontScale: Float = 1f,
        onClickUnderlying: () -> Unit = {},
        onPrevious: () -> Unit = {},
        onNext: () -> Unit = {},
        onSkip: () -> Unit = {}
    ) {
        compose.setContent {
            MaterialTheme {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale)
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(HOST)
                    ) {
                        val density = LocalDensity.current
                        val targetWidth = with(density) { 160.dp.toPx() }
                        val targetHeight = with(density) { 56.dp.toPx() }
                        val centered = Rect(
                            left = (constraints.maxWidth - targetWidth) / 2f,
                            top = (constraints.maxHeight - targetHeight) / 2f,
                            right = (constraints.maxWidth + targetWidth) / 2f,
                            bottom = (constraints.maxHeight + targetHeight) / 2f
                        )

                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(160.dp, 56.dp)
                                .testTag(UNDERLYING)
                                .clickable(onClick = onClickUnderlying),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Aksi layar")
                        }

                        OnboardingOverlay(
                            step = step,
                            target = target(centered),
                            onPrevious = onPrevious,
                            onNext = onNext,
                            onSkip = onSkip,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val HOST = "overlay_test_host"
        const val UNDERLYING = "overlay_test_underlying"
    }
}
