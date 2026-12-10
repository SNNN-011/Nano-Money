package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pemeriksaan cepat palet mode Terang/Gelap.
 *
 * Tujuannya bukan mengunci nilai warna, melainkan menahan kesalahan yang paling
 * mudah terjadi saat mode gelap ditambahkan: teks yang tak terbaca di atas
 * latarnya sendiri. Ambang mengikuti WCAG: 7:1 untuk teks utama (AAA), 4.5:1
 * untuk teks sekunder (AA), dan 3:1 untuk aksen besar/garis.
 */
class EditorialPaletteTest {

  private fun contrast(a: Color, b: Color): Float {
    val l1 = a.luminance()
    val l2 = b.luminance()
    return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
  }

  private fun assertReadable(palette: EditorialPalette, name: String) {
    assertTrue("$name: teks utama vs latar", contrast(palette.fg, palette.bg) >= 7f)
    assertTrue("$name: teks sekunder vs latar", contrast(palette.fgMuted, palette.bg) >= 4.5f)
    assertTrue("$name: teks di atas kartu", contrast(palette.fg, palette.cardCore) >= 7f)
    assertTrue("$name: aksen vs latar", contrast(palette.accent, palette.bg) >= 3f)
    assertTrue("$name: teks sekunder di atas kartu", contrast(palette.fgMuted, palette.cardCore) >= 4.5f)
  }

  @Test
  fun lightPaletteReadable() = assertReadable(LightEditorialPalette, "Terang")

  @Test
  fun darkPaletteReadable() = assertReadable(DarkEditorialPalette, "Gelap")

  @Test
  fun darkControlsAndSecondaryTextStandOutOnEverySurface() {
    val palette = DarkEditorialPalette
    for (surface in listOf(palette.bg, palette.bgRaised, palette.cardVeil, palette.cardCore)) {
      assertTrue("teks sekunder", contrast(palette.fgMuted, surface) >= 7f)
      assertTrue("bingkai kontrol", contrast(palette.lineStrong, surface) >= 3f)
      for (accent in listOf(palette.accent, palette.accent2, palette.accent3)) {
        assertTrue("teks aksen", contrast(accent, surface) >= 4.5f)
      }
    }
    assertTrue("label tombol utama", contrast(DarkColorScheme.onPrimary, DarkColorScheme.primary) >= 4.5f)
    assertTrue("label tombol hapus", contrast(DarkColorScheme.onError, DarkColorScheme.error) >= 4.5f)
  }

  @Test
  fun bothModesAreDifferent() {
    assertTrue("mode gelap harus ditandai", DarkEditorialPalette.isDark)
    assertTrue("mode terang harus ditandai", !LightEditorialPalette.isDark)
    assertTrue(
      "latar dua mode harus jelas berbeda",
      contrast(DarkEditorialPalette.bg, LightEditorialPalette.bg) >= 10f
    )
  }
}
