package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

internal val DarkColorScheme = darkColorScheme(
    primary = DarkEditorialPalette.accent,
    secondary = DarkEditorialPalette.fgMuted,
    tertiary = DarkEditorialPalette.accent2,
    background = DarkEditorialPalette.bg,
    surface = DarkEditorialPalette.bgRaised,
    onPrimary = DarkEditorialPalette.onAccent,
    onSecondary = DarkEditorialPalette.bg,
    onTertiary = DarkEditorialPalette.bg,
    onBackground = DarkEditorialPalette.fg,
    onSurface = DarkEditorialPalette.fg,
    surfaceVariant = DarkEditorialPalette.bgRaised,
    onSurfaceVariant = DarkEditorialPalette.fgMuted,
    outline = DarkEditorialPalette.lineStrong,
    error = DarkEditorialPalette.accent,
    onError = DarkEditorialPalette.onAccent
)

private val LightColorScheme = lightColorScheme(
    primary = NeonViolet,
    secondary = LightEditorialPalette.fg,
    tertiary = LightEditorialPalette.accent2,
    background = LightEditorialPalette.bg,
    surface = LightEditorialPalette.bgRaised,
    onPrimary = GhostWhite,
    onBackground = LightEditorialPalette.fg,
    onSurface = LightEditorialPalette.fg,
    surfaceVariant = LightEditorialPalette.bgRaised,
    onSurfaceVariant = LightEditorialPalette.fgMuted,
    outline = LightEditorialPalette.lineStrong,
    error = Color(0xFFB3261E),
    onError = GhostWhite
)

/**
 * Tema aplikasi: memasang skema Material + palet editorial yang sesuai mode
 * tampilan. Ganti [darkTheme] (dari [ThemeController]) dan seluruh layar ikut
 * berubah karena semua token warna membaca palet ini.
 */
@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = androidx.compose.foundation.isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val editorialPalette = if (darkTheme) DarkEditorialPalette else LightEditorialPalette

    val customTextSelectionColors = remember(editorialPalette) {
        TextSelectionColors(
            handleColor = editorialPalette.accent,
            backgroundColor = editorialPalette.accent.copy(alpha = 0.4f)
        )
    }

    CompositionLocalProvider(
        LocalEditorialPalette provides editorialPalette,
        LocalTextSelectionColors provides customTextSelectionColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
