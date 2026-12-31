package com.example.ui.home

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
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlin.math.*

private fun path(data: String) = PathParser().parsePathString(data).toPath()

// Coordinates from the 400 × 130 drawing. Paths are immutable between frames.
private class Hills {
    val moon = path("M259 10a23 23 0 1 0 25 32A25 25 0 0 1 259 10Z")
    val clouds = path("M140 43q3-10 15-9 9-24 30-5 15-2 19 14M303 28q2-8 12-7 10-15 20 0 12 0 12 7")
    val back = path("M0 81Q60 9 173 77T400 56V130H0")
    val center = path("M0 104Q90 120 214 78T400 51V130H0")
    val near = path("M208 130Q306 54 400 88V130")
    val lawn = path("M0 52Q109 52 269 130H0")
    val house = path("M0 14 18 0l18 14v24H0")
    val roof = path("M-5 16 16-2h27l17 18H30L16 4 2 16M31 16h24v23H31")
    val door = path("M10 37V24a5 5 0 0 1 10 0v13")
    val windows = path("M37 21h5v8h-5zM46 21h5v8h-5z")
    val trees = path("M39 74q-13-1-4-32t10 0q9 31-4 32v12h-2M134 85q-11 0-3-24t9 0q8 24-4 24v9h-2")
    val front = path("M0 81Q86 58 201 130H0")
    val road = path("M82 73q110 17 37 33t-6 25H48q-9-19 55-28t-21-30")
    val curve = path("M0 130C32 96 368 96 400 130V135H0Z")
    val wing = Path()
}

@Composable
internal fun BalanceLandscape(
    balance: Long, income: Long, expense: Long, visible: Boolean, toggle: () -> Unit,
    settings: () -> Unit, report: () -> Unit, claimFlight: () -> Boolean, active: Boolean = true, settingsAnchor: Modifier = Modifier
) {
    val context = LocalContext.current
    val dark = LocalEditorial.isDark
    val enabled = motionEnabled()
    val owner = LocalLifecycleOwner.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val night = LocalEditorial.night
    val skyTime = androidx.compose.animation.core.animateFloatAsState(night,
        androidx.compose.animation.core.tween(if (enabled) 280 else 0), label = "Langit")
    val sky = skyAt(night)
    val flight = remember { Animatable(1f) }
    val stars = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(dark, active, focused, enabled, owner) {
        if (!focused || !active) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val first = claimFlight()
            if (dark && enabled) {
                while (true) {
                    delay(120)
                    stars.floatValue = (stars.floatValue + .12f) % 3600f
                }
            } else if (first && enabled) {
                delay(410)
                flight.snapTo(0f)
                try { flight.animateTo(1f, tween(5140, easing = LinearEasing)) }
                finally { flight.snapTo(1f) }
            }
        }
    }
    val hills = remember { Hills() }
    val fg = readableInk(sky, if (night < .5f) Cocoa else DarkEditorialPalette.fg)
    val bg = Cream
    val button = Color.White.copy(alpha = .36f - .25f * night)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Keep the drawing in its original aspect ratio, including during theme changes.
        val landscapeHeight = maxWidth * (130f / 400f)
        Canvas(Modifier.matchParentSize().clipToBounds()) {
            val t = skyTime.value
            fun blend(day: Long, dusk: Long) = lerp(Color(day), Color(dusk), t)
            drawRect(skyAt(t))
        val h = landscapeHeight.toPx()
            if (t > 0f) for (i in 0..68) {
                val x = (i * 137.51f + 11) % 400
                val y = (i * 73.33f + 7) % 247
                if (x in 53f..347f && y in 56f..150f) continue
                if (y in 151f..197f && (x in 43f..165f || x in 232f..360f)) continue
                if (y < 55 && (x < 115 || x > 270)) continue
                val a = stars.floatValue * (1.05f + i%5 * .08f) + i
                drawCircle(Color(0xFFFFEBC5), (.66f + i%4 * .29f).dp.toPx(),
                    Offset(x * size.width/400 + sin(a)*1.2.dp.toPx(), y * (size.height - .56f*h)/247),
                    alpha = t * (.5f + .26f * sin(a)))
            }
            translate(top = size.height - h) {
                scale(size.width / 400, size.width / 400, Offset.Zero) {
                    with(hills) {
                        drawCircle(Color(0xFFFFDF96), 46f, Offset(267f, 62 + t*84), alpha = 1 - t)
                        translate(top = (1 - t)*79) { drawPath(moon, Color(0xFFFFF2C8), alpha = t) }
                        translate(left = t * 38) { drawPath(clouds, Color(0xFFFFF3CD), alpha = 1 - t) }
                        val f = flight.value
                        if (f < 1 && !dark && active && focused) for (i in 0..2) {
                            val x = -18 + f * 483 - i * 21
                            val y = 30 - f*21 - 11*sin(f*PI.toFloat()*2.2f) + when (i) { 1 -> 10; 2 -> -2; else -> 0 }
                            val lift = 4f * sin(36f * f + i)
                            val span = 8f - i * 1.4f
                            wing.reset()
                            wing.moveTo(x-span, y-lift)
                            wing.quadraticTo(x-3, y-3, x, y)
                            wing.quadraticTo(x+3, y-3, x+span, y-lift)
                            drawPath(wing, Color(0xFF69371D), style = Stroke(1.65f, cap = StrokeCap.Round))
                        }
                        drawPath(back, blend(0xFFFACD85, 0xFF464961))
                        drawPath(center, blend(0xFFEF9854, 0xFF545676))
                        drawPath(near, blend(0xFFAA542A, 0xFF35394C))
                        drawPath(lawn, blend(0xFFFFCD76, 0xFF52516B))
                        translate(68f, 35f) {
                            drawPath(house, blend(0xFFFFF9DF, 0xFF635859))
                            drawPath(roof, blend(0xFF844122, 0xFF282432))
                            drawPath(door, blend(0xFFC66C2F, 0xFFFFDB86))
                            drawPath(windows, Color(0xFFFFDA84), alpha = (2*t-1).coerceIn(0f,1f))
                        }
                        drawPath(trees, blend(0xFF774129, 0xFF171925))
                        drawPath(front, blend(0xFFDA7336, 0xFF39394C))
                        drawPath(road, blend(0xFFFFF0C5, 0xFF96867E))
                        drawPath(curve, bg)
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 14.dp, bottom = landscapeHeight),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Pillow(90.dp, fg)
                Spacer(Modifier.weight(1f))
                RoundAction(if (dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                    if (dark) "Gunakan tema terang" else "Gunakan tema gelap", fill = button, tint = fg) {
                    ThemeController.set(context, if (dark) ThemeMode.LIGHT else ThemeMode.DARK)
                }
                Spacer(Modifier.width(6.dp))
                RoundAction(Icons.Outlined.Settings, "Pengaturan", modifier = settingsAnchor, fill = button, tint = fg, action = settings)
            }
            Row(Modifier.heightIn(min = 42.dp).clip(CircleShape).clickable(onClick = toggle).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Saldo total", fontSize = 14.sp, color = fg)
                Icon(if (visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                    if (visible) "Sembunyikan nominal di Beranda" else "Tampilkan nominal di Beranda",
                    Modifier.padding(start = 8.dp).size(18.dp), tint = fg)
            }
            val amount = if (visible) rupiah(balance) else "••••••"
            Text(amount, color = fg, fontFamily = Fredoka, textAlign = TextAlign.Center,
                fontSize = (43 - max(0, amount.length - 11)*3).coerceAtLeast(26).sp, lineHeight = 46.sp)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(16.dp))
                .clickable(onClickLabel = "Lihat laporan", onClick = report), verticalAlignment = Alignment.CenterVertically) {
                listOf("Pemasukan" to income, "Pengeluaran" to expense).forEachIndexed { index, pair ->
                    if (index == 1) VerticalDivider(Modifier.height(42.dp), color = fg.copy(.13f))
                    Column(Modifier.weight(1f).heightIn(min = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(pair.first, style = MaterialTheme.typography.bodySmall, color = fg)
                        Text(if (visible) rupiah(pair.second) else "••••", color = fg, textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}
