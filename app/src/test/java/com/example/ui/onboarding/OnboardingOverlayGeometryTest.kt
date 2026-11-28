package com.example.ui.onboarding

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes murni untuk geometri overlay. Tidak membutuhkan perangkat, emulator,
 * atau Robolectric sehingga dapat dijalankan offline lebih dulu (RED) sebelum
 * komposisi UI dibuat.
 */
class OnboardingOverlayGeometryTest {

    private val host = Size(width = 1000f, height = 2000f)

    @Test
    fun target_null_tidak_membuat_lubang() {
        assertNull(clampSpotlightRect(target = null, hostSize = host, paddingPx = 8f))
    }

    @Test
    fun target_tidak_valid_tidak_membuat_lubang() {
        assertNull(
            clampSpotlightRect(
                target = Rect(Float.NaN, 10f, 20f, 20f),
                hostSize = host,
                paddingPx = 8f
            )
        )
        assertNull(
            clampSpotlightRect(
                target = Rect(10f, 10f, 10f, 20f),
                hostSize = host,
                paddingPx = 8f
            )
        )
        assertNull(
            clampSpotlightRect(
                target = Rect(1200f, 2100f, 1300f, 2200f),
                hostSize = host,
                paddingPx = 8f
            )
        )
    }

    @Test
    fun lubang_diperluas_padding_lalu_dibatasi_ke_host() {
        val hole = clampSpotlightRect(
            target = Rect(0f, 100f, 100f, 200f),
            hostSize = host,
            paddingPx = 8f
        )

        assertEquals(0f, hole!!.left, 0.001f)
        assertEquals(92f, hole.top, 0.001f)
        assertEquals(108f, hole.right, 0.001f)
        assertEquals(208f, hole.bottom, 0.001f)
    }

    @Test
    fun target_yang_menempel_di_tepi_host_tetap_di_dalam_host() {
        val hole = clampSpotlightRect(
            target = Rect(940f, 1940f, 1000f, 2000f),
            hostSize = host,
            paddingPx = 8f
        )

        assertEquals(1000f, hole!!.right, 0.001f)
        assertEquals(2000f, hole.bottom, 0.001f)
        assertTrue(hole.left >= 0f)
        assertTrue(hole.top >= 0f)
    }

    @Test
    fun balon_di_atas_untuk_target_navigasi_di_dasar() {
        val hole = Rect(100f, 1800f, 900f, 1900f)
        val gap = 12f
        val margin = 16f
        val maxHeight = balloonMaxHeight(
            hostSize = host,
            hole = hole,
            gapPx = gap,
            marginPx = margin,
            minUsablePx = 180f
        )
        val top = balloonTop(
            hostSize = host,
            hole = hole,
            balloonHeightPx = 300f,
            gapPx = gap,
            marginPx = margin
        )

        assertTrue(maxHeight >= 1000f)
        assertTrue("balon harus di atas target", top + 300f <= hole.top - gap + 0.001f)
        assertTrue(top >= margin)
    }

    @Test
    fun balon_di_bawah_bila_hanya_sisi_bawah_yang_muat() {
        val hole = Rect(100f, 100f, 900f, 180f)
        val gap = 12f
        val margin = 16f
        val top = balloonTop(
            hostSize = host,
            hole = hole,
            balloonHeightPx = 600f,
            gapPx = gap,
            marginPx = margin
        )

        assertEquals(hole.bottom + gap, top, 0.001f)
        assertTrue(top + 600f <= host.height - margin)
    }

    @Test
    fun balon_tetap_di_dalam_host_saat_konten_lebih_tinggi_dari_ruang_sisi() {
        val hole = Rect(100f, 900f, 900f, 1100f)
        val gap = 12f
        val margin = 16f
        val maxHeight = balloonMaxHeight(
            hostSize = host,
            hole = hole,
            gapPx = gap,
            marginPx = margin,
            minUsablePx = 180f
        )
        val tinggiPenuh = maxHeight
        val top = balloonTop(
            hostSize = host,
            hole = hole,
            balloonHeightPx = tinggiPenuh,
            gapPx = gap,
            marginPx = margin
        )

        assertTrue(top >= margin)
        assertTrue(top + tinggiPenuh <= host.height - margin + 0.001f)
    }
}
