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
    surfaceVariant = Color(0xFF30333B),
    primaryContainer = Mango, onPrimaryContainer = Cocoa,
    secondaryContainer = Color(0xFF42454E), onSecondaryContainer = DarkEditorialPalette.fg,
    surfaceContainerHigh = DarkEditorialPalette.bgRaised,
    surfaceContainer = DarkEditorialPalette.bgRaised,
    onSurfaceVariant = DarkEditorialPalette.fgMuted,
    outline = DarkEditorialPalette.lineStrong,
    error = Color(0xFFFFAB98),
    onError = DarkEditorialPalette.onAccent
)

private val LightColorScheme = lightColorScheme(
    primary = Cocoa,
    secondary = LightEditorialPalette.fg,
    tertiary = LightEditorialPalette.accent2,
    background = LightEditorialPalette.bg,
    surface = LightEditorialPalette.bgRaised,
    onPrimary = LightEditorialPalette.bg,
    onBackground = LightEditorialPalette.fg,
    onSurface = LightEditorialPalette.fg,
    surfaceVariant = Color(0xFFF8E9CF),
    primaryContainer = Mango, onPrimaryContainer = Cocoa,
    secondaryContainer = Color(0xFFF8E9CF), onSecondaryContainer = Cocoa,
    surfaceContainerHigh = LightEditorialPalette.bgRaised,
    surfaceContainer = LightEditorialPalette.bgRaised,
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
    darkTheme: Boolean = false,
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
    // Change palette once. The previous frame blends out in the draw phase.
    val editorialPalette = if (darkTheme) DarkEditorialPalette else LightEditorialPalette

    val customTextSelectionColors = remember(editorialPalette) {
        TextSelectionColors(
            handleColor = editorialPalette.accent,
            backgroundColor = editorialPalette.accent.copy(alpha = 0.4f)
        )
    }

    val materialColors = remember(colorScheme, editorialPalette, dynamicColor) {
        if (dynamicColor) colorScheme else with(editorialPalette) {
            colorScheme.copy(
                primary = action, onPrimary = actionText, secondary = fgMuted,
                tertiary = accent2, background = bg, onBackground = fg,
                surface = bgRaised, onSurface = fg, surfaceVariant = input, onSurfaceVariant = fgMuted,
                surfaceContainer = bgRaised, surfaceContainerHigh = bgRaised,
                secondaryContainer = input, onSecondaryContainer = fg, outline = lineStrong
            )
        }
    }

    CompositionLocalProvider(
        LocalEditorialPalette provides editorialPalette,
        LocalTextSelectionColors provides customTextSelectionColors
    ) {
        MaterialTheme(
            colorScheme = materialColors,
            typography = Typography,
            content = content
        )
    }
}
