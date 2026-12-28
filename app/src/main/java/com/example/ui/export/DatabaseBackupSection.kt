package com.example.ui.export

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.data.sync.SyncCursors
import com.example.data.sync.SyncManager
import com.example.ui.components.EditorialButton
import com.example.ui.components.EditorialButtonStyle
import com.example.ui.components.EditorialDialog
import com.example.ui.components.EditorialDialogCard
import com.example.ui.config.FormatUtils
import com.example.ui.theme.*
import com.example.ui.theme.Typography
import com.example.util.BackupHelper
import com.example.util.BackupScheduler
import com.example.util.GoogleDriveHelper
import com.example.util.LocalBackup
import com.example.util.LocalBackupCrypto
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

/** Aksi sinkronisasi dan Drive tetap aktif selama pengguna berpindah layar di tab Simpan. */
@Composable
internal fun DatabaseBackupSection(
    page: SimpanPage,
    onPageChanged: (SimpanPage) -> Unit,
    deletedCount: Int,
    isAutoBackupEnabled: Boolean,
    onAutoBackupEnabledChanged: (Boolean) -> Unit,
    autoBackupInterval: String,
    autoBackupHour: Int,
    autoBackupMinute: Int,
    autoBackupDayOfWeek: Int,
    changeSchedule: (String, Int, Int, Int) -> Unit,
    googleAccountUid: String?,
    googleAccountEmail: String?,
    connectedGoogleDrive: Boolean,
    deletingAccount: Boolean,
    isDriveProcessing: Boolean,
    onIsDriveProcessingChanged: (Boolean) -> Unit,
    driveBackupList: List<GoogleDriveHelper.DriveBackupFile>,
    onDriveBackupListChanged: (List<GoogleDriveHelper.DriveBackupFile>) -> Unit,
    selectedDriveBackupToRestore: GoogleDriveHelper.DriveBackupFile?,
    onSelectedDriveBackupToRestoreChange: (GoogleDriveHelper.DriveBackupFile?) -> Unit,
    driveErrorDetailMessage: String?,
    onDriveErrorDetailMessageChange: (String?) -> Unit,
    onSignInGoogle: () -> Unit,
    onConnectGoogleDrive: () -> Unit,
    onReloadDriveBackups: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var showDisconnectConfirmation by remember { mutableStateOf(false) }
    var driveBackupFileToDelete by remember { mutableStateOf<GoogleDriveHelper.DriveBackupFile?>(null) }
    var isRestoring by remember { mutableStateOf(false) }
    var firestoreSyncEnabled by remember(googleAccountUid, deletingAccount) { mutableStateOf(SyncCursors.isSyncEnabled(context)) }
    var showSyncWarning by remember { mutableStateOf(false) }
    var showDeleteCloudConfirm by remember { mutableStateOf(false) }
    var isDeletingCloud by remember { mutableStateOf(false) }
    var showFirestoreHelpInfo by remember { mutableStateOf(false) }
    var showBackupInfo by remember { mutableStateOf(false) }
    var localBusy by remember { mutableStateOf(false) }
    var showLocalBackupOptions by remember { mutableStateOf(false) }
    var protectLocalBackup by remember { mutableStateOf(true) }
    var localPassword by remember { mutableStateOf("") }
    var localPasswordConfirm by remember { mutableStateOf("") }
    var localPasswordVisible by remember { mutableStateOf(false) }
    var confirmUnencryptedBackup by remember { mutableStateOf(false) }
    var pendingBackupPassword by remember { mutableStateOf<String?>(null) }
    var pendingUnencryptedBackup by remember { mutableStateOf(false) }
    var localRestoreStaged by remember { mutableStateOf<java.io.File?>(null) }
    var localRestoreKind by remember { mutableStateOf<LocalBackup.Kind?>(null) }
    var restorePassword by remember { mutableStateOf("") }
    var restorePasswordVisible by remember { mutableStateOf(false) }
    var restorePasswordError by remember { mutableStateOf<String?>(null) }
    var confirmLocalRestore by remember { mutableStateOf(false) }
    val localBackupCreator = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val password = pendingBackupPassword
        val unencrypted = pendingUnencryptedBackup
        pendingBackupPassword = null
        pendingUnencryptedBackup = false
        localPassword = ""
        localPasswordConfirm = ""
        if (uri == null) return@rememberLauncherForActivityResult
        if (!unencrypted && password.isNullOrEmpty()) {
            Toast.makeText(context, "Password cadangan belum diisi.", Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        localBusy = true
        coroutineScope.launch {
            try {
                val chars = password?.toCharArray()
                val result = LocalBackup.write(context, uri, if (unencrypted) null else chars)
                Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
            } finally {
                localBusy = false
            }
        }
    }
    val localBackupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        localBusy = true
        coroutineScope.launch {
            try {
                val inspected = LocalBackup.stage(context, uri)
                localRestoreStaged = inspected.staged
                localRestoreKind = inspected.kind
                restorePassword = ""
                restorePasswordError = null
                if (inspected.kind == LocalBackup.Kind.ENCRYPTED) {
                    restorePasswordVisible = false
                } else if (inspected.kind == LocalBackup.Kind.UNKNOWN) {
                    inspected.staged.delete()
                    localRestoreStaged = null
                    Toast.makeText(context, "Berkas cadangan tidak dikenali atau rusak.", Toast.LENGTH_LONG).show()
                } else {
                    confirmLocalRestore = true
                }
            } catch (error: Exception) {
                Toast.makeText(context, error.message ?: "Berkas cadangan tidak bisa dibaca.", Toast.LENGTH_LONG).show()
            } finally {
                localBusy = false
            }
        }
    }

    var isStartingSync by remember { mutableStateOf(false) }
    var initialSyncSucceeded by remember(googleAccountUid) { mutableStateOf<Boolean?>(null) }

    val hasGoogleAccount = googleAccountUid != null
    val observeSync = hasGoogleAccount && (page == SimpanPage.OVERVIEW || page == SimpanPage.CLOUD)
    val workManager = remember(context, observeSync) {
        if (observeSync) WorkManager.getInstance(context) else null
    }
    val liveData = remember(workManager) { workManager?.getWorkInfosForUniqueWorkLiveData("SyncUniqueWork") }
    var workInfos by remember { mutableStateOf<List<WorkInfo>>(emptyList()) }
    DisposableEffect(liveData) {
        val observer = androidx.lifecycle.Observer<List<WorkInfo>> { list ->
            workInfos = list ?: emptyList()
        }
        liveData?.observeForever(observer)
        onDispose {
            liveData?.removeObserver(observer)
        }
    }

    val syncWorkInfo = workInfos.firstOrNull { !it.state.isFinished } ?: workInfos.firstOrNull()
    val isSyncingByFirebase = syncWorkInfo != null && (
        syncWorkInfo.state == WorkInfo.State.RUNNING ||
            syncWorkInfo.state == WorkInfo.State.ENQUEUED
        )

    var previousState by remember { mutableStateOf<WorkInfo.State?>(null) }
    LaunchedEffect(syncWorkInfo) {
        val state = syncWorkInfo?.state
        if (previousState == WorkInfo.State.RUNNING) {
            if (state == WorkInfo.State.SUCCEEDED) {
                val msg = syncWorkInfo.outputData.getString("message") ?: "Sinkronisasi berhasil"
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            } else if (state == WorkInfo.State.FAILED) {
                val msg = syncWorkInfo.outputData.getString("message") ?: "Kesalahan jaringan"
                Toast.makeText(context, "Gagal sinkronisasi: $msg", Toast.LENGTH_LONG).show()
            }
        }
        previousState = state
    }

    val syncStatus = when {
        !hasGoogleAccount -> "Akun belum terhubung"
        !firestoreSyncEnabled -> "Nonaktif"
        isStartingSync || syncWorkInfo?.state == WorkInfo.State.RUNNING -> "Sedang menyinkronkan"
        syncWorkInfo?.state == WorkInfo.State.ENQUEUED -> "Dalam antrean"
        initialSyncSucceeded == false ||
            (initialSyncSucceeded == null && syncWorkInfo?.state == WorkInfo.State.FAILED) -> "Sinkronisasi gagal"
        else -> "Aktif"
    }
    val latestBackup = driveBackupList.maxByOrNull { it.createdTime.orEmpty() }

    when (page) {
        SimpanPage.OVERVIEW -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SimpanHeading("Akun dan data")
            SimpanPanel {
                SimpanRow(
                    title = "Sinkronisasi",
                    subtitle = googleAccountEmail ?: "Hubungkan akun Google",
                    icon = Icons.Default.CloudQueue,
                    onClick = { onPageChanged(SimpanPage.CLOUD) },
                    modifier = Modifier.testTag("cloud_detail_row"),
                    supportingContent = { SimpanStatus(syncStatus, active = syncStatus == "Aktif") }
                )
                HorizontalDivider(color = Hairline, modifier = Modifier.padding(start = 56.dp, end = 12.dp))
                SimpanRow(
                    title = "Cadangan",
                    subtitle = when {
                        isDriveProcessing || localBusy -> "Memproses cadangan…"
                        !connectedGoogleDrive -> "Perangkat atau Google Drive"
                        driveErrorDetailMessage != null -> "Cadangan perlu diperiksa"
                        latestBackup == null -> "Perangkat atau Google Drive"
                        else -> "Drive · ${driveBackupList.size} cadangan · Terbaru " +
                            FormatUtils.formatDriveTimestamp(latestBackup.createdTime)
                    },
                    icon = Icons.Default.Backup,
                    onClick = { onPageChanged(SimpanPage.DRIVE) },
                    modifier = Modifier.testTag("drive_section_toggle")
                )
                HorizontalDivider(color = Hairline, modifier = Modifier.padding(start = 56.dp, end = 12.dp))
                SimpanRow(
                    title = "Sampah",
                    subtitle = if (deletedCount == 0) "Sampah kosong" else "$deletedCount transaksi dapat dipulihkan",
                    icon = Icons.Default.DeleteOutline,
                    onClick = { onPageChanged(SimpanPage.TRASH) },
                    modifier = Modifier.testTag("trash_detail_row")
                )
            }
        }
        SimpanPage.CLOUD -> {
            if (!hasGoogleAccount) {
                SimpanPanel(tinted = true) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Hubungkan akun Google untuk menyinkronkan data antarperangkat.",
                            color = Ink, style = Typography.bodyMedium)
                        SimpanAction(
                            text = "Hubungkan akun Google",
                            onClick = onSignInGoogle,
                            modifier = Modifier.testTag("connect_firestore_button")
                        )
                    }
                }
            } else {
                SimpanPanel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SimpanIcon(Icons.Default.CloudQueue)
                            Column(Modifier.weight(1f)) {
                                Text("Akun Google terhubung", color = Ink, style = Typography.titleMedium)
                                googleAccountEmail?.let {
                                    Text(it, color = InkMuted, style = Typography.bodySmall)
                                }
                                SimpanStatus(syncStatus, active = syncStatus == "Aktif")
                            }
                        }
                        HorizontalDivider(color = Hairline)
                        SimpanToggleRow(
                            title = "Sinkronkan otomatis",
                            subtitle = "Bagikan perubahan antarperangkat",
                            checked = firestoreSyncEnabled,
                            enabled = !isStartingSync && !isDeletingCloud && !deletingAccount,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    showSyncWarning = true
                                } else {
                                    firestoreSyncEnabled = false
                                    initialSyncSucceeded = null
                                    SyncManager.disableSync(context)
                                    Toast.makeText(context, "Sinkronisasi dimatikan.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.testTag("firestore_sync_toggle")
                        )
                        SimpanAction(
                            text = "Sinkronkan sekarang",
                            icon = Icons.Default.Sync,
                            primary = false,
                            onClick = {
                                initialSyncSucceeded = null
                                val constraints = Constraints.Builder()
                                    .setRequiredNetworkType(NetworkType.CONNECTED)
                                    .build()

                                val syncWorkRequest = OneTimeWorkRequestBuilder<com.example.worker.SyncWorker>()
                                    .setConstraints(constraints)
                                    .build()

                                workManager?.enqueueUniqueWork(
                                    "SyncUniqueWork",
                                    ExistingWorkPolicy.REPLACE,
                                    syncWorkRequest
                                )
                            },
                            enabled = !isStartingSync && !isSyncingByFirebase && !isDeletingCloud && !deletingAccount && firestoreSyncEnabled,
                            modifier = Modifier.testTag("sync_firestore_button")
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SimpanHeading("Kelola akun & data")
                    SimpanPanel {
                        TextButton(
                            onClick = { showDisconnectConfirmation = true },
                            enabled = !isDriveProcessing && !isStartingSync && !isDeletingCloud && !deletingAccount,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text("Putuskan akun Google", style = Typography.titleMedium, color = Ink) }
                        HorizontalDivider(color = Hairline)
                        TextButton(
                            onClick = { showDeleteCloudConfirm = true },
                            enabled = !isStartingSync && !isDeletingCloud && !deletingAccount,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("delete_cloud_data_button")
                        ) { Text("Hapus data sinkronisasi", style = Typography.titleMedium, color = BurntOrange) }
                    }
                }
            }
            TextButton(onClick = { showFirestoreHelpInfo = true }) {
                Text("Panduan sinkronisasi", color = InkMuted)
            }
        }
        SimpanPage.DRIVE -> {
            SimpanHeading("Di perangkat")
            Text(
                "Cadangan manual ke lokasi yang kamu pilih. Tidak perlu login Google dan bisa dipakai tanpa internet.",
                style = Typography.bodyMedium,
                color = InkMuted
            )
            SimpanPanel(tinted = true) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SimpanAction(
                        text = if (localBusy) "Memproses cadangan…" else "Cadangkan ke perangkat",
                        icon = Icons.Default.SaveAlt,
                        enabled = !localBusy && !isDriveProcessing,
                        modifier = Modifier.testTag("local_backup_button"),
                        onClick = {
                            protectLocalBackup = true
                            localPassword = ""
                            localPasswordConfirm = ""
                            localPasswordVisible = false
                            showLocalBackupOptions = true
                        }
                    )
                    SimpanAction(
                        text = "Pulihkan dari berkas",
                        icon = Icons.Default.FolderOpen,
                        primary = false,
                        enabled = !localBusy && !isDriveProcessing && !isRestoring,
                        modifier = Modifier.testTag("local_restore_button"),
                        onClick = {
                            if (SyncCursors.isSyncEnabled(context)) {
                                Toast.makeText(context, "Matikan sinkronisasi sebelum memulihkan.", Toast.LENGTH_LONG).show()
                            } else {
                                localBackupPicker.launch(arrayOf("*/*"))
                            }
                        }
                    )
                }
            }

            SimpanHeading("Google Drive")
            // Kegagalan Drive dulu hanya disimpan di state dan tidak pernah
            // ditampilkan, jadi user tidak tahu backup/restore gagal.
            if (driveErrorDetailMessage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(CornerRadius.md))
                        .background(BurntOrange.copy(alpha = 0.08f))
                        .border(1.dp, BurntOrange.copy(alpha = 0.35f), RoundedCornerShape(CornerRadius.md))
                        .padding(horizontal = Spacing.md, vertical = Spacing.sm)
                        .testTag("drive_error_banner"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = BurntOrange,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(Spacing.sm))
                    Text(
                        text = driveErrorDetailMessage ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = Ink,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onDriveErrorDetailMessageChange(null) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Tutup pesan kesalahan",
                            tint = InkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (googleAccountEmail != null) Text(googleAccountEmail, style = Typography.titleMedium)
            Text("Google Drive menyimpan cadangan di akun yang kamu pilih. Gunakan akun yang sama untuk memulihkan buku di HP lain.",
                style = Typography.bodyMedium, color = InkMuted)
            SimpanPanel(tinted = true) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SimpanIcon(Icons.Default.Backup)
                        Column(Modifier.weight(1f)) {
                            Text(if (connectedGoogleDrive) "Cadangan terakhir" else "Google Drive", style = Typography.bodySmall, color = InkMuted)
                            SimpanHeading(
                                when {
                                    !connectedGoogleDrive -> "Belum terhubung"
                                    latestBackup != null -> FormatUtils.formatDriveTimestamp(latestBackup.createdTime)
                                    isDriveProcessing -> "Sedang memuat…"
                                    driveErrorDetailMessage != null -> "Cadangan belum dimuat"
                                    else -> "Belum ada cadangan"
                                },
                                size = 19
                            )
                        }
                    }
                    if (!connectedGoogleDrive) {
                        val connectLabel = if (hasGoogleAccount) "Hubungkan Google Drive" else "Hubungkan akun Google"
                        SimpanAction(
                            text = connectLabel,
                            onClick = if (hasGoogleAccount) onConnectGoogleDrive else onSignInGoogle,
                            enabled = !deletingAccount,
                            modifier = Modifier.testTag("connect_drive_button")
                        )
                    } else {
                        if (driveErrorDetailMessage != null) {
                            SimpanAction(
                                text = "Hubungkan ulang Google Drive",
                                onClick = onConnectGoogleDrive,
                                primary = false,
                                enabled = !isDriveProcessing && !deletingAccount
                            )
                        }
                        SimpanAction(
                            text = if (isDriveProcessing) "Memproses cadangan…" else "Cadangkan sekarang",
                            icon = Icons.Default.CloudUpload,
                            enabled = !isDriveProcessing,
                            modifier = Modifier.testTag("backup_to_drive_now_button"),
                            onClick = {
                                val owner = GoogleDriveHelper.getConnectedDriveAccount(context)?.id
                                onIsDriveProcessingChanged(true)
                                coroutineScope.launch {
                                    try {
                                        when (val upload = GoogleDriveHelper.backup(context, owner)) {
                                            is GoogleDriveHelper.DriveResult.Success -> {
                                                Toast.makeText(context, "Cadangan tersimpan di Google Drive.", Toast.LENGTH_LONG).show()
                                                onDriveErrorDetailMessageChange(null)
                                                onReloadDriveBackups()
                                            }
                                            is GoogleDriveHelper.DriveResult.Error -> onDriveErrorDetailMessageChange(upload.message)
                                        }
                                    } finally {
                                        onIsDriveProcessingChanged(false)
                                    }
                                }
                            }
                        )
                    }
                }
            }

            if (connectedGoogleDrive) {
                val time = String.format(Locale.ROOT, "%02d.%02d", autoBackupHour, autoBackupMinute)
                val schedule = when (autoBackupInterval) {
                    "weekly" -> "Mingguan · " + Calendar.getInstance().apply {
                        set(Calendar.DAY_OF_WEEK, autoBackupDayOfWeek)
                    }.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, Locale.forLanguageTag("id-ID")) + ", $time"
                    else -> "Harian · $time"
                }
                SimpanPanel {
                    SimpanToggleRow(
                        title = "Pencadangan otomatis",
                        subtitle = if (isAutoBackupEnabled) schedule else "Nonaktif",
                        checked = isAutoBackupEnabled,
                        enabled = !isDriveProcessing,
                        onCheckedChange = { enabled ->
                            onAutoBackupEnabledChanged(enabled)
                            BackupScheduler.schedulePeriodicBackup(
                                context = context,
                                enabled = enabled,
                                interval = autoBackupInterval,
                                hour = autoBackupHour,
                                minute = autoBackupMinute,
                                dayOfWeek = autoBackupDayOfWeek,
                                forceUpdate = true
                            )
                        },
                        modifier = Modifier.testTag("auto_backup_drive_switch")
                    )
                }
                var choosing by remember(googleAccountUid) { mutableStateOf(false) }
                TextButton({ choosing = true }, enabled = !isDriveProcessing) { Text("Atur jadwal · $schedule") }
                if (choosing) BackupTime(autoBackupInterval, autoBackupHour, autoBackupMinute, autoBackupDayOfWeek,
                    { choosing = false }) { frequency, hour, minute, day ->
                    changeSchedule(frequency, hour, minute, day)
                    choosing = false
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SimpanHeading("Riwayat cadangan")
                    Text(
                        text = if (isDriveProcessing && driveBackupList.isEmpty()) "Memuat riwayat cadangan…"
                            else "${driveBackupList.size} cadangan tersimpan",
                        style = Typography.bodySmall,
                        color = InkMuted
                    )
                    if (driveBackupList.isNotEmpty()) {
                        SimpanPanel {
                            driveBackupList.sortedByDescending { it.createdTime.orEmpty() }.forEachIndexed { index, driveFile ->
                                if (index > 0) HorizontalDivider(color = Hairline, modifier = Modifier.padding(start = 12.dp, end = 12.dp))
                                DriveBackupRow(
                                    driveFile,
                                    enabled = !isDriveProcessing,
                                    onRestore = { onSelectedDriveBackupToRestoreChange(driveFile) },
                                    onDelete = { driveBackupFileToDelete = driveFile }
                                )
                            }
                        }
                    }
                    if (driveErrorDetailMessage != null && !isDriveProcessing) {
                        TextButton(onClick = onReloadDriveBackups) { Text("Muat ulang daftar", color = BurntOrange) }
                    }
                }
            }
            TextButton(onClick = { showBackupInfo = true }) { Text("Tentang cadangan", color = InkMuted) }
        }
        SimpanPage.PERIOD, SimpanPage.TRASH -> Unit
    }

    // ── Dialog panduan sinkronisasi ──────────────────────────────────────────
    if (showFirestoreHelpInfo) {
        EditorialDialog(onDismissRequest = { showFirestoreHelpInfo = false }) {
            EditorialDialogCard(title = "Panduan sinkronisasi realtime") {
                Text(
                    text = "Sinkronkan catatan transaksi secara otomatis ke akun Google agar perubahan ikut muncul di perangkat yang memakai akun Google yang sama.\n\n" +
                        "Saat sakelar mati, tidak ada data yang diunggah; semuanya tetap di HP ini.\n\n" +
                        "Hubungkan akun Google dulu untuk memakai fitur ini.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted,
                    lineHeight = 20.sp
                )
                EditorialButton(
                    text = "Tutup",
                    onClick = { showFirestoreHelpInfo = false },
                    modifier = Modifier.fillMaxWidth(),
                    trailingArrow = false,
                    expanded = true
                )
            }
        }
    }

    // ── Dialog penjelasan cadangan Drive ─────────────────────────────────────
    if (showBackupInfo) {
        EditorialDialog(onDismissRequest = { showBackupInfo = false }) {
            EditorialDialogCard(title = "Tentang cadangan") {
                Text(
                    text = "Cadangan di perangkat dan Google Drive berisi transaksi termasuk Sampah, kategori, aturan personalisasi, anggaran, dan transaksi rutin. PIN, token, dan izin tetap di HP.\n\n" +
                        "Cadangan perangkat bisa dilindungi password. Password yang terlupa tidak dapat dipulihkan. Tanpa password, siapa pun yang memiliki berkas itu berpotensi membaca data keuangan di dalamnya.\n\n" +
                        "Drive menyimpan lima cadangan biasa terbaru. Cadangan Drive memakai akun Google yang sama saat dipulihkan. Salinan pengaman disimpan hingga kamu menghapusnya. Pencadangan otomatis hanya berlaku untuk Drive.\n\n" +
                        "Memulihkan cadangan akan menggantikan data di HP dengan isi cadangan. Pemulihan Drive membuat salinan pengaman lebih dulu.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted,
                    lineHeight = 20.sp
                )
                EditorialButton(
                    text = "Mengerti",
                    onClick = { showBackupInfo = false },
                    modifier = Modifier.fillMaxWidth(),
                    trailingArrow = false,
                    expanded = true
                )
            }
        }
    }

    // ── Dialog putuskan akun ─────────────────────────────────────────────────
    if (showDisconnectConfirmation) {
        EditorialDialog(onDismissRequest = { showDisconnectConfirmation = false }) {
            EditorialDialogCard(title = "Putuskan akun Google?") {
                Text(
                    text = "Kamu akan keluar dari akun Google yang terhubung, jadi sinkronisasi otomatis berhenti.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted,
                    lineHeight = 20.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    EditorialButton(
                        text = "Batal",
                        onClick = { showDisconnectConfirmation = false },
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        testTag = "cancel_disconnect_button"
                    )
                    EditorialButton(
                        text = "Putuskan",
                        onClick = {
                            showDisconnectConfirmation = false
                            onAutoBackupEnabledChanged(false)
                            GoogleDriveHelper.signOut(context) {
                                com.example.util.FirebaseSyncHelper.signOut()
                                // Sinkronisasi wajib mati saat akun diputus.
                                SyncManager.disableSync(context)
                                firestoreSyncEnabled = false
                                onDriveBackupListChanged(emptyList())
                                Toast.makeText(context, "Akses Google dan sinkronisasi terputus.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        accent = BurntOrange,
                        trailingArrow = false,
                        testTag = "confirm_disconnect_button"
                    )
                }
            }
        }
    }

    // ── Dialog hapus cadangan Drive ──────────────────────────────────────────
    if (driveBackupFileToDelete != null) {
        EditorialDialog(onDismissRequest = { driveBackupFileToDelete = null }) {
            EditorialDialogCard(title = "Hapus cadangan Google Drive") {
                Text(
                    text = "Salinan '${driveBackupFileToDelete?.name}' akan dihapus dari Google Drive. Tindakan ini permanen.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted,
                    lineHeight = 20.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    EditorialButton(
                        text = "Batal",
                        onClick = { driveBackupFileToDelete = null },
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        testTag = "cancel_delete_drive_backup"
                    )
                    EditorialButton(
                        text = "Hapus dari Drive",
                        onClick = {
                            val driveFile = driveBackupFileToDelete
                            driveBackupFileToDelete = null
                            if (driveFile != null) {
                                coroutineScope.launch {
                                    onIsDriveProcessingChanged(true)
                                    when (val delRes = GoogleDriveHelper.deleteBackupFromDrive(context, driveFile)) {
                                        is GoogleDriveHelper.DriveResult.Success -> {
                                            Toast.makeText(context, "Berhasil menghapus berkas di Google Drive.", Toast.LENGTH_SHORT).show()
                                            // Pesan gagal sebelumnya sudah tidak berlaku.
                                            onDriveErrorDetailMessageChange(null)
                                            val syncList = GoogleDriveHelper.listBackupsFromDrive(context)
                                            if (syncList is GoogleDriveHelper.DriveResult.Success) {
                                                onDriveBackupListChanged(syncList.data)
                                            }
                                        }
                                        is GoogleDriveHelper.DriveResult.Error -> {
                                            onDriveErrorDetailMessageChange(delRes.message)
                                        }
                                    }
                                    onIsDriveProcessingChanged(false)
                                }
                            }
                        },
                        modifier = Modifier.weight(1.2f),
                        accent = BurntOrange,
                        trailingArrow = false,
                        testTag = "confirm_delete_drive_backup"
                    )
                }
            }
        }
    }

    // ── Dialog peringatan menyalakan sinkronisasi Firestore ──────────────────
    if (showSyncWarning) {
        EditorialDialog(onDismissRequest = { showSyncWarning = false }) {
            EditorialDialogCard(title = "Nyalakan sinkronisasi?") {
                Text(
                    text = "Catbit menyinkronkan transaksi, transaksi berulang, kategori, anggaran per kategori, dan batas anggaran bulanan antarperangkat dengan akun Google yang sama. PIN tersimpan di HP ini.\n\n" +
                        "Aplikasi menyimpan data sinkronisasi tanpa enkripsi sisi klien. Admin proyek yang diberi akses dapat membaca data.\n\n" +
                        "Sakelar ini menghentikan sinkronisasi saat dimatikan. Gunakan Hapus data sinkronisasi untuk menghapus salinan di server.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted,
                    lineHeight = 20.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    EditorialButton(
                        text = "Batal",
                        onClick = { showSyncWarning = false },
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        testTag = "cancel_enable_sync"
                    )
                    EditorialButton(
                        text = "Paham, konfirmasi",
                        onClick = {
                            showSyncWarning = false
                            firestoreSyncEnabled = true
                            initialSyncSucceeded = null
                            isStartingSync = true
                            coroutineScope.launch {
                                try {
                                    SyncManager.enableSync(context)
                                    val result = com.example.util.FirebaseSyncHelper.syncFinancialRecordsWithFirestore(context)
                                    initialSyncSucceeded = result.isSuccess
                                    Toast.makeText(
                                        context,
                                        result.getOrElse { "Sinkronisasi awal gagal: ${it.localizedMessage}" },
                                        Toast.LENGTH_LONG
                                    ).show()
                                } catch (error: IllegalStateException) {
                                    firestoreSyncEnabled = false
                                    SyncManager.disableSync(context)
                                    Toast.makeText(context, error.localizedMessage, Toast.LENGTH_LONG).show()
                                } finally {
                                    isStartingSync = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1.2f),
                        trailingArrow = false,
                        testTag = "confirm_enable_sync"
                    )
                }
            }
        }
    }

    // ── Dialog konfirmasi hapus data sinkronisasi ───────────────────────────────────
    if (showDeleteCloudConfirm) {
        EditorialDialog(onDismissRequest = { if (!isDeletingCloud) showDeleteCloudConfirm = false }, dismissible = !isDeletingCloud) {
            EditorialDialogCard(title = "Hapus data sinkronisasi?") {
                Text(
                    text = "Data transaksi, transaksi berulang, kategori, anggaran per kategori, dan batas anggaran bulanan di server akan dihapus. Sinkronisasi akan dimatikan.\n\n" +
                        "Data di HP ini dan cadangan di Google Drive tetap ada. Menyalakan lagi sinkronisasi akan mengunggah data yang masih ada di HP.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted,
                    lineHeight = 20.sp
                )
                if (isDeletingCloud) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = BurntOrange
                        )
                        Text(
                            text = "Menghapus data sinkronisasi",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    EditorialButton(
                        text = "Batal",
                        onClick = { showDeleteCloudConfirm = false },
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        enabled = !isDeletingCloud,
                        testTag = "cancel_delete_cloud_data"
                    )
                    EditorialButton(
                        text = "Paham, konfirmasi",
                        onClick = {
                            coroutineScope.launch {
                                isDeletingCloud = true
                                val report = SyncManager.deleteAllCloudData(context)
                                isDeletingCloud = false
                                showDeleteCloudConfirm = false
                                firestoreSyncEnabled = false
                                Toast.makeText(
                                    context,
                                    if (report.errors.isEmpty()) {
                                        "Data sinkronisasi dihapus. Data di HP tidak disentuh."
                                    } else {
                                        "Sebagian data sinkronisasi gagal dihapus: ${report.errors.joinToString("; ")}"
                                    },
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        modifier = Modifier.weight(1.2f),
                        accent = BurntOrange,
                        trailingArrow = false,
                        enabled = !isDeletingCloud,
                        testTag = "confirm_delete_cloud_data"
                    )
                }
            }
        }
    }

    if (showLocalBackupOptions) {
        EditorialDialog(onDismissRequest = {
            if (!localBusy) {
                showLocalBackupOptions = false
                localPassword = ""
                localPasswordConfirm = ""
            }
        }) {
            EditorialDialogCard(title = "Cadangkan ke perangkat") {
                SimpanToggleRow(
                    title = "Lindungi cadangan dengan password",
                    subtitle = if (protectLocalBackup) "Aktif" else "Nonaktif",
                    checked = protectLocalBackup,
                    onCheckedChange = { protectLocalBackup = it },
                    modifier = Modifier.testTag("local_backup_password_toggle")
                )
                if (protectLocalBackup) {
                    Text(
                        "Password yang terlupa tidak dapat dipulihkan. Catbit tidak menyimpan password ini.",
                        style = Typography.bodyMedium,
                        color = InkMuted
                    )
                    LocalPasswordField(
                        value = localPassword,
                        onValueChange = { localPassword = it },
                        placeholder = "Password",
                        visible = localPasswordVisible,
                        onToggleVisibility = { localPasswordVisible = !localPasswordVisible },
                        testTag = "local_backup_password"
                    )
                    LocalPasswordField(
                        value = localPasswordConfirm,
                        onValueChange = { localPasswordConfirm = it },
                        placeholder = "Konfirmasi password",
                        visible = localPasswordVisible,
                        onToggleVisibility = { localPasswordVisible = !localPasswordVisible },
                        testTag = "local_backup_password_confirm"
                    )
                } else {
                    Text(
                        "Siapa pun yang memiliki berkas ini berpotensi membaca data keuangan di dalamnya.",
                        style = Typography.bodyMedium,
                        color = InkMuted
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    EditorialButton(
                        text = "Batal",
                        onClick = {
                            showLocalBackupOptions = false
                            localPassword = ""
                            localPasswordConfirm = ""
                        },
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        testTag = "cancel_local_backup_options"
                    )
                    EditorialButton(
                        text = "Lanjutkan",
                        onClick = {
                            if (protectLocalBackup) {
                                when {
                                    localPassword.length < LocalBackupCrypto.MIN_PASSWORD_LENGTH ->
                                        Toast.makeText(context, "Password minimal ${LocalBackupCrypto.MIN_PASSWORD_LENGTH} karakter.", Toast.LENGTH_LONG).show()
                                    localPassword != localPasswordConfirm ->
                                        Toast.makeText(context, "Konfirmasi password tidak cocok.", Toast.LENGTH_LONG).show()
                                    else -> {
                                        pendingBackupPassword = localPassword
                                        pendingUnencryptedBackup = false
                                        showLocalBackupOptions = false
                                        localBackupCreator.launch(LocalBackup.newFileName())
                                    }
                                }
                            } else {
                                showLocalBackupOptions = false
                                confirmUnencryptedBackup = true
                            }
                        },
                        modifier = Modifier.weight(1.2f),
                        trailingArrow = false,
                        testTag = "continue_local_backup"
                    )
                }
            }
        }
    }

    if (confirmUnencryptedBackup) {
        EditorialDialog(onDismissRequest = { confirmUnencryptedBackup = false }) {
            EditorialDialogCard(title = "Cadangkan tanpa password?") {
                Text(
                    "Siapa pun yang memiliki berkas ini berpotensi membaca data keuangan di dalamnya. Lanjutkan hanya jika lokasi penyimpanan aman.",
                    style = Typography.bodyMedium,
                    color = InkMuted
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    EditorialButton(
                        text = "Batal",
                        onClick = { confirmUnencryptedBackup = false },
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        testTag = "cancel_unencrypted_local_backup"
                    )
                    EditorialButton(
                        text = "Cadangkan tanpa password",
                        onClick = {
                            confirmUnencryptedBackup = false
                            pendingBackupPassword = null
                            pendingUnencryptedBackup = true
                            localBackupCreator.launch(LocalBackup.newFileName())
                        },
                        modifier = Modifier.weight(1.2f),
                        trailingArrow = false,
                        testTag = "confirm_unencrypted_local_backup"
                    )
                }
            }
        }
    }

    if (localRestoreKind == LocalBackup.Kind.ENCRYPTED && localRestoreStaged != null && !confirmLocalRestore) {
        EditorialDialog(
            onDismissRequest = {
                if (!isRestoring) {
                    localRestoreStaged?.delete()
                    localRestoreStaged = null
                    localRestoreKind = null
                    restorePassword = ""
                    restorePasswordError = null
                }
            },
            dismissible = !isRestoring
        ) {
            EditorialDialogCard(title = "Masukkan password cadangan") {
                Text(
                    "Berkas ini dilindungi password. Password yang terlupa tidak dapat dipulihkan.",
                    style = Typography.bodyMedium,
                    color = InkMuted
                )
                LocalPasswordField(
                    value = restorePassword,
                    onValueChange = {
                        restorePassword = it
                        restorePasswordError = null
                    },
                    placeholder = "Password cadangan",
                    visible = restorePasswordVisible,
                    onToggleVisibility = { restorePasswordVisible = !restorePasswordVisible },
                    testTag = "local_restore_password"
                )
                restorePasswordError?.let {
                    Text(it, style = Typography.bodySmall, color = BurntOrange)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    EditorialButton(
                        text = "Batal",
                        onClick = {
                            localRestoreStaged?.delete()
                            localRestoreStaged = null
                            localRestoreKind = null
                            restorePassword = ""
                            restorePasswordError = null
                        },
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        enabled = !isRestoring,
                        testTag = "cancel_local_restore_password"
                    )
                    EditorialButton(
                        text = "Lanjutkan",
                        onClick = {
                            if (restorePassword.isEmpty()) {
                                restorePasswordError = "Masukkan password cadangan."
                            } else {
                                confirmLocalRestore = true
                            }
                        },
                        modifier = Modifier.weight(1.2f),
                        trailingArrow = false,
                        enabled = !isRestoring,
                        testTag = "continue_local_restore_password"
                    )
                }
            }
        }
    }

    if (confirmLocalRestore && localRestoreStaged != null) {
        EditorialDialog(
            onDismissRequest = {
                if (!isRestoring) {
                    confirmLocalRestore = false
                    localRestoreStaged?.delete()
                    localRestoreStaged = null
                    localRestoreKind = null
                    restorePassword = ""
                }
            },
            dismissible = !isRestoring
        ) {
            EditorialDialogCard(title = "Pulihkan cadangan lokal?") {
                Text(
                    PURGE_WARNING + "Buku di HP ini akan digantikan isi cadangan. " +
                        "Simpan salinan data saat ini sebelum melanjutkan. PIN tidak ikut dipulihkan.",
                    style = Typography.bodyMedium,
                    color = InkMuted
                )
                if (isRestoring) Text("Memulihkan, jangan tutup aplikasi.")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    EditorialButton(
                        text = "Batal",
                        onClick = {
                            confirmLocalRestore = false
                            localRestoreStaged?.delete()
                            localRestoreStaged = null
                            localRestoreKind = null
                            restorePassword = ""
                        },
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        enabled = !isRestoring,
                        testTag = "cancel_restore_local_backup"
                    )
                    EditorialButton(
                        text = "Pulihkan",
                        onClick = {
                            val staged = localRestoreStaged ?: return@EditorialButton
                            val password = restorePassword.takeIf { localRestoreKind == LocalBackup.Kind.ENCRYPTED }
                            isRestoring = true
                            coroutineScope.launch {
                                try {
                                    val result = LocalBackup.restore(
                                        context,
                                        staged,
                                        password?.toCharArray()
                                    )
                                    if (result.success) {
                                        BackupHelper.restartApplication(context)
                                    } else {
                                        Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                                        if (localRestoreKind == LocalBackup.Kind.ENCRYPTED &&
                                            result.message.contains("Password", ignoreCase = true)
                                        ) {
                                            restorePasswordError = result.message
                                            confirmLocalRestore = false
                                        }
                                    }
                                } finally {
                                    isRestoring = false
                                    if (localRestoreKind != LocalBackup.Kind.ENCRYPTED || restorePasswordError == null) {
                                        staged.delete()
                                        localRestoreStaged = null
                                        localRestoreKind = null
                                        confirmLocalRestore = false
                                        restorePassword = ""
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1.2f),
                        trailingArrow = false,
                        enabled = !isRestoring,
                        testTag = "confirm_restore_local_backup"
                    )
                }
            }
        }
    }

    // ── Dialog konfirmasi pemulihan dari Drive ───────────────────────────────
    // Unduh arsip, pastikan cadangan pengaman berhasil, lalu validasi.
    // & tukar database + kunci + pengaturan -> aplikasi mulai ulang sendiri.
    val restoreCandidate = selectedDriveBackupToRestore
    if (restoreCandidate != null) {

        EditorialDialog(onDismissRequest = { if (!isRestoring) onSelectedDriveBackupToRestoreChange(null) }, dismissible = !isRestoring) {
            EditorialDialogCard(title = "Ganti buku di HP?") {
                Text(
                    text = restoreCandidate.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = Ink
                )
                Text(
                    text = FormatUtils.formatDriveTimestamp(restoreCandidate.createdTime) +
                        " · " + FormatUtils.formatFileSize(restoreCandidate.sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
                Text(
                    text = "Isi buku di HP ini akan diganti. Catbit akan memeriksa cadangan dan menyimpan salinan pengaman di Drive terlebih dahulu. PIN dan izin tetap di HP. Matikan sinkronisasi sebelum melanjutkan. Aplikasi akan dimulai ulang.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted,
                    lineHeight = 20.sp
                )
                if (isRestoring) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Ink
                        )
                        Text(
                            text = "Memulihkan, jangan tutup aplikasi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    EditorialButton(
                        text = "Batal",
                        onClick = { onSelectedDriveBackupToRestoreChange(null) },
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        enabled = !isRestoring,
                        testTag = "cancel_restore_drive_backup"
                    )
                    EditorialButton(
                        text = "Buat salinan dan pulihkan",
                        onClick = {
                            coroutineScope.launch {
                                isRestoring = true
                                try {
                                    val result = GoogleDriveHelper.restore(context, restoreCandidate)
                                    if (result.success) BackupHelper.restartApplication(context)
                                    if (!result.success) {
                                        Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                                        onDriveErrorDetailMessageChange(result.message)
                                    }
                                } finally {
                                    isRestoring = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1.2f),
                        trailingArrow = false,
                        enabled = !isRestoring && !firestoreSyncEnabled,
                        testTag = "confirm_restore_drive_backup"
                    )
                }
            }
        }
    }
}

@Composable
private fun DriveBackupRow(
    driveFile: GoogleDriveHelper.DriveBackupFile,
    enabled: Boolean,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    var showActions by remember(driveFile.id) { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SimpanIcon(Icons.Default.Description)
        Column(Modifier.weight(1f)) {
            Text(
                text = FormatUtils.formatDriveTimestamp(driveFile.createdTime),
                style = Typography.titleMedium,
                color = Ink
            )
            Text(
                text = (if ("_safety_" in driveFile.name) "Pengaman · " else "") + FormatUtils.formatFileSize(driveFile.sizeBytes),
                style = Typography.bodySmall,
                color = InkMuted
            )
        }
        TextButton(
            onClick = onRestore,
            enabled = enabled,
            modifier = Modifier.testTag("restore_drive_backup_${driveFile.id}"),
            colors = ButtonDefaults.textButtonColors(contentColor = BurntOrange, disabledContentColor = InkMuted)
        ) { Text("Pulihkan", style = Typography.labelMedium) }
        Box {
            IconButton(onClick = { showActions = true }, enabled = enabled) {
                Icon(Icons.Default.MoreHoriz, contentDescription = "Kelola cadangan ${driveFile.name}", tint = InkMuted)
            }
            DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                DropdownMenuItem(
                    text = { Text("Hapus cadangan", color = BurntOrange) },
                    onClick = {
                        showActions = false
                        onDelete()
                    }
                )
            }
        }
    }
}

internal const val PURGE_WARNING =
    "Saat sinkronisasi, transaksi yang sudah dihapus permanen di perangkat lain akan dihapus lagi dari buku yang dipulihkan. "

@Composable
private fun LocalPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    visible: Boolean,
    onToggleVisibility: () -> Unit,
    testTag: String
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(InputFill)
            .border(1.dp, Hairline, shape)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink),
            cursorBrush = SolidColor(BurntOrange),
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.weight(1f).testTag(testTag),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(placeholder, color = InkMuted, style = Typography.bodyMedium)
                    inner()
                }
            }
        )
        IconButton(onClick = onToggleVisibility, modifier = Modifier.testTag("${testTag}_visibility")) {
            Icon(
                imageVector = if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                contentDescription = if (visible) "Sembunyikan password" else "Tampilkan password",
                tint = InkMuted
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackupTime(frequency: String, hour: Int, minute: Int, day: Int,
    close: () -> Unit, save: (String, Int, Int, Int) -> Unit) {
    val clock = rememberTimePickerState(hour, minute, is24Hour = true)
    var weekly by remember { mutableStateOf(frequency == "weekly") }
    var selected by remember { mutableIntStateOf(day) }
    var expanded by remember { mutableStateOf(false) }
    val days = listOf("Minggu","Senin","Selasa","Rabu","Kamis","Jumat","Sabtu")
    EditorialDialog(close) {
        EditorialDialogCard("Jadwal cadangan") {
            Row {
                FilterChip(!weekly, { weekly = false }, { Text("Harian") })
                Spacer(Modifier.width(8.dp))
                FilterChip(weekly, { weekly = true }, { Text("Mingguan") })
            }
            if (weekly) Box {
                TextButton({ expanded = true }) { Text(days[selected - 1] + " ▾") }
                DropdownMenu(expanded, { expanded = false }) {
                    days.forEachIndexed { i, name ->
                        DropdownMenuItem({ Text(name) }, { selected = i + 1; expanded = false })
                    }
                }
            }
            TimeInput(clock)
            Text("Waktu bisa bergeser mengikuti koneksi dan pengaturan daya HP.", color = InkMuted)
            EditorialButton("Simpan jadwal", {
                save(if (weekly) "weekly" else "daily", clock.hour, clock.minute, selected)
            }, Modifier.fillMaxWidth())
        }
    }
}
