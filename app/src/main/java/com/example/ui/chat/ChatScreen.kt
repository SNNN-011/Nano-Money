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
import com.example.ui.common.BerandaCategoryPicker
import com.example.ui.common.CustomDatePickerDialog
import com.example.ui.components.DashedDivider
import com.example.ui.components.EditorialButton
import com.example.ui.components.EditorialDialog
import com.example.ui.components.EditorialNumberField
import com.example.ui.components.EditorialPill
import com.example.ui.components.EditorialTextField
import com.example.ui.components.HairlineDivider
import com.example.ui.components.LabeledField
import com.example.ui.components.NanoTabHeader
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
    modifier: Modifier = Modifier
) {
    MaterialTheme(typography = NanoTabTypography) {
        ChatScreenContent(viewModel = viewModel, modifier = modifier)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreenContent(
    viewModel: ChatViewModel,
    modifier: Modifier = Modifier
) {
    val messages by viewModel.messages.collectAsState()
    // Satu sumber kebenaran: bendera dari ViewModel, bukan hasil hitung ulang isi
    // daftar pesan (dulu keduanya bisa berbeda).
    val isAiProcessing by viewModel.isAiProcessing.collectAsState()
    val focusManager = LocalFocusManager.current
    val signedInUid by viewModel.signedInUid.collectAsState()
    var inputText by rememberSaveable(signedInUid) { mutableStateOf("") }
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
                        Toast.makeText(context, "Berhasil masuk untuk fitur AI!", Toast.LENGTH_SHORT).show()
                        FirebaseSyncHelper.syncFinancialRecordsWithFirestore(context)
                    } else {
                        Toast.makeText(context, "Gagal terhubung ke Firebase: ${firebaseResult.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: ApiException) {
                val statusCode = e.statusCode
                com.example.util.SecureLog.e("ChatScreen", "Google Sign-In failed: StatusCode=$statusCode", e)
                if (statusCode != 12501) { // 12501 is user canceled
                    Toast.makeText(context, "Gagal masuk: ${e.localizedMessage ?: statusCode}", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                com.example.util.SecureLog.e("ChatScreen", "Google Sign-In error", e)
                Toast.makeText(context, "Kesalahan: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    if (signedInUid == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.AccountCircle,
                contentDescription = "Perlu masuk",
                tint = BurntOrange,
                modifier = Modifier.size(80.dp)
            )
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = "Masuk untuk memakai AI",
                style = MaterialTheme.typography.headlineMedium,
                color = Ink
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Masuk dengan akun Google untuk memakai asisten AI di tab ini.",
                style = MaterialTheme.typography.bodyMedium,
                color = InkMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(32.dp))
            EditorialButton(
                text = "Masuk dengan Google",
                onClick = {
                    val client = com.example.util.GoogleDriveHelper.getGoogleSignInClient(context)
                    googleSignInLauncher.launch(client.signInIntent)
                },
                modifier = Modifier.fillMaxWidth(),
                expanded = true
            )
            if (com.example.util.ReleasePrivacy.hasPrivacyPolicy) {
                TextButton(onClick = { com.example.util.ReleasePrivacy.openPrivacyPolicy(context) }) {
                    Text("Kebijakan Privasi", color = InkMuted)
                }
            }
        }
        return
    }

    var showSourceSelector by rememberSaveable(signedInUid) { mutableStateOf(false) }
    var showPendingDatePicker by rememberSaveable { mutableStateOf(false) }
    var showReceiptDatePicker by rememberSaveable { mutableStateOf(false) }
    var showModelInfo by rememberSaveable { mutableStateOf(false) }
    var showAiCloudConsent by remember(signedInUid) { mutableStateOf(false) }
    var pendingCloudAction by remember(signedInUid) { mutableStateOf<(() -> Unit)?>(null) }
    var consentRefresh by remember { mutableIntStateOf(0) }

    val engineMode by viewModel.engineMode.collectAsState()
    val modelState by viewModel.modelState.collectAsState()
    val hasCloudConsent = remember(consentRefresh, signedInUid) { viewModel.hasAiCloudConsent() }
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
                        !available -> Toast.makeText(context, "AI Cloud belum tersedia. Periksa koneksi dan coba lagi nanti.", Toast.LENGTH_LONG).show()
                        viewModel.hasAiCloudConsent() -> action()
                        else -> {
                            shownPolicy = CloudRoutes.identity(uid)
                            pendingCloudAction = action
                            showAiCloudConsent = true
                        }
                    }
                } finally { checking = false }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        bitmap?.let {
            try {
                val maxDimension = 2048
                val scale = minOf(
                    maxDimension / it.width.toFloat(),
                    maxDimension / it.height.toFloat(),
                    1f
                )
                val scaledBitmap = if (scale < 1f) {
                    Bitmap.createScaledBitmap(it, (it.width * scale).toInt(), (it.height * scale).toInt(), true)
                } else {
                    it
                }
                val softwareBitmap = scaledBitmap.copy(Bitmap.Config.ARGB_8888, false)
                viewModel.scanReceipt(softwareBitmap)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    var decodingReceipt by remember(signedInUid) { mutableStateOf(false) }
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { selected ->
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
                            context.contentResolver.openInputStream(selected)?.use { stream ->
                                android.graphics.BitmapFactory.decodeStream(stream, null, decodeOptions)
                            } ?: throw IllegalStateException("Gagal memuat gambar.")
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
                    viewModel.scanReceipt(bitmap)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    com.example.util.SecureLog.e("ChatScreen", "Gagal membuka foto struk", e)
                } finally {
                    decodingReceipt = false
                }
            }
        }
    }

    if (showModelInfo) {
        NanoAiModeDialog(
            engineMode = engineMode,
            cloudAvailable = viewModel.isAiCloudAvailable(),
            modelState = modelState,
            onSelect = viewModel::setEngine,
            onDownload = viewModel::downloadModel,
            onCancelDownload = viewModel::cancelDownload,
            onDismiss = { showModelInfo = false }
        )
    }

    if (showAiCloudConsent) {
        AiCloudConsentDialog(
            providerNames = cloudProviders,
            notice = CloudRoutes.current(uid)?.notice.orEmpty(),
            onAllow = {
                if (!checking) {
                    val action = pendingCloudAction
                    val expectedPolicy = shownPolicy
                    pendingCloudAction = null
                    showAiCloudConsent = false
                    checking = true
                    coroutineScope.launch {
                        try {
                            val saved = viewModel.grantCloud(uid, expectedPolicy)
                            consentRefresh++
                            if (saved && expectedPolicy == CloudRoutes.identity(uid) &&
                                viewModel.signedInUid.value == uid && viewModel.hasAiCloudConsent()) {
                                action?.invoke()
                            } else {
                                Toast.makeText(context, "Izin belum dikonfirmasi server. Transaksi tidak dikirim.", Toast.LENGTH_LONG).show()
                            }
                        } finally { checking = false }
                    }
                }
            },
            onCancel = {
                showAiCloudConsent = false
                pendingCloudAction = null
            }
        )
    }

    if (showSourceSelector) {
        ReceiptPhotoDialog(
            onDismiss = { showSourceSelector = false },
            onTakePhoto = {
                showSourceSelector = false
                cameraLauncher.launch(null)
            },
            onChoosePhoto = {
                showSourceSelector = false
                imagePickerLauncher.launch("image/*")
            }
        )
    }

    val pendingConfirmation by viewModel.pendingConfirmation.collectAsState()
    var reviewGeneration by remember { mutableIntStateOf(0) }
    pendingConfirmation?.let { pending ->
        key(reviewGeneration) {
            TransactionReviewBottomSheet(
                onCancel = {
                    reviewGeneration++
                    showPendingDatePicker = false
                    viewModel.cancelPendingTransaction()
                },
                onConfirm = {
                    reviewGeneration++
                    showPendingDatePicker = false
                    viewModel.confirmPendingTransaction()
                }
            ) {
                PendingTransactionFields(
                    pending = pending,
                    viewModel = viewModel,
                    onPickDate = { showPendingDatePicker = true }
                )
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
    val reviewingReceipt = pendingConfirmation == null && pendingReceiptConfirmation != null
    val composerEnabled = !hasPending && !isAiProcessing && !checking && !decodingReceipt
    val openPhotoDialog: () -> Unit = {
        focusManager.clearFocus()
        runWithCloudConsent { showSourceSelector = true }
    }

    val submitText: () -> Unit = {
        if (inputText.trim().isNotEmpty() && composerEnabled) {
            val text = inputText
            val send = {
                viewModel.sendMessage(text)
                inputText = ""
                focusManager.clearFocus()
            }
            if (engineMode == LocalAiConfig.ENGINE_LOCAL) send() else runWithCloudConsent(send)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Cream
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .windowInsetsPadding(WindowInsets.ime)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg)
                    .padding(top = Spacing.lg)
            ) {
                if (reviewingReceipt) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = viewModel::cancelPendingReceipt) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = Ink)
                        }
                        Text(
                            text = "Periksa struk",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Ink,
                            modifier = Modifier.semantics { heading() }
                        )
                    }
                    HairlineDivider()
                } else {
                    NanoTabHeader(title = "Chat")
                    val usingLocalAi = engineMode == LocalAiConfig.ENGINE_LOCAL
                    val cloudAvailable = viewModel.isAiCloudAvailable()
                    val ready = usingLocalAi || (cloudAvailable && hasCloudConsent)
                    val status = when {
                        usingLocalAi && ready -> "AI lokal siap"
                        usingLocalAi -> "AI lokal belum siap"
                        checking -> "Memeriksa penyedia…"
                        !cloudAvailable -> "AI Cloud belum tersedia"
                        !hasCloudConsent -> "AI Cloud menunggu izin"
                        else -> cloudProviders.firstOrNull() ?: "AI Cloud siap"
                    }
                    val statusColor = if (ready) ForestGreen else InkMuted
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        Box(
                            Modifier.size(36.dp).background(Ink, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.SmartToy, contentDescription = null, tint = Cream,
                                modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            Text("Catbit AI", style = MaterialTheme.typography.titleMedium, color = Ink)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                            ) {
                                Box(Modifier.size(6.dp).background(statusColor, CircleShape))
                                Text(status, style = MaterialTheme.typography.bodySmall, color = statusColor)
                            }
                        }
                        IconButton(onClick = {
                            focusManager.clearFocus()
                            showModelInfo = true
                        }, modifier = Modifier.testTag("nano_ai_info_button")) {
                            Icon(Icons.Outlined.Info, contentDescription = "Info Catbit AI", tint = InkMuted)
                        }
                    }
                    val pendingRevoke = viewModel.withdrawalPending(uid)
                    val canWithdraw = viewModel.canWithdraw(uid)
                    if (cloudAvailable || canWithdraw) {
                        TextButton(
                            onClick = {
                                if (canWithdraw) {
                                    pendingCloudAction = null
                                    val blocked = viewModel.blockCloud(uid)
                                    consentRefresh++
                                    checking = true
                                    coroutineScope.launch {
                                        try {
                                            val synced = blocked && viewModel.syncWithdrawal(uid)
                                            consentRefresh++
                                            val message = if (synced) "Izin AI Cloud dicabut."
                                                else "AI diblokir di HP ini. Buka Chat saat online untuk menyelesaikan pencabutan."
                                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                        } finally { checking = false }
                                    }
                                } else {
                                    runWithCloudConsent {}
                                }
                            },
                            enabled = !checking && !isAiProcessing,
                            modifier = Modifier.align(Alignment.End).testTag("ai_cloud_consent_button")
                        ) {
                            Text(when {
                                pendingRevoke -> "Sinkronkan pencabutan izin"
                                canWithdraw -> "Cabut izin AI Cloud"
                                else -> "Izin AI Cloud"
                            }, color = InkMuted)
                        }
                    }
                    HairlineDivider()
                }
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
                    val count = receipt.grouped.count { it.amount > 0 }
                    ConfirmFooter(
                        onCancel = viewModel::cancelPendingReceipt,
                        onConfirm = viewModel::confirmPendingReceipt,
                        confirmText = if (count <= 1) "Simpan transaksi" else "Simpan ${count} transaksi",
                        confirmTag = "confirm_receipt_yes_button",
                        cancelTag = "confirm_receipt_no_button"
                    )
                }
            } else {
                ChatMessageList(
                    messages = messages,
                    isAiProcessing = isAiProcessing,
                    listState = listState,
                    onCancelProcessing = viewModel::cancelAiProcessing,
                    onRetryMessage = { failed ->
                        val retry = { viewModel.retryMessage(failed) }
                        if (engineMode == LocalAiConfig.ENGINE_LOCAL) retry() else runWithCloudConsent(retry)
                    },
                    onChooseReceiptPhoto = openPhotoDialog,
                    cloudAvailable = viewModel.isAiCloudAvailable(),
                    modifier = Modifier.weight(1f)
                )
            }

            if (!reviewingReceipt) {
                HairlineDivider()

                // Input Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CreamRaised)
                        .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    if (viewModel.isAiCloudAvailable()) IconButton(
                        onClick = openPhotoDialog,
                        enabled = composerEnabled,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(CornerRadius.md))
                            .background(Hairline)
                            .testTag("chat_receipt_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoCamera,
                            contentDescription = "Tambahkan foto struk",
                            tint = if (composerEnabled) Ink else InkMuted
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        enabled = composerEnabled,
                        placeholder = {
                            val isScanning = decodingReceipt || messages.any { it is ChatMessage.ScanningReceiptIndicator }
                            val placeholderText = when {
                                isAiProcessing && isScanning -> "Menganalisis struk"
                                isAiProcessing -> "AI sedang memproses"
                                else -> "Tulis transaksi…"
                            }
                            Text(
                                placeholderText,
                                color = InkMuted,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_input_field"),
                        // Gaya kolom isian editorial: latar krem, bingkai rambut yang
                        // menyala jingga saat fokus, sama seperti kolom di dialog.
                        colors = editorialFieldColors(),
                        shape = RoundedCornerShape(CornerRadius.md),
                        maxLines = 3,
                        keyboardOptions = KeyboardOptions(
                            imeAction = ImeAction.Send
                        ),
                        keyboardActions = KeyboardActions(
                            onSend = { submitText() }
                        )
                    )

                    IconButton(
                        onClick = { submitText() },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(CornerRadius.md))
                            .background(
                                if (inputText.trim().isEmpty() || !composerEnabled) {
                                    Hairline
                                } else {
                                    Ink
                                }
                            )
                            .testTag("chat_send_button"),
                        enabled = composerEnabled && inputText.trim().isNotEmpty()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Kirim",
                            tint = if (inputText.trim().isEmpty() || !composerEnabled) {
                                InkMuted
                            } else {
                                Cream
                            }
                        )
                    }
                }
            }
        }
    }
}



@Composable
private fun AiCloudConsentDialog(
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
                    "Izinkan AI Cloud?",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Ink,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    "Catbit akan mengirim teks transaksi, konteks klarifikasi, dan kategori yang relevan. " +
                        "Foto struk diproses di cloud meski mode teks lokal dipilih. Tutupi data pribadi dan nomor rekening sebelum mengirim.",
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
                    Text("Persetujuan bersifat sukarela dan berlaku maksimal 12 bulan. Server menyimpan bukti per akun berupa versi kebijakan, waktu izin, serta waktu dan alasan berakhirnya izin. Riwayat dihapus setelah 90 hari. Bukti tidak memuat isi chat, foto atau transaksi. Cabut izin dari Chat. Jika offline, buka kembali Chat saat terhubung untuk menyinkronkan pencabutan.", color = InkMuted)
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
                ) { Text("Izinkan dan lanjutkan") }
            }
        }
    }
}

@Composable
internal fun NanoAiModeDialog(
    engineMode: String,
    modelState: ModelState,
    cloudAvailable: Boolean = true,
    onSelect: (String) -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    val localSelected = engineMode == LocalAiConfig.ENGINE_LOCAL
    EditorialDialog(onDismissRequest = onDismiss) {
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
                Text("Mode Catbit AI", style = MaterialTheme.typography.headlineSmall, color = Ink,
                    modifier = Modifier.semantics { heading() })
                Text(if (cloudAvailable) "Pilih cara Catbit AI membaca transaksi." else "AI Cloud dan foto struk belum tersedia. Teks diproses di perangkat.", style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    if (cloudAvailable) NanoAiModeOption(
                        "AI Cloud", "Butuh internet. Bisa membaca foto struk.",
                        !localSelected
                    ) { onSelect(LocalAiConfig.ENGINE_CLOUD) }
                    NanoAiModeOption(
                        "AI Lokal", "Teks saja. IndoBERT tersedia langsung di perangkat.",
                        localSelected
                    ) { onSelect(LocalAiConfig.ENGINE_LOCAL) }
                }
                if (localSelected || modelState is ModelState.Downloading || modelState is ModelState.Verifying) {
                    when (modelState) {
                        is ModelState.Ready -> {
                            Text("IndoBERT Lite · v" + modelState.version, color = ForestGreen)
                            if (modelState.message.isNotBlank()) Text(modelState.message, color = InkMuted)
                            TextButton(onClick = onDownload) { Text("Cek pembaruan model", color = Ink) }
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
                        ModelState.Verifying -> Text("Memeriksa model", color = InkMuted)
                    }
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("model_info_understand_button"),
                    shape = RoundedCornerShape(CornerRadius.sm),
                    colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Cream)
                ) { Text("Tutup") }
            }
        }
    }
}

@Composable
private fun NanoAiModeOption(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(CornerRadius.md)
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(shape)
            .background(if (selected) CardCore else CreamRaised)
            .border(1.dp, if (selected) HairlineStrong else Hairline, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Ink)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = InkMuted)
        }
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = Ink, unselectedColor = InkMuted)
        )
    }
}

@Composable
internal fun ChatReviewCategoryField(
    category: String,
    categories: List<String>,
    testTag: String,
    onCategory: (String) -> Unit
) {
    var choosing by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LabeledField(label = "Kategori") {
        TapField(
            text = category.ifBlank { "Pilih kategori" },
            onClick = {
                focus.clearFocus()
                choosing = true
            },
            testTag = testTag
        )
    }
    if (choosing) {
        val options = categories.map { it to CategoryIconMapper.extractEmojiAndLabel(it).second }
        val current = CategoryIconMapper.extractEmojiAndLabel(category).second
        val selected = options.firstOrNull { it.first == category }
            ?: options.firstOrNull { it.second.equals(current, ignoreCase = true) }
        EditorialDialog(onDismissRequest = { choosing = false }) {
            BerandaCategoryPicker(
                title = "Pilih kategori",
                options = options,
                selectedKeys = setOfNotNull(selected?.first),
                multiple = false,
                onSelect = { key, _ ->
                    choosing = false
                    onCategory(CategoryIconMapper.extractEmojiAndLabel(key).second)
                },
                actionLabel = "Batal",
                onAction = { choosing = false }
            )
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
    modifier: Modifier = Modifier
) {
    LaunchedEffect(messages.size, isAiProcessing) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size + if (isAiProcessing) 1 else 0)
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.md)
            .testTag("chat_messages_list"),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        contentPadding = PaddingValues(top = Spacing.lg, bottom = Spacing.lg)
    ) {
        item(key = "chat_greeting") {
            AiMessageBubble(
                text = "Halo! Coba tulis ‘beli es krim 5 ribu’." +
                    (if (cloudAvailable) " Kamu juga bisa memindai struk lewat AI Cloud." else "") +
                    " Hasil AI bisa salah. Periksa sebelum menyimpan.",
                record = null
            )
        }
        items(messages) { message ->
            when (message) {
                is ChatMessage.UserMessage -> {
                    UserMessageBubble(text = message.text)
                }
                is ChatMessage.UserImageMessage -> {
                    UserImageMessageBubble(bitmap = message.bitmap)
                }
                is ChatMessage.AiMessage -> {
                    AiMessageBubble(
                        text = message.text,
                        record = message.record,
                        isError = message.isError,
                        // Tombol "Coba lagi" hanya untuk kegagalan yang
                        // teks aslinya masih tersimpan.
                        onRetry = message.retryText?.let { { onRetryMessage(message) } }
                    )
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
                is ChatMessage.ReceiptSaved -> ReceiptStatusCard(
                    title = "Struk tersimpan",
                    detail = "${message.count} transaksi",
                    success = true,
                    receiptTitle = message.title,
                    receiptTotal = message.total
                )
            }
        }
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
                onClick = { viewModel.updatePendingTransaction(pending.copy(type = "expense")) },
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.labelLarge,
                contentPadding = Spacing.sm
            )
            EditorialPill(
                text = "Pemasukan",
                selected = isIncome,
                onClick = { viewModel.updatePendingTransaction(pending.copy(type = "income")) },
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
                    FormatUtils.formatAmountInput(field)?.let { next ->
                        amtFieldValue = next
                        viewModel.updatePendingTransaction(
                            pending.copy(
                                amount = FormatUtils.amountDigits(next.text).toLongOrNull() ?: 0L
                            )
                        )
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
        LabeledField(label = "Deskripsi") {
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
                "${receipt.grouped.size} kelompok",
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
                                    updated[index] = grp.copy(type = "expense")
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
                                    updated[index] = grp.copy(type = "income")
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

                        LabeledField(label = "Deskripsi") {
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
            Text("Batal", textAlign = TextAlign.Center)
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
