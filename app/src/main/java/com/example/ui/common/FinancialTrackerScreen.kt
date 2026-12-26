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
import com.example.ui.home.DashboardStatsSection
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
    showStartupSplash: Boolean = true,
    viewModel: FinancialTrackerViewModel = viewModel(factory = FinancialTrackerViewModel.provideFactory(application)),
    calendarViewModel: CalendarViewModel = viewModel(factory = CalendarViewModel.provideFactory(application)),
    chatViewModel: ChatViewModel = viewModel(factory = ChatViewModel.provideFactory(application)),
    analysisViewModel: AnalysisViewModel = viewModel(factory = AnalysisViewModel.provideFactory(application)),
    onboardingController: OnboardingController? = null,
    onOnboardingReplay: (() -> Unit)? = null,
    onboardingGateReady: () -> Boolean = { false },
    onboardingAutoStart: () -> Boolean = { false },
    onOnboardingFinish: (OnboardingOutcome, Boolean) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current

    // Observe flows from ViewModel
    val totals by viewModel.dashboardTotals.collectAsState()
    val month by viewModel.monthTotals.collectAsState()
    val rows by viewModel.dashboardRows.collectAsState()
    val loaded = totals != null && month != null && rows != null
    val started = remember { android.os.SystemClock.elapsedRealtime() }
    LaunchedEffect(loaded) {
        if (loaded) com.example.util.SecureLog.i(
            "Dashboard", "Data siap dalam ${android.os.SystemClock.elapsedRealtime() - started} ms"
        )
    }
    val allRecords by viewModel.allRecords.collectAsState()
    val availableMonths = remember(allRecords) {
        if (allRecords.isEmpty()) {
            listOf(java.time.YearMonth.now())
        } else {
            allRecords.map { record ->
                val date = java.time.Instant.ofEpochMilli(record.date)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toLocalDate()
                java.time.YearMonth.of(date.year, date.monthValue)
            }.distinct().sortedDescending()
        }
    }
    val filterType by viewModel.filterType.collectAsState()
    val sortByNewest by viewModel.sortByNewest.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val filterState by viewModel.filterState.collectAsState()

    val recurringTransactions by viewModel.recurringTransactions.collectAsState()

    // Form states
    val formDescription by viewModel.formDescription.collectAsState()
    val formAmount by viewModel.formAmount.collectAsState()
    val formType by viewModel.formType.collectAsState()
    val formCategory by viewModel.formCategory.collectAsState()
    val formDate by viewModel.formDate.collectAsState()
    val formNotes by viewModel.formNotes.collectAsState()

    // Errors
    val descriptionError by viewModel.descriptionError.collectAsState()
    val amountError by viewModel.amountError.collectAsState()
    val dateError by viewModel.dateError.collectAsState()

    val incomeCategoriesState by viewModel.incomeCategories.collectAsState()
    val expenseCategoriesState by viewModel.expenseCategories.collectAsState()
    val expenseCategoryEntitiesState by viewModel.expenseCategoryEntities.collectAsState()
    val categoryNameByIdState by viewModel.categoryNameById.collectAsState()
    val isBalanceVisible by viewModel.isBalanceVisible.collectAsState()

    val monthlyBudgetLimit by viewModel.monthlyBudgetLimit.collectAsState()
    val monthlySpendingTotal by viewModel.monthlySpendingTotal.collectAsState()
    val selectedBudgetOffset by viewModel.selectedBudgetOffset.collectAsState()
    val categoryBudgets by viewModel.categoryBudgets.collectAsState()
    val categorySpending by viewModel.categorySpending.collectAsState()
    val editingRecordId by viewModel.editingRecordId.collectAsState()
    val categoryRecordCounts by viewModel.categoryRecordCounts.collectAsState()

    val welcomeMessage by com.example.util.RemoteConfigHelper.welcomeMessage.collectAsState()
    val welcomeMessageColor by com.example.util.RemoteConfigHelper.welcomeMessageColor.collectAsState()
    val showNewFeature by com.example.util.RemoteConfigHelper.showNewFeature.collectAsState()

    var showBudgetDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteBudgetDialog by rememberSaveable { mutableStateOf(false) }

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

    // UI Events observation
    LaunchedEffect(Unit) {
        viewModel.uiEvent.collect { event ->
            when (event) {
                is FinancialTrackerViewModel.UiEvent.ShowToast -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }
                is FinancialTrackerViewModel.UiEvent.ShowAlert -> {
                    alertTitle = event.title
                    alertMessage = event.message
                }
            }
        }
    }

    // Sync CalendarMonth to AnalysisViewModel
    LaunchedEffect(calendarViewModel.currentMonthYear) {
        calendarViewModel.currentMonthYear.collect { ym ->
            analysisViewModel.setCalendarMonth(ym)
        }
    }

    // Startup Screen State
    var isLaunching by remember { mutableStateOf(showStartupSplash) }
    LaunchedEffect(Unit) {
        if (showStartupSplash) {
            kotlinx.coroutines.delay(2200)
        }
        isLaunching = false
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
    val tourSession = onboardingController?.session?.takeIf { onboardingGateReady() && !isLaunching }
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
        return loaded && latestGateReady() && latestAutoStart() && !isLaunching && !trackerDialogOpen &&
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
        // Beranda menampilkan filter, pencarian, dan urutan. Reset setiap kali
        // tab lain dibuka supaya kembali ke Beranda selalu dalam kondisi default.
        if (currentRoute != TrackerTab.BERANDA.name) {
            viewModel.resetFilters()
        }
        // Tab Tambah selalu mulai kosong. Tanpa ini, data transaksi yang tadi
        // diedit tetap tertinggal di form saat user pindah tab lalu kembali.
        if (currentRoute != TrackerTab.TRANSAKSI_BARU.name) {
            viewModel.resetForm()
        }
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
                            viewModel.generatePdfReport(context, stream, monthsSnapshot)
                            true
                        } ?: false
                    }
                    if (!saved) {
                        Toast.makeText(context, "Gagal membuat PDF: lokasi penyimpanan tidak dapat dibuka.", Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    Toast.makeText(context, "Laporan PDF berhasil disimpan!", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "Gagal membuat PDF: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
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
                    // Susun CSV dan tulis file di IO agar UI tidak freeze.
                    val csvString = withContext(Dispatchers.IO) {
                        viewModel.getExportCsvString(monthsToExport)
                    }
                    // openOutputStream bisa null untuk sebagian provider — jangan
                    // tampilkan toast sukses kalau file tidak pernah dibuat.
                    val saved = withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                            outputStream.write(csvString.toByteArray())
                            true
                        } ?: false
                    }
                    if (saved) {
                        Toast.makeText(context, "Data berhasil diekspor ke Excel (CSV)!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Gagal mengekspor Excel: lokasi penyimpanan tidak dapat dibuka.", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Ekspor Excel gagal: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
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
                            val bytes = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            while (true) {
                                val count = it.read(buffer)
                                if (count == -1) break
                                require(bytes.size().toLong() + count <= IMPORT_CSV_MAX_BYTES) {
                                    "Ukuran file melebihi 20 MB."
                                }
                                bytes.write(buffer, 0, count)
                            }
                            com.example.domain.CsvImportUseCase().parseCsvString(bytes.toString("UTF-8"))
                        }
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Gagal mengimpor file Excel: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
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
            activeCount = allRecords.size,
            onConfirm = { viewModel.deleteAllRecords() },
            onDismiss = { showDeleteAllDialog = false }
        )
    }

    // Konfirmasi impor: file sudah dibaca, data baru disentuh setelah user memilih mode.
    val pendingImportData = pendingImportCsv
    if (!tourActive && pendingImportData != null) {
        ImportCsvConfirmDialog(
            rowCount = pendingImportData.size,
            activeCount = allRecords.size,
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
        val currentCategories = if (formType == "income") incomeCategoriesState else expenseCategoriesState
        CategoryManagementDialog(
            formType = formType,
            currentCategories = currentCategories,
            keywordsFor = { viewModel.categoryKeywords(formType, it) },
            onAddCategory = { name, words -> viewModel.addCategory(formType, name, words) },
            onDeleteCategory = { viewModel.deleteCategory(formType, it) },
            onRenameCategory = { oldName, newName, words ->
                viewModel.renameCategory(formType, oldName, newName, words)
            },
            categoryRecordCounts = categoryRecordCounts,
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
                viewModel.updateMonthlyBudgetLimit(limit)
                expenseCategoryEntitiesState.forEach { category ->
                    viewModel.updateCategoryBudget(category.id, updatedCategoryBudgets[category.id] ?: 0L)
                }
                showBudgetDialog = false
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
                viewModel.updateMonthlyBudgetLimit(0L)
                expenseCategoryEntitiesState.forEach { category ->
                    viewModel.updateCategoryBudget(category.id, 0L)
                }
                showDeleteBudgetDialog = false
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

        // Kelima tab memakai palet editorial, jadi bar atas dan bar bawah ikut
        // krem-tinta supaya tidak beradu dengan latar krem halamannya.
        val barContainer = CreamRaised
        val barDivider = Hairline
        val barTitleColor = Ink
        val barSubtitleColor = BurntOrange
        val barSelectedColor = Ink
        val barSelectedIconColor = Cream
        val barUnselectedColor = InkMuted
        val barIndicatorColor = Ink

        Scaffold(
            modifier = Modifier.navigationBarsPadding().blockForOnboarding(tourActive),
            containerColor = if (isSimpanRoute) Cream else Color.Transparent,
            topBar = {
                if (!isSimpanRoute && currentRoute != TrackerTab.BERANDA.name && currentRoute != TrackerTab.CHAT.name && currentRoute != TrackerTab.TRANSAKSI_BARU.name && currentRoute != TrackerTab.KALENDER.name) Column {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = "Catbit",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = SerifFamily,
                                    color = barTitleColor,
                                    letterSpacing = 0.sp
                                )
                                AnimatedContent(
                                    targetState = currentRoute,
                                    transitionSpec = {
                                        fadeIn(animationSpec = androidx.compose.animation.core.tween(200)) togetherWith fadeOut(animationSpec = androidx.compose.animation.core.tween(200))
                                    },
                                    label = "title_transition"
                                ) { route ->
                                    Text(
                                        text = when (route) {
                                            TrackerTab.TRANSAKSI_BARU.name -> if (editingRecordId != null) "Edit transaksi" else "Transaksi baru"
                                            else -> ""
                                        },
                                        style = EyebrowTextStyle,
                                        color = barSubtitleColor,
                                        fontWeight = FontWeight.Medium,
                                        letterSpacing = 0.7.sp
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = barContainer,
                            titleContentColor = barTitleColor
                        )
                    )
                    HorizontalDivider(color = barDivider, thickness = 1.dp)
                }
            },
            bottomBar = {
                if (!isSimpanRoute || simpanPage == SimpanPage.OVERVIEW) Column {
                    HorizontalDivider(color = barDivider, thickness = 1.dp)
                NavigationBar(
                    containerColor = barContainer,
                    tonalElevation = 0.dp,
                    modifier = Modifier.testTag("app_navigation_bar")
                ) {
                    NavigationBarItem(
                        selected = currentRoute == TrackerTab.BERANDA.name,
                        onClick = { 
                            focusManager.clearFocus()
                            navController.navigate(TrackerTab.BERANDA.name) {
                                popUpTo(TrackerTab.BERANDA.name) { 
                                    inclusive = false
                                }
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.AccountBalance, contentDescription = "Dashboard", modifier = Modifier.size(20.dp)) },
                        label = { Text("Dashboard", fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = barSelectedIconColor,
                            selectedTextColor = barSelectedColor,
                            unselectedIconColor = barUnselectedColor,
                            unselectedTextColor = barUnselectedColor,
                            indicatorColor = barIndicatorColor
                        ),
                        modifier = Modifier.testTag("nav_beranda").then(dashboardAnchor.modifier())
                    )
                    NavigationBarItem(
                        selected = currentRoute == TrackerTab.CHAT.name,
                        onClick = {
                            focusManager.clearFocus()
                            navController.navigate(TrackerTab.CHAT.name) {
                                popUpTo(TrackerTab.BERANDA.name) { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Chat", modifier = Modifier.size(20.dp)) },
                        label = { Text("Chat", fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = barSelectedIconColor,
                            selectedTextColor = barSelectedColor,
                            unselectedIconColor = barUnselectedColor,
                            unselectedTextColor = barUnselectedColor,
                            indicatorColor = barIndicatorColor
                        ),
                        modifier = Modifier.testTag("nav_chat").then(chatAnchor.modifier())
                    )
                    NavigationBarItem(
                        selected = currentRoute == TrackerTab.TRANSAKSI_BARU.name,
                        onClick = {
                            focusManager.clearFocus()
                            if (editingRecordId == null) {
                                viewModel.resetForm()
                            }
                            navController.navigate(TrackerTab.TRANSAKSI_BARU.name) {
                                popUpTo(TrackerTab.BERANDA.name) { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.AddCircleOutline, contentDescription = "Transaksi Baru", modifier = Modifier.size(20.dp)) },
                        label = { Text("Tambah", fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = barSelectedIconColor,
                            selectedTextColor = barSelectedColor,
                            unselectedIconColor = barUnselectedColor,
                            unselectedTextColor = barUnselectedColor,
                            indicatorColor = barIndicatorColor
                        ),
                        modifier = Modifier.testTag("nav_transaksi_baru").then(addAnchor.modifier())
                    )
                    NavigationBarItem(
                        selected = currentRoute == TrackerTab.KALENDER.name,
                        onClick = {
                            focusManager.clearFocus()
                            navController.navigate(TrackerTab.KALENDER.name) {
                                popUpTo(TrackerTab.BERANDA.name) { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.DateRange, contentDescription = "Kalender", modifier = Modifier.size(20.dp)) },
                        label = { Text("Kalender", fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = barSelectedIconColor,
                            selectedTextColor = barSelectedColor,
                            unselectedIconColor = barUnselectedColor,
                            unselectedTextColor = barUnselectedColor,
                            indicatorColor = barIndicatorColor
                        ),
                        modifier = Modifier.testTag("nav_kalender").then(calendarAnchor.modifier())
                    )
                    NavigationBarItem(
                        selected = currentRoute == TrackerTab.EKSPOR_IMPOR.name,
                        onClick = { 
                            focusManager.clearFocus()
                            simpanPage = SimpanPage.OVERVIEW
                            navController.navigate(TrackerTab.EKSPOR_IMPOR.name) {
                                popUpTo(TrackerTab.BERANDA.name) { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.ImportExport, contentDescription = "Ekspor Impor", modifier = Modifier.size(20.dp)) },
                        label = { Text("Simpan", fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = barSelectedIconColor,
                            selectedTextColor = barSelectedColor,
                            unselectedIconColor = barUnselectedColor,
                            unselectedTextColor = barUnselectedColor,
                            indicatorColor = barIndicatorColor
                        ),
                        modifier = Modifier.testTag("nav_ekspor_impor").then(saveAnchor.modifier())
                    )
                }
                }
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .consumeWindowInsets(paddingValues)
                    .then(if (currentRoute != TrackerTab.CHAT.name) Modifier.imePadding() else Modifier)
            ) {
                NavHost(navController = navController, startDestination = TrackerTab.BERANDA.name) {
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
                        BerandaTabContent(
                            isWideScreen = isWideScreen,
                            totalIncome = monthly.income,
                            totalExpense = monthly.expense,
                            currentBalance = balance.balance,
                            monthlySpendingTotal = monthlySpendingTotal,
                            monthlyBudgetLimit = monthlyBudgetLimit,
                            categoryBudgets = categoryBudgets,
                            categoryNameById = categoryNameByIdState,
                            balanceVisible = isBalanceVisible,
                            onToggleBalanceVisible = { viewModel.toggleBalanceVisibility() },
                            categorySpending = categorySpending,
                            selectedBudgetOffset = selectedBudgetOffset,
                            onBudgetOffsetChange = { viewModel.changeBudgetMonthOffset(it) },
                            onSetBudgetClick = { showBudgetDialog = true },
                            onDeleteBudgetClick = { showDeleteBudgetDialog = true },
                            filteredRecords = records,
                            filterType = filterType,
                            sortByNewest = sortByNewest,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                            onFilterSelected = { viewModel.updateFilterType(it) },
                            onSortToggled = { viewModel.toggleSortByNewest() },
                            isFilterActive = !filterState.isDefault,
                            onClearFilters = { viewModel.resetFilters() },
                            onEditRecord = { record ->
                                viewModel.setEditingRecord(record)
                                navController.navigate(TrackerTab.TRANSAKSI_BARU.name)
                            },
                            onDeleteRecord = { record ->
                                recordToDelete = record
                            },
                            onDeleteAllClick = { showDeleteAllDialog = true },
                            onSeedSampleData = { viewModel.seedSampleData() },
                            recurringTransactions = recurringTransactions,
                            incomeCategories = incomeCategoriesState,
                            expenseCategories = expenseCategoriesState,
                            onAddRecurring = { desc, amt, type, cat, day, notes ->
                                viewModel.addRecurringTransaction(desc, amt, type, cat, day, notes)
                            },
                            onDeleteRecurring = { viewModel.deleteRecurringTransaction(it) },
                            onToggleRecurringActive = { viewModel.toggleRecurringTransactionActive(it) },
                            welcomeMessage = welcomeMessage,
                            welcomeMessageColor = welcomeMessageColor,
                            showNewFeature = showNewFeature,
                            recurringDialogOpen = recurringDialogOpen,
                            recurringInfoDialogOpen = recurringInfoDialogOpen,
                            budgetMonthNavigationEnabled = !tourActive,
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

                    composable(TrackerTab.TRANSAKSI_BARU.name) {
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
                            onManageCategoriesClick = { showCategoryDialog = true },
                            onDescriptionChanged = { viewModel.formDescription.value = it },
                            onAmountChanged = { viewModel.formAmount.value = it },
                            onTypeChanged = { viewModel.formType.value = it },
                            onCategoryChanged = { viewModel.formCategory.value = it },
                            onDateClick = { showDatePickerDialog = true },
                            onNotesChanged = { viewModel.formNotes.value = it },
                            onSaveSuccess = { 
                                navController.navigate(TrackerTab.BERANDA.name) {
                                    popUpTo(TrackerTab.BERANDA.name) { inclusive = true }
                                }
                            },
                            onReset = { 
                                if (!navController.popBackStack()) {
                                    navController.navigate(TrackerTab.BERANDA.name) {
                                        popUpTo(TrackerTab.BERANDA.name) { inclusive = true }
                                    }
                                }
                            },
                            onSaveRecord = { viewModel.validateAndSave() }
                        )
                    }

                    composable(TrackerTab.KALENDER.name) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            CalendarTabContent(
                                calendarViewModel = calendarViewModel,
                                mainViewModel = viewModel,
                                analysisViewModel = analysisViewModel,
                                onNavigateToNewTransaction = { localDate ->
                                    val zoneId = java.time.ZoneId.systemDefault()
                                    val ms = localDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
                                    viewModel.resetForm()
                                    viewModel.formDate.value = ms
                                    navController.navigate(TrackerTab.TRANSAKSI_BARU.name)
                                },
                                onNavigateToEditTransaction = { record ->
                                    viewModel.setEditingRecord(record)
                                    navController.navigate(TrackerTab.TRANSAKSI_BARU.name)
                                },
                                onDeleteRecord = { record ->
                                    recordToDelete = record
                                }
                            )
                        }
                    }

                    composable(TrackerTab.CHAT.name) {
                        ChatScreen(viewModel = chatViewModel)
                    }

                    composable(TrackerTab.EKSPOR_IMPOR.name) {
                        EksporImporTabContent(
                            page = simpanPage,
                            onPageChanged = { simpanPage = it },
                            availableMonths = availableMonths,
                            onImportCsvFile = {
                                try {
                                    importCsvLauncher.launch(arrayOf("text/comma-separated-values", "text/csv", "application/octet-stream", "text/plain"))
                                } catch (e: Exception) {
                                    try {
                                        importCsvLauncher.launch(arrayOf("*/*"))
                                    } catch (err: Exception) {
                                        Toast.makeText(context, "Gagal memulai pemilih file Excel.", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            onExportCsvFile = { selectedMonths ->
                                monthsToExport = selectedMonths
                                try {
                                    exportCsvLauncher.launch("keuangan_excel_${System.currentTimeMillis()}.csv")
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Gagal memulai pembuat berkas Excel.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onExportPdfFile = { selectedMonths ->
                                monthsToExport = selectedMonths
                                try {
                                    exportPdfLauncher.launch("Laporan_Keuangan_Catbit_${System.currentTimeMillis()}.pdf")
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Gagal memulai pembuat berkas PDF.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            deletedRecords = viewModel.deletedRecords.collectAsState().value,
                            onRestoreRecord = { viewModel.restoreFromTrash(it) },
                            onRestoreAllRecords = { viewModel.restoreAllFromTrash() },
                            onEmptyTrash = { viewModel.emptyTrash() },
                            onReplayOnboarding = onOnboardingReplay
                        )
                    }
                }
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

        // Startup splash / launcher screen overlay
        StartupScreen(visible = isLaunching)
    }

    // Ganti perilaku Back hanya selama tur; NavHost/dialog tetap menangani jalur normal.
    BackHandler(enabled = tourActive, onBack = skipTour)
}
