package com.example.ui.chat

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.RamenDining
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.FinancialRecord
import com.example.domain.ParsedReceipt
import com.example.ui.theme.*
import com.example.data.local.ModelState
import com.example.ui.config.AiModelConfig
import com.example.ui.config.LocalAiConfig
import com.example.ui.config.FormatUtils

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import com.example.ui.util.CategoryIconMapper
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import android.widget.Toast
import com.example.data.remote.CloudRoutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.util.FirebaseSyncHelper
import com.example.data.remote.ExtractionResult
import com.example.ui.common.CustomDatePickerDialog
import com.example.ui.components.DashedDivider
import com.example.ui.components.EditorialButton
import com.example.ui.components.EditorialDialog
import com.example.ui.components.EditorialNumberField
import com.example.ui.components.EditorialPill
import com.example.ui.components.EditorialTextField
import com.example.ui.components.HairlineDivider
import com.example.ui.components.LabeledField
import com.example.ui.components.*
import androidx.compose.material.icons.outlined.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.unit.sp
import com.example.ui.components.TapField
import com.example.ui.components.editorialFieldColors

/**
 * Tab Chat memakai palet editorial seperti tab Dashboard.
 *
 * Pembungkus `MaterialTheme` ada di sini (bukan menempel di setiap elemen)
 * supaya seluruh isi tab, termasuk pop up yang dikomposisi di jendela
 * terpisah, memakai skala tipe yang sama.
 */
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    modifier: Modifier = Modifier,
    settings: () -> Unit = {},
    manual: () -> Unit = {},
    home: () -> Unit = {},
    report: (Boolean) -> Unit = {},
    detail: (FinancialRecord) -> Unit = {},
    trash: () -> Unit = {},
    history: () -> Unit = {},
    privacyRequested: Boolean = false,
    consumePrivacy: () -> Unit = {},
    onPrivacyClosed: () -> Unit = {}
) {
    val messages by viewModel.messages.collectAsState()
    // Satu sumber kebenaran: bendera dari ViewModel, bukan hasil hitung ulang isi
    // daftar pesan (dulu keduanya bisa berbeda).
    val isAiProcessing by viewModel.isAiProcessing.collectAsState()
    val focusManager = LocalFocusManager.current
    val signedInUid by viewModel.signedInUid.collectAsState()
    val inputText by viewModel.draft.collectAsState()
    val listState = rememberLazyListState()

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    
    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(ApiException::class.java)
                coroutineScope.launch {
                    val firebaseResult = FirebaseSyncHelper.signInWithGoogleInFirebase(context, account)
                    if (firebaseResult.isSuccess) {
                        Toast.makeText(context, "Kamu sudah masuk.", Toast.LENGTH_SHORT).show()
                        if (com.example.data.sync.SyncCursors.isSyncEnabled(context)) FirebaseSyncHelper.syncFinancialRecordsWithFirestore(context)
                    } else {
                        Toast.makeText(context, "Belum bisa masuk. Coba lagi.", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: ApiException) {
                val statusCode = e.statusCode
                com.example.util.SecureLog.e("ChatScreen", "Google Sign-In failed: StatusCode=$statusCode", e)
                if (statusCode != 12501) { // 12501 is user canceled
                    Toast.makeText(context, "Belum bisa masuk. Coba lagi.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                com.example.util.SecureLog.e("ChatScreen", "Google Sign-In error", e)
                Toast.makeText(context, "Belum bisa masuk. Coba lagi.", Toast.LENGTH_LONG).show()
            }
        }
    }

    if (signedInUid == null) {
        Column(modifier.fillMaxSize()) {
            PageTitle("Chat", settings)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
                TeddyPrint(Modifier.width(94.dp))
                Text("Catat lewat Chat", style = MaterialTheme.typography.headlineLarge, color = Ink, textAlign = TextAlign.Center)
                Text("Masuk dengan Google untuk menggunakan Chat. Kamu tetap bisa mencatat sendiri.",
                    color = InkMuted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                EditorialButton("Masuk dengan Google", {
                    googleSignInLauncher.launch(com.example.util.GoogleDriveHelper.getGoogleSignInClient(context).signInIntent)
                }, Modifier.fillMaxWidth())
                EditorialButton("Isi sendiri", manual, Modifier.fillMaxWidth(), EditorialButtonStyle.Ghost)
                if (com.example.util.ReleasePrivacy.hasPrivacyPolicy) TextButton({
                    com.example.util.ReleasePrivacy.openPrivacyPolicy(context)
                }) { Text("Kebijakan privasi") }
            }
        }
        return
    }

    var showSourceSelector by rememberSaveable(signedInUid) { mutableStateOf(false) }
    var showPendingDatePicker by rememberSaveable { mutableStateOf(false) }
    var showReceiptDatePicker by rememberSaveable { mutableStateOf(false) }
    var privacy by remember(signedInUid) { mutableStateOf(privacyRequested) }
    var sendingContent by remember { mutableStateOf(false) }
    var retryOnline by remember(signedInUid) { mutableStateOf<String?>(null) }
    var editing by remember(signedInUid) { mutableStateOf(false) }
    var receiptMinimized by rememberSaveable(signedInUid) { mutableStateOf(false) }
    var event by remember { mutableIntStateOf(0) }
    var motion by remember { mutableStateOf(PawMotion.Hello) }
    var taps by remember { mutableIntStateOf(0) }
    fun play(move: PawMotion) { motion = move; event++ }
    val preview by viewModel.preview.collectAsState()
    val review by viewModel.review.collectAsState()
    val asking by viewModel.pendingClarificationContext.collectAsState()
    LaunchedEffect(privacyRequested) {
        if (privacyRequested) { privacy = true; consumePrivacy() }
    }
    var showAiCloudConsent by remember(signedInUid) { mutableStateOf(false) }
    var consentRefresh by remember { mutableIntStateOf(0) }

    val cloudProviders = viewModel.aiCloudProviderNames()
    var checking by remember(signedInUid) { mutableStateOf(false) }
    // Restore the visible route after a cold start. Consent is rechecked at each cloud action.
    LaunchedEffect(signedInUid) {
        checking = true
        try {
            viewModel.refreshConsent(requireNotNull(signedInUid))
            consentRefresh++
        } finally { checking = false }
    }
    var shownPolicy by remember(signedInUid) { mutableStateOf("") }
    val uid = requireNotNull(signedInUid)
    val runWithCloudConsent: (() -> Unit) -> Unit = { action ->
        if (!checking && !showAiCloudConsent) {
            checking = true
            coroutineScope.launch {
                try {
                    val available = viewModel.refreshConsent(uid)
                    if (viewModel.signedInUid.value != uid) return@launch
                    consentRefresh++
                    when {
                        !available -> Toast.makeText(context, "Bantuan internet belum tersedia. Periksa koneksi atau isi sendiri.", Toast.LENGTH_LONG).show()
                        viewModel.hasAiCloudConsent() && !viewModel.withdrawalPending(uid) -> action()
                        else -> {
                            shownPolicy = CloudRoutes.identity(uid)
                            showAiCloudConsent = true
                        }
                    }
                } finally { checking = false }
            }
        }
    }

    var pickerUid by rememberSaveable { mutableStateOf<String?>(null) }
    var decodingReceipt by remember(signedInUid) { mutableStateOf(false) }
    var cameraName by rememberSaveable { mutableStateOf<String?>(null) }
    fun decode(selected: Uri, temporary: java.io.File? = null) {
            decodingReceipt = true
            coroutineScope.launch {
                try {
                    val bitmap = withContext(Dispatchers.IO) {
                        if (Build.VERSION.SDK_INT < 28) {
                            val maxDimension = 2048
                            val boundsOptions = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            context.contentResolver.openInputStream(selected)?.use { stream ->
                                android.graphics.BitmapFactory.decodeStream(stream, null, boundsOptions)
                            }
                            var sampleSize = 1
                            val w = boundsOptions.outWidth
                            val h = boundsOptions.outHeight
                            if (w > 0 && h > 0) {
                                while (w / sampleSize > maxDimension || h / sampleSize > maxDimension) {
                                    sampleSize *= 2
                                }
                            }
                            val decodeOptions = android.graphics.BitmapFactory.Options().apply {
                                inSampleSize = sampleSize
                                inPreferredConfig = Bitmap.Config.ARGB_8888
                            }
                            val decoded = context.contentResolver.openInputStream(selected)?.use { stream ->
                                android.graphics.BitmapFactory.decodeStream(stream, null, decodeOptions)
                            } ?: throw IllegalStateException("Gagal memuat gambar.")
                            val exif = runCatching {
                                context.contentResolver.openInputStream(selected)?.use { android.media.ExifInterface(it) }
                            }.getOrNull()
                            val orientation = exif?.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) ?: 1
                            if (orientation !in 2..8) decoded else {
                                val matrix = android.graphics.Matrix().apply {
                                    when (orientation) {
                                        2 -> setScale(-1f, 1f)
                                        3 -> setRotate(180f)
                                        4 -> setScale(1f, -1f)
                                        5 -> { setRotate(90f); postScale(-1f, 1f) }
                                        6 -> setRotate(90f)
                                        7 -> { setRotate(-90f); postScale(-1f, 1f) }
                                        8 -> setRotate(-90f)
                                    }
                                }
                                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                                    .also { if (it !== decoded) decoded.recycle() }
                            }
                        } else {
                            val source = ImageDecoder.createSource(context.contentResolver, selected)
                            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                                val maxDimension = 2048
                                val scale = minOf(
                                    maxDimension / info.size.width.toFloat(),
                                    maxDimension / info.size.height.toFloat(),
                                    1f
                                )
                                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                                decoder.setTargetSize(
                                    (info.size.width * scale).toInt().coerceAtLeast(1),
                                    (info.size.height * scale).toInt().coerceAtLeast(1)
                                )
                            }
                        }
                    }
                    if (pickerUid == viewModel.signedInUid.value && uid == pickerUid) viewModel.preview.value = bitmap
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Toast.makeText(context, "Foto tidak bisa dibuka. Pilih foto lain.", Toast.LENGTH_LONG).show()
                } finally {
                    temporary?.delete()
                    decodingReceipt = false
                }
            }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val name = cameraName
        cameraName = null
        if (name != null) {
            val file = java.io.File(context.cacheDir, "receipts/$name")
            if (ok && pickerUid == viewModel.signedInUid.value) decode(Uri.fromFile(file), file)
            else file.delete()
        }
    }
    fun launchCamera() {
        pickerUid = uid
        val dir = java.io.File(context.cacheDir, "receipts")
        try {
            dir.mkdirs()
            val file = java.io.File.createTempFile("scan-", ".jpg", dir)
            cameraName = file.name
            cameraLauncher.launch(androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".receipts", file))
        } catch (_: Exception) {
            cameraName?.let { java.io.File(dir, it).delete() }
            cameraName = null
            Toast.makeText(context, "Kamera belum bisa dibuka. Pilih foto dari galeri.", Toast.LENGTH_LONG).show()
        }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it && viewModel.signedInUid.value == uid) launchCamera()
        else Toast.makeText(context, "Kamera belum diizinkan. Kamu bisa memilih foto dari galeri.", Toast.LENGTH_LONG).show()
    }
    val imagePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) decode(uri)
    }

    if (privacy && !showAiCloudConsent) PrivacyPanel(viewModel, uid, consentRefresh, checking,
        { consentRefresh++ }, { sendingContent = false; runWithCloudConsent {} }, { privacy = false; onPrivacyClosed() })

    if (showAiCloudConsent) {
        AiCloudConsentDialog(
            sending = sendingContent,
            providerNames = cloudProviders,
            notice = CloudRoutes.current(uid)?.notice.orEmpty(),
            onAllow = {
                if (!checking) {
                    val expectedPolicy = shownPolicy
                    showAiCloudConsent = false
                    checking = true
                    coroutineScope.launch {
                        try {
                            val saved = viewModel.grantCloud(uid, expectedPolicy)
                            consentRefresh++
                            if (saved && expectedPolicy == CloudRoutes.identity(uid) &&
                                viewModel.signedInUid.value == uid && viewModel.hasAiCloudConsent()) {
                                if (sendingContent) Toast.makeText(context, "Izin tersimpan. Periksa lagi sebelum mengirim.", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Izin belum dikonfirmasi. Data tidak dikirim.", Toast.LENGTH_LONG).show()
                            }
                        } finally { checking = false }
                    }
                }
            },
            onCancel = {
                showAiCloudConsent = false
            }
        )
    }

    if (showSourceSelector) {
        ReceiptPhotoDialog(
            onDismiss = { showSourceSelector = false },
            onTakePhoto = {
                showSourceSelector = false
                val needsPermission = context.packageManager.getPackageInfo(context.packageName,
                    android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions
                    ?.contains(android.Manifest.permission.CAMERA) == true
                if (needsPermission) cameraPermission.launch(android.Manifest.permission.CAMERA)
                else launchCamera()
            },
            onChoosePhoto = {
                showSourceSelector = false
                pickerUid = uid
                imagePickerLauncher.launch("image/*")
            }
        )
    }

    val pendingConfirmation by viewModel.pendingConfirmation.collectAsState()
    if (editing && !showPendingDatePicker) pendingConfirmation?.let { pending ->
        EditorialDialog({ editing = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 18.dp)) {
                SheetTitle("Ubah transaksi") { editing = false }
                PendingTransactionFields(pending, viewModel) { showPendingDatePicker = true }
                EditorialButton("Selesai", { editing = false }, Modifier.fillMaxWidth())
            }
        }
    }
    if (showPendingDatePicker) {
        pendingConfirmation?.let { pending ->
            CustomDatePickerDialog(
                initialTimeMs = pending.date ?: System.currentTimeMillis(),
                onDateSelected = { timestamp ->
                    viewModel.updatePendingTransaction(pending.copy(date = timestamp))
                    showPendingDatePicker = false
                },
                onDismissRequest = { showPendingDatePicker = false }
            )
        }
    }

    val pendingReceiptConfirmation by viewModel.pendingReceiptConfirmation.collectAsState()
    if (showReceiptDatePicker) {
        pendingReceiptConfirmation?.let { r ->
            CustomDatePickerDialog(
                initialTimeMs = r.dateMillis,
                onDateSelected = { timestamp ->
                    viewModel.updatePendingReceipt(r.copy(dateMillis = timestamp))
                    showReceiptDatePicker = false
                },
                onDismissRequest = { showReceiptDatePicker = false }
            )
        }
    }

    val hasPending = pendingConfirmation != null || pendingReceiptConfirmation != null
    val reviewingReceipt = pendingReceiptConfirmation != null && !receiptMinimized
    val canSend = !hasPending && !isAiProcessing && !decodingReceipt && !review.writing
    val openPhotoDialog: () -> Unit = {
        focusManager.clearFocus()
        showSourceSelector = true
    }
    val submitText: () -> Unit = {
        if (canSend && viewModel.sendMessage(inputText.trim())) {
            focusManager.clearFocus()
            play(PawMotion.Send)
        }
    }
    val photo = preview
    val online = retryOnline
    if (!showAiCloudConsent && !showSourceSelector && (photo != null || online != null)) {
        val close = { viewModel.preview.value = null; retryOnline = null }
        EditorialDialog(close, dismissible = !checking) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SheetTitle(if (photo != null) "Foto struk" else "Coba lewat internet") { if (!checking) close() }
                if (photo != null) {
                    Image(photo.asImageBitmap(), "Pratinjau struk", Modifier.fillMaxWidth().heightIn(max = 290.dp), contentScale = ContentScale.Fit)
                    Text("Foto belum dikirim. Tutupi informasi pribadi. Foto dan nama kategori pengeluaran akan dikirim lewat internet.", color = InkMuted)
                    EditorialButton("Ganti foto", { showSourceSelector = true }, enabled = !checking, style = EditorialButtonStyle.Ghost)
                } else {
                    Text(online.orEmpty())
                    Text("Pesan ini dan nama kategori pemasukan serta pengeluaran akan dikirim lewat internet.", color = InkMuted)
                }
                EditorialButton(if (checking) "Memeriksa izin…" else if (photo != null) "Kirim struk" else "Kirim pesan", {
                    sendingContent = true
                    runWithCloudConsent {
                        if (photo != null && viewModel.preview.value === photo) {
                            receiptMinimized = false
                            viewModel.scanReceipt(photo)
                        } else if (online != null) {
                            viewModel.requestOnline(online, uid)
                            retryOnline = null
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = !checking && canSend)
                EditorialButton("Isi sendiri", { close(); manual() }, enabled = !checking, style = EditorialButtonStyle.Ghost)
            }
        }
    }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(messages.size, pendingConfirmation != null, pendingReceiptConfirmation != null, isAiProcessing) {
        if (initialized && !isAiProcessing) {
            val last = messages.lastOrNull()
            play(if (last is ChatMessage.ReceiptSaved || last is ChatMessage.AiMessage && last.record != null && !hasPending)
                PawMotion.Saved else PawMotion.Reply)
        }
        initialized = true
    }
    val scrolled by remember { derivedStateOf { listState.canScrollBackward } }
    Column(modifier.fillMaxSize()) {
        if (reviewingReceipt) {
            BackHandler { receiptMinimized = true }
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ receiptMinimized = true }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
                Text("Periksa struk", style = MaterialTheme.typography.headlineSmall)
            }
        } else {
            ChatHeader(scrolled, motion, event, {
                play(listOf(PawMotion.Spin, PawMotion.Hello, PawMotion.Saved, PawMotion.Sway)[taps++ % 4])
            }, { privacy = true }, settings)
        }
            val receipt = pendingReceiptConfirmation
            if (reviewingReceipt && receipt != null) {
                Column(Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = Spacing.lg, vertical = Spacing.md)
                    ) {
                        PendingReceiptSheet(
                            receipt = receipt,
                            viewModel = viewModel,
                            onPickDate = { showReceiptDatePicker = true }
                        )
                    }
                    HairlineDivider()
                    val saveError by viewModel.receiptSaveError.collectAsState()
                    saveError?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)
                        )
                    }
                    val count = receipt.grouped.size
                    val writing by viewModel.receiptWriting.collectAsState()
                    if (writing) LinearProgressIndicator(Modifier.fillMaxWidth())
                    ConfirmFooter(
                        onCancel = viewModel::cancelPendingReceipt,
                        onConfirm = viewModel::confirmPendingReceipt,
                        confirmText = if (writing) "Menyimpan…" else "Catat $count transaksi",
                        confirmTag = "confirm_receipt_yes_button",
                        cancelTag = "confirm_receipt_no_button"
                    )
                }
            } else {
                ChatMessageList(messages, isAiProcessing, listState, viewModel::cancelAiProcessing,
                    { failed -> if (canSend) viewModel.retryMessage(failed) }, openPhotoDialog,
                    modifier = Modifier.weight(1f), onExample = { viewModel.draft.value = "Beli bakso 15k" },
                    onManual = manual, onInternet = { retryOnline = it }, onHome = home, onReport = report,
                    onHistory = history, onRecord = { record ->
                        coroutineScope.launch {
                            val latest = runCatching { viewModel.latest(record) }.getOrNull()
                            when {
                                latest == null -> Toast.makeText(context, "Transaksi tidak ditemukan.", Toast.LENGTH_SHORT).show()
                                latest.isDeleted -> trash()
                                else -> detail(latest)
                            }
                        }
                    },
                    extraKey = pendingConfirmation != null || receiptMinimized,
                    footer = {
                        pendingConfirmation?.let { proposal ->
                            Proposal(proposal, review, { editing = true }, viewModel::cancelPendingTransaction, viewModel::confirmPendingTransaction)
                        }
                        if (pendingReceiptConfirmation != null && receiptMinimized)
                            EditorialButton("Lanjutkan periksa struk", { receiptMinimized = false }, Modifier.fillMaxWidth())
                    }
                )
                if (decodingReceipt) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!reviewingReceipt) ChatComposer(inputText, { viewModel.draft.value = it; play(PawMotion.Type) },
                    canSend, openPhotoDialog.takeIf { canSend && !checking }, submitText, asking != null)
            }
    }
}

@Composable
private fun AiCloudConsentDialog(
    sending: Boolean,
    providerNames: List<String>,
    notice: List<String>,
    onAllow: () -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    EditorialDialog(onDismissRequest = onCancel) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CornerRadius.lg),
            colors = CardDefaults.cardColors(containerColor = CreamRaised),
            border = BorderStroke(1.dp, Hairline)
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(Spacing.card),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                Text(
                    "Izinkan bantuan lewat internet?",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Ink,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    "Izin mencakup pesan, jawaban terkait, nama kategori dan foto struk. Kamu memilih setiap pengiriman. " +
                        "Foto struk perlu internet. Tutupi data pribadi dan nomor rekening sebelum mengirim.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink
                )
                Text(
                    "Cloudflare Worker meneruskan data ke penyedia AI berikut.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )
                Text(
                    providerNames.joinToString(", "),
                    style = MaterialTheme.typography.titleSmall,
                    color = Ink
                )
                Text(
                    "Data dapat diproses di luar Indonesia. Hasil AI dapat salah dan bukan nasihat keuangan. " +
                        "Periksa sebelum menyimpan. Izin berlaku untuk akun, penyedia, model, dan kebijakan ini. Cabut kapan saja dari Chat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
                if (com.example.BuildConfig.FLAVOR == "staging") {
                    Text("Staging 18+ · Gunakan contoh buatan saja. Permintaan memakai saldo pengelola. Jangan kirim struk asli atau kategori pribadi.", color = Ink)
                }
                if (com.example.BuildConfig.FLAVOR == "production") {
                    Text("Persetujuan bersifat sukarela. Cabut izin dari Chat. Jika offline, buka kembali Chat saat terhubung untuk menyinkronkan pencabutan.", color = InkMuted)
                }
                notice.forEach { paragraph ->
                    Text(paragraph, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                }
                if (com.example.util.ReleasePrivacy.hasPrivacyPolicy) {
                    TextButton(onClick = { com.example.util.ReleasePrivacy.openPrivacyPolicy(context) }) {
                        Text("Baca Kebijakan Privasi", color = Ink)
                    }
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(CornerRadius.sm),
                    border = BorderStroke(1.dp, Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)
                ) { Text("Batal") }
                Button(
                    onClick = onAllow,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ai_cloud_consent_allow"),
                    shape = RoundedCornerShape(CornerRadius.sm),
                    colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Cream)
                ) { Text("Izinkan") }
            }
        }
    }
}

@Composable
internal fun ChatUpdateDialog(modelState: ModelState, onDownload: () -> Unit, onCancelDownload: () -> Unit, onDismiss: () -> Unit) {
    EditorialDialog(onDismiss) {
        EditorialDialogCard("Pembaruan Chat") {
            Text("Pembaca pesan sudah tersedia di HP. Pembaruan bersifat pilihan.", color = InkMuted)
                    when (modelState) {
                        is ModelState.Ready -> {
                            Text("Pembaca saat ini · v" + modelState.version, color = ForestGreen)
                            if (modelState.message.isNotBlank()) Text(modelState.message, color = InkMuted)
                            EditorialButton("Cek pembaruan Chat", onDownload, style = EditorialButtonStyle.Ghost)
                        }
                        is ModelState.Available -> TextButton(onClick = onDownload) {
                            Text("Unduh v" + modelState.update.version + " (" +
                                ((modelState.update.bytes + 999999) / 1000000) + " MB)", color = Ink)
                        }
                        is ModelState.Downloading -> {
                            LinearProgressIndicator(
                                progress = { modelState.fraction },
                                modifier = Modifier.fillMaxWidth(),
                                color = Ink,
                                trackColor = Hairline
                            )
                            TextButton(onClick = onCancelDownload) {
                                Text("Batal unduh (${(modelState.fraction * 100).toInt()}%)", color = Ink)
                            }
                        }
                        ModelState.Verifying -> Text("Memeriksa pembaruan", color = InkMuted)
                    }
            EditorialButton("Tutup", onDismiss, style = EditorialButtonStyle.Ghost)
        }
    }
}

@Composable
internal fun ChatReviewCategoryField(
    category: String,
    categories: List<String>,
    testTag: String,
    type: String = "expense",
    onCategory: (String) -> Unit
) {
    var choosing by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LabeledField(label = "Kategori") {
        TapField(
            text = category.ifBlank { "Belum dipilih" },
            onClick = {
                focus.clearFocus()
                choosing = true
            },
            testTag = testTag,
            symbol = if (category.isBlank()) null else LocalCategoryIcons.current[type to category] ?: defaultSymbol(category)
        )
    }
    if (choosing) {
        val options = categories.map { it to CategoryIconMapper.extractEmojiAndLabel(it).second }
        val current = CategoryIconMapper.extractEmojiAndLabel(category).second
        val selected = options.firstOrNull { it.first == category }
            ?: options.firstOrNull { it.second.equals(current, ignoreCase = true) }
        androidx.activity.compose.BackHandler { choosing = false }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CategoryPickerTitle("Pilih kategori", "Kembali", { choosing = false })
            CategoryPickerGrid(options, setOfNotNull(selected?.first), type) { key, _ ->
                choosing = false
                onCategory(CategoryIconMapper.extractEmojiAndLabel(key).second)
            }
        }
    }
}

@Composable
internal fun ReceiptPhotoDialog(
    onDismiss: () -> Unit,
    onTakePhoto: () -> Unit,
    onChoosePhoto: () -> Unit
) {
    EditorialDialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CornerRadius.lg),
            colors = CardDefaults.cardColors(containerColor = CreamRaised),
            border = BorderStroke(1.dp, Hairline)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(Spacing.card)
            ) {
                Text(
                    "Tambahkan foto struk",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Ink,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(Modifier.height(Spacing.lg))
                HairlineDivider()
                Text("Perlu internet untuk membaca struk. Periksa foto sebelum mengirim.", color = InkMuted)
                ReceiptPhotoOption("Ambil foto", "Buka kamera", Icons.Default.PhotoCamera, "camera_button", onTakePhoto)
                HairlineDivider()
                ReceiptPhotoOption(
                    "Pilih dari galeri", "Gunakan foto yang sudah ada",
                    Icons.Default.Image, "gallery_button", onChoosePhoto
                )
                Spacer(Modifier.height(Spacing.sm))
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                        .heightIn(min = 48.dp)
                        .testTag("cancel_source_selector_button"),
                    shape = RoundedCornerShape(CornerRadius.sm),
                    border = BorderStroke(1.dp, Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)
                ) {
                    Text("Batal")
                }
            }
        }
    }
}

@Composable
private fun ReceiptPhotoOption(
    label: String,
    description: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Spacing.sm)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Icon(icon, contentDescription = null, tint = Ink, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = Ink)
            Text(description, style = MaterialTheme.typography.bodySmall, color = InkMuted)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = InkMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun ChatMessageList(
    messages: List<ChatMessage>,
    isAiProcessing: Boolean,
    listState: LazyListState,
    onCancelProcessing: () -> Unit,
    onRetryMessage: (ChatMessage.AiMessage) -> Unit,
    onChooseReceiptPhoto: () -> Unit,
    cloudAvailable: Boolean = true,
    modifier: Modifier = Modifier,
    onExample: () -> Unit = {}, onManual: () -> Unit = {}, onInternet: (String) -> Unit = {},
    onHome: () -> Unit = {}, onReport: (Boolean) -> Unit = {}, onRecord: (FinancialRecord) -> Unit = {},
    onHistory: () -> Unit = {}, extraKey: Boolean = false, footer: @Composable () -> Unit = {}
) {
    LaunchedEffect(messages.size, isAiProcessing, extraKey) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.lastIndex + if (isAiProcessing || extraKey) 1 else 0)
    }
    LazyColumn(
        state = listState, modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("chat_messages_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        if (messages.isEmpty()) item("chat_greeting") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AiMessageBubble("Ada yang mau dicatat?", null)
            EditorialButton("Beli bakso 15k", onExample, style = EditorialButtonStyle.Ghost,
                leadingIcon = Icons.Outlined.RamenDining)
            }
        }
        itemsIndexed(messages, key = { index, _ -> index }, contentType = { _, line -> line.javaClass.name }) { _, message ->
            when (message) {
                is ChatMessage.UserMessage -> {
                    UserMessageBubble(text = message.text)
                }
                is ChatMessage.UserImageMessage -> {
                    UserImageMessageBubble(bitmap = message.bitmap)
                }
                is ChatMessage.AiMessage -> {
                    when {
                        message.record != null -> {
                            val row = message.record
                            BezelCard(contentPadding = 14.dp) {
                                Text(row.description + " · " + (if (row.type == "income") "+" else "−") + rupiah(row.amount),
                                    style = MaterialTheme.typography.titleMedium, color = Ink)
                                Text("Tercatat", color = ForestGreen)
                                EditorialButton("Lihat transaksi", { onRecord(row) }, style = EditorialButtonStyle.Ghost)
                            }
                        }
                        message.text == "Lihat saldo di Beranda" -> EditorialButton(message.text, onHome, style = EditorialButtonStyle.Ghost)
                        message.text == "Lihat laporan bulan lalu" || message.text == "Buka Laporan" ->
                            EditorialButton(message.text, { onReport(message.text.endsWith("lalu")) }, style = EditorialButtonStyle.Ghost)
                        else -> Column {
                            AiMessageBubble(message.text, null, message.isError,
                                message.retryText?.takeIf { !isAiProcessing && !extraKey && message === messages.lastOrNull() }?.let { { onRetryMessage(message) } })
                            if (message.isError && !isAiProcessing && !extraKey && message === messages.lastOrNull()) {
                                EditorialButton("Isi sendiri", onManual, style = EditorialButtonStyle.Ghost)
                                if (message.retryText != null && !message.text.startsWith("Pisahkan"))
                                    EditorialButton("Coba lewat internet", { onInternet(message.retryText) }, style = EditorialButtonStyle.Ghost)
                            }
                        }
                    }
                }
                is ChatMessage.TypingIndicator -> {
                    TypingIndicatorRow()
                }
                is ChatMessage.ScanningReceiptIndicator -> ScanningReceiptIndicatorRow()
                is ChatMessage.ReceiptError -> ReceiptStatusCard(
                    title = "Struk belum terbaca",
                    detail = message.message,
                    success = false,
                    onChoosePhoto = onChooseReceiptPhoto.takeUnless { isAiProcessing || !cloudAvailable }
                )
                is ChatMessage.ReceiptSaved -> Column { ReceiptStatusCard(
                    title = "Struk tersimpan",
                    detail = "${message.count} transaksi",
                    success = true,
                    receiptTitle = message.title,
                    receiptTotal = message.total
                )
                    EditorialButton("Lihat transaksi", onHistory, style = EditorialButtonStyle.Ghost)
                }
            }
        }
        if (extraKey) item("active_review") { footer() }
        if (isAiProcessing) {
            item(key = "cancel_ai_request") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    TextButton(
                        onClick = onCancelProcessing,
                        modifier = Modifier.testTag("cancel_ai_request_button")
                    ) {
                        Text(
                            "Batalkan permintaan AI",
                            color = InkMuted,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionReviewBottomSheet(
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    fields: @Composable () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CreamRaised,
        contentColor = Ink
    ) {
        Column(Modifier.fillMaxWidth().testTag("transaction_review_sheet")) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.card),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Periksa transaksi",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Ink,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                IconButton(onClick = onCancel) {
                    Icon(Icons.Default.Close, contentDescription = "Tutup periksa transaksi", tint = InkMuted)
                }
            }
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.card, vertical = Spacing.md)
            ) {
                fields()
            }
            HairlineDivider()
            ConfirmFooter(
                onCancel = onCancel,
                onConfirm = onConfirm,
                confirmText = "Simpan transaksi",
                confirmTag = "confirm_yes_button",
                cancelTag = "confirm_no_button"
            )
        }
    }
}

/**
 * Lembar pemeriksaan transaksi hasil pembacaan AI.
 *
 * Semua isian selalu terbuka dan berlabel. Sebelumnya kartu ini punya mode
 * ringkas/Ubah yang harus diketuk dulu, isiannya cuma ditandai ikon tanpa teks,
 * dan jenis transaksi ditandai satu chip yang tampak seperti label padahal bisa
 * ditekan. Sekarang bentuknya mengikuti form transaksi di aplikasi: label di
 * atas tiap isian, nominal paling menonjol, pemilih jenis dua pil terbagi rata.
 */
@Composable
private fun PendingTransactionFields(
    pending: ExtractionResult,
    viewModel: ChatViewModel,
    onPickDate: () -> Unit
) {
    val isIncome = pending.type?.lowercase() == "income" || pending.type?.lowercase() == "pemasukan"
    val incomeCategories by viewModel.incomeCategories.collectAsState()
    val expenseCategories by viewModel.expenseCategories.collectAsState()
    val cats = if (isIncome) incomeCategories else expenseCategories

    Column(
        modifier = Modifier.fillMaxWidth().testTag("inline_edit_transaction_card"),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        // Jenis: dua pilihan terbagi rata, yang aktif terlihat jelas.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            EditorialPill(
                text = "Pengeluaran",
                selected = !isIncome,
                onClick = { viewModel.updatePendingTransaction(pending.copy(type = "expense", category = expenseCategories.firstOrNull() ?: "Lainnya")) },
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.labelLarge,
                contentPadding = Spacing.sm
            )
            EditorialPill(
                text = "Pemasukan",
                selected = isIncome,
                onClick = { viewModel.updatePendingTransaction(pending.copy(type = "income", category = incomeCategories.firstOrNull() ?: "Lainnya")) },
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.labelLarge,
                contentPadding = Spacing.sm
            )
        }

        // Nominal jadi isian paling menonjol: angka serif besar di tengah.
        LabeledField(label = "Jumlah (Rp)") {
            val amtStr = if (pending.amount == null || pending.amount == 0L) "" else pending.amount.toString()
            var amtFieldValue by remember {
                val initial = FormatUtils.formatInputNumber(amtStr)
                mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
            }
            LaunchedEffect(amtStr) {
                val expected = FormatUtils.formatInputNumber(amtStr)
                if (amtFieldValue.text != expected) {
                    amtFieldValue = TextFieldValue(expected, TextRange(expected.length))
                }
            }
            BasicTextField(
                value = amtFieldValue,
                onValueChange = { field ->
                    FormatUtils.formatAmountInput(field, previous = amtFieldValue)?.let { next ->
                        amtFieldValue = next
                        viewModel.updatePendingTransaction(
                            pending.copy(
                                amount = FormatUtils.amountDigits(next.text).toLongOrNull() ?: 0L
                            )
                        )
                    } ?: run {
                        amtFieldValue = TextFieldValue("")
                        viewModel.updatePendingTransaction(pending.copy(amount = 0L))
                    }
                },
                textStyle = MaterialTheme.typography.displaySmall.copy(color = Ink, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(BurntOrange),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                // Nomor kosong tetap butuh penanda, kalau tidak isiannya
                // kelihatan seperti garis kosong tanpa arti.
                decorationBox = { isian ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (amtFieldValue.text.isEmpty()) {
                            Text(
                                text = "0",
                                style = MaterialTheme.typography.displaySmall.copy(color = InkMuted)
                            )
                        }
                        isian()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Spacing.xs)
                    .testTag("pending_transaction_amount_input")
            )
        }

        DashedDivider()

        // Urutan isian detail: deskripsi - kategori - tanggal - catatan.
        LabeledField(label = "Nama transaksi") {
            EditorialTextField(
                value = pending.description ?: "",
                onValueChange = { if (it.length <= 20) viewModel.updatePendingTransaction(pending.copy(description = it)) },
                placeholder = "cth: Beli eskrim",
                testTag = "pending_transaction_description_input"
            )
        }

        ChatReviewCategoryField(
            category = pending.category.orEmpty(),
            categories = cats,
            testTag = "pending_transaction_category_field",
            type = if (isIncome) "income" else "expense",
            onCategory = { viewModel.updatePendingTransaction(pending.copy(category = it)) }
        )

        LabeledField(label = "Tanggal") {
            TapField(
                text = FormatUtils.formatDate(pending.date ?: System.currentTimeMillis()),
                onClick = onPickDate,
                testTag = "pending_transaction_date_field"
            )
        }

        LabeledField(label = "Catatan (opsional)") {
            EditorialTextField(
                value = pending.notes ?: "",
                onValueChange = { if (it.length <= 100) viewModel.updatePendingTransaction(pending.copy(notes = it)) },
                placeholder = "Ketik catatan",
                testTag = "pending_transaction_notes_input"
            )
        }
    }
}

/**
 * Lembar pemeriksaan hasil pindai struk.
 *
 * Sama seperti lembar transaksi: selalu terbuka, tiap isian berlabel. Tiap
 * kelompok belanja tetap bisa dibuka-tutup karena struk bisa berisi banyak
 * kelompok, tapi kepala kelompoknya sekarang menampilkan kategori dan nominal
 * sekaligus supaya tidak perlu dibuka untuk tahu isinya.
 */
@Composable
private fun PendingReceiptSheet(
    receipt: ParsedReceipt,
    viewModel: ChatViewModel,
    onPickDate: () -> Unit
) {
    val expenseCategories by viewModel.expenseCategories.collectAsState()
    val incomeCategories by viewModel.incomeCategories.collectAsState()
    var expandedGroups by remember { mutableStateOf(setOf<Int>()) }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("receipt_edit_card"),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Text("Total yang akan dicatat", style = MaterialTheme.typography.bodySmall, color = InkMuted)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Text(
                FormatUtils.formatRupiah(receipt.total),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineLarge,
                color = Ink
            )
            Text(
                "${receipt.grouped.size} transaksi",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted
            )
        }
        if (receipt.requiresTotalReview) {
            Text(
                "Nominal pada struk berbeda dari jumlah rincian atau pembayaran tunai. Periksa sebelum menyimpan.",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted
            )
        }
        HairlineDivider()

        val titleField: @Composable () -> Unit = {
            LabeledField(label = "Nama struk") {
                EditorialTextField(
                    value = receipt.title,
                    onValueChange = { viewModel.updatePendingReceipt(receipt.copy(title = it)) },
                    placeholder = "cth: Indomaret",
                    testTag = "receipt_title_input"
                )
            }
        }
        val dateField: @Composable () -> Unit = {
            LabeledField(label = "Tanggal") {
                TapField(
                    text = FormatUtils.formatDate(receipt.dateMillis),
                    onClick = onPickDate,
                    testTag = "receipt_date_field"
                )
            }
        }
        val fontScale = LocalDensity.current.fontScale
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 310.dp && fontScale <= 1.3f) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Box(Modifier.weight(1f)) { titleField() }
                    Box(Modifier.weight(1f)) { dateField() }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    titleField()
                    dateField()
                }
            }
        }

        Text(
            "Rincian transaksi",
            style = MaterialTheme.typography.titleMedium,
            color = Ink,
            modifier = Modifier.semantics { heading() }
        )
        Column {
            HairlineDivider()
            receipt.grouped.forEachIndexed { index, grp ->
                val isExpanded = expandedGroups.contains(index)
                val isItemIncome = grp.type.lowercase() == "income" || grp.type.lowercase() == "pemasukan"
                val itemCats = if (isItemIncome) incomeCategories else expenseCategories

                Column(
                    modifier = Modifier
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    // Kepala kelompok: kategori + nominal, sekaligus tombol
                    // buka-tutup. Tanpa dibuka, isinya sudah terbaca.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = if (isExpanded) "Tutup rincian" else "Ubah rincian"
                            ) {
                                expandedGroups = if (isExpanded) expandedGroups - index else expandedGroups + index
                            }
                            .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = grp.category.ifBlank { "Tanpa kategori" },
                                style = MaterialTheme.typography.titleSmall,
                                color = Ink
                            )
                            if (grp.description.isNotBlank()) {
                                Text(
                                    text = grp.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = FormatUtils.formatRupiah(grp.amount),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink
                        )
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp
                                else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = InkMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (isExpanded) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                        ) {
                            EditorialPill(
                                text = "Pengeluaran",
                                selected = !isItemIncome,
                                onClick = {
                                    val updated = receipt.grouped.toMutableList()
                                    updated[index] = grp.copy(type = "expense", category = expenseCategories.firstOrNull() ?: "Lainnya")
                                    viewModel.updatePendingReceipt(receipt.copy(grouped = updated))
                                },
                                modifier = Modifier.weight(1f),
                                textStyle = MaterialTheme.typography.labelLarge,
                                contentPadding = Spacing.sm
                            )
                            EditorialPill(
                                text = "Pemasukan",
                                selected = isItemIncome,
                                onClick = {
                                    val updated = receipt.grouped.toMutableList()
                                    updated[index] = grp.copy(type = "income", category = incomeCategories.firstOrNull() ?: "Lainnya")
                                    viewModel.updatePendingReceipt(receipt.copy(grouped = updated))
                                },
                                modifier = Modifier.weight(1f),
                                textStyle = MaterialTheme.typography.labelLarge,
                                contentPadding = Spacing.sm
                            )
                        }

                        ChatReviewCategoryField(
                            category = grp.category,
                            categories = itemCats,
                            testTag = "receipt_item_category_field_${index}",
                            type = if (isItemIncome) "income" else "expense",
                            onCategory = { category ->
                                val updated = receipt.grouped.toMutableList()
                                updated[index] = grp.copy(category = category)
                                viewModel.updatePendingReceipt(receipt.copy(grouped = updated))
                            }
                        )

                        LabeledField(label = "Jumlah (Rp)") {
                            EditorialNumberField(
                                value = if (grp.amount == 0L) "" else grp.amount.toString(),
                                onValueChange = { digits ->
                                    val updated = receipt.grouped.toMutableList()
                                    updated[index] = grp.copy(amount = digits.toLongOrNull() ?: 0L)
                                    viewModel.updatePendingReceipt(
                                        receipt.copy(grouped = updated)
                                    )
                                },
                                placeholder = "0",
                                testTag = "receipt_item_amount_input_$index"
                            )
                        }

                        LabeledField(label = "Nama transaksi") {
                            EditorialTextField(
                                value = grp.description,
                                onValueChange = { newValue ->
                                    if (newValue.length <= 20) {
                                        val updated = receipt.grouped.toMutableList()
                                        updated[index] = grp.copy(description = newValue)
                                        viewModel.updatePendingReceipt(receipt.copy(grouped = updated))
                                    }
                                },
                                placeholder = "cth: Susu UHT",
                                testTag = "receipt_item_description_input_$index"
                            )
                        }
                    }
                }
                HairlineDivider()
            }
        }
    }
}

/** Tombol keputusan lembar konfirmasi. Selalu terlihat, tidak ikut tergulir. */
@Composable
private fun ConfirmFooter(
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    confirmText: String,
    confirmTag: String,
    cancelTag: String
) {
    val shape = RoundedCornerShape(CornerRadius.md)
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(CreamRaised)
            .padding(horizontal = Spacing.card, vertical = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        FilledTonalButton(
            onClick = onCancel,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag(cancelTag),
            shape = shape,
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = CardCore, contentColor = Ink)
        ) {
            Text(if (cancelTag == "confirm_receipt_no_button") "Buang hasil" else "Batal", textAlign = TextAlign.Center)
        }
        Button(
            onClick = onConfirm,
            modifier = Modifier.weight(2f).heightIn(min = 48.dp).testTag(confirmTag),
            shape = shape,
            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Cream)
        ) {
            Text(confirmText, textAlign = TextAlign.Center)
        }
    }
}
