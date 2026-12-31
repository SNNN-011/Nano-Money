package com.example.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.example.ui.components.motionEnabled
import com.example.ui.theme.LocalEditorial

@Composable
internal fun ThemeBlend(route: String, content: @Composable (Modifier) -> Unit) {
    if (!motionEnabled()) {
        content(Modifier)
        return
    }

    val index = if (LocalEditorial.isDark) 1 else 0
    val light = rememberGraphicsLayer()
    val dark = rememberGraphicsLayer()
    val current = if (index == 0) light else dark
    val previous = if (index == 0) dark else light
    val recordedRoutes = remember { arrayOfNulls<String>(2) }
    val target = index.toFloat()
    val blend = remember(route) { Animatable(target) }
    LaunchedEffect(route, target) {
        if (blend.value != target) {
            blend.animateTo(target, tween(210, easing = LinearOutSlowInEasing))
        }
    }

    Box {
        content(Modifier.graphicsLayer().drawWithContent {
            if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                current.record { this@drawWithContent.drawContent() }
                recordedRoutes[index] = route
                drawLayer(current)
            } else {
                drawContent()
            }
        })
        // Animate the layer property without re-recording the overlay each frame.
        Canvas(Modifier.matchParentSize().graphicsLayer {
            alpha = kotlin.math.abs(target - blend.value) * .78f
        }) {
            if (recordedRoutes[1 - index] == route &&
                previous.size == current.size && drawContext.canvas.nativeCanvas.isHardwareAccelerated
            ) {
                drawLayer(previous)
            }
        }
    }
}
