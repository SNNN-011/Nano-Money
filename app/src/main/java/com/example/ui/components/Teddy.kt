package com.example.ui.components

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

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

enum class PawMotion(val ms: Int) {
    Hello(1020), Type(615), Send(598), Reply(790), Saved(950), Spin(1370), Sway(1250)
}

private var turnCache = java.lang.ref.WeakReference<ImageBitmap>(null)
private var digitsCache: ImageBitmap? = null

// The approved GLB render is a 15×12 atlas with 2 degrees of yaw per frame.
// The welcome screen only needs the five small transparent layers.
@Composable
private fun teddyImage(turn: Boolean): State<ImageBitmap?> {
    val context = LocalContext.current.applicationContext
    return produceState(if (turn) turnCache.get() else digitsCache, turn) {
        if (value == null) value = withContext(Dispatchers.IO) {
            val lowRam = context.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice == true
            val options = BitmapFactory.Options().apply {
                inScaled = false
                inSampleSize = if (turn && lowRam) 2 else 1
            }
            BitmapFactory.decodeResource(context.resources,
                if (turn) R.drawable.teddy_turn else R.drawable.teddy_digits, options)?.asImageBitmap()
        }?.also { if (turn) turnCache = java.lang.ref.WeakReference(it) else digitsCache = it }
    }
}

private fun DrawScope.pads(image: ImageBitmap, ms: Float) {
    for (i in 0..4) {
        val delay = when (i) { 1 -> 0; 2 -> 94; 3 -> 195; else -> 285 }
        val t = ((ms - delay) / 330f).coerceIn(0f, 1f)
        val u = if (i == 0) 0f else sin(PI.toFloat() * t).let { it * it }
        val dx = ((i - 2.5f) * 1.7f * u * size.width / 144).roundToInt()
        val dy = ((if (i == 1 || i == 4) -12 else 12) * u * size.height / 128).roundToInt()
        drawImage(image, IntOffset(i * 144, 0), IntSize(144, 128), IntOffset(dx, dy),
            IntSize(size.width.roundToInt(), size.height.roundToInt()))
    }
}

@Composable
fun TeddyPrint(modifier: Modifier) {
    val image by teddyImage(false)
    Canvas(modifier.aspectRatio(144f / 128)) { image?.let { pads(it, 0f) } }
}

@Composable
fun Teddy(motion: PawMotion, event: Int, name: String, onTap: () -> Unit) {
    val animate = motionEnabled()
    val parts by teddyImage(false)
    val atlas = if (animate) teddyImage(true).value else null
    val phase = remember { Animatable(1f) }
    var playing by remember { mutableStateOf(motion) }
    LaunchedEffect(event, animate, atlas != null) {
        if (!animate || atlas == null && motion != PawMotion.Type) {
            phase.snapTo(1f)
            return@LaunchedEffect
        }
        if (playing == PawMotion.Type && motion == PawMotion.Type && phase.value < 1f) {
            phase.animateTo(1f, tween(((1f - phase.value) * motion.ms).roundToInt(), easing = LinearEasing))
            return@LaunchedEffect
        }
        playing = motion
        phase.snapTo(0f)
        phase.animateTo(1f, tween(motion.ms, easing = LinearEasing))
    }
    Canvas(Modifier.width(68.dp).aspectRatio(144f / 128).semantics { contentDescription = "Sapa $name" }
        .clickable(onClick = onTap).graphicsLayer {
            val t = phase.value
            val beat = sin(2f * PI.toFloat() * t)
            val arc = sin(PI.toFloat() * t).let { it * it }
            rotationZ = when (playing) {
                PawMotion.Hello -> 7 * beat * arc
                PawMotion.Sway -> -5 * beat * arc
                PawMotion.Reply -> 6 * arc
                PawMotion.Saved -> 4 * beat * arc
                else -> 0f
            }
            translationX = (if (playing == PawMotion.Sway) 6.dp.toPx() else 0f) * beat * arc
            translationY = when (playing) {
                PawMotion.Send -> (9 * beat - 3) * arc
                PawMotion.Saved -> -arc * (5 - 4 * cos(3f * PI.toFloat() * t))
                PawMotion.Hello -> -3 * arc
                else -> 0f
            } * density
            scaleX = if (playing == PawMotion.Spin || playing == PawMotion.Saved) 1 + .055f * arc else 1f
            scaleY = scaleX
        }) {
        val t = phase.value
        if (atlas == null || playing == PawMotion.Type || t >= 1f) {
            parts?.let { pads(it, if (playing == PawMotion.Type) t * 615f else 0f) }
        } else {
            val s = sin(PI.toFloat() * t)
            val beat = sin(2f * PI.toFloat() * t)
            val yaw = when (playing) {
                PawMotion.Spin -> 360f * t * t * (3 - 2*t) - 18 * beat
                PawMotion.Hello -> -32 * beat * s
                PawMotion.Sway -> 50 * beat * s
                PawMotion.Reply -> 22 * s * s
                PawMotion.Send -> -19 * s * s
                else -> 27 * beat * s * s
            }
            val frame = Math.floorMod((yaw / 2).roundToInt(), 180)
            val w = atlas.width / 15
            val h = atlas.height / 12
            drawImage(atlas, IntOffset(frame % 15 * w, frame / 15 * h), IntSize(w, h),
                IntOffset.Zero, IntSize(size.width.roundToInt(), size.height.roundToInt()))
        }
    }
}

@Composable
internal fun PawLoading(label: String) {
    val parts by teddyImage(false)
    val phase = if (motionEnabled()) {
        rememberInfiniteTransition(label = "Paw").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1280, easing = LinearEasing)), label = "Jari")
    } else remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics { contentDescription = label },
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.width(44.dp).aspectRatio(144f / 128).graphicsLayer {
            val bounce = sin(phase.value * PI.toFloat()).let { it * it }
            translationY = -5.dp.toPx() * bounce
            rotationY = 16f * sin(phase.value * 2f * PI.toFloat())
            scaleX = 1f + .04f * bounce
            scaleY = scaleX
        }) { parts?.let { pads(it, phase.value * 1020f) } }
    }
}
