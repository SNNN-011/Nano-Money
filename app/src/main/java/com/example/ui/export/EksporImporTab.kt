package com.example.ui.export

import android.app.Activity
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.ui.components.*
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import com.example.ui.theme.*
import com.example.data.sync.SyncCursors
import com.example.util.AppAccountDeletion
import com.example.util.FirebaseSyncHelper
import com.example.util.AutoBackupConsent
import com.example.util.GoogleDriveHelper
import com.example.util.ReleasePrivacy
import com.example.util.SecureLog
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import java.time.YearMonth

private enum class SettingsGroup(val label: String) {
    ACCOUNT("Akun"), BOOK("Pencatatan"),
    PRIVACY("Privasi dan keamanan"), HELP("Bantuan dan aplikasi")
}
/** Layar utama dan detail tab Simpan berbagi state koneksi dan cadangan. */
@Composable
internal fun EksporImporTabContent(
    page: SimpanPage,
    onPageChanged: (SimpanPage) -> Unit,
    availableMonths: List<YearMonth>,
    onImportCsvFile: () -> Unit,
    onExportCsvFile: (List<YearMonth>) -> Unit,
    onExportPdfFile: (List<YearMonth>) -> Unit,
    deletedRecords: List<FinancialRecord> = emptyList(),
    deletedCount: Int = deletedRecords.size,
    onRestoreRecord: (FinancialRecord) -> Unit = {},
    onRestoreAllRecords: () -> Unit = {},
    onEmptyTrash: () -> Unit = {},
    modifier: Modifier = Modifier,
    close: () -> Unit = {},
    onManageCategories: () -> Unit = {},
    onPrivacyChat: () -> Unit = {},
    chatModel: (@Composable () -> com.example.ui.chat.ChatViewModel)? = null,
    onClearBook: () -> Unit = {},
    onSeed: () -> Unit = {},
    emptyBook: Boolean? = false,
    onRoutines: () -> Unit = {},
    childVisible: Boolean = false,
    accountTab: Boolean = false,
    openSettings: () -> Unit = {},
    onReplayOnboarding: (() -> Unit)? = null
) {
    var group by rememberSaveable { mutableStateOf<SettingsGroup?>(null) }
    fun dismiss() { group = null }
    var chatUpdate by remember { mutableStateOf(false) }
    var confirmSeed by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var selectedMonths by rememberSaveable(availableMonths, stateSaver = ReportMonthsSaver) {
        mutableStateOf(availableMonths.toSet())
    }

    val securityPrefs = remember { com.example.util.SecurePrefsHelper.getEncryptedPrefs(context, "app_security_prefs") }

    // Backup & Cloud sync states
    var isAutoBackupEnabled by remember { mutableStateOf(AutoBackupConsent.owner(context, securityPrefs) != null) }
    var autoBackupInterval by remember { mutableStateOf(securityPrefs.getString("auto_backup_interval", "daily") ?: "daily") }
    var autoBackupHour by remember { mutableStateOf(securityPrefs.getInt("auto_backup_hour", 2)) }
    var autoBackupMinute by remember { mutableStateOf(securityPrefs.getInt("auto_backup_minute", 0)) }
    var autoBackupDayOfWeek by remember { mutableStateOf(securityPrefs.getInt("auto_backup_day_of_week", java.util.Calendar.SUNDAY)) }

    val auth = remember(context) { FirebaseSyncHelper.authIfConfigured(context) }
    var firebaseUser by remember { mutableStateOf(auth?.currentUser) }
    var connectedDriveAccount by remember { mutableStateOf(GoogleDriveHelper.getConnectedDriveAccount(context)) }
    DisposableEffect(auth, context) {
        val listener = FirebaseAuth.AuthStateListener {
            if (firebaseUser?.uid != null && firebaseUser?.uid != it.currentUser?.uid) {
                GoogleDriveHelper.invalidate(context)
                AutoBackupConsent.set(securityPrefs, null)
            }
            firebaseUser = it.currentUser
            connectedDriveAccount = GoogleDriveHelper.getConnectedDriveAccount(context)
            isAutoBackupEnabled = AutoBackupConsent.active(securityPrefs, connectedDriveAccount?.id) != null
        }
        auth?.addAuthStateListener(listener)
        onDispose { auth?.removeAuthStateListener(listener) }
    }
    var showDeleteAccount by rememberSaveable { mutableStateOf(false) }
    var deleteAccountUid by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingAccount by remember { mutableStateOf(false) }
    var accountDeletionError by rememberSaveable { mutableStateOf<String?>(null) }
    var isDriveProcessing by remember { mutableStateOf(false) }
    var driveReloadRequest by remember { mutableIntStateOf(0) }
    var driveBackupList by remember(connectedDriveAccount?.id) { mutableStateOf<List<GoogleDriveHelper.DriveBackupFile>>(emptyList()) }
    var selectedDriveBackupToRestore by remember(connectedDriveAccount?.id) { mutableStateOf<GoogleDriveHelper.DriveBackupFile?>(null) }
    var driveErrorDetailMessage by remember { mutableStateOf<String?>(null) }

    // State PIN
    var showPinDialog by remember { mutableStateOf(false) }
    // Penjelasan PIN pindah ke ikon (i): halaman tidak lagi penuh teks.
    var showSecurityInfo by remember { mutableStateOf(false) }
    var showLicenses by rememberSaveable { mutableStateOf(false) }
    // H4a: mematikan PIN wajib verifikasi PIN lama dulu
    var showDisablePinDialog by remember { mutableStateOf(false) }
    var pinEnabled by remember { mutableStateOf(com.example.util.PinUtils.isPinEnabled(context)) }

    val googleSignInLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        try {
            val account = GoogleSignIn.getSignedInAccountFromIntent(result.data).getResult(ApiException::class.java)
            coroutineScope.launch {
                val signIn = FirebaseSyncHelper.signInWithGoogleInFirebase(context, account)
                if (signIn.isSuccess) {
                    Toast.makeText(context, "Berhasil masuk dengan Google.", Toast.LENGTH_SHORT).show()
                    if (SyncCursors.isSyncEnabled(context)) {
                        FirebaseSyncHelper.syncFinancialRecordsWithFirestore(context)
                    }
                } else {
                    Toast.makeText(context, "Gagal masuk. Coba lagi.", Toast.LENGTH_LONG).show()
                }
            }
        } catch (e: ApiException) {
            SecureLog.w("Simpan", "Google Sign-In gagal (${e.statusCode})")
            Toast.makeText(context, "Gagal masuk. Coba lagi.", Toast.LENGTH_LONG).show()
        }
    }
    val signInWithGoogle = {
        googleSignInLauncher.launch(GoogleDriveHelper.getGoogleSignInClient(context).signInIntent)
    }

    val driveAuthorization = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val account = GoogleDriveHelper.getConnectedDriveAccount(context)
        if (account != null) {
            connectedDriveAccount = account
            driveReloadRequest++
        } else {
            Toast.makeText(context, "Gunakan akun Google yang sama untuk menghubungkan Drive.", Toast.LENGTH_LONG).show()
        }
    }
    val authorizeDrive = {
        val email = firebaseUser?.email
        if (email.isNullOrBlank()) {
            Toast.makeText(context, "Masuk dengan akun Google untuk menghubungkan Drive.", Toast.LENGTH_LONG).show()
        } else {
            driveAuthorization.launch(GoogleDriveHelper.getDriveSignInClient(context, email).signInIntent)
        }
    }

    val reauthenticateForDeletion = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val requestedUid = deleteAccountUid
        deleteAccountUid = null
        if (result.resultCode != Activity.RESULT_OK || requestedUid == null) return@rememberLauncherForActivityResult
        if (auth?.currentUser?.uid != requestedUid) {
            accountDeletionError = "Akun berubah. Masuk kembali dan ulangi penghapusan."
            return@rememberLauncherForActivityResult
        }
        val idToken = runCatching {
            GoogleSignIn.getSignedInAccountFromIntent(result.data).getResult(ApiException::class.java).idToken
        }.getOrNull()
        if (idToken.isNullOrBlank()) {
            accountDeletionError = "Identitas belum terverifikasi. Coba lagi dengan akun Google yang sama."
            return@rememberLauncherForActivityResult
        }

        deletingAccount = true
        coroutineScope.launch {
            try {
                AppAccountDeletion.deleteAccount(context, idToken).fold(
                    onSuccess = {
                        if (auth?.currentUser?.uid.let { it == null || it == requestedUid }) {
                            FirebaseSyncHelper.signOut()
                            GoogleDriveHelper.invalidate(context)
                            GoogleDriveHelper.getGoogleSignInClient(context).signOut()
                        }
                        showDeleteAccount = false
                        Toast.makeText(context, "Akun Catbit terhapus.", Toast.LENGTH_LONG).show()
                    },
                    onFailure = {
                        accountDeletionError = it.message ?: "Penghapusan belum selesai. Coba lagi."
                    }
                )
            } finally {
                deletingAccount = false
            }
        }
    }

    // Google Drive Sync effects
    LaunchedEffect(page, connectedDriveAccount, driveReloadRequest) {
        if (page != SimpanPage.DRIVE || connectedDriveAccount == null) return@LaunchedEffect
        driveErrorDetailMessage = null
        isDriveProcessing = true
        try {
            when (val result = GoogleDriveHelper.listBackupsFromDrive(context)) {
                is GoogleDriveHelper.DriveResult.Success -> driveBackupList = result.data
                is GoogleDriveHelper.DriveResult.Error -> driveErrorDetailMessage = result.message
            }
        } finally {
            isDriveProcessing = false
        }
    }

    BackHandler(page != SimpanPage.OVERVIEW) { onPageChanged(SimpanPage.OVERVIEW) }

    val overviewScroll = rememberScrollState()
    val detailScroll = key(page) { rememberScrollState() }
    MaterialTheme(typography = NanoTabTypography) {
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
                    .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(if (page == SimpanPage.OVERVIEW) 6.dp else 20.dp)
            ) {
                if (page == SimpanPage.OVERVIEW) {
                    if (!accountTab) {
                    SheetTitle("Pengaturan", close)
                SimpanThemePicker(onSelect = { ThemeController.set(context, it) })
                ActionRow("Pencatatan", "Kategori · Transaksi rutin · Pengingat", Icons.Outlined.EditCalendar) {
                    group = SettingsGroup.BOOK
                }
                ActionRow("Privasi dan keamanan", "PIN aplikasi · Privasi Chat", Icons.Outlined.Lock) {
                    group = SettingsGroup.PRIVACY
                }
                ActionRow("Bantuan dan aplikasi", "Panduan · Pembaruan Chat", Icons.AutoMirrored.Outlined.HelpOutline) {
                    group = SettingsGroup.HELP
                }
                    }
                } else {
                    SimpanDetailHeader(page.title, if(accountTab) "Akun" else "Pengaturan") { onPageChanged(SimpanPage.OVERVIEW) }
                }

                DatabaseBackupSection(
                    page = page,
                onPageChanged = { onPageChanged(it) },
                    deletedCount = deletedCount,
                    isAutoBackupEnabled = isAutoBackupEnabled,
                    onAutoBackupEnabledChanged = { enabled ->
                        val id = connectedDriveAccount?.id?.takeIf {
                            enabled && it == GoogleDriveHelper.getConnectedDriveAccount(context)?.id
                        }
                        AutoBackupConsent.set(securityPrefs, id)
                        isAutoBackupEnabled = id != null
                    },
                    autoBackupInterval = autoBackupInterval,
                    autoBackupHour = autoBackupHour,
                    autoBackupMinute = autoBackupMinute,
                    autoBackupDayOfWeek = autoBackupDayOfWeek,
                    changeSchedule = { frequency, hour, minute, day ->
                        autoBackupInterval = frequency
                        autoBackupHour = hour
                        autoBackupMinute = minute
                        autoBackupDayOfWeek = day
                        securityPrefs.edit().putString("auto_backup_interval", frequency)
                            .putInt("auto_backup_hour", hour).putInt("auto_backup_minute", minute)
                            .putInt("auto_backup_day_of_week", day).apply()
                        if (isAutoBackupEnabled) com.example.util.BackupScheduler.schedulePeriodicBackup(
                            context, true, frequency, hour, minute, day, forceUpdate = true)
                    },
                    googleAccountUid = firebaseUser?.uid,
                    googleAccountEmail = firebaseUser?.email,
                    connectedGoogleDrive = connectedDriveAccount != null,
                    deletingAccount = deletingAccount || deleteAccountUid != null,
                    isDriveProcessing = isDriveProcessing,
                    onIsDriveProcessingChanged = { isDriveProcessing = it },
                    driveBackupList = driveBackupList,
                    onDriveBackupListChanged = { driveBackupList = it },
                    selectedDriveBackupToRestore = selectedDriveBackupToRestore,
                    onSelectedDriveBackupToRestoreChange = { selectedDriveBackupToRestore = it },
                    driveErrorDetailMessage = driveErrorDetailMessage,
                    onDriveErrorDetailMessageChange = { driveErrorDetailMessage = it },
                    onSignInGoogle = signInWithGoogle,
                    onConnectGoogleDrive = authorizeDrive,
                    onReloadDriveBackups = { driveReloadRequest++ }
            ) { disconnect, syncStatusLabel, backupStatus ->
                if (accountTab) {
                    AccountOverview(firebaseUser?.displayName, firebaseUser?.email, firebaseUser != null,
                        backupStatus, syncStatusLabel, deletedCount, emptyBook, openSettings,
                        { group = SettingsGroup.ACCOUNT }, onPageChanged, onImportCsvFile,
                        { confirmSeed=true }, onClearBook)
                }
                val current = group ?: return@DatabaseBackupSection
                // Keep the parent alive in state, never underneath another sheet.
                if (page != SimpanPage.OVERVIEW || childVisible || showPinDialog ||
                    showDisablePinDialog || showSecurityInfo || showLicenses || chatUpdate ||
                    showDeleteAccount || confirmSeed) return@DatabaseBackupSection
                EditorialDialog(::dismiss) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                        SheetTitle(current.label, ::dismiss)
                        when (current) {
                            SettingsGroup.ACCOUNT -> {
                                ActionRow(if (firebaseUser == null) "Masuk dengan Google" else "Profil Google",
                                    firebaseUser?.email, Icons.Outlined.AccountCircle) {
                                    if (firebaseUser == null) signInWithGoogle() else onPageChanged(SimpanPage.CLOUD)
                                }
                                if (disconnect != null) ActionRow("Keluar", null, Icons.AutoMirrored.Outlined.Logout) {
                                    dismiss(); disconnect()
                                }
                                if (firebaseUser != null || ReleasePrivacy.hasAccountDeletionPage) {
                                    HorizontalDivider(color = Hairline, modifier = Modifier.padding(start = 56.dp, end = 12.dp))
                                    ActionRow(
                                        title = "Hapus akun Catbit",
                                        detail = null,
                                        icon = Icons.Outlined.DeleteOutline,
                                        categoryArt = false,
                                        destructive = true,
                                        onClick = {
                                            if (firebaseUser != null) {
                                                accountDeletionError = null
                                                showDeleteAccount = true
                                            } else {
                                                ReleasePrivacy.openAccountDeletionPage(context)
                                            }
                                        },
                                        modifier = Modifier.testTag("delete_nano_money_account")
                                    )
                                }
                            }
                            SettingsGroup.BOOK -> {
                                ActionRow("Kategori", null, Icons.Outlined.Category) { onManageCategories() }
                                ActionRow("Transaksi rutin", null, Icons.Outlined.Schedule) { onRoutines() }
                                ReminderSetting()
                            }
                            SettingsGroup.PRIVACY -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SimpanToggleRow(
                                        title = "PIN aplikasi",
                                        icon = Icons.Outlined.Pin,
                                        checked = pinEnabled,
                                        onCheckedChange = { enabled ->
                                            if (enabled) showPinDialog = true
                                            else showDisablePinDialog = true
                                        },
                                        modifier = Modifier.weight(1f).testTag("pin_switch")
                                    )
                                    IconButton(onClick = { showSecurityInfo = true }) {
                                        Icon(Icons.Outlined.Info, contentDescription = "Info PIN aplikasi",
                                            tint = InkMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (pinEnabled) {
                                    SimpanRow(
                                        title = "Ubah PIN",
                                        icon = Icons.Outlined.Password,
                                        onClick = { showPinDialog = true }
                                    )
                                }
                                ActionRow("Privasi Chat", null, Icons.AutoMirrored.Outlined.Chat) { onPrivacyChat() }
                                if (ReleasePrivacy.hasPrivacyPolicy) {
                                    HorizontalDivider(color = Hairline, modifier = Modifier.padding(start = 56.dp, end = 12.dp))
                                    SimpanRow(
                                        title = "Kebijakan Privasi",
                                        icon = Icons.Outlined.Policy,
                                        onClick = { ReleasePrivacy.openPrivacyPolicy(context) }
                                    )
                                }
                            }
                            SettingsGroup.HELP -> {
                                if (onReplayOnboarding != null) {
                                        HorizontalDivider(color = Hairline, modifier = Modifier.padding(start = 56.dp, end = 12.dp))
                                        SimpanRow(
                                            title = "Ulangi panduan",
                                            icon = Icons.AutoMirrored.Outlined.MenuBook,
                                            onClick = { dismiss(); onReplayOnboarding() },
                                            modifier = Modifier.testTag("replay_onboarding_button")
                                        )
                                    }
                                ActionRow("Pembaruan Chat", null, Icons.Outlined.SystemUpdate) {
                                    chatUpdate = true
                                }
                                SimpanRow(
                                    title = "Lisensi perangkat lunak",
                                    icon = Icons.Outlined.WorkspacePremium,
                                    onClick = { showLicenses = true },
                                    modifier = Modifier.testTag("open_software_licenses")
                                )
                            }
                        }
                    }
                }
            }

            when (page) {
                SimpanPage.OVERVIEW -> Unit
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

        if (chatUpdate && chatModel != null) {
            val chat = chatModel()
            val modelState by chat.modelState.collectAsState()
            com.example.ui.chat.ChatUpdateDialog(modelState, chat::downloadModel, chat::cancelDownload) { chatUpdate = false }
        }
        if (confirmSeed) EditorialDialog({ confirmSeed = false }) {
            EditorialDialogCard(if (emptyBook == true) "Tambahkan transaksi contoh?" else "Data contoh") {
                when (emptyBook) {
                    true -> {
                        Text("Saldo dan laporanmu akan berubah.")
                        EditorialButton("Tambahkan contoh", { confirmSeed = false; onSeed() }, Modifier.fillMaxWidth(),
                            testTag = "confirm_sample_data")
                    }
                    false -> Text("Buku ini sudah berisi transaksi. Data contoh hanya bisa ditambahkan ke buku kosong.")
                    null -> PawLoading("Memeriksa buku")
                }
                EditorialButton(if (emptyBook == true) "Batal" else "Tutup", { confirmSeed = false },
                    Modifier.fillMaxWidth(), style = EditorialButtonStyle.Ghost)
            }
        }
        if (showDeleteAccount) {
            val deletionBusy = deletingAccount || deleteAccountUid != null
            EditorialDialog(onDismissRequest = { if (!deletionBusy) showDeleteAccount = false }, dismissible = !deletionBusy) {
                EditorialDialogCard(title = "Hapus akun Catbit?") {
                    Column(
                        Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        firebaseUser?.email?.let { Text(it, style = Typography.titleSmall, color = Ink) }
                        Text(
                            "Akun Catbit dan data sinkronisasi di server akan dihapus. " +
                                "Catatan di HP, akun Google, dan file cadangan Drive tetap ada. " +
                                "File cadangan Drive bisa dihapus lewat menu Cadangan.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkMuted
                        )
                        accountDeletionError?.let { Text(it, color = BurntOrange, style = Typography.bodyMedium) }
                    }
                    if (ReleasePrivacy.hasAccountDeletionPage) {
                        EditorialButton("Permohonan lewat situs", { ReleasePrivacy.openAccountDeletionPage(context) },
                            Modifier.fillMaxWidth(), enabled=!deletionBusy, leadingIcon=Icons.Outlined.Language,
                            style=EditorialButtonStyle.Ghost)
                    }
                    EditorialButton(
                        text = if (deletingAccount) "Menghapus akun…" else "Verifikasi Google dan hapus",
                        onClick = {
                            val user = auth?.currentUser ?: return@EditorialButton
                            val email = user.email
                            if (email.isNullOrBlank()) {
                                accountDeletionError = "Email Google belum tersedia. Masuk kembali untuk melanjutkan."
                            } else {
                                accountDeletionError = null
                                deleteAccountUid = user.uid
                                reauthenticateForDeletion.launch(
                                    GoogleDriveHelper.getGoogleSignInClient(context, email).signInIntent
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("confirm_delete_nano_money_account"),
                        enabled = !deletionBusy,
                        style = EditorialButtonStyle.Danger,
                        trailingArrow = false,
                        expanded = true
                    )
                    EditorialButton(
                        text = "Batal",
                        onClick = { showDeleteAccount = false },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !deletionBusy,
                        style = com.example.ui.components.EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        expanded = true
                    )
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

        if (showLicenses) {
            var failed by remember { mutableStateOf(false) }
            val notices by produceState<List<String>>(emptyList(), context) {
                try {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        context.assets.open("third-party-notices.txt").bufferedReader().useLines { lines ->
                            lines.chunked(10).map { it.joinToString("\n") }.toList()
                        }
                    }
                    failed = value.isEmpty()
                } catch (_: java.io.IOException) { failed = true }
            }
            EditorialDialog(onDismissRequest = { showLicenses = false }) {
                EditorialDialogCard(title = "Lisensi perangkat lunak") {
                    if (failed) Text("Lisensi belum bisa dibuka. Coba lagi.")
                    else if (notices.isEmpty()) com.example.ui.components.PawLoading("Memuat lisensi")
                    else
                    androidx.compose.foundation.lazy.LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(notices.size) { index ->
                            Text(notices[index], color = Ink, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    EditorialButton(
                        text = "Tutup",
                        onClick = { showLicenses = false },
                        modifier = Modifier.fillMaxWidth(),
                        trailingArrow = false,
                        expanded = true
                    )
                }
            }
        }

        if (showSecurityInfo) {
            EditorialDialog(onDismissRequest = { showSecurityInfo = false }) {
                EditorialDialogCard(title = "Tentang PIN aplikasi") {
                    Text(
                        text = "PIN mengunci aplikasi saat dibuka, jadi orang lain tidak bisa melihat catatan keuangan kamu.\n\n" +
                            "Pengaturan PIN tetap di perangkat ini dan tidak ikut dalam cadangan Drive. Atur PIN terpisah di perangkat baru.\n\n" +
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
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Tampilan", color = Ink, style = Typography.titleMedium, modifier = Modifier.padding(start = 12.dp))
        SimpanThemeOptions(onSelect, Modifier.fillMaxWidth())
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
                    color = if (selected) com.example.ui.theme.Mango else LocalEditorial.cardCore,
                    shape = RoundedCornerShape(7.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.heightIn(min = 54.dp).padding(horizontal = 2.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                        Icon(when (mode) {
                            ThemeMode.SYSTEM -> Icons.Outlined.PhoneAndroid
                            ThemeMode.LIGHT -> Icons.Outlined.LightMode
                            ThemeMode.DARK -> Icons.Outlined.DarkMode
                        }, null, Modifier.size(19.dp), tint = if (selected) Cocoa else InkMuted)
                        Text(
                            text = mode.label(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = if (selected) com.example.ui.theme.Cocoa else InkMuted,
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
    ThemeMode.SYSTEM -> "Ikuti sistem"
    ThemeMode.LIGHT -> "Terang"
    ThemeMode.DARK -> "Gelap"
}
