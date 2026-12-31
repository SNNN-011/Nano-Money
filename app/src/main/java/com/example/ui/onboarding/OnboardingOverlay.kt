package com.example.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActionFill
import com.example.ui.theme.ActionText
import com.example.ui.theme.BurntOrange
import com.example.ui.theme.CornerRadius as EditorialCornerRadius
import com.example.ui.theme.CardCore
import com.example.ui.theme.EditorialTypography
import com.example.ui.theme.EyebrowTextStyle
import com.example.ui.theme.HairlineStrong
import com.example.ui.theme.Ink
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InputFill
import com.example.ui.theme.LocalEditorial
import com.example.ui.theme.SerifFamily
import com.example.ui.theme.Scrim
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Tag semantik untuk tes dan integrasi host. Tag tidak menggantikan teks yang
 * dibaca TalkBack.
 */
object OnboardingOverlayTags {
    const val ROOT = "onboarding_overlay_root"
    const val BALLOON = "onboarding_overlay_balloon"
    const val TITLE = "onboarding_overlay_title"
    const val BODY = "onboarding_overlay_body"
    const val PROGRESS = "onboarding_overlay_progress"
    const val SKIP = "onboarding_overlay_skip"
    const val PREVIOUS = "onboarding_overlay_previous"
    const val NEXT = "onboarding_overlay_next"
}

/**
 * Overlay spotlight untuk satu langkah tur onboarding.
 *
 * Komponen ini sengaja tidak tahu apa-apa soal startup, preferensi, route,
 * BackHandler, atau pemilihan anchor. Itu tanggung jawab host (paket C).
 *
 * Kontrak ruang:
 * - [modifier] wajib memberi ukuran yang terbatas (root tracker, isi Dialog,
 *   atau container berukuran lain). Overlay mengisi batas hasil ukur itu.
 * - [target] harus berada di ruang lokal yang sama (koordinat piksel relatif
 *   terhadap batas overlay). Jangan mengirim koordinat layar mentah dari
 *   jendela lain. Bila host memakai area aman/insets, bungkus host dengan
 *   padding dan konversikan target ke ruang dalam padding tersebut; jangan
 *   menaruh padding pada [modifier] overlay ini.
 *
 * Perilaku:
 * - Satu lapis scrim digambar dengan lubang EvenOdd pada [target]. Tombol asli
 *   tidak digambar ulang. Bila target `null`/tidak valid, balon tetap tampil
 *   tanpa lubang.
 * - Seluruh sentuhan di luar kontrol overlay, termasuk di dalam lubang,
 *   dikonsumsi oleh overlay sehingga tidak menembus layar dasar.
 * - Balon diusahakan di atas target bila muat, lalu di bawah bila hanya sisi
 *   itu yang muat. Isi body dapat digulir; header dan tombol tetap terlihat.
 *
 * Semantik latar bukan milik komponen ini. Saat tur aktif, host C membungkus
 * subtree layar dasar (bukan host overlay) dengan
 * `Modifier.semantics { invisibleToUser() }` agar TalkBack tidak membaca layar
 * dasar, tanpa menyembunyikan overlay atau tombolnya. `invisibleToUser()`
 * hanya memengaruhi aksesibilitas, bukan sentuhan.
 */
@Composable
internal fun OnboardingOverlay(
    step: OnboardingStep,
    target: Rect?,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val copy = onboardingCopy(step)
    val stepNumber = OnboardingStep.entries.indexOf(step) + 1
    val stepCount = OnboardingStep.entries.size
    val isFirst = stepNumber == 1
    val isLast = stepNumber == stepCount

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag(OnboardingOverlayTags.ROOT)
    ) {
        val density = LocalDensity.current
        val hostWidth = constraints.maxWidth.toFloat()
        val hostHeight = constraints.maxHeight.toFloat()
        val hostSize = Size(hostWidth, hostHeight)

        val holePaddingPx = with(density) { 5.dp.toPx() }
        val holeRadiusPx = with(density) { 12.dp.toPx() }
        val outlineWidthPx = with(density) { 1.5.dp.toPx() }
        val gapPx = with(density) { 8.dp.toPx() }
        val marginPx = with(density) { 12.dp.toPx() }
        val minUsablePx = with(density) { (155 * fontScale.coerceAtLeast(1f)).dp.toPx() }

        val hole = remember(target, hostWidth, hostHeight, holePaddingPx) {
            clampSpotlightRect(
                target = target,
                hostSize = hostSize,
                paddingPx = holePaddingPx
            )
        }

        var balloonHeightPx by remember { mutableIntStateOf(0) }
        val maxBalloonHeightPx = balloonMaxHeight(
            hostSize = hostSize,
            hole = hole,
            gapPx = gapPx,
            marginPx = marginPx,
            minUsablePx = minUsablePx
        )
        val balloonTopPx = balloonTop(
            hostSize = hostSize,
            hole = hole,
            balloonHeightPx = balloonHeightPx.toFloat(),
            gapPx = gapPx,
            marginPx = marginPx
        )

        val scrollWholeBalloon = maxBalloonHeightPx < minUsablePx
        MaterialTheme(typography = EditorialTypography) {
            val scrimColor = Scrim.copy(alpha = if (LocalEditorial.isDark) 0.38f else 0.25f)
            val holeOutline = BurntOrange
            // The scrim is a sibling, not a pointer-input ancestor of the card.
            // It shields the screen without stealing the card's click/scroll gestures.
            Canvas(modifier = Modifier.matchParentSize().pointerInput(Unit) {
                awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() }
            }) {
                if (hole == null) {
                    drawRect(color = scrimColor)
                } else {
                    val visualHoleRadius = holeRadiusPx.coerceAtMost(
                        minOf(hole.width, hole.height) / 2f
                    )
                    val path = Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRect(Rect(0f, 0f, size.width, size.height))
                        addRoundRect(
                            RoundRect(
                                left = hole.left,
                                top = hole.top,
                                right = hole.right,
                                bottom = hole.bottom,
                                radiusX = visualHoleRadius,
                                radiusY = visualHoleRadius
                            )
                        )
                    }
                    drawPath(path = path, color = scrimColor)
                    drawRoundRect(
                        color = holeOutline.copy(alpha = 0.9f),
                        topLeft = hole.topLeft,
                        size = hole.size,
                        cornerRadius = CornerRadius(visualHoleRadius, visualHoleRadius),
                        style = Stroke(width = outlineWidthPx)
                    )
                }
            }

            val bodyScroll = rememberScrollState()
            LaunchedEffect(step) { bodyScroll.scrollTo(0) }

            Card(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, balloonTopPx.roundToInt()) }
                    .padding(horizontal = with(density) { marginPx.toDp() })
                    .widthIn(max = 344.dp)
                    .fillMaxWidth()
                    .heightIn(max = with(density) { maxBalloonHeightPx.toDp() })
                    .onSizeChanged { balloonHeightPx = it.height }
                    .testTag(OnboardingOverlayTags.BALLOON),
                shape = RoundedCornerShape(EditorialCornerRadius.card),
                colors = CardDefaults.cardColors(containerColor = CardCore),
                border = BorderStroke(1.dp, HairlineStrong),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (scrollWholeBalloon) Modifier.verticalScroll(bodyScroll) else Modifier)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = copy.title,
                            modifier = Modifier.weight(1f).testTag(OnboardingOverlayTags.TITLE),
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = SerifFamily,
                            color = Ink
                        )
                        Text(
                            text = "$stepNumber dari $stepCount",
                            modifier = Modifier
                                .background(InputFill, RoundedCornerShape(EditorialCornerRadius.pill))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag(OnboardingOverlayTags.PROGRESS),
                            style = EyebrowTextStyle,
                            color = Ink
                        )
                    }

                    Text(
                        text = copy.body,
                        modifier = Modifier
                            .then(
                                if (scrollWholeBalloon) Modifier
                                else Modifier.weight(1f, fill = false).verticalScroll(bodyScroll)
                            )
                            .padding(horizontal = 2.dp)
                            .testTag(OnboardingOverlayTags.BODY),
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OverlayTextAction(
                            text = "Lewati",
                            onClick = onSkip,
                            modifier = Modifier.weight(1f),
                            testTag = OnboardingOverlayTags.SKIP,
                            container = Color.Transparent,
                            color = InkMuted
                        )
                        if (!isFirst) {
                            OverlayTextAction(
                                text = "Kembali",
                                onClick = onPrevious,
                                modifier = Modifier.weight(1f),
                                testTag = OnboardingOverlayTags.PREVIOUS,
                                container = InputFill,
                                color = Ink
                            )
                        }
                        OverlayTextAction(
                            text = if (isLast) "Selesai" else "Lanjut",
                            onClick = onNext,
                            modifier = Modifier.weight(1f),
                            testTag = OnboardingOverlayTags.NEXT,
                            container = ActionFill,
                            color = ActionText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String,
    container: Color,
    color: Color
) {
    val shape = RoundedCornerShape(EditorialCornerRadius.pill)

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .background(container)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = color,
            textAlign = TextAlign.Center
        )
    }
}

internal data class OnboardingStepCopy(
    val title: String,
    val body: String
)

/**
 * Copy Indonesia singkat untuk sembilan langkah. Jumlah langkah tidak
 * diduplikasi di sini; progres memakai [OnboardingStep.entries].
 */
internal fun onboardingCopy(step: OnboardingStep): OnboardingStepCopy = when (step) {
    OnboardingStep.ADD_TRANSACTION -> OnboardingStepCopy(
        title = "Isi sendiri",
        body = "Ketuk + untuk mencatat pemasukan atau pengeluaran."
    )

    OnboardingStep.DASHBOARD -> OnboardingStepCopy(
        title = "Beranda",
        body = "Lihat saldo dan transaksi terbaru. Untuk mencari transaksi, buka Lihat semua transaksi."
    )

    OnboardingStep.MONTHLY_BUDGET -> OnboardingStepCopy(
        title = "Atur anggaran bulanan",
        body = "Atur batas pengeluaran untuk bulan yang dipilih dan pantau sisanya."
    )

    OnboardingStep.CATEGORY_BUDGET -> OnboardingStepCopy(
        title = "Pilih kategori anggaran",
        body = "Buka Pilih kategori untuk mengatur batas dan memantau pengeluaran, misalnya belanja."
    )

    OnboardingStep.RECURRING -> OnboardingStepCopy(
        title = "Transaksi rutin",
        body = "Catbit mencatat pemasukan atau pengeluaran otomatis setiap bulan sesuai jadwal."
    )

    OnboardingStep.CHAT -> OnboardingStepCopy(
        title = "Catat lewat Chat",
        body = "Masuk dengan Google, lalu coba “beli bakso 15 ribu”. Periksa usulannya, lalu ketuk Catat."
    )

    OnboardingStep.CALENDAR -> OnboardingStepCopy(
        title = "Kalender",
        body = "Pilih tanggal untuk melihat transaksinya atau menambah catatan di hari itu."
    )

    OnboardingStep.SAVE -> OnboardingStepCopy(
        title = "Laporan di Kalender",
        body = "Bandingkan pemasukan dan pengeluaran. Di Ekspor, pilih bulan untuk disimpan sebagai PDF atau CSV."
    )

    OnboardingStep.SEED_DATA -> OnboardingStepCopy(
        title = "Tambahkan data contoh",
        body = "Di tab Akun, pilih Tambahkan data contoh. Buku harus kosong."
    )
}

/**
 * Geometri murni overlay spotlight.
 *
 * Semua koordinat berada di ruang lokal host overlay (piksel), sama dengan
 * ruang yang dipakai [OnboardingOverlay] saat komponen dipanggil. Fungsi-fungsi
 * ini sengaja bebas dari Compose runtime supaya bisa diuji JVM biasa.
 */

/**
 * Mengubah [target] menjadi lubang spotlight yang aman digambar.
 *
 * - `null`, tidak finit, berukuran nol/negatif, atau sama sekali di luar host
 *   menghasilkan `null` (balon tetap tampil tanpa lubang).
 * - Lubang diperluas [paddingPx] agar tidak menempel ke tepi komponen, lalu
 *   dipotong ke batas host.
 */
internal fun clampSpotlightRect(
    target: Rect?,
    hostSize: Size,
    paddingPx: Float
): Rect? {
    if (target == null) return null
    val hostWidth = hostSize.width
    val hostHeight = hostSize.height
    if (!hostWidth.isFinite() || !hostHeight.isFinite()) return null
    if (hostWidth <= 0f || hostHeight <= 0f) return null
    if (!target.left.isFinite() || !target.top.isFinite() ||
        !target.right.isFinite() || !target.bottom.isFinite()
    ) {
        return null
    }
    if (target.width <= 0f || target.height <= 0f) return null
    if (target.right <= 0f || target.bottom <= 0f ||
        target.left >= hostWidth || target.top >= hostHeight
    ) {
        return null
    }

    val padding = paddingPx.coerceAtLeast(0f)
    val left = (target.left - padding).coerceIn(0f, hostWidth)
    val top = (target.top - padding).coerceIn(0f, hostHeight)
    val right = (target.right + padding).coerceIn(0f, hostWidth)
    val bottom = (target.bottom + padding).coerceIn(0f, hostHeight)
    if (right - left < 1f || bottom - top < 1f) return null

    return Rect(left, top, right, bottom)
}

/**
 * Tinggi maksimum balon yang masih muat di salah satu sisi lubang.
 *
 * Bila kedua sisi sempit (mis. lubang hampir memenuhi host atau dialog
 * terbatas), fungsi ini mengembalikan tinggi host dikurangi margin agar balon
 * tetap dapat ditampilkan dan tombolnya terjangkau; balon boleh menutupi
 * target pada fallback itu. Isi balon yang panjang digulir oleh komponen.
 */
internal fun balloonMaxHeight(
    hostSize: Size,
    hole: Rect?,
    gapPx: Float,
    marginPx: Float,
    minUsablePx: Float
): Float {
    val hostHeight = hostSize.height
    if (!hostHeight.isFinite() || hostHeight <= 0f) return 0f
    val fullHeight = (hostHeight - 2f * marginPx).coerceAtLeast(0f)
    if (hole == null) return fullHeight

    val above = (hole.top - gapPx - marginPx).coerceAtLeast(0f)
    val below = (hostHeight - hole.bottom - gapPx - marginPx).coerceAtLeast(0f)
    val side = max(above, below)
    return if (side < minUsablePx) fullHeight else side
}

/**
 * Posisi atas balon (piksel) agar berada di atas target bila muat, di bawah
 * bila hanya sisi itu yang muat, dan tetap di dalam host pada fallback.
 */
internal fun balloonTop(
    hostSize: Size,
    hole: Rect?,
    balloonHeightPx: Float,
    gapPx: Float,
    marginPx: Float
): Float {
    val hostHeight = hostSize.height
    val height = balloonHeightPx.coerceAtLeast(0f)
    val maxTop = (hostHeight - height - marginPx).coerceAtLeast(0f)
    val minTop = marginPx.coerceAtMost(maxTop)

    if (hole == null) return maxTop

    val aboveSpace = hole.top - gapPx - marginPx
    val belowSpace = hostHeight - hole.bottom - gapPx - marginPx
    val top = when {
        height <= aboveSpace -> hole.top - gapPx - height
        height <= belowSpace -> hole.bottom + gapPx
        aboveSpace >= belowSpace -> marginPx
        else -> hostHeight - height - marginPx
    }
    return top.coerceIn(minTop, maxTop)
}
