package com.example.ui.onboarding

import com.example.ui.common.TrackerTab

/**
 * Urutan langkah tur onboarding. Urutan enum adalah kontrak produk:
 * dua langkah anggaran (bulanan lalu per kategori) tidak boleh tertukar, dan
 * langkah rutin harus tepat setelah pratinjau kategori sebelum tur pindah tab.
 */
enum class OnboardingStep {
    ADD_TRANSACTION,
    DASHBOARD,
    MONTHLY_BUDGET,
    CATEGORY_BUDGET,
    RECURRING,
    CHAT,
    CALENDAR,
    SAVE,
    SEED_DATA
}

/** Hasil terminal tur. Interupsi (mis. aplikasi ditutup di tengah tur) tidak menulis status. */
enum class OnboardingOutcome {
    COMPLETED,
    SKIPPED
}

/** Tab yang wajib aktif sebelum anchor langkah ini dicari. */
internal fun OnboardingStep.requiredTab(): TrackerTab = when (this) {
    OnboardingStep.ADD_TRANSACTION -> TrackerTab.BERANDA
    OnboardingStep.DASHBOARD,
    OnboardingStep.MONTHLY_BUDGET,
    OnboardingStep.CATEGORY_BUDGET,
    OnboardingStep.RECURRING -> TrackerTab.BERANDA
    OnboardingStep.SEED_DATA -> TrackerTab.AKUN
    OnboardingStep.CHAT -> TrackerTab.CHAT
    OnboardingStep.CALENDAR -> TrackerTab.KALENDER
    OnboardingStep.SAVE -> TrackerTab.KALENDER
}

/**
 * Anchor yang harus terpasang agar sebuah langkah boleh ditampilkan.
 * `NONE` dipakai langkah yang hidup di jendela dialog, bukan di layar dasar.
 */
internal enum class OnboardingAnchorTarget {
    NONE,
    ADD_TAB,
    DASHBOARD_TAB,
    MONTHLY_BUDGET,
    RECURRING,
    CHAT_TAB,
    CALENDAR_TAB,
    SAVE_TAB,
    SEED_DATA
}

internal fun OnboardingStep.anchorTarget(): OnboardingAnchorTarget = when (this) {
    OnboardingStep.ADD_TRANSACTION -> OnboardingAnchorTarget.ADD_TAB
    OnboardingStep.DASHBOARD -> OnboardingAnchorTarget.DASHBOARD_TAB
    OnboardingStep.MONTHLY_BUDGET -> OnboardingAnchorTarget.MONTHLY_BUDGET
    OnboardingStep.CATEGORY_BUDGET -> OnboardingAnchorTarget.NONE // host-nya jendela dialog
    OnboardingStep.RECURRING -> OnboardingAnchorTarget.RECURRING
    OnboardingStep.CHAT -> OnboardingAnchorTarget.CHAT_TAB
    OnboardingStep.CALENDAR -> OnboardingAnchorTarget.CALENDAR_TAB
    OnboardingStep.SAVE -> OnboardingAnchorTarget.SAVE_TAB
    OnboardingStep.SEED_DATA -> OnboardingAnchorTarget.SEED_DATA
}

/**
 * Langkah tanpa anchor layar dasar (dialog pratinjau) selalu boleh tampil.
 * Langkah lain hanya boleh tampil bila anchor-nya benar-benar ada; anchor
 * hilang berarti langkah dilewati, bukan balon tanpa lubang.
 */
internal fun OnboardingStep.isAvailable(
    hasAnchor: (OnboardingAnchorTarget) -> Boolean
): Boolean {
    val target = anchorTarget()
    return target == OnboardingAnchorTarget.NONE || hasAnchor(target)
}

/**
 * Posisi tur yang sedang berjalan. [isReplay] menandai tur yang dibuka ulang dari
 * pengaturan; mode itu harus bertahan selama navigasi dan tidak menulis status terminal.
 */
data class OnboardingSession(
    val step: OnboardingStep = OnboardingStep.ADD_TRANSACTION,
    val isReplay: Boolean = false
) {

    fun previous(): OnboardingSession =
        if (step.ordinal == 0) this else copy(step = OnboardingStep.entries[step.ordinal - 1])

    fun next(): OnboardingSession =
        if (step.ordinal == OnboardingStep.entries.lastIndex) {
            this
        } else {
            copy(step = OnboardingStep.entries[step.ordinal + 1])
        }
}
