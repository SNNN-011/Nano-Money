package com.example.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.onSizeChanged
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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.FinancialRecord
import com.example.ui.home.*
import com.example.ui.common.*
import com.example.ui.chat.*
import com.example.ui.onboarding.OnboardingAnchor
import com.example.ui.analysis.*
import com.example.ui.transaction.TransaksiBaruTabContent
import com.example.data.remote.ExtractionResult
import java.io.File
import java.time.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CatbitVisualTest {
    @get:Rule val compose = createComposeRule()
    private val rows = listOf("Makanan", "Transportasi", "Belanja", "Tagihan").mapIndexed { i, name ->
        FinancialRecord(i + 1, listOf("Kopi susu", "Kereta", "Belanja mingguan", "Internet")[i],
            listOf(23000L, 17000L, 325000L, 245000L)[i], "expense", name, System.currentTimeMillis(), "")
    }
    private lateinit var host: android.view.View
    private fun capture(name: String) {
        compose.waitForIdle()
        val bitmap = compose.runOnIdle {
            val bitmap = android.graphics.Bitmap.createBitmap(host.width, host.height, android.graphics.Bitmap.Config.ARGB_8888)
            host.draw(android.graphics.Canvas(bitmap))
            bitmap
        }
        check(bitmap.width > 300 && bitmap.height > 600)
        File("build/catbit-preview/$name.png").apply { parentFile?.mkdirs() }.outputStream().use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }

    @Test fun nativeFlow() {
        val tab = mutableStateOf(TrackerTab.BERANDA)
        val night = mutableStateOf(false)
        val hidden = mutableStateOf(false)
        val welcome = mutableStateOf(true)
        val spin = mutableIntStateOf(0)
        val input = mutableStateOf("")
        if (File("build/record-catbit").exists()) compose.mainClock.autoAdvance = false
        compose.setContent {
            host = androidx.compose.ui.platform.LocalView.current
            MyApplicationTheme(night.value) {
                Surface(color = Cream, modifier = Modifier.fillMaxSize()) {
                    if (welcome.value) PawWelcome { welcome.value = false }
                    else Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f)) {
                            when (tab.value) {
                                TrackerTab.BERANDA -> BerandaTabContent(
                                    totalIncome = 6500000, totalExpense = 1677500, currentBalance = 4822500,
                                    monthlyBudgetLimit = 3500000, categoryNameById = emptyMap(),
                                    balanceVisible = !hidden.value, onToggleBalanceVisible = { hidden.value = !hidden.value },
                                    categorySpending = rows.associate { it.category to it.amount }, selectedBudgetOffset = 0,
                                    onBudgetOffsetChange = {}, onSetBudgetClick = {}, onDeleteBudgetClick = {},
                                    recent = rows, count = 4, onHistory = {}, onOpen = {}, onSettings = {}, onDrive = {},
                                    onChat = {}, onManual = {}, onReport = {}, claimFlight = { false },
                                    active = false, recurringDialogOpen = remember { mutableStateOf(false) },
                                    recurringInfoDialogOpen = remember { mutableStateOf(false) }
                                )
                                TrackerTab.CHAT -> Column(Modifier.fillMaxSize()) {
                                    ChatHeader(false, if (spin.intValue == 0) PawMotion.Hello else PawMotion.Spin,
                                        spin.intValue, { spin.intValue++ }, {}, {})
                            Column(Modifier.weight(1f).fillMaxWidth().chatPaper().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom)) {
                                        UserMessageBubble("Bakso 15k dan Gojek 10k")
                                        Proposal(ExtractionResult(description = "Bakso", amount = 15000, type = "expense",
                                            category = "Makanan"), ChatViewModel.ReviewState(total = 2), {}, {}, {})
                                    }
                                    ChatComposer(input.value, { input.value = it }, true, {}, {}, false)
                                }
                                TrackerTab.TRANSAKSI_BARU -> TransaksiBaruTabContent(false, "", "", "income", "Gaji",
                                    System.currentTimeMillis(), "", null, null, null, false, listOf("Gaji"), {}, {}, {}, {}, {}, {}, {}, {}, {}, onSaveRecord = { false })
                                else -> Column {
                                    PageTitle("Laporan") {}
                                    val groups = listOf(1800L,1400L,1200L,1500L,0L).mapIndexed { i, total ->
                                        FlowGroup("${7*i+1}–${minOf(31,7*i+7)}", "Minggu ${i+1}", if (total == 0L) emptyList()
                                        else listOf(rows[0].copy(type = "income", amount = total*1000), rows[1].copy(amount = (500 + 110*i)*1000L)))
                                    }
                                    val flow = CashFlow(FlowGroup("","",groups.flatMap { it.records }),groups, emptyList())
                                    var pick by remember { mutableStateOf(groups[3]) }
                                    BezelCard(Modifier.padding(20.dp)) { CashChart(flow, pick) { pick = it }
                                        Text(pick.caption) }
                                }
                            }
                        }
                        CatbitNavigation(tab.value.name, { tab.value = it }, { tab.value = TrackerTab.TRANSAKSI_BARU },
                            remember { OnboardingAnchor() }, remember { OnboardingAnchor() }, remember { OnboardingAnchor() },
                            remember { OnboardingAnchor() }, remember { OnboardingAnchor() })
                    }
                }
            }
        }
        val movie = File("build/record-catbit").exists()
        var frame = 0
        fun frames(count: Int) {
            if (!movie) return
            repeat(count) {
                compose.mainClock.advanceTimeBy(48)
                capture("frames/f" + frame++.toString().padStart(4, '0'))
            }
        }
        if (movie) {
            compose.mainClock.autoAdvance = false
            frames(40)
            compose.mainClock.autoAdvance = true
        }
        capture("01-sambutan")
        compose.onNodeWithTag("welcome_start").performClick()
        capture("02-beranda")
        frames(16)
        compose.onNodeWithText("Makan").performClick()
        frames(10)
        compose.onNodeWithContentDescription("Sembunyikan nominal di Beranda").performClick()
        compose.onNodeWithText("Kopi susu").assertDoesNotExist()
        capture("03-tersembunyi")
        frames(7)
        if (movie) compose.mainClock.autoAdvance = false
        compose.runOnIdle { night.value = true; hidden.value = false }
        frames(30)
        compose.mainClock.autoAdvance = true
        capture("04-malam")
        compose.runOnIdle { night.value = false }
        compose.onNodeWithTag("nav_chat").performClick()
        capture("05-chat")
        if (movie) compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Sapa Catbit").performClick()
        frames(35)
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { check(spin.intValue == 1) }
        compose.onNodeWithTag("nav_transaksi_baru").performClick()
        capture("06-catat")
        frames(16)
        compose.onNodeWithTag("nav_kalender").performClick()
        capture("07-grafik")
        frames(12)
        compose.onNodeWithText("1–7").performClick()
        compose.onNodeWithText("Minggu 1").assertExists()
        capture("08-pilih")
        frames(14)
    }

    @Test fun skyNeverPaintsBelowPanelDuringReversal() {
        val dark = mutableStateOf(false)
        val width = mutableIntStateOf(320)
        var edge = 0
        var panelWidth = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            host = androidx.compose.ui.platform.LocalView.current
            MyApplicationTheme(dark.value) {
                Box(Modifier.fillMaxSize().background(Color.Magenta)) {
                    Box(Modifier.width(width.intValue.dp).onSizeChanged {
                        edge = it.height
                        panelWidth = it.width
                    }) {
                        BalanceLandscape(1000, 1200, 200, true, {}, {}, {}, { false })
                    }
                }
            }
        }
        for (w in listOf(320, 360, 400)) {
            width.intValue = w
            for ((phase, duration) in listOf(2, 2, 14, 14).withIndex()) {
                dark.value = phase % 2 == 0
                repeat(duration) { frame ->
                    compose.mainClock.advanceTimeBy(80)
                    compose.waitForIdle()
                    compose.runOnIdle {
                        check(edge > 0 && panelWidth > 0)
                        val bitmap = android.graphics.Bitmap.createBitmap(host.width, host.height, android.graphics.Bitmap.Config.ARGB_8888)
                        host.draw(android.graphics.Canvas(bitmap))
                        for (y in edge + 1 until minOf(edge+128, host.height) step 3)
                            for (x in 1 until panelWidth step 5) check(bitmap.getPixel(x,y) == android.graphics.Color.MAGENTA) {
                                "Sky escaped at $x,$y (width $w phase $phase frame $frame)"
                            }
                        bitmap.recycle()
                    }
                    if (phase == 2 && frame == 1) capture("transisi-$w")
                if (w == 400 && phase >= 2 && frame < 6) capture("g5-sky-$phase-$frame")
                }
            }
        }
    }
}
