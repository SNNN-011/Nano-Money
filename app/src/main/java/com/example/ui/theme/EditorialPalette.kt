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
    bg = Color(0xFFF3EEE4),
    bgRaised = Color(0xFFFBF7EF),
    fg = Color(0xFF18130E),
    fgMuted = Color(0xFF6B6357),
    line = Color(0xFF18130E).copy(alpha = 0.12f),
    lineStrong = Color(0xFF18130E).copy(alpha = 0.22f),
    cardVeil = Color(0xFFFFFFFF).copy(alpha = 0.55f),
    cardCore = Color(0xFFFFFDF8),
    bezelHighlight = Color(0xFFFFFFFF).copy(alpha = 0.85f),
    accent = Color(0xFFD63F1A),
    accent2 = Color(0xFF264136),
    accent3 = Color(0xFFB8922E),
    onAccent = Color(0xFFF3EEE4),
    scrim = Color(0xFF18130E),
    isDark = false
)

val DarkEditorialPalette = EditorialPalette(
    bg = Color(0xFF0D0C15),
    bgRaised = Color(0xFF17161F),
    fg = Color(0xFFF3EEE4),
    fgMuted = Color(0xFFA9A3B8),
    line = Color(0xFFF3EEE4).copy(alpha = 0.14f),
    lineStrong = Color(0xFFF3EEE4).copy(alpha = 0.26f),
    cardVeil = Color(0xFFFFFFFF).copy(alpha = 0.06f),
    cardCore = Color(0xFF1B1A24),
    bezelHighlight = Color(0xFFFFFFFF).copy(alpha = 0.10f),
    accent = Color(0xFFFF7A4D),
    accent2 = Color(0xFF8FBF9F),
    accent3 = Color(0xFFE0B84A),
    onAccent = Color(0xFF0D0C15),
    scrim = Color(0xFF000000),
    isDark = true
)

val LocalEditorialPalette = staticCompositionLocalOf { LightEditorialPalette }

/** Palet editorial yang sedang aktif. Hanya bisa dibaca dari composable. */
val LocalEditorial: EditorialPalette
    @Composable
    @ReadOnlyComposable
    get() = LocalEditorialPalette.current
