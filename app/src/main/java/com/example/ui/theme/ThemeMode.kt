package com.example.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Pilihan mode tampilan yang disimpan pengguna. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * Penyimpan mode tampilan.
 *
 * State-nya satu untuk seluruh aplikasi supaya sakelar di tab Simpan langsung
 * mengubah tema tanpa perlu mengoper callback lewat banyak layar. Nilai
 * disimpan di SharedPreferences biasa (bukan rahasia), jadi tetap ada setelah
 * aplikasi ditutup.
 */
object ThemeController {
    private const val PREFS_NAME = "app_display_prefs"
    private const val KEY_MODE = "theme_mode"

    // Instalasi baru selalu mulai terang. Pilihan tersimpan tetap menang.
    var mode: ThemeMode by mutableStateOf(ThemeMode.LIGHT)
        private set

    /** Baca preferensi sekali saat aplikasi dibuat, sebelum frame pertama. */
    fun load(context: Context) {
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MODE, null)
        mode = ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.LIGHT
    }

    fun set(context: Context, newMode: ThemeMode) {
        mode = newMode
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, newMode.name)
            .apply()
    }
}
