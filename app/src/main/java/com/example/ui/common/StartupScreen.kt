package com.example.ui.common

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import com.example.ui.components.*
import androidx.compose.ui.draw.blur
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

@Composable
fun StartupScreen() {
    Box(
        Modifier.fillMaxSize().background(LightEditorialPalette.bg).testTag("startup_screen"),
        contentAlignment = Alignment.Center
    ) {
        Pillow(width = 100.dp, color = Cocoa)
        Box(Modifier.offset(y = 58.dp).width(72.dp)) {
            PawLoading("Membuka Catbit")
        }
    }
}

private data class PrintStep(val x: Float, val y: Float, val width: Float, val turn: Float, val delay: Int)
private val prints = listOf(
    PrintStep(.03f, .32f, .09f, 27f, 65),
    PrintStep(.14f, .17f, .12f, 49f, 290),
    PrintStep(.31f, .19f, .14f, 41f, 515),
    PrintStep(.45f, .06f, .16f, 57f, 740),
    PrintStep(.68f, .04f, .29f, 22f, 990)
)

@Composable
fun PawWelcome(start: () -> Unit) {
    val motion = motionEnabled()
    val progress = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(motion) {
        if (motion) progress.animateTo(1f, tween(1590, easing = LinearEasing)) else progress.snapTo(1f)
    }
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.lerp(Color(0xFFFFFAF1), DarkEditorialPalette.bg, LocalEditorial.night))
        .safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 540.dp).fillMaxSize().padding(horizontal = 24.dp, vertical = 24.dp)) {
            Pillow(108.dp)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val w = maxWidth
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                    verticalArrangement = Arrangement.Center) {
                    Box(Modifier.fillMaxWidth().height(w * .47f)) {
                        prints.forEachIndexed { i, step ->
                            TeddyPrint(Modifier.offset(w * step.x, w * step.y).width(w * step.width)
                                .graphicsLayer {
                                    val f = ((progress.value * 1590 - step.delay) / 300f).coerceIn(0f, 1f)
                                    val arrival = 1f - (1f - f) * (1f - f)
                                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                                    alpha = arrival * (.62f + i * .095f)
                                    translationY = (1f - arrival) * -16.dp.toPx()
                                    rotationZ = step.turn - 9f * (1f - arrival)
                                    scaleX = .72f + .28f * arrival
                                    scaleY = scaleX
                                })
                        }
                    }
                    WelcomeText(w, progress)
                }
            }
            EditorialButton("Mulai  →", start, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("welcome_start"))
        }
    }
}

@Composable
private fun WelcomeText(w: Dp, progress: Animatable<Float, AnimationVector1D>) {
    val reveal = ((progress.value - .26f) / .62f).coerceIn(0f, 1f)
    val size = (w.value * .153f).coerceIn(44f, 72f)
    Column(Modifier.graphicsLayer { alpha = reveal; translationY = (1 - reveal) * 18.dp.toPx() }
        .then(if (reveal in .01f..0.98f) Modifier.blur(((1 - reveal) * 5).dp) else Modifier)) {
        Text(buildAnnotatedString {
            append("Hai,\nselamat\ndatang")
            withStyle(SpanStyle(color = Orange)) { append(".") }
        }, color = Ink, fontFamily = Fredoka, fontSize = size.sp, lineHeight = (size * 1.04f).sp)
        Text("Tinggal chat.\nLangsung tercatat.", Modifier.padding(top = 18.dp), fontSize = 19.sp, lineHeight = 26.sp, color = InkMuted)
    }
}
