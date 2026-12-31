package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.*
import com.example.ui.common.FinancialTrackerScreen
import com.example.ui.theme.*
import com.example.ui.export.SimpanTestPrefs
import java.io.File
import java.time.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-xhdpi", shadows = [SimpanTestPrefs::class],
    instrumentedPackages = ["com.example.util"])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookJourneyTest {
    @get:Rule val ui = createComposeRule()
    private lateinit var host: View
    private lateinit var db: AppDatabase
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Before fun syntheticLedger() {
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }.set(null, db)
    }

    @After fun close() = AppDatabase.resetDatabaseInstance()

    private fun shot(name: String, panel: Boolean = false) {
        ui.waitForIdle()
        val image = ui.runOnIdle {
            val view = if (panel) {
                android.view.inspector.WindowInspector.getGlobalWindowViews().last { it !== host.rootView && it.width > 0 && it.height > 0 }
            } else host
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        File("build/catbit-preview/$name.png").apply { parentFile?.mkdirs() }.outputStream().use {
            check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        image.recycle()
    }

    private fun awaitText(label: String) {
        ui.waitUntil(15000) { ui.onAllNodesWithText(label, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun realNavigationManualAndReports() {
        ui.setContent {
            host = LocalView.current
            MyApplicationTheme(ThemeController.mode == ThemeMode.DARK) { FinancialTrackerScreen(app) }
        }
        awaitText("Mau catat apa")
        shot("09-buku-kosong")
        ui.onNodeWithTag("nav_transaksi_baru").performClick()
        ui.onNodeWithTag("form_description_input").performTextInput("Gaji pertama")
        ui.onNodeWithTag("form_amount_input").performTextInput("4800000")
        ui.onNodeWithTag("form_submit_button").performScrollTo().performClick()
        awaitText("Gaji pertama")
        val repo = FinancialRecordRepository.create(db)
        val month = YearMonth.now()
        val zone = ZoneId.systemDefault()
        runBlocking {
            repo.insertAll((1..82).map { i ->
                val day = (i - 1) % month.lengthOfMonth() + 1
                val income = i % 9 == 0
                val category = if (income) "Bonus" else listOf("Makanan", "Transportasi", "Belanja", "Tagihan")[i % 4]
                FinancialRecord(description = if (i == 4) "Kopi istimewa" else "$category $i",
                    amount = if (income) 225000L else 10000L + i * 500L,
                    type = if (income) "income" else "expense", category = category,
                    date = month.atDay(day).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), notes = "")
            })
        }
        ui.onNodeWithContentDescription("Lihat semua transaksi").performClick()
        ui.onNodeWithTag("history_search_input").performTextInput("Kopi istimewa")
        awaitText("1 ditampilkan")
        ui.onNode(hasText("Kopi istimewa") and !hasSetTextAction()).performClick()
        ui.onNodeWithText("Ubah").performClick()
        ui.onNodeWithTag("form_description_input").performTextReplacement("Kopi pagi")
        ui.onNodeWithTag("form_submit_button").performScrollTo().performClick()
        awaitText("Tidak ada transaksi")
        ui.onNodeWithContentDescription("Tutup").performClick()
        ui.onNodeWithTag("nav_kalender").performClick()
        ui.onNodeWithTag("calendar_day_4").assertExists()
        awaitText("Hari ini")
        awaitText("83 transaksi")
        shot("10-kalender")
        ui.onNodeWithTag("calendar_chart_background").assertExists()
        awaitText("83 transaksi")
        ui.onNodeWithText("Rincian grafik").performScrollTo().performClick()
        ui.onNodeWithText("1–7").assertExists()
        shot("11-laporan", true)
        ui.onNodeWithContentDescription("Tutup").performClick()
        ui.onNodeWithText("7 hari").performScrollTo()
        ui.onNodeWithText("7 hari").performClick()
        awaitText("Selisih ·")
        shot("12-harian")
        ui.onNodeWithTag("calendar_scroll").performScrollToIndex(0)
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        awaitText("Transaksi rutin")
        shot("13-pengaturan")
        ui.onNodeWithContentDescription("Tutup").performClick()
        ui.onNodeWithTag("nav_akun").performClick()
        ui.onNodeWithText("Data dan cadangan").assertExists()
        ui.onNodeWithTag("drive_section_toggle").performScrollTo().performClick()
        awaitText("Hubungkan akun Google")
        shot("14-drive")
        ui.onNodeWithTag("account_detail_back").performClick()
        ui.onNodeWithTag("drive_section_toggle").assertExists()
        ui.onNodeWithTag("nav_chat").performClick()
        awaitText("Catat lewat Chat")
        shot("15-chat-tamu")
        ui.onNodeWithTag("nav_beranda").performClick()
        ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("Lihat semua transaksi").fetchSemanticsNodes().isNotEmpty() }
        shot("16-beranda")
        for (target in listOf("chat","kalender","akun","kalender","chat","akun")) {
            ui.onNodeWithTag("nav_$target").performTouchInput { click(center) }
            ui.onNodeWithTag("nav_$target").assertIsSelected()
            ui.onNodeWithTag("nav_beranda").performTouchInput {
                click(androidx.compose.ui.geometry.Offset(center.x, height * if (target == "chat") .29f else .78f))
            }
            ui.onNodeWithTag("nav_beranda").assertIsSelected()
            ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("Lihat semua transaksi").fetchSemanticsNodes().isNotEmpty() }
        }
        ui.mainClock.autoAdvance = false
        try {
            for (tab in listOf("kalender","akun","chat","beranda")) {
                ui.onNodeWithTag("nav_$tab").performTouchInput { click(center) }
                ui.mainClock.advanceTimeByFrame()
            }
        } finally { ui.mainClock.autoAdvance = true }
        ui.onNodeWithTag("nav_beranda").assertIsSelected()
        ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("Lihat semua transaksi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Lihat semua transaksi").performClick()
        ui.onNodeWithTag("history_search_input").assertTextContains("Kopi istimewa")
        ui.onNodeWithTag("history_search_input").performTextReplacement("Kopi pagi")
        awaitText("1 ditampilkan")
        ui.onNode(hasText("Kopi pagi") and !hasSetTextAction()).assertExists()
        check(runBlocking { repo.getRecordCount() } == 83)
    }

    @Test fun partialBudgetFailureRollsBackAndUnchangedRetryDoesNothing() = runBlocking {
        val sql = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { db.openHelper.writableDatabase }
        sql.execSQL("CREATE TRIGGER reject_second BEFORE INSERT ON category_budgets WHEN NEW.categoryId='second' BEGIN SELECT RAISE(ABORT, 'test failure'); END")
        val limits = mapOf("first" to 400L, "second" to 600L)
        suspend fun save() = com.example.ui.common.writeBudget(db,1000,limits,limits.keys.toList())
        check(runCatching { save() }.isFailure)
        check(db.appSettingDao().find("monthly_budget_limit") == null)
        check(db.categoryBudgetDao().findByCategoryId("first") == null)
        sql.execSQL("DROP TRIGGER reject_second")
        check(save())
        check(!save())
        check(com.example.ui.common.writeBudget(db,0,limits,limits.keys.toList()))
        check(db.categoryBudgetDao().findByCategoryId("first")?.budgetLimit == 400L)
    }
}
