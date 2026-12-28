package com.example.ui

import android.app.Application
import com.example.domain.ParsedReceipt
import com.example.domain.GroupedReceiptTransaction
import androidx.compose.ui.semantics.SemanticsProperties
import com.example.ui.analysis.AnalysisViewModel
import com.example.ui.analysis.ReportScreen
import com.example.ui.common.FinancialTrackerScreen
import com.example.ui.common.FinancialTrackerViewModel
import java.time.YearMonth
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.example.data.*
import com.example.ui.chat.*
import com.example.ui.common.PinMode
import com.example.ui.common.PinScreen
import com.example.ui.components.PawMotion
import com.example.ui.export.ImportCsvConfirmDialog
import com.example.ui.export.SimpanTestPrefs
import com.example.ui.theme.*
import com.example.util.PinUtils
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi", shadows = [SimpanTestPrefs::class],
    instrumentedPackages = ["com.example.util"])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccessJourneyTest {
    @get:Rule val ui = createComposeRule()
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Test fun unlockWithLargeFontAndShortScreen() = unlock()

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-xhdpi")
    fun unlockInLandscape() = unlock()

    private fun unlock() {
        PinUtils.savePin(app, "5382")
        var unlocked = false
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.6f)) {
                MyApplicationTheme(false) { PinScreen(PinMode.UNLOCK, onSuccess = { unlocked = true }) }
            }
        }
        fun tap(tag: String) {
            val node = ui.onNodeWithTag(tag)
            if (ui.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()) node.performScrollTo()
            node.assertIsDisplayed().assertHeightIsAtLeast(40.dp).performClick()
        }
        fun enter(pin: String) {
            for (digit in pin) tap("pin_key_$digit")
            tap("pin_submit_button")
        }
        enter("1111")
        ui.waitUntil(10000) { ui.onAllNodesWithText("PIN salah. Coba lagi.").fetchSemanticsNodes().isNotEmpty() }
        Assert.assertFalse(unlocked)
        enter("5382")
        ui.waitUntil(10000) { unlocked }
    }

    @Test fun importPreviewCancelDoesNotModifyLedger() {
        val actions = mutableListOf<String>()
        ui.setContent {
            MyApplicationTheme(false) {
                ImportCsvConfirmDialog(76, 75, { actions.add("merge") }, { actions.add("replace") }, { actions.add("cancel") })
            }
        }
        ui.onNodeWithText("76 baris siap diimpor. Saat ini ada 75 transaksi aktif.").assertExists()
        ui.onNodeWithTag("import_confirm_merge").assertIsEnabled()
        ui.onNodeWithTag("import_confirm_replace").assertIsEnabled()
        ui.onNodeWithText("Batal").performClick()
        Assert.assertEquals(listOf("cancel"), actions)
    }

    @Test fun chatNameSurvivesRecreationAndFreshThemeIsLight() {
        ThemeController.load(app)
        Assert.assertEquals(ThemeMode.LIGHT, ThemeController.mode)
        var generation by mutableIntStateOf(0)
        ui.setContent {
            MyApplicationTheme(false) {
                key(generation) { ChatHeader(false, PawMotion.Type, 1, {}, {}, {}) }
            }
        }
        ui.onNodeWithContentDescription("Ubah nama").performClick()
        ui.onNodeWithTag("assistant_name").performTextReplacement("Milo")
        ui.onNodeWithText("Simpan").performClick()
        ui.runOnIdle { generation++ }
        ui.onNodeWithText("Milo").assertIsDisplayed()
    }

    @Test fun privacyReviewDoesNotAuthorizeSending() {
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val prefs = app.getSharedPreferences("synthetic", 0)
        try {
            val model = ChatViewModel(app, FinancialRecordRepository.create(db), prefs, CategoryRepository(db.categoryDao(), prefs))
            var opened = 0
            ui.setContent {
                MyApplicationTheme(false) { PrivacyPanel(model, "synthetic", 0, false, {}, { opened++ }, {}) }
            }
            ui.onNodeWithText("Tinjau izin").performClick()
            Assert.assertEquals(1, opened)
            Assert.assertFalse(model.hasAiCloudConsent())
            Assert.assertTrue(model.messages.value.isEmpty())
        } finally { db.close() }
    }

    @Test fun reportLoadingFailureAndRetry() {
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val release = CompletableDeferred<Unit>()
        var requests = 0
        val dao = object : AnalysisDao by db.analysisDao() {
            override fun getRecordsInRange(startMs: Long, endMs: Long) = flow<List<FinancialRecord>> {
                release.await()
                if (++requests == 1) error("Synthetic interruption")
                emit(emptyList())
            }
        }
        try {
            val model = AnalysisViewModel(app, AnalysisRepository(dao))
            ui.setContent {
                MyApplicationTheme(false) {
                    ReportScreen(model, emptyList(), emptyMap(), YearMonth.now(), {}, null,
                        {}, {}, {}, {}, false, { _, _ -> }, {}, {})
                }
            }
            ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertIsDisplayed()
            release.complete(Unit)
            fun await(label: String) {
                ui.waitUntil(15000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
            }
            val retry = "Laporan belum dimuat. Coba lagi"
            await(retry)
            ui.onNodeWithText(retry).performClick()
            await("Belum ada transaksi pada periode ini.")
            Assert.assertEquals(2, requests)
        } finally { db.close() }
    }

    @Test
    @Config(qualifiers = "w400dp-h900dp-xhdpi")
    fun staleFormCanOnlySaveAsSeparateCopy() {
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }.set(null, db)
        val repo = FinancialRecordRepository.create(db)
        val initial = FinancialRecord(description = "Kopi lama", amount = 15000, type = "expense",
            category = "Makanan", date = System.currentTimeMillis(), notes = "", syncKey = "kopi")
        try {
            runBlocking { repo.insert(initial) }
            ui.setContent { MyApplicationTheme(false) { FinancialTrackerScreen(app) } }
            fun await(label: String) {
                ui.waitUntil(15000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
            }
            await("Kopi lama")
            ui.onNodeWithText("Kopi lama").performScrollTo().performClick()
            ui.onNodeWithText("Ubah").performClick()
            ui.onNodeWithTag("form_description_input").performTextReplacement("Kopi salinan")
            runBlocking { repo.update(requireNotNull(repo.findBySyncKey("kopi")).copy(amount = 22000)) }
            ui.onNodeWithTag("form_submit_button").performScrollTo().performClick()
            await("Transaksi sudah berubah")
            ui.onNodeWithText("Salin draf sebagai catatan baru").performClick()
            ui.onNodeWithTag("form_description_input").assertTextContains("Kopi salinan")
            ui.onNodeWithTag("form_submit_button").performScrollTo().performClick()
            ui.waitUntil(15000) { ui.onAllNodesWithTag("form_submit_button").fetchSemanticsNodes().isEmpty() }
            ui.waitUntil(15000) { runBlocking { repo.getRecordCount() } == 2 }
            runBlocking {
                Assert.assertEquals(22000L, repo.findBySyncKey("kopi")?.amount)
                Assert.assertEquals(37000L, db.analysisDao().bookTotals().first().expense)
            }
        } finally { AppDatabase.resetDatabaseInstance() }
    }

    @Test fun missedMonthEndsSkipExistingAndTrashedKeys() {
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }.set(null, db)
        val repo = FinancialRecordRepository.create(db)
        val store = androidx.lifecycle.ViewModelStore()
        try {
            val model = androidx.lifecycle.ViewModelProvider.create(store,
                FinancialTrackerViewModel.provideFactory(app))[FinancialTrackerViewModel::class]
            val today = java.time.LocalDate.now()
            val start = YearMonth.of(today.year - 1, 1)
            fun end(month: YearMonth) = month.atEndOfMonth().atTime(12,0)
                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val recurring = RecurringTransaction(description = "Bulanan", amount = 12000, type = "expense",
                category = "Makanan", dayOfMonth = 31, syncKey = "monthly", lastRunDate = end(start))
            val due = generateSequence(start.plusMonths(1)) { it.plusMonths(1) }
                .takeWhile { it.atEndOfMonth() <= today }.toList()
            runBlocking {
                val prior = FinancialRecord(description = "Sebelumnya", amount = 12000, type = "expense",
                    category = "Makanan", date = end(due.first()), notes = "", isDeleted = true,
                    syncKey = SyncKeys.recurringGenerated(recurring, due.first()))
                repo.insert(prior)
                Assert.assertEquals(due.size - 1, model.pendingOccurrences(recurring))
                db.openHelper.writableDatabase.execSQL(
                    "INSERT INTO recurring_transactions VALUES (1,'Bulanan',12000,'expense','Makanan',31,'',0,?,1,1,'monthly',1)",
                    arrayOf(end(start)))
            }
            model.checkAndProcessRecurringTransactions()
            model.checkAndProcessRecurringTransactions()
            ui.waitUntil(15000) { runBlocking { repo.getRecordCount() } == due.size - 1 }
            runBlocking {
                Assert.assertEquals(0, model.pendingOccurrences(recurring))
                Assert.assertEquals(due.drop(1).map(::end), repo.allRecords.first().map { it.date }.sorted())
            }
        } finally { store.clear(); AppDatabase.resetDatabaseInstance() }
    }

    private fun awaitModel(condition: () -> Boolean) {
        ui.waitUntil(15000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            condition()
        }
    }

    @Test fun receiptCorrectionRetryAndDoubleTapWriteOnce() {
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = FinancialRecordRepository.create(db)
        val prefs = app.getSharedPreferences("synthetic", 0)
        try {
            val model = ChatViewModel(app, repo, prefs, CategoryRepository(db.categoryDao(), prefs)) {
                error("Synthetic post-commit sync failure")
            }
            val bitmap = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
            model.scanReceipt(bitmap)
            Assert.assertFalse(model.isAiProcessing.value)
            Assert.assertNull(model.pendingReceiptConfirmation.value)
            val group = GroupedReceiptTransaction("Makanan", "Bakso", 15000)
            val parsed = ParsedReceipt("Warung", emptyList(), listOf(group), 15000, System.currentTimeMillis())
            model.updatePendingReceipt(parsed.copy(grouped = listOf(group.copy(amount = 17000))))
            Assert.assertEquals(17000L, model.pendingReceiptConfirmation.value?.total)
            val sql = db.openHelper.writableDatabase
            sql.execSQL("CREATE TRIGGER block_receipt BEFORE INSERT ON financial_records BEGIN SELECT RAISE(ABORT,'stop'); END")
            model.confirmPendingReceipt()
            awaitModel { model.receiptSaveError.value != null }
            Assert.assertEquals(0, runBlocking { repo.getRecordCount() })
            sql.execSQL("DROP TRIGGER block_receipt")
            model.confirmPendingReceipt()
            model.confirmPendingReceipt()
            awaitModel { !model.receiptWriting.value }
            Assert.assertNull(model.pendingReceiptConfirmation.value)
            Assert.assertEquals(17000L, runBlocking { repo.allRecords.first().single().amount })
        } finally { db.close() }
    }

    @Test fun categoryRenameRefreshesSearchOutsideFirstPage() {
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }.set(null, db)
        val store = androidx.lifecycle.ViewModelStore()
        try {
            val repo = FinancialRecordRepository.create(db)
            val sql = db.openHelper.writableDatabase
            sql.execSQL("INSERT INTO categories VALUES ('food','Lama','expense',0,1,'food',0)")
            runBlocking {
                repo.insertAll((1..76).map { i ->
                    FinancialRecord(description = "Uji $i", amount = 10000L, type = "expense",
                        category = if (i == 1) "Lama" else "Lainnya", date = 1000L*i, notes = "",
                        categoryId = if (i == 1) "food" else "")
                })
            }
            val model = androidx.lifecycle.ViewModelProvider.create(store,
                FinancialTrackerViewModel.provideFactory(app))[FinancialTrackerViewModel::class]
            ui.setContent { model.dashboardRows.collectAsState() }
            awaitModel { model.dashboardRows.value?.size == 75 }
            model.loadMore(75)
            awaitModel { model.dashboardRows.value?.size == 76 }
            model.updateSearchQuery("KULINER")
            awaitModel { model.dashboardRows.value?.isEmpty() == true }
            runBlocking { db.withTransaction { sql.execSQL("UPDATE categories SET name='Kuliner' WHERE id='food'") } }
            awaitModel { model.dashboardRows.value?.singleOrNull()?.description == "Uji 1" }
            model.resetFilters()
            awaitModel { model.dashboardRows.value?.size == 75 }
        } finally { store.clear(); AppDatabase.resetDatabaseInstance() }
    }

    @Test fun reminderRouteOpensOnceAfterUnlock() = checkRoute("com.example.CATAT", "Catat transaksi")

    @Test fun driveRouteOpensOnceAfterUnlock() = checkRoute("com.example.DRIVE", "Hubungkan akun Google")

    private fun checkRoute(action: String, label: String) {
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }.set(null, db)
        try {
            PinUtils.savePin(app, "5382")
            var locked by mutableStateOf(true)
            var pending by mutableStateOf<String?>(action)
            var calls = 0
            ui.setContent {
                MyApplicationTheme(false) {
                    if (locked) PinScreen(PinMode.UNLOCK, onSuccess = { locked = false })
                    else FinancialTrackerScreen(app, launchAction = pending, consumeLaunchAction = {
                        calls++
                        pending = null
                    })
                }
            }
            ui.onNodeWithText(label).assertDoesNotExist()
            Assert.assertEquals(0, calls)
            for (digit in "5382") ui.onNodeWithTag("pin_key_$digit").performScrollTo().performClick()
            ui.onNodeWithTag("pin_submit_button").performScrollTo().performClick()
            ui.waitUntil(15000) { ui.onAllNodesWithText(label, substring = true).fetchSemanticsNodes().isNotEmpty() }
            ui.runOnIdle { Assert.assertEquals(1, calls) }
            if (action.endsWith("CATAT")) {
                ui.onNodeWithTag("form_amount_input").performTextInput("15000")
                ui.onNodeWithTag("form_amount_input").performTextReplacement("15k")
                ui.onNodeWithTag("form_submit_button").assertIsNotEnabled()
                Assert.assertEquals(0, runBlocking { db.financialRecordDao().getRecordCount() })
            }
        } finally { AppDatabase.resetDatabaseInstance() }
    }

    @Test fun newYearCsvUsesFullSelectedMonthsOnceAndExcludesTrash() {
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }.set(null, db)
        val store = androidx.lifecycle.ViewModelStore()
        try {
            val model = androidx.lifecycle.ViewModelProvider.create(store,
                FinancialTrackerViewModel.provideFactory(app))[FinancialTrackerViewModel::class]
            val months = com.example.ui.analysis.weekMonths(java.time.LocalDate.of(2027,1,2))
            val dates = listOf("2026-11-30","2026-12-01","2026-12-31","2027-01-01","2027-01-31","2027-02-01")
            val output = java.io.ByteArrayOutputStream()
            runBlocking {
                val records = dates.mapIndexed { i, day ->
                    FinancialRecord(description = "Row$i", amount = 10000+i.toLong(), type = "income",
                        category = "Gaji", date = java.time.LocalDate.parse(day).atStartOfDay(java.time.ZoneId.systemDefault())
                            .toInstant().toEpochMilli(), notes = "")
                }
                FinancialRecordRepository.create(db).insertAll(records + records[1].copy(isDeleted = true))
                model.writeCsv(output, months.reversed() + months)
            }
            val text = output.toString("UTF-8")
            Assert.assertEquals(listOf("Row1","Row2","Row3","Row4"), Regex("Row[0-9]").findAll(text).map { it.value }.toList())
        } finally { store.clear(); AppDatabase.resetDatabaseInstance() }
    }
}
