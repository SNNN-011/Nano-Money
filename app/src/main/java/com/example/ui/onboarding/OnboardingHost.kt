@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.example.ui.onboarding

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.invisibleToUser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal const val ONBOARDING_ANCHOR_TIMEOUT_MS = 2500L

/** One anchor belongs to one window. A clipped or detached target cannot leave an old hole. */
internal class OnboardingAnchor {
    private val requester = BringIntoViewRequester()
    private var owner: Any? = null
    private var placed by mutableStateOf(false)
    var bounds by mutableStateOf<Rect?>(null)
        private set

    fun modifier(): Modifier = Modifier.composed {
        val token = remember(this@OnboardingAnchor) { Any() }
        DisposableEffect(token) {
            onDispose {
                if (owner === token) {
                    owner = null
                    placed = false
                    bounds = null
                }
            }
        }
        Modifier.bringIntoViewRequester(requester).onGloballyPositioned { coordinates ->
            if (!coordinates.isAttached) return@onGloballyPositioned
            owner = token
            placed = true
            val visible = coordinates.boundsInWindow()
            bounds = visible.takeIf {
                // Pixel tolerance for floating-point transforms; not a partially visible row.
                it.width > 0f && it.height > 0f &&
                    it.width + 0.5f >= coordinates.size.width &&
                    it.height + 0.5f >= coordinates.size.height
            }
        }
    }

    suspend fun reveal(prepare: suspend () -> Unit = {}) {
        if (bounds != null) return
        withTimeoutOrNull(ONBOARDING_ANCHOR_TIMEOUT_MS) {
            prepare()
            snapshotFlow { placed }.first { it }
            if (bounds == null) requester.bringIntoView()
        }
    }
}

/** Anchor hanya dicari setelah tab tujuan langkah benar-benar aktif. */
internal fun onboardingStepTabActive(step: OnboardingStep, currentRoute: String?): Boolean =
    currentRoute == step.requiredTab().name

internal fun onboardingLocalTarget(host: Rect?, target: Rect?): Rect? {
    if (host == null || target == null || target.isEmpty) return null
    if (!listOf(host.left, host.top, host.right, host.bottom,
            target.left, target.top, target.right, target.bottom).all { it.isFinite() }) return null
    if (target.left < host.left || target.top < host.top ||
        target.right > host.right || target.bottom > host.bottom) return null
    return target.translate(-host.left, -host.top)
}

/** Applied only to the background, not to the sibling that contains the tour controls. */
internal fun Modifier.blockForOnboarding(blocked: Boolean): Modifier = if (!blocked) this else this
    .clearAndSetSemantics { invisibleToUser() }
    .focusProperties { enter = { FocusRequester.Cancel } }
    .focusGroup()
    .pointerInput(Unit) {
        awaitEachGesture {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }

@Composable
internal fun BoxScope.OnboardingSpotlight(
    step: OnboardingStep,
    anchor: OnboardingAnchor?,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    safeArea: Boolean = false,
    anchorWaited: Boolean = false
) {
    val host = remember { OnboardingAnchor() }
    var show by remember(step) { mutableStateOf(anchorWaited) }
    LaunchedEffect(step, anchor) {
        if (!show) {
            withTimeoutOrNull(ONBOARDING_ANCHOR_TIMEOUT_MS) {
                snapshotFlow { onboardingLocalTarget(host.bounds, anchor?.bounds) }.first { it != null }
            }
            show = true
        }
    }
    Box(Modifier.matchParentSize().then(if (safeArea) Modifier.safeDrawingPadding() else Modifier)) {
        Box(Modifier.fillMaxSize().then(host.modifier())) {
            if (show) {
                OnboardingOverlay(step, onboardingLocalTarget(host.bounds, anchor?.bounds),
                    onPrevious, onNext, onSkip)
            }
        }
    }
}
