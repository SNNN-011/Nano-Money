package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.example.ui.components.categorySymbolPaint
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
    @Test fun transitionContrastDuringForwardAndReverse() {
        for (dark in listOf(true, false)) for (step in 0..100) {
            val t = if (dark) step / 100f else (100 - step) / 100f
            val p = paletteAt(t, dark)
            for (surface in listOf(p.bg, p.bgRaised, p.cardCore, p.input)) {
                for (text in listOf(p.fg, p.fgMuted)) {
                    assertTrue("frame $step $dark $surface $text", contrast(text, surface) >= 4.5f)
                }
            }
            val sky = skyAt(t)
            val label = readableInk(sky, if (t < .5f) Cocoa else DarkEditorialPalette.fg)
            assertTrue("saldo $t", contrast(label, sky) >= 4.5f)
            assertTrue("tombol $t", contrast(p.actionText, p.action) >= 4.5f)
            assertTrue("tab $t", contrast(readableInk(p.bg, p.action), p.bg) >= 4.5f)
            assertTrue(p.night == t)
        }
    }

    @Test fun reversingDoesNotJumpToDestinationColors() {
        for (step in 1..99) {
            val t = step / 100f
            assertTrue(paletteAt(t, true).copy(isDark = false) == paletteAt(t, false))
        }
    }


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
  fun darkCategoryIconsKeepReadableContoursAndCategoryHues() {
    val palette = DarkEditorialPalette
    for (id in 0..7) {
      val paint = categorySymbolPaint(id, palette)
      for (surface in listOf(palette.bg, palette.bgRaised, palette.input)) {
        assertTrue("ikon $id di panel", contrast(paint.outline, surface) >= 3f)
        assertTrue("ikon $id di tile", contrast(paint.outline, paint.tile.compositeOver(surface)) >= 3f)
      }
      assertTrue("detail ikon $id", contrast(paint.outline, paint.fill) >= 3f)
      val selected = categorySymbolPaint(id, palette, onAccent = true)
      assertTrue("ikon $id di atas aksen", contrast(selected.outline, Mango) >= 3f)
      assertTrue(categorySymbolPaint(id, LightEditorialPalette) == selected)
    }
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

  @Test fun destructiveActionTextKeepsContrastInBothModes() {
    for (palette in listOf(LightEditorialPalette, DarkEditorialPalette)) {
      for (surface in listOf(palette.bg, palette.cardCore, palette.input)) {
        val tinted = palette.danger.copy(alpha = .11f).compositeOver(surface)
        assertTrue(contrast(palette.danger, tinted) >= 4.5f)
      }
    }
  }
}
