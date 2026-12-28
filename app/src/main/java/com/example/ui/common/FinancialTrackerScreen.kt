package com.example.ui.common

import android.app.Application
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.FinancialRecord
import com.example.data.ImportMode
import com.example.ui.theme.*
import com.example.ui.chat.ChatScreen
import com.example.ui.chat.ChatViewModel
import com.example.ui.home.BerandaTabContent
import com.example.ui.home.BookHistory
import com.example.ui.home.RecordSheet
import com.example.ui.components.*
import com.example.ui.analysis.ReportScreen
import java.time.YearMonth
import androidx.compose.foundation.lazy.rememberLazyListState
import com.example.ui.transaction.TransaksiBaruTabContent
import com.example.ui.calendar.CalendarTabContent
import com.example.ui.calendar.CalendarViewModel
import com.example.ui.analysis.AnalysisViewModel
import com.example.ui.export.EksporImporTabContent
import com.example.ui.export.SimpanPage
import com.example.ui.export.ImportCsvConfirmDialog
import com.example.ui.onboarding.ONBOARDING_ANCHOR_TIMEOUT_MS
import com.example.ui.onboarding.OnboardingAnchor
import com.example.ui.onboarding.OnboardingAnchorTarget
import com.example.ui.onboarding.OnboardingController
import com.example.ui.onboarding.OnboardingOutcome
import com.example.ui.onboarding.OnboardingSpotlight
import com.example.ui.onboarding.OnboardingStep
import com.example.ui.onboarding.anchorTarget
import com.example.ui.onboarding.blockForOnboarding
import com.example.ui.onboarding.isAvailable
import com.example.ui.onboarding.isBudgetPreview
import com.example.ui.onboarding.onboardingStepTabActive
import com.example.ui.onboarding.requiredTab
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.example.R
import java.util.*
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer

enum class TrackerTab {
    BERANDA,
    TRANSAKSI_BARU,
    KALENDER,
    CHAT,
    LAPORAN,
    EKSPOR_IMPOR
}

// Batas ukuran file CSV yang boleh diimpor (20 MB) supaya proses baca
// tidak menghabiskan memori perangkat.
private const val IMPORT_CSV_MAX_BYTES = 20L * 1024 * 1024

// YearMonth tidak bisa disimpan langsung ke Bundle, jadi di-encode
// menjadi year * 100 + month (mis. 202610) saat rotasi proses.
private val YearsMonthsSaver = listSaver<List<java.time.YearMonth>, Int>(
    save = { months -> months.map { it.year * 100 + it.monthValue } },
    restore = { encoded -> encoded.map { java.time.YearMonth.of(it / 100, it % 100) } }
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FinancialTrackerScreen(
    application: Application,
    viewModel: FinancialTrackerViewModel = viewModel(factory = FinancialTrackerViewModel.provideFactory(application)),
    calendarViewModel: CalendarViewModel = viewModel(factory = CalendarViewModel.provideFactory(application)),
    analysisViewModel: AnalysisViewModel = viewModel(factory = AnalysisViewModel.provideFactory(application)),
    onboardingController: OnboardingController? = null,
    onOnboardingReplay: (() -> Unit)? = null,
    onboardingGateReady: () -> Boolean = { false },
    onboardingAutoStart: () -> Boolean = { false },
    launchAction: String? = null,
    consumeLaunchAction: () -> Unit = {},
    onOnboardingFinish: (OnboardingOutcome, Boolean) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val activityOwner = checkNotNull(androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current)
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current

    // Observe flows from ViewModel
    val totals by viewModel.dashboardTotals.collectAsStateWithLifecycle()
    val month by viewModel.monthTotals.collectAsStateWithLifecycle()
    val rows by viewModel.dashboardRows.collectAsStateWithLifecycle()
    val loaded = totals != null && month != null && rows != null
    androidx.activity.compose.ReportDrawnWhen { loaded }
    val started = remember { android.os.SystemClock.elapsedRealtime() }
    LaunchedEffect(loaded) {
        if (loaded) com.example.util.SecureLog.i(
            "Dashboard", "Data siap dalam ${android.os.SystemClock.elapsedRealtime() - started} ms"
        )
    }
    val filterType by viewModel.filterType.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()

    val recurringTransactions by viewModel.recurringTransactions.collectAsStateWithLifecycle()

    // Form states
    val formDescription by viewModel.formDescription.collectAsStateWithLifecycle()
    val formAmount by viewModel.formAmount.collectAsStateWithLifecycle()
    val formType by viewModel.formType.collectAsStateWithLifecycle()
    val formCategory by viewModel.formCategory.collectAsStateWithLifecycle()
    val formDate by viewModel.formDate.collectAsStateWithLifecycle()
    val formNotes by viewModel.formNotes.collectAsStateWithLifecycle()

    // Errors
    val descriptionError by viewModel.descriptionError.collectAsStateWithLifecycle()
    val amountError by viewModel.amountError.collectAsStateWithLifecycle()
    val dateError by viewModel.dateError.collectAsStateWithLifecycle()

    val incomeCategoriesState by viewModel.incomeCategories.collectAsStateWithLifecycle()
    val expenseCategoriesState by viewModel.expenseCategories.collectAsStateWithLifecycle()
    val expenseCategoryEntitiesState by viewModel.expenseCategoryEntities.collectAsStateWithLifecycle()
    val categoryNameByIdState by viewModel.categoryNameById.collectAsStateWithLifecycle()
    val isBalanceVisible by viewModel.isBalanceVisible.collectAsStateWithLifecycle()

    val monthlyBudgetLimit by viewModel.monthlyBudgetLimit.collectAsStateWithLifecycle()
    val selectedBudgetOffset by viewModel.selectedBudgetOffset.collectAsStateWithLifecycle()
    val categoryBudgets by viewModel.categoryBudgets.collectAsStateWithLifecycle()
    val categorySpending by viewModel.categorySpending.collectAsStateWithLifecycle()
    val editingRecordId by viewModel.editingRecordId.collectAsStateWithLifecycle()

    val welcomeMessage by com.example.util.RemoteConfigHelper.welcomeMessage.collectAsStateWithLifecycle()
    val welcomeMessageColor by com.example.util.RemoteConfigHelper.welcomeMessageColor.collectAsStateWithLifecycle()
    val showNewFeature by com.example.util.RemoteConfigHelper.showNewFeature.collectAsStateWithLifecycle()

    var showBudgetDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteBudgetDialog by rememberSaveable { mutableStateOf(false) }

    var categoryType by rememberSaveable { mutableStateOf<String?>(null) }
    var showCategoryDialog by rememberSaveable { mutableStateOf(false) }
    var recordToDelete by remember { mutableStateOf<FinancialRecord?>(null) }

    // Dialog Hapus Semua Transaksi, dipicu dari ikon sampah di tab Beranda.
    var showDeleteAllDialog by rememberSaveable { mutableStateOf(false) }

    // Impor Excel/CSV: isi file disimpan dulu, impor baru jalan setelah user
    // memilih mode (gabung / ganti semua) di dialog konfirmasi.
    var pendingImportCsv by remember { mutableStateOf<List<com.example.data.FinancialRecord>?>(null) }

    // Handle alert states
    var alertTitle by rememberSaveable { mutableStateOf<String?>(null) }
    var alertMessage by rememberSaveable { mutableStateOf<String?>(null) }

    val undo = remember { SnackbarHostState() }
    // UI Events observation
    LaunchedEffect(Unit) {
        viewModel.uiEvent.collect { event ->
            when (event) {
                is FinancialTrackerViewModel.UiEvent.Trashed -> launch {
                    undo.currentSnackbarData?.dismiss()
                    if (undo.showSnackbar("Dipindahkan ke Sampah", "Urungkan", duration = SnackbarDuration.Short)
                        == SnackbarResult.ActionPerformed) viewModel.restoreFromTrash(event.record)
                }
                is FinancialTrackerViewModel.UiEvent.ShowToast -> {
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        Toast.makeText(context.applicationContext, event.message, Toast.LENGTH_SHORT).show()
                    }
                }
                is FinancialTrackerViewModel.UiEvent.ShowAlert -> {
                    alertTitle = event.title
                    alertMessage = event.message
                }
            }
        }
    }

    // Interactive Date Picker state
    var showDatePickerDialog by rememberSaveable { mutableStateOf(false) }

    // Tab navigation state
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: TrackerTab.BERANDA.name
    var simpanPage by rememberSaveable { mutableStateOf(SimpanPage.OVERVIEW) }
    val isSimpanRoute = currentRoute == TrackerTab.EKSPOR_IMPOR.name
    val dashboardReady = navBackStackEntry?.destination?.route == TrackerTab.BERANDA.name
    val addAnchor = remember { OnboardingAnchor() }
    val dashboardAnchor = remember { OnboardingAnchor() }
    val chatAnchor = remember { OnboardingAnchor() }
    val calendarAnchor = remember { OnboardingAnchor() }
    val saveAnchor = remember { OnboardingAnchor() }
    val recurringAnchor = remember { OnboardingAnchor() }
    val seedDataAnchor = remember { OnboardingAnchor() }
    val tourSession = onboardingController?.session?.takeIf { onboardingGateReady() }
    val tourActive = tourSession != null
    val skipTour: () -> Unit = { onboardingController?.skip(onOnboardingFinish) }
    val nextTour: () -> Unit = { onboardingController?.next(onOnboardingFinish) }
    val previousTour: () -> Unit = { onboardingController?.previous() }
    val windowInfo = LocalWindowInfo.current
    val keyboard = LocalSoftwareKeyboardController.current
    val recurringDialogOpen = remember { mutableStateOf(false) }
    val recurringInfoDialogOpen = remember { mutableStateOf(false) }
    val latestGateReady by rememberUpdatedState(onboardingGateReady)
    val latestAutoStart by rememberUpdatedState(onboardingAutoStart)
    fun canStartTour(onDashboard: Boolean): Boolean {
        val trackerDialogOpen = showBudgetDialog || showDeleteBudgetDialog || showCategoryDialog ||
            showDeleteAllDialog || showDatePickerDialog || recordToDelete != null ||
            pendingImportCsv != null || (alertTitle != null && alertMessage != null) ||
            recurringDialogOpen.value || recurringInfoDialogOpen.value
        return loaded && latestGateReady() && latestAutoStart() && !trackerDialogOpen &&
            onDashboard && windowInfo.isWindowFocused && onboardingController?.autoStartClaimed == false
    }
    val mayStartTour = canStartTour(dashboardReady)
    var initialAnchorWaited by remember { mutableStateOf(false) }
    LaunchedEffect(onboardingController, mayStartTour) {
        if (mayStartTour) {
            onboardingController?.startAutoWhenReady(
                canStart = { canStartTour(navController.currentDestination?.route == TrackerTab.BERANDA.name) },
                awaitAnchor = {
                    if (!initialAnchorWaited) {
                        withTimeoutOrNull(ONBOARDING_ANCHOR_TIMEOUT_MS) {
                            snapshotFlow { addAnchor.bounds }.first { it != null }
                        }
                        initialAnchorWaited = true
                    }
                }
            )
        }
    }
    LaunchedEffect(tourActive) {
        if (tourActive) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }
    // Tur memindahkan tab sendiri. Pengguna tidak bisa membatalkannya karena
    // Scaffold diblokir selama tur; Back tetap berarti Lewati. Navigasi hanya
    // diminta sekali per langkah, lalu efek anchor menunggu route aktif.
    val tourStep = tourSession?.step
    LaunchedEffect(tourActive, tourStep) {
        val step = tourStep ?: return@LaunchedEffect
        val destination = step.requiredTab().name
        if (navController.currentDestination?.route != destination) {
            navController.navigate(destination) {
                popUpTo(TrackerTab.BERANDA.name) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(currentRoute) {
        com.example.util.TelemetryHelper.trackScreenView(currentRoute)
    }

    var monthsToExport by rememberSaveable(stateSaver = YearsMonthsSaver) {
        mutableStateOf<List<java.time.YearMonth>>(emptyList())
    }
    val exportScope = rememberCoroutineScope()

    val exportPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            val monthsSnapshot = monthsToExport
            exportScope.launch {
                try {
                    // openOutputStream bisa null untuk sebagian provider — jangan
                    // sampai tetap menampilkan toast sukses padahal tidak ada file.
                    // Open, write and close in a single IO scope, even on cancellation.
                    val saved = withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            viewModel.generatePdfReport(stream, monthsSnapshot)
                            true
                        } ?: false
                    }
                    if (!saved) {
                        Toast.makeText(context, "Gagal membuat PDF: lokasi penyimpanan tidak dapat dibuka.", Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    Toast.makeText(context, "Laporan PDF berhasil disimpan!", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "PDF belum tersimpan. Pilih lokasi lain atau periksa ruang kosong.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/comma-separated-values")
    ) { uri ->
        if (uri != null) {
            exportScope.launch {
                try {
                    val monthsSnapshot = monthsToExport
                    // openOutputStream bisa null untuk sebagian provider — jangan
                    // tampilkan toast sukses kalau file tidak pernah dibuat.
                    val saved = withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                            viewModel.writeCsv(outputStream, monthsSnapshot)
                            true
                        } ?: false
                    }
                    if (saved) {
                        Toast.makeText(context, "CSV tersimpan.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Lokasi penyimpanan tidak bisa dibuka. Pilih folder lain.", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "CSV belum tersimpan. Pilih lokasi lain atau periksa ruang kosong.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            exportScope.launch {
                try {
                    // Tolak file besar sebelum dibaca ke memori. statSize = -1
                    // artinya provider tidak memberi info ukuran -> tetap dicoba.
                    val sizeBytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
                    }
                    if (sizeBytes > IMPORT_CSV_MAX_BYTES) {
                        Toast.makeText(context, "Gagal mengimpor: ukuran file melebihi 20 MB.", Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    pendingImportCsv = withContext(Dispatchers.IO) {
                        val input = requireNotNull(context.contentResolver.openInputStream(uri)) { "File CSV tidak dapat dibaca." }
                        input.use {
                            com.example.domain.CsvImportUseCase().parseStream(it, IMPORT_CSV_MAX_BYTES)
                        }
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "CSV belum terbaca. Periksa format, ukuran, dan akses file.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    if (!tourActive && alertTitle != null && alertMessage != null) {
        MessageAlertDialog(
            title = alertTitle ?: "",
            message = alertMessage ?: "",
            onDismissRequest = {
                alertTitle = null
                alertMessage = null
            }
        )
    }

    if (showDatePickerDialog) {
        CustomDatePickerDialog(
            initialTimeMs = formDate,
            onDateSelected = { timestamp ->
                viewModel.formDate.value = timestamp
                showDatePickerDialog = false
            },
            onDismissRequest = { showDatePickerDialog = false }
        )
    }

    val currentRecordToDelete = recordToDelete
    if (currentRecordToDelete != null) {
        DeleteTransactionDialog(
            record = currentRecordToDelete,
            onConfirm = {
                viewModel.deleteRecord(currentRecordToDelete)
                recordToDelete = null
            },
            onDismiss = { recordToDelete = null }
        )
    }

    if (showDeleteAllDialog) {
        com.example.ui.export.DeleteAllRecordsDialog(
            activeCount = totals?.activeCount ?: 0,
            onConfirm = { viewModel.deleteAllRecords() },
            onDismiss = { showDeleteAllDialog = false }
        )
    }

    // Konfirmasi impor: file sudah dibaca, data baru disentuh setelah user memilih mode.
    val pendingImportData = pendingImportCsv
    if (!tourActive && pendingImportData != null) {
        ImportCsvConfirmDialog(
            rowCount = pendingImportData.size,
            activeCount = totals?.activeCount ?: 0,
            onMerge = {
                viewModel.importCsvRecords(pendingImportData, ImportMode.MERGE)
                pendingImportCsv = null
            },
            onReplace = {
                viewModel.importCsvRecords(pendingImportData, ImportMode.REPLACE)
                pendingImportCsv = null
            },
            onDismiss = { pendingImportCsv = null }
        )
    }

    if (showCategoryDialog) {
        val kind = categoryType ?: formType
        val currentCategories = if (kind == "income") incomeCategoriesState else expenseCategoriesState
        CategoryManagementDialog(
            formType = kind,
            onChooseType = if (categoryType == null) null else { choice -> categoryType = choice },
            currentCategories = currentCategories,
            keywordsFor = { viewModel.categoryKeywords(kind, it) },
            onAddCategory = { name, words -> viewModel.addCategory(kind, name, words) },
            onDeleteCategory = { viewModel.deleteCategory(kind, it) },
            onRenameCategory = { oldName, newName, words ->
                viewModel.renameCategory(kind, oldName, newName, words)
            },
            categoryRecordCounts = viewModel.categoryRecordCounts.collectAsStateWithLifecycle().value,
            onDismissRequest = { showCategoryDialog = false }
        )
    }

    // Keluar dari langkah kategori melepas jendela pratinjau, bukan menyimpan form.
    if (dashboardReady && tourSession.isBudgetPreview) {
        MonthlyBudgetDialog(
            currentBudgetLimit = monthlyBudgetLimit,
            categoryBudgets = categoryBudgets,
            expenseCategories = expenseCategoryEntitiesState,
            onConfirm = { _, _ -> },
            onDismiss = skipTour,
            preview = BudgetOnboardingPreview(previousTour, nextTour, skipTour)
        )
    } else if (!tourActive && showBudgetDialog) {
        MonthlyBudgetDialog(
            currentBudgetLimit = monthlyBudgetLimit,
            categoryBudgets = categoryBudgets,
            expenseCategories = expenseCategoryEntitiesState,
            onConfirm = { limit, updatedCategoryBudgets ->
                viewModel.saveBudget(limit, updatedCategoryBudgets, expenseCategoryEntitiesState.map { it.id }) {
                    showBudgetDialog = false
                }
            },
            onDismiss = { showBudgetDialog = false },
            monthLabel = com.example.ui.home.monthLabel(selectedBudgetOffset)
        )
    }

    // Hapus batas anggaran: bulanan + semua batas kategori sekaligus, sama
    // seperti yang dilakukan dialog pengaturan saat limitnya diisi 0.
    if (showDeleteBudgetDialog) {
        DeleteBudgetConfirmDialog(
            onConfirm = {
                viewModel.saveBudget(0L, emptyMap(), expenseCategoryEntitiesState.map { it.id }) {
                    showDeleteBudgetDialog = false
                }
            },
            onDismiss = { showDeleteBudgetDialog = false }
        )
    }

    // Responsive Adaptive Layout parameters
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Cream)
    ) {
        val isWideScreen = maxWidth > 720.dp
        val budgetAnchor = remember(isWideScreen, monthlyBudgetLimit > 0L) { OnboardingAnchor() }

        // Peta langkah -> anchor. Langkah pratinjau anggaran hidup di jendela
        // dialog, jadi tidak punya anchor di layar dasar.
        fun anchorFor(step: OnboardingStep): OnboardingAnchor? = when (step) {
            OnboardingStep.ADD_TRANSACTION -> addAnchor
            OnboardingStep.DASHBOARD -> dashboardAnchor
            OnboardingStep.MONTHLY_BUDGET -> budgetAnchor
            OnboardingStep.CATEGORY_BUDGET -> null
            OnboardingStep.RECURRING -> recurringAnchor
            OnboardingStep.CHAT -> chatAnchor
            OnboardingStep.CALENDAR -> calendarAnchor
            OnboardingStep.SAVE -> saveAnchor
            OnboardingStep.SEED_DATA -> seedDataAnchor
        }

        // Balon hanya tampil setelah tab tujuan benar-benar aktif dan anchor
        // terpasang. Tidak ada busy loop: efek diulang saat route berubah dan
        // menunggu lewat snapshotFlow. Anchor hilang = langkah dilewati.
        var readyStep by remember { mutableStateOf<OnboardingStep?>(null) }
        LaunchedEffect(tourSession?.step, currentRoute) {
            val step = tourSession?.step
            if (step == null) {
                readyStep = null
                return@LaunchedEffect
            }
            if (!onboardingStepTabActive(step, currentRoute)) {
                readyStep = null
                return@LaunchedEffect
            }
            val anchor = anchorFor(step)
            val anchorFound = step.anchorTarget() == OnboardingAnchorTarget.NONE || (
                anchor != null && withTimeoutOrNull(ONBOARDING_ANCHOR_TIMEOUT_MS) {
                    snapshotFlow { anchor.bounds }.first { it != null }
                    true
                } == true
                )
            if (step.isAvailable { anchorFound }) {
                readyStep = step
            } else if (onboardingController?.session?.step == step) {
                // Termasuk langkah 9: tanpa tombol data contoh (sudah punya
                // transaksi), langkah dilewati dan tur langsung selesai.
                onboardingController?.skipUnavailable(onOnboardingFinish)
            }
        }

        var manual by rememberSaveable { mutableStateOf(false) }
        var history by rememberSaveable { mutableStateOf(false) }
        val historyState = rememberLazyListState()
        LaunchedEffect(history) {
            if (!history) {
                viewModel.releaseHistoryPages()
            }
        }
        var detail by remember { mutableStateOf<FinancialRecord?>(null) }
        var replacement by remember { mutableStateOf<(() -> Unit)?>(null) }
        var reportMonth by rememberSaveable { mutableStateOf(YearMonth.now()) }
        var requestPrivacy by rememberSaveable { mutableStateOf(false) }
        var reportCategory by rememberSaveable { mutableStateOf<String?>(null) }
        var saving by remember { mutableStateOf(false) }
        val accountGeneration by viewModel.uiGeneration.collectAsStateWithLifecycle()
        var seenGeneration by rememberSaveable { mutableLongStateOf(accountGeneration) }
        LaunchedEffect(accountGeneration) {
            if (accountGeneration != seenGeneration) {
                seenGeneration = accountGeneration
                detail = null
                replacement = null
                manual = false
                history = false
                pendingImportCsv = null
                recordToDelete = null
                showCategoryDialog = false
                showBudgetDialog = false
                showDeleteBudgetDialog = false
                recurringDialogOpen.value = false
                recurringInfoDialogOpen.value = false
                showDatePickerDialog = false
                showDeleteAllDialog = false
                undo.currentSnackbarData?.dismiss()
            }
        }
        val overlay = manual || detail != null || replacement != null || recordToDelete != null ||
            showDatePickerDialog || showCategoryDialog || showBudgetDialog || showDeleteBudgetDialog ||
            showDeleteAllDialog || pendingImportCsv != null || alertMessage != null || tourActive
        fun go(tab: TrackerTab) {
            focusManager.clearFocus()
            // Settings is a temporary destination and must never become the top of a saved tab.
            if (navController.currentDestination?.route == TrackerTab.EKSPOR_IMPOR.name) {
                navController.popBackStack()
            }
            if (navController.currentDestination?.route == tab.name) return
            // Home owns the root entry. Restoring its saved stack can reopen the outgoing tab.
            if (tab == TrackerTab.BERANDA) {
                navController.popBackStack(TrackerTab.BERANDA.name, inclusive = false, saveState = true)
                return
            }
            navController.navigate(tab.name) {
                popUpTo(TrackerTab.BERANDA.name) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
        fun settings(page: SimpanPage = SimpanPage.OVERVIEW) {
            simpanPage = page
            navController.navigate(TrackerTab.EKSPOR_IMPOR.name) { launchSingleTop = true }
        }
        fun report(month: YearMonth, category: String? = null) {
            reportMonth = month
            reportCategory = category
            go(TrackerTab.LAPORAN)
        }
        fun startForm(record: FinancialRecord? = null, date: Long? = null) {
            focusManager.clearFocus()
            val draft = editingRecordId != null || formDescription.isNotBlank() || formAmount.isNotBlank() || formNotes.isNotBlank()
            val open = {
                viewModel.setEditingRecord(record)
                if (date != null) viewModel.formDate.value = date
                detail = null
                manual = true
            }
            when {
                !draft -> open()
                record != null && record.id != editingRecordId || date != null && !sameBookDay(date, formDate) -> replacement = open
                else -> { detail = null; manual = true }
            }
        }
        val importCsv: () -> Unit = {
            try { importCsvLauncher.launch(arrayOf("text/csv","text/comma-separated-values","text/plain","application/octet-stream")) }
            catch (_: Exception) { Toast.makeText(context,"Pemilih file belum bisa dibuka.", Toast.LENGTH_SHORT).show() }
        }
        fun export(months: List<YearMonth>, pdf: Boolean) {
            monthsToExport = months
            try {
                if (pdf) exportPdfLauncher.launch("Catbit_${System.currentTimeMillis()}.pdf")
                else exportCsvLauncher.launch("Catbit_${System.currentTimeMillis()}.csv")
            } catch (_: Exception) {
                Toast.makeText(context, "Lokasi penyimpanan belum bisa dibuka.", Toast.LENGTH_SHORT).show()
            }
        }
        LaunchedEffect(launchAction, loaded, tourActive) {
            if (loaded && launchAction != null && !tourActive) {
                when (launchAction) {
                    "com.example.CATAT" -> startForm(date = System.currentTimeMillis())
                    "com.example.DRIVE" -> settings(SimpanPage.DRIVE)
                }
                consumeLaunchAction()
            }
        }
        val imeOpen = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
        Scaffold(
            modifier = Modifier.navigationBarsPadding().blockForOnboarding(tourActive),
            containerColor = Cream,
            snackbarHost = { SnackbarHost(undo) },
            bottomBar = {
                if (!isSimpanRoute && !imeOpen) CatbitNavigation(currentRoute, ::go, { startForm() },
                    dashboardAnchor, chatAnchor, addAnchor, calendarAnchor, saveAnchor)
            }
        ) { paddingValues ->
            Box(Modifier.fillMaxSize().padding(paddingValues).consumeWindowInsets(paddingValues).imePadding(),
                contentAlignment = Alignment.TopCenter) {
                NavHost(navController = navController, startDestination = TrackerTab.BERANDA.name,
                    modifier = Modifier.widthIn(max = 740.dp).fillMaxSize()) {
                    composable(TrackerTab.BERANDA.name) {
                        val balance = totals
                        val monthly = month
                        val records = rows
                        if (balance == null || monthly == null || records == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Memuat saldo dan riwayat…")
                            }
                            return@composable
                        }
                        val recent = if (filterState.isDefault) records.take(4) else
                            viewModel.latestFour.collectAsStateWithLifecycle(initialValue = emptyList()).value
                        BerandaTabContent(
                            recent = recent, count = balance.activeCount,
                            onHistory = { history = true }, onOpen = { detail = it },
                            onSettings = { settings() }, onDrive = { settings(SimpanPage.DRIVE) },
                            onChat = { go(TrackerTab.CHAT) }, onManual = { startForm() },
                            onReport = { report(YearMonth.now().plusMonths(selectedBudgetOffset.toLong()), it) },
                            claimFlight = viewModel::claimFlight,
                            active = !overlay && !history && dashboardReady,
                            totalIncome = monthly.income,
                            totalExpense = monthly.expense,
                            currentBalance = balance.balance,
                            monthlyBudgetLimit = monthlyBudgetLimit,
                            limits = categoryBudgets,
                            categoryNameById = categoryNameByIdState,
                            balanceVisible = isBalanceVisible,
                            onToggleBalanceVisible = { viewModel.toggleBalanceVisibility() },
                            categorySpending = categorySpending,
                            selectedBudgetOffset = selectedBudgetOffset,
                            onBudgetOffsetChange = { viewModel.changeBudgetMonthOffset(it) },
                            onSetBudgetClick = { showBudgetDialog = true },
                            onDeleteBudgetClick = { showDeleteBudgetDialog = true },
                            recurringTransactions = recurringTransactions,
                            pendingOccurrences = viewModel::pendingOccurrences,
                            incomeCategories = incomeCategoriesState,
                            expenseCategories = expenseCategoriesState,
                            onAddRecurring = { desc, amt, type, cat, day, notes ->
                                viewModel.addRecurringTransaction(desc, amt, type, cat, day, notes)
                            },
                            onDeleteRecurring = { viewModel.deleteRecurringTransaction(it) },
                            onToggleRecurringActive = { viewModel.toggleRecurringTransactionActive(it) },
                            welcomeMessage = welcomeMessage,
                            showNewFeature = showNewFeature,
                            recurringDialogOpen = recurringDialogOpen,
                            recurringInfoDialogOpen = recurringInfoDialogOpen,
                            monthlyTourAnchor = budgetAnchor.takeIf {
                                tourSession?.step == OnboardingStep.MONTHLY_BUDGET && dashboardReady
                            },
                            recurringTourAnchor = recurringAnchor.takeIf {
                                tourSession?.step == OnboardingStep.RECURRING && dashboardReady
                            },
                            seedDataTourAnchor = seedDataAnchor.takeIf {
                                tourSession?.step == OnboardingStep.SEED_DATA && dashboardReady
                            }
                        )
                    }

                    composable(TrackerTab.KALENDER.name) {
                        CalendarTabContent(calendarViewModel, viewModel, analysisViewModel,
                            onNavigateToNewTransaction = { startForm(date = it.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()) },
                            onNavigateToEditTransaction = { startForm(it) }, onDeleteRecord = { recordToDelete = it },
                            onSettings = { settings() }, onReport = { report(it) }, overlay = overlay, onOpen = { detail = it })
                    }
                    composable(TrackerTab.LAPORAN.name) {
                        ReportScreen(analysisViewModel, viewModel.availableMonths.collectAsStateWithLifecycle().value,
                            categoryNameByIdState, reportMonth, { reportMonth = it }, reportCategory, { reportCategory = null },
                            { settings() }, { calendarViewModel.setCurrentMonthYear(it); go(TrackerTab.KALENDER) },
                            { detail = it }, overlay, ::export, importCsv, { showBudgetDialog = true })
                    }
                    composable(TrackerTab.CHAT.name) {
                        // Scope to the activity so messages survive switching tabs.
                        ChatScreen(viewModel = viewModel<ChatViewModel>(
                            viewModelStoreOwner = activityOwner,
                            factory = ChatViewModel.provideFactory(application)
                        ), settings = { settings() }, manual = { startForm() }, home = { go(TrackerTab.BERANDA) },
                            report = { report(if (it) YearMonth.now().minusMonths(1) else YearMonth.now()) },
                            detail = { detail = it }, trash = { settings(SimpanPage.TRASH) },
                            history = { go(TrackerTab.BERANDA); history = true },
                            privacyRequested = requestPrivacy, consumePrivacy = { requestPrivacy = false })

                    }

                    composable(TrackerTab.EKSPOR_IMPOR.name) {
                        BackHandler(simpanPage == SimpanPage.OVERVIEW) { navController.popBackStack() }
                        EksporImporTabContent(
                            close = { navController.popBackStack() },
                            onManageCategories = { categoryType = "expense"; showCategoryDialog = true },
                            onPrivacyChat = { requestPrivacy = true; go(TrackerTab.CHAT) },
                            chatModel = { androidx.lifecycle.viewmodel.compose.viewModel<ChatViewModel>(
                                viewModelStoreOwner = activityOwner, factory = ChatViewModel.provideFactory(application)) },
                            onClearBook = { showDeleteAllDialog = true },
                            onSeed = { viewModel.seedSampleData() },
                            emptyBook = totals?.activeCount == 0,
                            onRoutines = { go(TrackerTab.BERANDA); recurringDialogOpen.value = true },
                            page = simpanPage,
                            onPageChanged = { simpanPage = it },
                            availableMonths = viewModel.availableMonths.collectAsStateWithLifecycle().value,
                            onImportCsvFile = importCsv,
                            onExportCsvFile = { export(it, false) },
                            onExportPdfFile = { export(it, true) },
                            deletedCount = viewModel.trashCount.collectAsStateWithLifecycle().value,
                        deletedRecords = if (simpanPage == SimpanPage.TRASH)
                            viewModel.deletedRecords.collectAsStateWithLifecycle().value else emptyList(),
                            onRestoreRecord = { viewModel.restoreFromTrash(it) },
                            onRestoreAllRecords = { viewModel.restoreAllFromTrash() },
                            onEmptyTrash = { viewModel.emptyTrash() },
                            onReplayOnboarding = onOnboardingReplay
                        )
                    }
                }
            }
        }

        val target = detail
        val pending = replacement
        val conflict by viewModel.editConflict.collectAsStateWithLifecycle()
        if (manual && conflict) {
            val back = { viewModel.editConflict.value = false }
            EditorialDialog(back) {
                EditorialDialogCard("Transaksi sudah berubah") {
                    Text("Draf belum disimpan. Kamu bisa membandingkannya dengan versi terbaru atau membuat catatan terpisah.")
                    val latest by produceState<FinancialRecord?>(null, editingRecordId) { value = viewModel.latestEdit() }
                    latest?.let { row ->
                        Text(row.description + " · " + com.example.ui.config.FormatUtils.formatRupiah(row.amount) +
                            " · " + row.category + " · " + row.notes)
                        EditorialButton("Ganti draf dengan versi ini", { viewModel.setEditingRecord(row) }, Modifier.fillMaxWidth())
                    }
                    EditorialButton("Salin draf sebagai catatan baru", viewModel::copyDraft, Modifier.fillMaxWidth(), EditorialButtonStyle.Ghost)
                    TextButton(back) { Text("Kembali ke draf") }
                }
            }
        } else if (pending != null) {
            EditorialDialog({ replacement = null }) {
                EditorialDialogCard("Lanjutkan draf sebelumnya?") {
                    Text("Kamu masih punya isian yang belum dicatat.")
                    EditorialButton("Lanjutkan draf", { replacement = null; detail = null; manual = true }, Modifier.fillMaxWidth())
                    EditorialButton("Buang draf dan lanjut", { replacement = null; pending() }, Modifier.fillMaxWidth(), EditorialButtonStyle.Ghost)
                }
            }
        } else if (manual && !showCategoryDialog && !showDatePickerDialog && alertMessage == null) {
            EditorialDialog({ manual = false }, dismissible = !saving) {
                TransaksiBaruTabContent(
                isWideScreen = isWideScreen,
                formDescription = formDescription,
                formAmount = formAmount,
                formType = formType,
                formCategory = formCategory,
                formDate = formDate,
                formNotes = formNotes,
                descriptionError = descriptionError,
                amountError = amountError,
                dateError = dateError,
                isEditing = editingRecordId != null,
                categoriesState = if (formType == "income") incomeCategoriesState else expenseCategoriesState,
                onManageCategoriesClick = { if (!saving) { categoryType = null; showCategoryDialog = true } },
                onDescriptionChanged = { viewModel.formDescription.value = it },
                onAmountChanged = { viewModel.formAmount.value = it },
                onTypeChanged = { viewModel.formType.value = it },
                onCategoryChanged = { viewModel.formCategory.value = it },
                onDateClick = { if (!saving) showDatePickerDialog = true },
                onNotesChanged = { viewModel.formNotes.value = it },
                onSaveSuccess = { manual = false },
                onClose = { if (!saving) manual = false },
                onReset = { if (!saving) { viewModel.resetForm(); manual = false } },
                onChat = { if (!saving) { manual = false; history = false; go(TrackerTab.CHAT) } },
                onSaveRecord = {
                    if (saving) false else {
                        saving = true
                        try { viewModel.validateAndSave() } finally { saving = false }
                    }
                }
            )
            }
        } else if (target != null && !manual && recordToDelete == null) {
            EditorialDialog({ detail = null }) {
                RecordSheet(target, categoryNameByIdState, { startForm(target) },
                    { recordToDelete = target; detail = null }, { detail = null })
            }
        } else if (history && !overlay) {
            EditorialDialog({ history = false }) {
                BookHistory(rows.orEmpty(), categoryNameByIdState, totals?.activeCount ?: 0,
                    filterType, sortOrder, searchQuery, viewModel::updateSearchQuery, viewModel::updateFilterType,
                    viewModel::setHistoryOrder, viewModel::loadMore, { detail = it },
                    { history = false; settings(SimpanPage.TRASH) }, { history = false }, historyState)
            }
        }

        if (tourSession != null && !tourSession.isBudgetPreview && readyStep == tourSession.step) {
            val step = tourSession.step
            OnboardingSpotlight(
                step = step,
                anchor = anchorFor(step),
                onPrevious = previousTour,
                onNext = nextTour,
                onSkip = skipTour,
                safeArea = true,
                anchorWaited = initialAnchorWaited && !tourSession.isReplay &&
                    step == OnboardingStep.ADD_TRANSACTION
            )
        }


    }

    // Ganti perilaku Back hanya selama tur; NavHost/dialog tetap menangani jalur normal.
    BackHandler(enabled = tourActive, onBack = skipTour)
}

internal fun sameBookDay(a: Long, b: Long): Boolean {
    val zone = java.time.ZoneId.systemDefault()
    fun day(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    return day(a) == day(b)
}
