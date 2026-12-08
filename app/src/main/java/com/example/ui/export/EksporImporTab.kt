package com.example.ui.export

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FinancialRecord
import com.example.ui.components.EditorialButton
import com.example.ui.components.EditorialDialog
import com.example.ui.components.EditorialDialogCard
import com.example.ui.theme.*
import com.example.util.GoogleDriveHelper
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.launch
import java.time.YearMonth

/** Layar utama dan detail tab Simpan berbagi state koneksi dan cadangan. */
@Composable
internal fun EksporImporTabContent(
    page: SimpanPage,
    onPageChanged: (SimpanPage) -> Unit,
    isWideScreen: Boolean,
    availableMonths: List<YearMonth>,
    onImportCsvFile: () -> Unit,
    onExportCsvFile: (List<YearMonth>) -> Unit,
    onExportPdfFile: (List<YearMonth>) -> Unit,
    deletedRecords: List<FinancialRecord> = emptyList(),
    onRestoreRecord: (FinancialRecord) -> Unit = {},
    onRestoreAllRecords: () -> Unit = {},
    onEmptyTrash: () -> Unit = {},
    modifier: Modifier = Modifier,
    onReplayOnboarding: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var selectedMonths by rememberSaveable(availableMonths, stateSaver = ReportMonthsSaver) {
        mutableStateOf(availableMonths.toSet())
    }

    val securityPrefs = remember { com.example.util.SecurePrefsHelper.getEncryptedPrefs(context, "app_security_prefs") }

    // Backup & Cloud sync states
    var isAutoBackupEnabled by remember { mutableStateOf(securityPrefs.getBoolean("auto_backup_enabled", false)) }
    val autoBackupInterval = remember { securityPrefs.getString("auto_backup_interval", "daily") ?: "daily" }
    val autoBackupHour = remember { securityPrefs.getInt("auto_backup_hour", 2) }
    val autoBackupMinute = remember { securityPrefs.getInt("auto_backup_minute", 0) }
    val autoBackupDayOfWeek = remember { securityPrefs.getInt("auto_backup_day_of_week", java.util.Calendar.SUNDAY) }

    var connectedGoogleAccount by remember { mutableStateOf(GoogleDriveHelper.getSignedInAccount(context)) }
    var isDriveProcessing by remember { mutableStateOf(false) }
    var driveReloadRequest by remember { mutableIntStateOf(0) }
    var driveBackupList by remember { mutableStateOf<List<GoogleDriveHelper.DriveBackupFile>>(emptyList()) }
    var selectedDriveBackupToRestore by remember { mutableStateOf<GoogleDriveHelper.DriveBackupFile?>(null) }
    var driveErrorDetailMessage by remember { mutableStateOf<String?>(null) }

    // State PIN
    var showPinDialog by remember { mutableStateOf(false) }
    // Penjelasan PIN pindah ke ikon (i): halaman tidak lagi penuh teks.
    var showSecurityInfo by remember { mutableStateOf(false) }
    // H4a: mematikan PIN wajib verifikasi PIN lama dulu
    var showDisablePinDialog by remember { mutableStateOf(false) }
    var pinEnabled by remember { mutableStateOf(com.example.util.PinUtils.isPinEnabled(context)) }

    // Google SignIn Launcher
    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            connectedGoogleAccount = account
            coroutineScope.launch {
                val firebaseResult = com.example.util.FirebaseSyncHelper.signInWithGoogleInFirebase(context, account)
                if (firebaseResult.isSuccess) {
                    Toast.makeText(context, "Berhasil menghubungkan akun Google.", Toast.LENGTH_SHORT).show()
                    // Gerbang toggle ada di SyncManager.syncAll; panggilan ini tidak
                    // mengunggah apa pun selama toggle belum dinyalakan pengguna.
                    com.example.util.FirebaseSyncHelper.syncFinancialRecordsWithFirestore(context)
                } else {
                    Toast.makeText(context, "Google Drive terhubung, tetapi server sinkronisasi gagal: ${firebaseResult.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        } catch (e: ApiException) {
            val statusCode = e.statusCode
            com.example.util.SecureLog.e("GoogleDrive", "Google Sign-In failed: StatusCode=$statusCode", e)
            if (statusCode == 12501) {
                Toast.makeText(context, "Batal menghubungkan Google Drive.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Gagal masuk: ${e.localizedMessage ?: statusCode}", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            com.example.util.SecureLog.e("GoogleDrive", "Google Sign-In error", e)
            Toast.makeText(context, "Kesalahan: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    // Google Drive Sync effects
    LaunchedEffect(connectedGoogleAccount, driveReloadRequest) {
        if (connectedGoogleAccount != null) {
            isDriveProcessing = true
            driveBackupList = emptyList()
            driveErrorDetailMessage = null
            when (val result = GoogleDriveHelper.listBackupsFromDrive(context)) {
                is GoogleDriveHelper.DriveResult.Success -> {
                    driveBackupList = result.data
                }
                is GoogleDriveHelper.DriveResult.Error -> {
                    com.example.util.SecureLog.e("GoogleDrive", "Gagal memuat daftar Drive: ${result.message}")
                    driveErrorDetailMessage = result.message
                    if (result.recoverableIntent != null) {
                        try {
                            context.startActivity(result.recoverableIntent)
                        } catch (e: Exception) {
                            com.example.util.SecureLog.e("GoogleDrive", "Failed to launch auth recovery", e)
                        }
                    }
                }
            }
            isDriveProcessing = false
        } else {
            driveBackupList = emptyList()
            driveErrorDetailMessage = null
            isDriveProcessing = false
        }
    }

    BackHandler(page != SimpanPage.OVERVIEW) { onPageChanged(SimpanPage.OVERVIEW) }

    val overviewScroll = rememberScrollState()
    val detailScroll = key(page) { rememberScrollState() }
    MaterialTheme(typography = EditorialTypography) {
        Column(
            modifier = modifier.fillMaxSize().background(Cream)
                .then(
                    when (page) {
                        SimpanPage.TRASH -> Modifier
                        SimpanPage.OVERVIEW -> Modifier.verticalScroll(overviewScroll)
                        else -> Modifier.verticalScroll(detailScroll)
                    }
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                    .then(if (page == SimpanPage.TRASH) Modifier.fillMaxHeight() else Modifier)
                    .padding(horizontal = if (isWideScreen) 28.dp else 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                if (page == SimpanPage.OVERVIEW) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Nano Money",
                            color = Ink,
                            style = Typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        SimpanHeading("Simpan", size = 42)
                        HorizontalDivider(color = Hairline, modifier = Modifier.padding(top = 4.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SimpanHeading("Laporan")
                        UnifiedExportCard(
                            selectedMonths = selectedMonths,
                            onPickMonths = { onPageChanged(SimpanPage.PERIOD) },
                            onExportPdfFile = onExportPdfFile,
                            onExportCsvFile = onExportCsvFile,
                            onImportCsvFile = onImportCsvFile
                        )
                    }
                } else {
                    SimpanDetailHeader(page.title) { onPageChanged(SimpanPage.OVERVIEW) }
                }

                DatabaseBackupSection(
                    page = page,
                    onPageChanged = onPageChanged,
                    deletedCount = deletedRecords.size,
                    isAutoBackupEnabled = isAutoBackupEnabled,
                    onAutoBackupEnabledChanged = { enabled ->
                        isAutoBackupEnabled = enabled
                        securityPrefs.edit().putBoolean("auto_backup_enabled", enabled).commit()
                    },
                    autoBackupInterval = autoBackupInterval,
                    autoBackupHour = autoBackupHour,
                    autoBackupMinute = autoBackupMinute,
                    autoBackupDayOfWeek = autoBackupDayOfWeek,
                    connectedGoogleAccount = connectedGoogleAccount,
                    onConnectedGoogleAccountChanged = { connectedGoogleAccount = it },
                    isDriveProcessing = isDriveProcessing,
                    onIsDriveProcessingChanged = { isDriveProcessing = it },
                    driveBackupList = driveBackupList,
                    onDriveBackupListChanged = { driveBackupList = it },
                    selectedDriveBackupToRestore = selectedDriveBackupToRestore,
                    onSelectedDriveBackupToRestoreChange = { selectedDriveBackupToRestore = it },
                    driveErrorDetailMessage = driveErrorDetailMessage,
                    onDriveErrorDetailMessageChange = { driveErrorDetailMessage = it },
                    onConnectGoogleDrive = {
                        val client = GoogleDriveHelper.getGoogleSignInClient(context)
                        googleSignInLauncher.launch(client.signInIntent)
                    },
                    onReloadDriveBackups = { driveReloadRequest++ }
                )

                when (page) {
                    SimpanPage.OVERVIEW -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SimpanHeading("Pengaturan")
                            SimpanPanel {
                                SimpanThemePicker(onSelect = { ThemeController.set(context, it) })
                                HorizontalDivider(color = Hairline, modifier = Modifier.padding(start = 56.dp, end = 12.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SimpanToggleRow(
                                        title = "PIN aplikasi",
                                        icon = Icons.Default.Lock,
                                        checked = pinEnabled,
                                        onCheckedChange = { enabled ->
                                            if (enabled) showPinDialog = true
                                            else showDisablePinDialog = true
                                        },
                                        modifier = Modifier.weight(1f).testTag("pin_switch")
                                    )
                                    IconButton(onClick = { showSecurityInfo = true }) {
                                        Icon(Icons.Default.Info, contentDescription = "Info PIN aplikasi",
                                            tint = InkMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (pinEnabled) {
                                    SimpanRow(
                                        title = "Ubah PIN",
                                        icon = Icons.Default.Lock,
                                        onClick = { showPinDialog = true }
                                    )
                                }
                                if (onReplayOnboarding != null) {
                                    HorizontalDivider(color = Hairline, modifier = Modifier.padding(start = 56.dp, end = 12.dp))
                                    SimpanRow(
                                        title = "Ulangi panduan",
                                        icon = Icons.Default.Book,
                                        onClick = onReplayOnboarding,
                                        modifier = Modifier.testTag("replay_onboarding_button")
                                    )
                                }
                            }
                        }
                    }
                    SimpanPage.PERIOD -> ReportPeriodPage(availableMonths, selectedMonths) {
                        selectedMonths = it
                        onPageChanged(SimpanPage.OVERVIEW)
                    }
                    SimpanPage.TRASH -> TrashSection(
                        deletedRecords = deletedRecords,
                        onRestore = onRestoreRecord,
                        onRestoreAll = onRestoreAllRecords,
                        onEmptyTrash = onEmptyTrash,
                        modifier = Modifier.weight(1f)
                    )
                    SimpanPage.CLOUD, SimpanPage.DRIVE -> Unit
                }
            }
        }

        if (showPinDialog) {
            com.example.ui.common.PinSetupDialog(
                onDismiss = { showPinDialog = false },
                onPinSet = {
                    showPinDialog = false
                    pinEnabled = com.example.util.PinUtils.isPinEnabled(context)
                }
            )
        }

        // H4a: konfirmasi nonaktifkan PIN (verifikasi PIN lama di dalam dialog)
        if (showDisablePinDialog) {
            com.example.ui.common.PinDisableDialog(
                onDismiss = { showDisablePinDialog = false },
                onPinDisabled = {
                    showDisablePinDialog = false
                    pinEnabled = false
                }
            )
        }

        if (showSecurityInfo) {
            EditorialDialog(onDismissRequest = { showSecurityInfo = false }) {
                EditorialDialogCard(title = "Tentang PIN aplikasi") {
                    Text(
                        text = "PIN mengunci aplikasi saat dibuka, jadi orang lain tidak bisa melihat catatan keuangan kamu.\n\n" +
                            "PIN hanya tersimpan di perangkat ini dan tidak ikut dicadangkan ke Google Drive, sehingga perangkat hasil pemulihan cadangan akan meminta PIN baru.\n\n" +
                            "Untuk mematikan PIN, masukkan PIN lama lebih dulu.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted,
                        lineHeight = 20.sp
                    )
                    EditorialButton(
                        text = "Mengerti",
                        onClick = { showSecurityInfo = false },
                        modifier = Modifier.fillMaxWidth(),
                        trailingArrow = false,
                        expanded = true
                    )
                }
            }
        }
    }
}

@Composable
private fun SimpanThemePicker(onSelect: (ThemeMode) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        val stack = maxWidth < 290.dp || LocalDensity.current.fontScale > 1.3f
        if (stack) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SimpanThemeLabel(Modifier.heightIn(min = 44.dp))
                SimpanThemeOptions(onSelect, Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SimpanThemeLabel(Modifier.weight(1f))
                SimpanThemeOptions(onSelect, Modifier.width(180.dp))
            }
        }
    }
}

@Composable
private fun SimpanThemeLabel(modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        SimpanIcon(Icons.Default.Palette)
        Text("Tema", color = Ink, style = Typography.titleMedium)
    }
}

@Composable
private fun SimpanThemeOptions(onSelect: (ThemeMode) -> Unit, modifier: Modifier) {
    Row(
        modifier = modifier.selectableGroup().background(LocalEditorial.cardCore, RoundedCornerShape(10.dp))
    ) {
        ThemeMode.entries.forEach { mode ->
            val selected = ThemeController.mode == mode
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(mode) })
                    .testTag("theme_${mode.name.lowercase()}")
                    .padding(3.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = if (selected) CreamRaised else LocalEditorial.cardCore,
                    shape = RoundedCornerShape(7.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(Modifier.heightIn(min = 38.dp).padding(horizontal = 2.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center) {
                        Text(
                            text = mode.label(),
                            color = if (selected) Ink else InkMuted,
                            style = Typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

/** Label Indonesia untuk pilihan mode tampilan. */
private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "Sistem"
    ThemeMode.LIGHT -> "Terang"
    ThemeMode.DARK -> "Gelap"
}
