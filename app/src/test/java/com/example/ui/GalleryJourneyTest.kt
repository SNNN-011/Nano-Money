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

    private fun shot(name: String) {
        ui.waitForIdle()
        val image = ui.runOnIdle {
            Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888).also { host.draw(Canvas(it)) }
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

    @Test fun returningToTabDoesNotReopenSettings() {
        open("kalender")
        awaitText("Laporan bulan ini")
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        ui.onNodeWithText("Transaksi rutin").performClick()
        awaitText("Belum ada transaksi rutin")
        ui.onNodeWithText("Tutup").performClick()
        ui.onNodeWithTag("nav_kalender").performClick()
        ui.onNodeWithTag("nav_kalender").assertIsSelected()
        awaitText("Laporan bulan ini")
    }

    @Test fun dailyAndAllMonths() {
        open("kalender")
        ui.onNodeWithTag("calendar_day_4").performClick()
        awaitText("Belum ada transaksi di tanggal ini")
        shot("17-tanggal")
        ui.onNodeWithTag("nav_laporan").performClick()
        awaitText("Belum ada transaksi pada periode ini")
        shot("18-laporan-kosong")
        ui.onNodeWithText("Semua").performClick()
        awaitText("Semua bulan")
        awaitText("Belum ada transaksi pada periode ini")
        shot("19-semua-bulan")
    }

    @Test fun categoryAndPersonalization() {
        open("settings")
        ui.onNodeWithText("Kategori").performClick()
        ui.onNodeWithTag("new_category_input").performTextInput("Kucing uji")
        ui.onNodeWithTag("add_category_confirm_button").performClick()
        ui.waitUntil(15000) {
            ui.onAllNodesWithTag("rename_category_button_kucing uji").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun scheduleAndInvalidAmount() {
        open("settings")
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
        ui.onNodeWithTag("pin_switch").performScrollTo().performClick()
        awaitText("Buat PIN")
        ui.onNodeWithText("Batal").performClick()
        ui.onNodeWithTag("pin_switch").assertIsOff()
    }

    @Test fun budgetRejectsDecimalsOverEarlierAmount() {
        open("laporan")
        awaitText("Belum ada transaksi pada periode ini")
        ui.onNodeWithText("Anggaran").performScrollTo().performClick()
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
        open("settings")
        ui.onNodeWithTag("trash_detail_row").performScrollTo().performClick()
        awaitText("Sampah kosong")
        shot("20-sampah")
        ui.onNodeWithText("Pengaturan").performClick()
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
                        SheetTitle("Cadangan Google Drive") {}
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
        ui.onNodeWithTag("restore_drive_backup_demo").performScrollTo().performClick()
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
        awaitText("Lihat semua")
        ui.onNodeWithText("Lihat semua").performClick()
        ui.onNodeWithTag("history_sort_button").performClick()
        ui.onNodeWithText("Terbesar").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Masuk 1").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Masuk 1").assertIsDisplayed()
        ui.onNodeWithContentDescription("Tutup").performClick()
        ui.onNodeWithTag("nav_laporan").performClick()
        awaitText("Baru ada pemasukan")
        shot("24-hanya-pemasukan")
    }
}
