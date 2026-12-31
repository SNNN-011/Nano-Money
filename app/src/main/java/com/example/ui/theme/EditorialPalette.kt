package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color

/**
 * Satu set warna palet editorial untuk satu mode tampilan.
 *
 * Nilai di sini adalah sumber tunggal warna halaman, kartu, teks, dan garis.
 * Layar tidak boleh menulis warna literal lagi: pakai token `Cream`, `Ink`,
 * `Hairline`, dan kawan-kawan di [Color.kt] yang membaca palet aktif, supaya
 * mode Terang dan Gelap sama-sama ikut berubah.
 */
data class EditorialPalette(
    /** Latar halaman. */
    val bg: Color,
    /** Latar kolom isian / bar atas-bawah. */
    val bgRaised: Color,
    /** Teks utama. */
    val fg: Color,
    /** Teks sekunder. */
    val fgMuted: Color,
    /** Garis rambut tipis. */
    val line: Color,
    /** Garis rambut tegas (bingkai isian, bingkai pil). */
    val lineStrong: Color,
    /** Bingkai luar kartu dua lapis. */
    val cardVeil: Color,
    /** Inti kartu dua lapis. */
    val cardCore: Color,
    /** Garis kilau di tepi atas inti kartu. */
    val bezelHighlight: Color,
    /** Aksen utama (tombol, kursor, angka penting). */
    val accent: Color,
    /** Aksen kedua (pemasukan). */
    val accent2: Color,
    /** Aksen ketiga (peringatan lembut, label). */
    val accent3: Color,
    /** Teks di atas aksen utama. */
    val onAccent: Color,
    /** Lapisan gelap di belakang sorotan tur (selalu gelap di kedua mode). */
    val scrim: Color,
    val isDark: Boolean,
    val danger: Color,
    val night: Float = if (isDark) 1f else 0f,
    val input: Color = if (isDark) Color(0xFF30333B) else Color(0xFFF8E9CF),
    val action: Color = if (isDark) Color(0xFFFFAE46) else Color(0xFF382113),
    val actionText: Color = if (isDark) Color(0xFF382113) else Color(0xFFFFF4DF)
)

val LightEditorialPalette = EditorialPalette(
    bg = Color(0xFFFFF4DF),
    bgRaised = Color(0xFFFFFCF6),
    fg = Color(0xFF382113),
    fgMuted = Color(0xFF695D53),
    line = Color(0xFF382113).copy(alpha = 0.12f),
    lineStrong = Color(0xFF382113).copy(alpha = 0.22f),
    cardVeil = Color(0xFFFFFFFF).copy(alpha = 0.55f),
    cardCore = Color(0xFFFFFCF6),
    bezelHighlight = Color(0xFFFFFFFF).copy(alpha = 0.85f),
    accent = Color(0xFFA0430A),
    accent2 = Color(0xFF25705B),
    accent3 = Color(0xFFFFAE46),
    onAccent = Color(0xFFFFF4DF),
    scrim = Color(0xFF382113),
    isDark = false,
    danger = Color(0xFFA1322D)
)

val DarkEditorialPalette = EditorialPalette(
    bg = Color(0xFF191B20),
    bgRaised = Color(0xFF24272E),
    fg = Color(0xFFF2EEE7),
    fgMuted = Color(0xFFC4C4CD),
    line = Color(0xFF42454E),
    lineStrong = Color(0xFF92949C),
    cardVeil = Color(0xFF30333B),
    cardCore = Color(0xFF24272E),
    bezelHighlight = Color(0xFF50535C),
    accent = Color(0xFFF4B669),
    accent2 = Color(0xFF9BDAB8),
    accent3 = Color(0xFFF4B669),
    onAccent = Color(0xFF191B20),
    scrim = Color(0xFF000000),
    isDark = true,
    danger = Color(0xFFFFB8AB)
)

val LocalEditorialPalette = compositionLocalOf { LightEditorialPalette }

/** Palet editorial yang sedang aktif. Hanya bisa dibaca dari composable. */
val LocalEditorial: EditorialPalette
    @Composable
    @ReadOnlyComposable
    get() = LocalEditorialPalette.current

val DangerInk: Color @Composable @ReadOnlyComposable get() = LocalEditorial.danger
val DangerFill: Color @Composable @ReadOnlyComposable get() = DangerInk.copy(alpha = .11f)

val Cocoa = Color(0xFF382113)
val Mango = Color(0xFFFFAE46)
val Orange = Color(0xFFE3762A)
val InputFill: Color @Composable @ReadOnlyComposable get() = LocalEditorial.input
val ActionFill: Color @Composable @ReadOnlyComposable get() = LocalEditorial.action
val ActionText: Color @Composable @ReadOnlyComposable get() = LocalEditorial.actionText

// Never tween ink straight through the background. Switch polarity at equal contrast.
internal fun readableInk(surface: Color, preferred: Color): Color {
    val bg = surface.luminance() + .05f
    val fg = preferred.luminance() + .05f
    if (maxOf(bg, fg) >= 4.5f * minOf(bg, fg)) return preferred
    return if (bg >= .22913f) Color.Black else Color.White
}

internal fun skyAt(night: Float) = lerp(Mango, Color(0xFF252938), night)

internal fun paletteAt(night: Float, targetDark: Boolean): EditorialPalette {
    val day = LightEditorialPalette
    val dark = DarkEditorialPalette
    if (night == 0f && !targetDark) return day
    if (night == 1f && targetDark) return dark
    fun mix(a: Color, b: Color) = lerp(a, b, night)
    // All text-bearing surfaces cross the contrast threshold together.
    fun surface(a: Color, b: Color): Color {
        val middle = Color(0xFF757575)
        return if (night < .5f) lerp(a, middle, night * 2f)
        else lerp(middle, b, night * 2f - 1f)
    }
    val bg = surface(day.bg, dark.bg)
    val paper = if (bg.luminance() >= .17913f) day else dark
    val field = surface(day.input, dark.input)
    val core = surface(day.cardCore, dark.cardCore)
    val raised = surface(day.bgRaised, dark.bgRaised)
    fun ink(preferred: Color): Color {
        val fallback = if (paper.isDark) Color.White else Color.Black
        return if (readableInk(bg, preferred) == preferred &&
            readableInk(field, preferred) == preferred && readableInk(core, preferred) == preferred
        ) preferred else fallback
    }
    val action = mix(day.action, dark.action)
    val accent = ink(paper.accent)
    return paper.copy(
        isDark = targetDark, night = night, bg = bg, bgRaised = raised, input = field,
        cardCore = core, cardVeil = mix(day.cardVeil, dark.cardVeil),
        fg = ink(paper.fg), fgMuted = ink(paper.fgMuted),
        line = mix(day.line, dark.line), lineStrong = mix(day.lineStrong, dark.lineStrong),
        bezelHighlight = mix(day.bezelHighlight, dark.bezelHighlight),
        accent = accent, accent2 = ink(paper.accent2), accent3 = mix(day.accent3, dark.accent3),
        onAccent = readableInk(accent, paper.onAccent), scrim = mix(day.scrim, dark.scrim),
        danger = ink(paper.danger), action = action, actionText = readableInk(action, paper.actionText)
    )
}
