package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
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
    val isDark: Boolean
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
    isDark = false
)

val DarkEditorialPalette = EditorialPalette(
    bg = Color(0xFF1C1816),
    bgRaised = Color(0xFF352C26),
    fg = Color(0xFFFFF4DF),
    fgMuted = Color(0xFFCFBFB1),
    line = Color(0xFF51433B),
    lineStrong = Color(0xFF978375),
    cardVeil = Color(0xFF2C2521),
    cardCore = Color(0xFF352C26),
    bezelHighlight = Color(0xFF59483C),
    accent = Color(0xFFFFAE46),
    accent2 = Color(0xFF9BDAB8),
    accent3 = Color(0xFFFFAE46),
    onAccent = Color(0xFF1C1816),
    scrim = Color(0xFF000000),
    isDark = true
)

val LocalEditorialPalette = staticCompositionLocalOf { LightEditorialPalette }

/** Palet editorial yang sedang aktif. Hanya bisa dibaca dari composable. */
val LocalEditorial: EditorialPalette
    @Composable
    @ReadOnlyComposable
    get() = LocalEditorialPalette.current

val Cocoa = Color(0xFF382113)
val Mango = Color(0xFFFFAE46)
val Orange = Color(0xFFE3762A)
val InputFill: Color @Composable @ReadOnlyComposable get() =
    if (LocalEditorial.isDark) Color(0xFF2C2521) else Color(0xFFF8E9CF)
val ActionFill: Color @Composable @ReadOnlyComposable get() = if (LocalEditorial.isDark) Mango else Cocoa
val ActionText: Color @Composable @ReadOnlyComposable get() = if (LocalEditorial.isDark) Cocoa else Cream
