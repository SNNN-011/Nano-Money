package com.example.ui.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

internal data class OnboardingGate(
    val splashFinished: Boolean,
    val permissionResolved: Boolean,
    val pinUnlocked: Boolean,
    val warningResolved: Boolean
) {
    val ready: Boolean get() = splashFinished && permissionResolved && pinUnlocked && warningResolved

    fun canAutoStart(durable: Boolean, eligible: Boolean): Boolean = ready && durable && eligible
}

internal suspend fun initializeOnboardingStore(
    store: OnboardingPreferences,
    existing: Boolean,
    restored: Boolean
): Boolean = if (restored) store.markExistingInstall() else store.initialize(existing)

internal val OnboardingSession?.isBudgetPreview: Boolean
    get() = this?.step == OnboardingStep.CATEGORY_BUDGET

/** Sesi bertahan saat konfigurasi berubah atau tracker dilepas untuk PIN, bukan saat proses mati. */
internal class OnboardingController : ViewModel() {
    var session by mutableStateOf<OnboardingSession?>(null)
        private set
    var autoStartClaimed by mutableStateOf(false)
        private set

    fun startAuto() {
        if (autoStartClaimed) return
        autoStartClaimed = true
        session = OnboardingSession()
    }

    private var replayStarting = false

    suspend fun startReplay(persistSuppression: suspend () -> Boolean): Boolean {
        if (session != null || replayStarting) return true
        replayStarting = true
        autoStartClaimed = true
        return try {
            if (!persistSuppression()) return false
            session = OnboardingSession(isReplay = true)
            true
        } finally {
            replayStarting = false
        }
    }

    suspend fun startAutoWhenReady(canStart: () -> Boolean, awaitAnchor: suspend () -> Unit) {
        if (autoStartClaimed || !canStart()) return
        awaitAnchor()
        if (canStart()) startAuto()
    }

    fun previous() {
        session = session?.previous()
    }

    fun next(onFinish: (OnboardingOutcome, Boolean) -> Unit) {
        val current = session ?: return
        if (current.step == OnboardingStep.entries.last()) {
            finish(current, OnboardingOutcome.COMPLETED, onFinish)
        } else {
            session = current.next()
        }
    }

    fun skip(onFinish: (OnboardingOutcome, Boolean) -> Unit) {
        val current = session ?: return
        finish(current, OnboardingOutcome.SKIPPED, onFinish)
    }

    /**
     * Langkah yang anchor-nya tidak ada dilewati tanpa menggambar balon di 0,0.
     * Langkah terakhir yang dilewati menutup tur sebagai selesai, bukan sebagai
     * dilewati pengguna: langkah 9 (data contoh) memang boleh tidak ada.
     */
    fun skipUnavailable(onFinish: (OnboardingOutcome, Boolean) -> Unit) {
        val current = session ?: return
        if (current.step == OnboardingStep.entries.last()) {
            finish(current, OnboardingOutcome.COMPLETED, onFinish)
        } else {
            session = current.next()
        }
    }

    private fun finish(
        current: OnboardingSession,
        outcome: OnboardingOutcome,
        onFinish: (OnboardingOutcome, Boolean) -> Unit
    ) {
        session = null
        onFinish(outcome, current.isReplay)
    }
}
