package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.inspector.WindowInspector
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.*
import com.example.ui.components.*
import com.example.ui.chat.*
import com.example.data.remote.ExtractionResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.export.DatabaseBackupSection
import com.example.ui.export.SimpanPage
import com.example.util.GoogleDriveHelper.DriveBackupFile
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
class GalleryJourneyTest {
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
                WindowInspector.getGlobalWindowViews().last { it !== host.rootView && it.width > 0 && it.height > 0 }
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


    private fun open(tab: String) {
        ui.setContent {
            host = LocalView.current
            MyApplicationTheme(false) { FinancialTrackerScreen(app) }
        }
        awaitText("Mau catat apa")
        if (tab == "settings") {
            ui.onNodeWithContentDescription("Pengaturan").performClick()
            awaitText("Transaksi rutin")
        } else ui.onNodeWithTag("nav_$tab").performClick()
    }

    @Test fun everyTabPairAndThemeWhileSheetOpen() {
        val dark = mutableStateOf(false)
        ui.setContent {
            host = LocalView.current
            MyApplicationTheme(dark.value) { FinancialTrackerScreen(app) }
        }
        awaitText("Mau catat apa")
        val tabs = listOf("beranda", "chat", "kalender", "akun")
        fun visit(tab: String) {
            ui.onNodeWithTag("nav_$tab").performClick()
            ui.onNodeWithTag("nav_$tab").assertIsSelected()
            ui.onNodeWithTag("page_" + tab.uppercase()).assertIsDisplayed()
            for (other in tabs - tab) ui.onNodeWithTag("page_" + other.uppercase()).assertDoesNotExist()
        }
        for ((i, source) in tabs.withIndex()) {
            ui.runOnIdle { dark.value = i % 2 != 0 }
            visit(source)
            for (target in tabs - source) {
                visit(target)
                if (source == "kalender" && target == "akun") shot("g11-akun")
                if (source == "chat" && target == "akun") shot("g11-akun-gelap")
                if (source == "beranda" && target == "chat") shot("g11-chat")
                if (source == "akun" && target == "chat") shot("g11-chat-gelap")
                visit(source)
            }
        }
        ui.onNodeWithTag("nav_transaksi_baru").performClick()
        ui.onNodeWithTag("form_description_input").performTextInput("Draf G5")
        ui.onNodeWithTag("form_category_selection_grid").performClick()
        ui.mainClock.autoAdvance = false
        try {
            repeat(4) {
                ui.runOnUiThread { dark.value = !dark.value }
                ui.mainClock.advanceTimeBy(112)
                ui.onNodeWithTag("category_search").assertExists()
            }
        } finally { ui.mainClock.autoAdvance = true }
        ui.onNodeWithContentDescription("Kembali ke formulir").performClick()
        ui.onNodeWithTag("form_description_input").assertTextContains("Draf G5")
    }

    @Test fun calendarToAccountFirstFrames() {
        open("kalender")
        awaitText("Hari ini")
        ui.mainClock.autoAdvance = false
        try {
            ui.onNodeWithTag("nav_akun").performClick()
            for (frame in 1..8) {
                ui.mainClock.advanceTimeByFrame()
                if (frame in listOf(1, 2, 4, 8)) shot("g11-account-frame-$frame")
                if (frame >= 3) {
                    ui.onNodeWithTag("page_AKUN").assertIsDisplayed()
                    ui.onNodeWithTag("calendar_day_4").assertDoesNotExist()
                }
            }
        } finally { ui.mainClock.autoAdvance = true }
    }

    @Test fun directThemeAndGroupedSettings() {
        open("settings")
        val original = ThemeController.mode
        try {
            for (mode in listOf("dark", "system", "light")) {
                ui.onNodeWithTag("theme_$mode").performScrollTo().performClick().assertIsSelected()
            }
            ui.onNodeWithText("Pencatatan").performScrollTo().performClick()
            ui.onNodeWithText("Pengingat").assertExists()
            ui.onNodeWithText("Kategori").assertExists()
        } finally {
            ui.runOnIdle { ThemeController.set(app, original) }
        }
    }

    @Test fun licenseAndPinReturnToTheirOwnGroup() {
        open("settings")
        ui.onNodeWithText("Bantuan dan aplikasi").performScrollTo().performClick()
        ui.onNodeWithText("Lisensi perangkat lunak").performScrollTo().performClick()
        awaitText("Tutup")
        ui.onNodeWithText("Tutup").performClick()
        ui.onNodeWithTag("open_software_licenses").assertExists()
        ui.onNode(hasContentDescription("Tutup") and hasAnyAncestor(isDialog())).performClick()
        ui.onNodeWithText("Privasi dan keamanan").performScrollTo().performClick()
        ui.onNodeWithTag("pin_switch").performClick()
        ui.onNodeWithTag("pin_screen").assertExists()
        ui.onNodeWithText("Batal").performScrollTo().performClick()
        ui.onNodeWithTag("pin_switch").assertExists()
    }

    @Test fun firstVisitStartsTourAndSkipFinishesIt() {
        val controller = com.example.ui.onboarding.OnboardingController()
        var finished = false
        ui.setContent {
            MyApplicationTheme(false) {
                FinancialTrackerScreen(app, onboardingController = controller,
                    onboardingGateReady = { true }, onboardingAutoStart = { true },
                    onOnboardingFinish = { _, _ -> finished = true })
            }
        }
        awaitText("Isi sendiri")
        ui.onNodeWithText("Lewati").performClick()
        ui.runOnIdle { check(finished && controller.session == null) }
    }

    @Test fun formKeepsNotesWhenCollapsed() {
        open("kalender")
        ui.onNodeWithTag("calendar_day_4").performClick()
        ui.onNodeWithTag("nav_transaksi_baru").performClick()
        ui.onNodeWithTag("manage_categories_button").assertDoesNotExist()
        ui.onNodeWithTag("form_category_selection_grid").performClick()
        ui.onNodeWithTag("manage_categories_button").assertExists()
        ui.onNodeWithContentDescription("Kembali ke formulir").performClick()
        ui.onNodeWithContentDescription("Tambah catatan").performScrollTo().performClick()
        ui.onNodeWithTag("form_notes_input").performTextInput("Contoh uji")
        ui.onNodeWithContentDescription("Tutup catatan").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Tambah catatan").performScrollTo().performClick()
        ui.onNodeWithTag("form_notes_input").assertTextContains("Contoh uji")
    }
    @Test fun returningToTabDoesNotReopenSettings() {
        open("kalender")
        awaitText("Hari ini")
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        ui.onNodeWithText("Pencatatan").performClick()
        ui.onNodeWithText("Transaksi rutin").performClick()
        awaitText("Belum ada transaksi rutin")
        ui.onNode(hasContentDescription("Tutup") and hasAnyAncestor(isDialog())).performClick()
        ui.onNodeWithText("Pengingat").assertExists()
        ui.onNode(hasContentDescription("Tutup") and hasAnyAncestor(isDialog())).performClick()
        ui.onNodeWithContentDescription("Tutup").performClick()
        ui.onNodeWithTag("nav_kalender").assertIsSelected()
        awaitText("Hari ini")
    }

    @Test fun accountHeroAndShortcutUseSameBackupPage() {
        open("akun")
        for (tag in listOf("account_backup_card","drive_section_toggle")) {
            ui.onNodeWithTag(tag).performScrollTo().performClick()
            awaitText("Hubungkan akun Google")
            ui.onNodeWithTag("account_detail_back").performClick()
            ui.onNodeWithTag("nav_akun").assertIsSelected()
        }
    }

    @Test fun calendarPlusUsesSelectedDayAndExpense() {
        open("kalender")
        ui.onNodeWithTag("calendar_day_4").performScrollTo().performClick()
        ui.onNodeWithText("Catat").assertDoesNotExist()
        ui.onNodeWithTag("nav_transaksi_baru").performClick()
        val millis = java.time.YearMonth.now().atDay(4).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        ui.onNodeWithText(com.example.ui.config.FormatUtils.formatDate(millis)).assertExists()
        ui.onNode(hasText("Pengeluaran") and hasAnyAncestor(isDialog())).assertIsSelected()
        shot("g11-catat",true)
    }

    @Test fun reminderTimeReturnsToSettings() {
        open("settings")
        ui.onNodeWithText("Pencatatan").performClick()
        ui.onNodeWithTag("reminder_time").performClick()
        ui.onNodeWithTag("reminder_save").assertExists()
        shot("g11-pengingat",true)
        ui.onNodeWithText("Batal").performClick()
        ui.onNodeWithTag("reminder_save").assertDoesNotExist()
        ui.onNodeWithText("Transaksi rutin").assertExists()
    }

    @Test fun dailyAndAllMonths() {
        open("kalender")
        ui.onNodeWithTag("calendar_day_4").performClick()
        awaitText("Belum ada transaksi di tanggal ini")
        shot("17-tanggal")
        ui.onNodeWithTag("nav_kalender").performClick()
        awaitText("Belum ada transaksi pada periode ini")
        shot("18-laporan-kosong")
        ui.onNodeWithText("Semua").performClick()
        ui.onNodeWithText("Semua").assertExists()
        awaitText("Belum ada transaksi pada periode ini")
        shot("19-semua-bulan")
    }

    @Test fun sampleDataMenuRemainsVisibleWhenBookHasTransactions() {
        open("akun")
        ui.onNodeWithText("Data dan cadangan").assertExists()
        ui.onNodeWithTag("sample_data_row").performScrollTo().performClick()
        ui.onNodeWithTag("confirm_sample_data").assertIsEnabled()
        ui.onNodeWithText("Batal").performClick()

        runBlocking {
            db.financialRecordDao().insertRecord(
                FinancialRecord(0, "Belanja uji", 15000, "expense", "Belanja", System.currentTimeMillis(), "")
            )
        }
        awaitText("Tersedia untuk buku kosong")
        ui.onNodeWithTag("sample_data_row").performScrollTo().performClick()
        awaitText("Buku ini sudah berisi transaksi")
        ui.onNodeWithTag("confirm_sample_data").assertDoesNotExist()
        check(runBlocking { db.financialRecordDao().getRecordCount() } == 1)
    }

    @Test fun categoryAndPersonalization() {
        open("settings")
        ui.onNodeWithText("Pencatatan").performClick()
        ui.onNodeWithText("Kategori").performClick()
        shot("g11-kelola",true)
        ui.onNodeWithTag("new_category_button").performClick()
        ui.onNodeWithText("Hobi").performClick()
        ui.onNodeWithTag("symbol_25").performClick()
        ui.onNodeWithTag("symbol_25").assertIsSelected()
        ui.onNodeWithTag("new_category_input").performTextInput("Kucing uji")
        ui.onNodeWithTag("add_category_confirm_button").performClick()
        ui.waitUntil(15000) {
            ui.onAllNodesWithTag("rename_category_button_kucing uji").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun recurringPickersKeepFormAndDraft() {
        open("settings")
        ui.onNodeWithText("Pencatatan").performClick()
        ui.onNodeWithText("Transaksi rutin").performClick()
        ui.onNodeWithTag("add_recurring_trigger_button").performClick()
        ui.onNodeWithTag("recurring_desc_input").performTextInput("Jadwal uji")
        ui.onNodeWithTag("recurring_amount_input").performTextInput("15000")

        ui.onNodeWithTag("recurring_category_input").performScrollTo().performClick()
        ui.onNodeWithTag("category_search").assertIsDisplayed()
        ui.onNodeWithContentDescription("Kembali").performClick()
        ui.onNodeWithTag("recurring_desc_input").assertTextContains("Jadwal uji")
        ui.onNodeWithTag("recurring_category_input").performScrollTo().performClick()
        ui.onNodeWithText("Belanja").performScrollTo().performClick()

        ui.onNodeWithTag("recurring_day_input").performScrollTo().performClick()
        ui.onNodeWithText("Tambah jadwal").assertIsDisplayed()
        ui.onNodeWithTag("recurring_day_15").performScrollTo().performClick()
        ui.onNodeWithTag("recurring_day_input").assertTextContains("15")
        ui.onNodeWithTag("recurring_category_input").assertTextContains("Belanja")
        ui.onNodeWithTag("recurring_desc_input").assertTextContains("Jadwal uji")
        ui.onNodeWithTag("recurring_save_submit").assertIsEnabled()
    }

    @Test fun scheduleAndInvalidAmount() {
        open("settings")
        ui.onNodeWithText("Pencatatan").performClick()
        ui.onNodeWithText("Transaksi rutin").performClick()
        awaitText("Belum ada transaksi rutin")
        ui.onNodeWithTag("add_recurring_trigger_button").performClick()
        ui.onNodeWithTag("recurring_desc_input").performTextInput("Bulanan")
        ui.onNodeWithTag("recurring_amount_input").performTextInput("15000")
        ui.onNodeWithTag("recurring_amount_input").performTextReplacement("15k")
        val value = ui.onNodeWithTag("recurring_amount_input").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.EditableText]
        check(value.text.isEmpty())
    }

    @Test fun pinAndProtection() {
        open("settings")
        ui.onNodeWithText("Privasi dan keamanan").performScrollTo().performClick()
        ui.onNodeWithTag("pin_switch").performScrollTo().performClick()
        awaitText("Buat PIN")
        ui.onNodeWithText("Batal").performClick()
        ui.onNodeWithTag("pin_switch").assertIsOff()
    }

    @Test fun budgetRejectsDecimalsOverEarlierAmount() {
        open("kalender")
        awaitText("Belum ada transaksi pada periode ini")
        ui.onNodeWithTag("calendar_scroll").performScrollToNode(hasText("Anggaran"))
        ui.onNodeWithText("Anggaran").performClick()
        ui.onNodeWithTag("budget_limit_input").performTextInput("15000")
        ui.onNodeWithTag("budget_limit_input").performTextReplacement("15.000,00")
        ui.onNodeWithTag("save_budget_button").assertIsNotEnabled()
        ui.onNodeWithTag("budget_limit_input").performTextReplacement("50000")
        ui.onNodeWithTag("save_budget_button").performClick()
        ui.waitUntil(10000) { runBlocking { db.appSettingDao().find("monthly_budget_limit")?.valueLong == 50000L } }
    }

    @Test fun nameResetAndTyping() {
        var text by mutableStateOf("")
        ui.setContent {
            host = LocalView.current
            MyApplicationTheme(false) {
                Column {
                    ChatHeader(false, PawMotion.Hello, 1, {}, {}, {})
                    ChatComposer(text, { text = it },true,{}, {},false)
                }
            }
        }
        ui.onNodeWithContentDescription("Ubah nama").performClick()
        ui.onNodeWithTag("assistant_name").performTextReplacement("Milo")
        ui.onNodeWithText("Simpan").performClick()
        ui.onNodeWithText("Milo").assertExists()
        ui.onNodeWithContentDescription("Ubah nama").performClick()
        ui.onNodeWithText("Gunakan nama Catbit").performClick()
        ui.onNodeWithText("Simpan").performClick()
        ui.onNodeWithText("Milo").assertDoesNotExist()
        ui.onNodeWithTag("chat_input").performTextInput("Kopi")
        ui.onNodeWithTag("chat_input").assertTextContains("Kopi")
    }

    @Test fun failedProposalRetryAndPreventDoubleAction() {
        var status by mutableStateOf(ChatViewModel.ReviewState(failure = "Belum tersimpan"))
        var saves = 0
        ui.setContent {
            host = LocalView.current
            MyApplicationTheme(false) {
                Proposal(ExtractionResult(description = "Bakso", amount = 15000, type = "expense", category = "Makanan"),
                    status, {}, { error("unexpected cancellation") }, { saves++; status = status.copy(writing = true, failure = null) })
            }
        }
        ui.onNodeWithText("Coba lagi").performClick()
        ui.onNodeWithTag("confirm_yes_button").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Batal").assertDoesNotExist()
        check(saves == 1)
    }

    @Test fun trashAndHelp() {
        open("akun")
        ui.onNodeWithText("Data dan cadangan").assertExists()
        ui.onNodeWithTag("trash_detail_row").performScrollTo().performClick()
        awaitText("Sampah kosong")
        shot("20-sampah")
        ui.onNodeWithTag("account_detail_back").performClick()
        ui.onNodeWithTag("trash_detail_row").assertExists()
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        ui.onNodeWithText("Bantuan dan aplikasi").performScrollTo().performClick()
        ui.onNodeWithTag("open_software_licenses").performScrollTo().performClick()
        awaitText("Lisensi perangkat lunak")
    }

    @Test fun drivePreviewErrorsScheduleAndConfirmations() {
        val file = DriveBackupFile("demo","Catbit_1_safety_${java.util.UUID.randomUUID()}.book","2026-12-28T08:00:00Z",3000,"synthetic")
        var files by mutableStateOf(emptyList<DriveBackupFile>())
        var error by mutableStateOf<String?>(null)
        var restore by mutableStateOf<DriveBackupFile?>(null)
        var busy by mutableStateOf(false)
        var schedule by mutableStateOf("daily")
        ui.setContent {
            host = LocalView.current
            MyApplicationTheme(false) {
                androidx.compose.material3.Surface(color = Cream) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
                        SheetTitle("Cadangan") {}
                        DatabaseBackupSection(
                            SimpanPage.DRIVE, {}, 0, true, {}, schedule, 8, 30, 2,
                            { interval, _, _, _ -> schedule = interval },
                            "synthetic", "uji@example.invalid", true, false, busy, {},
                            files, {}, restore, { restore = it }, error, { error = it }, {}, {}, {})
                    }
                }
            }
        }
        ui.onNodeWithText("Belum ada cadangan").assertExists()
        shot("21-drive-kosong")
        ui.runOnIdle { busy = true }
        ui.onNodeWithTag("backup_to_drive_now_button").assertIsNotEnabled()
        ui.runOnIdle { busy = false; error = "Koneksi terputus" }
        ui.onNodeWithText("Hubungkan ulang Google Drive").assertExists()
        shot("22-drive-gagal")
        ui.runOnIdle { error = null; files = listOf(file) }
        ui.onNodeWithText("Atur jadwal", substring = true).performScrollTo().performClick()
        ui.onNodeWithText("Mingguan").performClick()
        ui.onNodeWithText("Simpan jadwal").performClick()
        ui.runOnIdle { check(schedule == "weekly") }
        shot("23-drive-riwayat")
        ui.onNodeWithText("Atur jadwal", substring = true).performScrollTo().performClick()
        ui.onNodeWithText("Harian").performClick()
        ui.onNodeWithText("Simpan jadwal").performClick()
        ui.runOnIdle { check(schedule == "daily") }
        ui.onNodeWithContentDescription("Kelola cadangan " + file.name).performScrollTo().performClick()
        ui.onNodeWithText("Detail cadangan").assertExists()
        ui.onNodeWithTag("restore_drive_backup_demo").performClick()
        ui.onNodeWithTag("confirm_restore_drive_backup").assertExists()
        ui.onNodeWithTag("cancel_restore_drive_backup").performClick()
        ui.runOnIdle { check(restore == null) }
        ui.onNodeWithContentDescription("Kelola cadangan " + file.name).performClick()
        ui.onNodeWithText("Hapus cadangan").performClick()
        ui.onNodeWithText("Hapus dari Drive").assertExists()
        ui.onNodeWithText("Batal").performClick()
        ui.runOnIdle { check(files.single() == file) }
    }

    @Test fun cancelBulkDeleteAndKeepBook() {
        var showing by mutableStateOf(true)
        ui.setContent {
            MyApplicationTheme(false) {
                if (showing) com.example.ui.export.DeleteAllRecordsDialog(82, { error("unexpected delete") }, { showing = false })
            }
        }
        ui.onNodeWithTag("delete_all_step1_confirm").performClick()
        ui.onNodeWithTag("delete_all_step2_confirm").assertIsNotEnabled()
        ui.onNodeWithTag("delete_all_step2_cancel").performClick()
        ui.runOnIdle { check(!showing) }
    }

    @Test fun incomeOnlyAndGlobalSort() {
        val repo = FinancialRecordRepository.create(db)
        runBlocking {
            repo.insertAll((1..90).map { i ->
                FinancialRecord(description = "Masuk $i", amount = (91L-i)*1000, type = "income",
                    category = "Bonus", date = System.currentTimeMillis() - 90000L + i, notes = "")
            })
        }
        ui.setContent {
            host = LocalView.current
            MyApplicationTheme(false) { FinancialTrackerScreen(app) }
        }
        ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("Lihat semua transaksi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Lihat semua transaksi").performClick()
        shot("g10-riwayat", panel = true)
        ui.onNodeWithTag("history_sort_button").performClick()
        shot("g10-urutan", panel = true)
        ui.onNodeWithText("Terbesar").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Masuk 1").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Masuk 1").assertIsDisplayed().performClick()
        shot("g10-detail", panel = true)
        ui.onNodeWithText("Pindahkan ke Sampah").performClick()
        ui.onNodeWithTag("confirm_delete_button").assertIsEnabled()
        shot("g10-konfirmasi-hapus", panel = true)
        ui.onNodeWithTag("cancel_delete_button").performClick()
        if (ui.onAllNodesWithText("Detail transaksi").fetchSemanticsNodes().isNotEmpty()) {
            ui.onNodeWithContentDescription("Tutup").performClick()
        }
        if (ui.onAllNodesWithText("Semua transaksi").fetchSemanticsNodes().isNotEmpty()) {
            ui.onNodeWithContentDescription("Tutup").performClick()
        }
        ui.onNodeWithTag("nav_kalender").performClick()
        awaitText("Baru ada pemasukan")
        shot("24-hanya-pemasukan")
    }

    @Test fun exportPanelKeepsNonAdjacentMonthsWhenChangingFormat() {
        val oct = YearMonth.of(2026, 10)
        val nov = oct.plusMonths(1)
        val dec = nov.plusMonths(1)
        val saved = mutableListOf<Pair<List<YearMonth>, Boolean>>()
        ui.setContent {
            host = LocalView.current
            MyApplicationTheme(false) {
                com.example.ui.analysis.ExportPanel(listOf(oct, nov, dec), dec, {}) { months, pdf ->
                    saved.add(months to pdf)
                }
            }
        }
        ui.onNodeWithText("Desember 2026").assertIsOn()
        ui.onNodeWithText("November 2026").assertIsOff()
        shot("g10-ekspor-pdf", panel = true)
        ui.onNodeWithText("Oktober 2026").performClick().assertIsOn()
        ui.onNodeWithText("CSV untuk Excel").performClick().assertIsSelected()
        shot("g10-ekspor-csv", panel = true)
        ui.onNodeWithText("Simpan CSV").performClick()
        ui.runOnIdle { check(saved == listOf(listOf(oct, dec) to false)) }
    }

    @Test fun populatedTrashShowsRestoreAndConfirmsPermanentDeletion() {
        val row = FinancialRecord(id = 41, description = "Tiket contoh", amount = 18000L,
            type = "expense", category = "Hiburan", date = 0L, notes = "", isDeleted = true)
        var restored: Int? = null
        var emptied = false
        ui.setContent {
            host = LocalView.current
            MyApplicationTheme(true) {
                com.example.ui.export.TrashSection(listOf(row), { restored = it.id }, {}, { emptied = true })
            }
        }
        ui.onNodeWithText("Tiket contoh").assertIsDisplayed()
        ui.onNodeWithTag("restore_record_button_41").performClick()
        ui.runOnIdle { check(restored == row.id) }
        ui.onNodeWithTag("empty_trash_button").performClick()
        shot("g10-kosongkan-sampah-gelap", panel = true)
        ui.onNodeWithTag("cancel_empty_trash_button").performClick()
        ui.runOnIdle { check(!emptied) }
        shot("g10-sampah-isi-gelap")
    }
}
