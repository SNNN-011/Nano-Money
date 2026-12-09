package com.example.ui.export

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import kotlinx.coroutines.launch
import java.io.File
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
    connectedGoogleAccount: GoogleSignInAccount?,
    onConnectedGoogleAccountChanged: (GoogleSignInAccount?) -> Unit,
    isDriveProcessing: Boolean,
    onIsDriveProcessingChanged: (Boolean) -> Unit,
    driveBackupList: List<GoogleDriveHelper.DriveBackupFile>,
    onDriveBackupListChanged: (List<GoogleDriveHelper.DriveBackupFile>) -> Unit,
    selectedDriveBackupToRestore: GoogleDriveHelper.DriveBackupFile?,
    onSelectedDriveBackupToRestoreChange: (GoogleDriveHelper.DriveBackupFile?) -> Unit,
    driveErrorDetailMessage: String?,
    onDriveErrorDetailMessageChange: (String?) -> Unit,
    onConnectGoogleDrive: () -> Unit,
    onReloadDriveBackups: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var showDisconnectConfirmation by remember { mutableStateOf(false) }
    var driveBackupFileToDelete by remember { mutableStateOf<GoogleDriveHelper.DriveBackupFile?>(null) }
    var isRestoring by remember { mutableStateOf(false) }
    var firestoreSyncEnabled by remember { mutableStateOf(SyncCursors.isSyncEnabled(context)) }
    var showSyncWarning by remember { mutableStateOf(false) }
    var showDeleteCloudConfirm by remember { mutableStateOf(false) }
    var isDeletingCloud by remember { mutableStateOf(false) }
    var showFirestoreHelpInfo by remember { mutableStateOf(false) }
    var showBackupInfo by remember { mutableStateOf(false) }

    var isStartingSync by remember { mutableStateOf(false) }
    var initialSyncSucceeded by remember(connectedGoogleAccount) { mutableStateOf<Boolean?>(null) }

    val hasGoogleAccount = connectedGoogleAccount != null
    val workManager = remember(context, hasGoogleAccount) {
        if (hasGoogleAccount) WorkManager.getInstance(context) else null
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
        connectedGoogleAccount == null -> "Akun belum terhubung"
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
            SimpanHeading("Cadangan & pemulihan")
            SimpanPanel {
                SimpanRow(
                    title = "Sinkronisasi cloud",
                    icon = Icons.Default.CloudQueue,
                    onClick = { onPageChanged(SimpanPage.CLOUD) },
                    modifier = Modifier.testTag("cloud_detail_row"),
                    supportingContent = { SimpanStatus(syncStatus, active = syncStatus == "Aktif") }
                )
                HorizontalDivider(color = Hairline, modifier = Modifier.padding(start = 56.dp, end = 12.dp))
                SimpanRow(
                    title = "Cadangan Google Drive",
                    subtitle = when {
                        connectedGoogleAccount == null -> "Akun belum terhubung"
                        driveErrorDetailMessage != null -> "Cadangan perlu diperiksa"
                        isDriveProcessing -> "Memproses cadangan…"
                        latestBackup == null -> "Belum ada cadangan"
                        else -> "${driveBackupList.size} cadangan · Terbaru " +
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
            if (connectedGoogleAccount == null) {
                SimpanPanel(tinted = true) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Hubungkan akun Google untuk menyinkronkan data antarperangkat.",
                            color = Ink, style = Typography.bodyMedium)
                        SimpanAction(
                            text = "Hubungkan akun Google",
                            onClick = onConnectGoogleDrive,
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
                                connectedGoogleAccount.email?.let {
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
                            enabled = !isStartingSync && !isDeletingCloud,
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
                            enabled = !isStartingSync && !isSyncingByFirebase && !isDeletingCloud && firestoreSyncEnabled,
                            modifier = Modifier.testTag("sync_firestore_button")
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SimpanHeading("Kelola akun & data")
                    SimpanPanel {
                        TextButton(
                            onClick = { showDisconnectConfirmation = true },
                            enabled = !isDriveProcessing && !isStartingSync && !isDeletingCloud,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text("Putuskan akun Google", style = Typography.titleMedium, color = Ink) }
                        HorizontalDivider(color = Hairline)
                        TextButton(
                            onClick = { showDeleteCloudConfirm = true },
                            enabled = !isStartingSync && !isDeletingCloud,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("delete_cloud_data_button")
                        ) { Text("Hapus data cloud", style = Typography.titleMedium, color = BurntOrange) }
                    }
                }
            }
            TextButton(onClick = { showFirestoreHelpInfo = true }) {
                Text("Panduan sinkronisasi", color = InkMuted)
            }
        }
        SimpanPage.DRIVE -> {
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

            SimpanPanel(tinted = true) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SimpanIcon(Icons.Default.Backup)
                        Column(Modifier.weight(1f)) {
                            Text("Cadangan terakhir", style = Typography.bodySmall, color = InkMuted)
                            SimpanHeading(
                                when {
                                    latestBackup != null -> FormatUtils.formatDriveTimestamp(latestBackup.createdTime)
                                    isDriveProcessing -> "Sedang memuat…"
                                    driveErrorDetailMessage != null -> "Cadangan belum dimuat"
                                    else -> "Belum ada cadangan"
                                },
                                size = 19
                            )
                        }
                    }
                    if (connectedGoogleAccount == null) {
                        SimpanAction("Hubungkan akun Google", onConnectGoogleDrive)
                    } else {
                        SimpanAction(
                            text = if (isDriveProcessing) "Memproses cadangan…" else "Cadangkan sekarang",
                            icon = Icons.Default.CloudUpload,
                            enabled = !isDriveProcessing,
                            modifier = Modifier.testTag("backup_to_drive_now_button"),
                            onClick = {
                                onIsDriveProcessingChanged(true)
                                coroutineScope.launch {
                                    try {
                                        when (val backup = BackupHelper.performBackup(context)) {
                                            is BackupHelper.BackupResult.Success -> {
                                                try {
                                                    when (val upload = GoogleDriveHelper.uploadBackupToDrive(context, backup.file)) {
                                                        is GoogleDriveHelper.DriveResult.Success -> {
                                                            Toast.makeText(
                                                                context,
                                                                "Cadangan berhasil diunggah ke Google Drive",
                                                                Toast.LENGTH_LONG
                                                            ).show()
                                                            onDriveErrorDetailMessageChange(null)
                                                            when (val refreshed = GoogleDriveHelper.listBackupsFromDrive(context)) {
                                                                is GoogleDriveHelper.DriveResult.Success ->
                                                                    onDriveBackupListChanged(refreshed.data)
                                                                is GoogleDriveHelper.DriveResult.Error ->
                                                                    onDriveErrorDetailMessageChange(refreshed.message)
                                                            }
                                                        }
                                                        is GoogleDriveHelper.DriveResult.Error ->
                                                            onDriveErrorDetailMessageChange(upload.message)
                                                    }
                                                } finally {
                                                    if (backup.file.exists()) backup.file.delete()
                                                }
                                            }
                                            is BackupHelper.BackupResult.Error ->
                                                onDriveErrorDetailMessageChange("Gagal membuat cadangan: ${backup.message}")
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

            if (connectedGoogleAccount != null) {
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
            TextButton(onClick = { showBackupInfo = true }) { Text("Tentang cadangan Drive", color = InkMuted) }
        }
        SimpanPage.PERIOD, SimpanPage.TRASH -> Unit
    }

    // ── Dialog panduan sinkronisasi ──────────────────────────────────────────
    if (showFirestoreHelpInfo) {
        EditorialDialog(onDismissRequest = { showFirestoreHelpInfo = false }) {
            EditorialDialogCard(title = "Panduan sinkronisasi realtime") {
                Text(
                    text = "Sinkronkan catatan transaksi secara otomatis ke cloud, lalu data tersinkron antar perangkat yang memakai akun Google yang sama.\n\n" +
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
            EditorialDialogCard(title = "Tentang cadangan Google Drive") {
                Text(
                    text = "Cadangan berisi seluruh data aplikasi (transaksi, kategori, anggaran, dan pengaturan) dan disimpan di Google Drive akun yang terhubung.\n\n" +
                        "Pencadangan otomatis mengunggah cadangan secara berkala selama akun terhubung.\n\n" +
                        "Memulihkan cadangan akan menggantikan data di HP dengan isi cadangan. Sebelum menimpa, aplikasi membuat cadangan pengaman ke Drive.",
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
                            GoogleDriveHelper.signOut(context) {
                                com.example.util.FirebaseSyncHelper.signOut()
                                // Sinkronisasi wajib mati saat akun diputus.
                                SyncManager.disableSync(context)
                                firestoreSyncEnabled = false
                                onConnectedGoogleAccountChanged(null)
                                onDriveBackupListChanged(emptyList())
                                Toast.makeText(context, "Akses Google dan sinkronisasi cloud terputus.", Toast.LENGTH_SHORT).show()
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
                        text = "Hapus dari cloud",
                        onClick = {
                            val driveFile = driveBackupFileToDelete
                            driveBackupFileToDelete = null
                            if (driveFile != null) {
                                coroutineScope.launch {
                                    onIsDriveProcessingChanged(true)
                                    when (val delRes = GoogleDriveHelper.deleteBackupFromDrive(context, driveFile.id)) {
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
            EditorialDialogCard(title = "Nyalakan sinkronisasi cloud?") {
                Text(
                    text = "Seluruh data aplikasi (transaksi, transaksi berulang, kategori, anggaran, dan pengaturan) akan diunggah ke cloud, lalu disinkronkan otomatis antar perangkat yang memakai akun Google yang sama.\n\n" +
                        "Data yang masuk ke cloud tidak terenkripsi oleh aplikasi ini. Jangan nyalakan kalau kamu tidak nyaman dengan hal itu.\n\n" +
                        "Data di HP tetap utuh. Mematikan kembali sinkronisasi tidak menghapus data apa pun.",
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

    // ── Dialog konfirmasi hapus data cloud ───────────────────────────────────
    if (showDeleteCloudConfirm) {
        EditorialDialog(onDismissRequest = { if (!isDeletingCloud) showDeleteCloudConfirm = false }) {
            EditorialDialogCard(title = "Hapus data cloud?") {
                Text(
                    text = "Seluruh data aplikasi yang tersimpan di cloud akan dihapus permanen.\n\n" +
                        "Data di HP ini tidak dihapus dan tetap bisa dipakai. Sinkronisasi akan dimatikan otomatis setelah selesai. " +
                        "Kalau dinyalakan lagi nanti, seluruh data aplikasi akan diunggah ulang dari awal.",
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
                            text = "Menghapus data cloud",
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
                                        "Data cloud dihapus. Data di HP tidak disentuh."
                                    } else {
                                        "Sebagian data cloud gagal dihapus: ${report.errors.joinToString("; ")}"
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

    // ── Dialog konfirmasi pemulihan dari Drive ───────────────────────────────
    // Alur: unduh ZIP -> (best effort) cadangkan pengaman ke Drive -> validasi
    // & tukar database + kunci + pengaturan -> aplikasi mulai ulang sendiri.
    val restoreCandidate = selectedDriveBackupToRestore
    if (restoreCandidate != null) {
        EditorialDialog(onDismissRequest = { if (!isRestoring) onSelectedDriveBackupToRestoreChange(null) }) {
            EditorialDialogCard(title = "Pulihkan cadangan ini?") {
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
                    text = "Seluruh data dan pengaturan di HP ini akan digantikan isi cadangan. " +
                        "Sebelum menimpa, aplikasi otomatis membuat cadangan pengaman ke Google Drive " +
                        "(bila akun terhubung). Kunci database ikut dipulihkan sehingga cadangan dari " +
                        "perangkat lain tetap bisa dibuka. PIN perangkat tidak ikut dipulihkan. " +
                        "Aplikasi akan dimulai ulang setelah selesai.",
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
                        text = "Pulihkan sekarang",
                        onClick = {
                            coroutineScope.launch {
                                isRestoring = true
                                val downloadTarget = File(context.cacheDir, "restore_download.zip")
                                when (val download = GoogleDriveHelper.downloadBackupFromDrive(context, restoreCandidate.id, downloadTarget)) {
                                    is GoogleDriveHelper.DriveResult.Error -> {
                                        isRestoring = false
                                        Toast.makeText(context, download.message, Toast.LENGTH_LONG).show()
                                        onDriveErrorDetailMessageChange(download.message)
                                    }
                                    is GoogleDriveHelper.DriveResult.Success -> {
                                        // Cadangan pengaman sebelum menimpa data saat ini.
                                        if (connectedGoogleAccount != null) {
                                            try {
                                                when (val safety = BackupHelper.performBackup(context)) {
                                                    is BackupHelper.BackupResult.Success -> {
                                                        try {
                                                            GoogleDriveHelper.uploadBackupToDrive(context, safety.file)
                                                        } finally {
                                                            if (safety.file.exists()) safety.file.delete()
                                                        }
                                                    }
                                                    is BackupHelper.BackupResult.Error -> Unit
                                                }
                                            } catch (e: Exception) {
                                                com.example.util.SecureLog.e("DatabaseBackupSection", "Cadangan pengaman gagal dibuat", e)
                                            }
                                        }
                                        val outcome = BackupHelper.restoreBackup(context, downloadTarget)
                                        if (!outcome.success) {
                                            isRestoring = false
                                            Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                                            onDriveErrorDetailMessageChange(outcome.message)
                                        }
                                        // Sukses: aplikasi dimulai ulang oleh restoreBackup.
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1.2f),
                        trailingArrow = false,
                        enabled = !isRestoring,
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
                text = FormatUtils.formatFileSize(driveFile.sizeBytes),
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
