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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * Tes perangkat untuk overlay. Dijalankan hanya bila ada emulator terisolasi;
 * jangan pernah menjalankan ini di HP pengguna.
 */
@RunWith(AndroidJUnit4::class)
class OnboardingTourTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun langkah_pertama_dan_terakhir_menampilkan_progress_serta_tombol_yang_tepat() {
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

        compose.onNodeWithTag(OnboardingOverlayTags.TITLE).assertTextEquals("Tambah manual")
        compose.onNodeWithTag(OnboardingOverlayTags.PROGRESS).assertTextEquals("1 dari 9")
        compose.onNodeWithTag(OnboardingOverlayTags.NEXT).assertTextEquals("Lanjut")
        compose.onNodeWithTag(OnboardingOverlayTags.PREVIOUS).assertDoesNotExist()
    }

    @Test
    fun langkah_terakhir_menampilkan_selesai_dan_tombol_kembali() {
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
    fun tombol_kembali_lanjut_dan_lewati_memanggil_callback() {
        val previous = AtomicInteger()
        val next = AtomicInteger()
        val skip = AtomicInteger()

        compose.setContent {
            MaterialTheme {
                OnboardingOverlay(
                    step = OnboardingStep.DASHBOARD,
                    target = null,
                    onPrevious = { previous.incrementAndGet() },
                    onNext = { next.incrementAndGet() },
                    onSkip = { skip.incrementAndGet() },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        compose.onNodeWithTag(OnboardingOverlayTags.PREVIOUS).performClick()
        compose.onNodeWithTag(OnboardingOverlayTags.NEXT).performClick()
        compose.onNodeWithTag(OnboardingOverlayTags.SKIP).performClick()
        compose.waitForIdle()

        assertEquals(1, previous.get())
        assertEquals(1, next.get())
        assertEquals(1, skip.get())
    }

    @Test
    fun target_null_tetap_operabel() {
        val next = AtomicInteger()
        setHostContent(step = OnboardingStep.CHAT, target = { null }, onNext = { next.incrementAndGet() })

        compose.onNodeWithTag(OnboardingOverlayTags.BALLOON).assertIsDisplayed()
        compose.onNodeWithTag(OnboardingOverlayTags.NEXT).performClick()
        compose.waitForIdle()

        assertEquals(1, next.get())
    }

    @Test
    fun tap_di_dalam_lubang_tidak_menembus_ke_layar_dasar() {
        val screenClicks = AtomicInteger()
        setHostContent(
            step = OnboardingStep.ADD_TRANSACTION,
            onClickUnderlying = { screenClicks.incrementAndGet() }
        )

        compose.onNodeWithTag(HOST).performTouchInput { click(center) }
        compose.waitForIdle()

        assertEquals(0, screenClicks.get())
    }

    private fun setHostContent(
        step: OnboardingStep,
        target: (Rect) -> Rect? = { it },
        onClickUnderlying: () -> Unit = {},
        onNext: () -> Unit = {}
    ) {
        compose.setContent {
            MaterialTheme {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, baseDensity.fontScale)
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
                            onPrevious = {},
                            onNext = onNext,
                            onSkip = {},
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
