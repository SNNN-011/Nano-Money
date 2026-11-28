package com.example.ui.onboarding

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val ONBOARDING_PREFS_NAME = "onboarding_prefs"

/**
 * Preferensi lokal tur onboarding: klasifikasi instalasi pertama dan status terminal.
 *
 * Tidak berisi data sensitif dan sengaja memakai prefs biasa. Klasifikasi instalasi
 * ditulis durabel (`commit()` di IO) karena menentukan apakah tur boleh muncul;
 * status terminal memakai `apply()` karena non-kritis dan kontrak restart normal.
 */
internal class OnboardingPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(ONBOARDING_PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Menyimpan klasifikasi instalasi pertama sekali saja. Pemanggilan berikutnya
     * tidak boleh membalik klasifikasi, termasuk setelah proses mati dan prefs dibaca
     * ulang. Panggil sebelum database dibuat supaya `hasExistingInstall` akurat.
     *
     * @return true bila klasifikasi sudah durabel (baru ditulis atau sudah ada),
     * false bila `commit()` gagal. Pemanggil harus memperlakukan false sebagai
     * "jangan auto-start tur pada peluncuran ini" (fail-closed untuk tur) sementara
     * aplikasi tetap berjalan (fail-open).
     */
    suspend fun initialize(hasExistingInstall: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (prefs.getBoolean(KEY_INITIALIZED, false)) {
            true
        } else {
            prefs.edit()
                .putBoolean(KEY_INITIALIZED, true)
                .putBoolean(KEY_FRESH_INSTALL, !hasExistingInstall)
                .commit()
        }
    }

    /**
     * Menandai pengguna lama karena restore in-app terdeteksi setelah aplikasi berjalan.
     * Satu arah: `initialized=true`, `fresh_install=false`, outcome tidak diubah.
     * Boleh dipanggil tanpa [initialize] sebelumnya dan tidak membalik status terminal.
     *
     * @return hasil `commit()`; false berarti klasifikasi tidak durabel dan pemanggil
     * tidak boleh auto-start tur pada peluncuran ini.
     */
    suspend fun markExistingInstall(): Boolean = withContext(Dispatchers.IO) {
        prefs.edit()
            .putBoolean(KEY_INITIALIZED, true)
            .putBoolean(KEY_FRESH_INSTALL, false)
            .commit()
    }

    /**
     * Tur hanya dimulai otomatis untuk instalasi baru yang belum punya status terminal.
     * Pengguna lama/restore dan instalasi yang belum diinisialisasi tidak pernah mulai.
     */
    fun shouldAutoStart(): Boolean {
        if (!prefs.getBoolean(KEY_INITIALIZED, false)) return false
        if (!prefs.getBoolean(KEY_FRESH_INSTALL, false)) return false
        if (prefs.getBoolean("suppressed_auto", false)) return false
        return outcome() == null
    }

    /** Persist sebelum replay ditampilkan; jangan menulis outcome pertama. */
    suspend fun suppressAutoStart(): Boolean = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean("suppressed_auto", true).commit()
    }

    /**
     * Status terminal yang tercatat, atau null kalau tur belum pernah selesai/dilewati.
     *
     * Versi record tidak dibandingkan dengan versi sekarang: menaikkan versi record
     * tidak boleh menghidupkan tur lagi tanpa keputusan produk.
     */
    fun outcome(): OnboardingOutcome? {
        val stored = prefs.getString(KEY_OUTCOME, null) ?: return null
        return OnboardingOutcome.entries.firstOrNull { it.name == stored }
    }

    /**
     * Mencatat status terminal. Replay tidak menulis apa pun, dan hasil pertama tidak
     * pernah ditimpa oleh pemanggilan berikutnya.
     */
    fun finish(outcome: OnboardingOutcome, isReplay: Boolean) {
        if (isReplay) return
        if (this.outcome() != null) return
        prefs.edit()
            .putString(KEY_OUTCOME, outcome.name)
            .putInt(KEY_TERMINAL_VERSION, TERMINAL_VERSION)
            .apply()
    }

    private companion object {
        const val KEY_INITIALIZED = "initialized"
        const val KEY_FRESH_INSTALL = "fresh_install"
        const val KEY_OUTCOME = "outcome"
        const val KEY_TERMINAL_VERSION = "terminal_version"
        const val TERMINAL_VERSION = 1
    }
}
