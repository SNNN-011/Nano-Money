package com.example.ui.chat

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.data.remote.CloudRoutes
import com.example.data.remote.ConsentClient
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AppDatabase
import com.example.data.CategoryRepository
import com.example.data.FinancialRecord
import com.example.data.FinancialRecordRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException

import android.graphics.Bitmap
import com.example.domain.receiptGroupTotal
import com.example.domain.ParsedReceipt
import com.example.domain.AmountReader
import com.example.domain.CategoryResolver
import com.example.domain.TransactionCorrector
import com.example.data.remote.ExtractionResult
import com.example.ui.config.AiModelConfig
import com.example.ui.config.FormatUtils

sealed class ChatMessage {
    data class UserMessage(val text: String) : ChatMessage()
    data class UserImageMessage(val bitmap: Bitmap) : ChatMessage()
    data class AiMessage(
        val text: String,
        val record: FinancialRecord? = null,
        /** True kalau pesan ini pemberitahuan kegagalan, bukan jawaban AI. */
        val isError: Boolean = false,
        /** Teks user yang bisa dikirim ulang lewat tombol "Coba lagi". */
        val retryText: String? = null
    ) : ChatMessage()
    object TypingIndicator : ChatMessage()
    object ScanningReceiptIndicator : ChatMessage()
    data class ReceiptError(val message: String) : ChatMessage()
    data class ReceiptSaved(val title: String, val count: Int, val total: Long) : ChatMessage()
}

class ChatViewModel(
    private val application: Application,
    private val repository: FinancialRecordRepository
) : ViewModel() {

    private val prefs = com.example.util.SecurePrefsHelper.getEncryptedPrefs(application, "financial_tracker_prefs")
    private val aiCloudConsentPrefs = com.example.util.SecurePrefsHelper.getEncryptedPrefs(application, "ai_cloud_consent_prefs")

    fun aiCloudProviderNames(): List<String> =
        listOfNotNull(CloudRoutes.current(firebaseAuth?.currentUser?.uid)?.label)

    fun isAiCloudAvailable(): Boolean = CloudRoutes.current(firebaseAuth?.currentUser?.uid) != null

    fun hasAiCloudConsent(): Boolean = AiCloudConsent.isGranted(
        aiCloudConsentPrefs.getString("consent_identity", null),
        firebaseAuth?.currentUser?.uid,
        CloudRoutes.identity(firebaseAuth?.currentUser?.uid),
        BuildConfig.GEMINI_BASE_URL
    )

    fun withdrawalPending(uid: String) = ConsentClient.pending(aiCloudConsentPrefs, uid)

    private var remoteConsentUid: String? = null

    fun canWithdraw(uid: String): Boolean {
        val stored = aiCloudConsentPrefs.getString("consent_identity", null)
        return remoteConsentUid == uid || withdrawalPending(uid) || stored?.startsWith("v2:" + BuildConfig.AI_POLICY + ":" + uid + ":") == true
    }

    suspend fun refreshConsent(uid: String): Boolean {
        if (BuildConfig.FLAVOR == "staging") return CloudRoutes.refresh(uid)
        if (!ConsentClient.syncWithdrawal(aiCloudConsentPrefs, uid)) return false
        val available = CloudRoutes.refresh(uid)
        if (firebaseAuth?.currentUser?.uid != uid) return false
        val status = ConsentClient.status(uid) ?: return false
        if (firebaseAuth?.currentUser?.uid != uid || !status.has("current")) return false
        val active = status.optJSONObject("current")
        remoteConsentUid = if (active == null) null else uid
        if (!available) return false
        if (active?.optString("policy") != CloudRoutes.identity(uid) && hasAiCloudConsent()) {
            aiCloudConsentPrefs.edit().remove("consent_identity").apply()
        }
        return true
    }

    suspend fun grantCloud(uid: String, shownPolicy: String): Boolean {
        if (firebaseAuth?.currentUser?.uid != uid || CloudRoutes.identity(uid) != shownPolicy) return false
        val identity = cloudConsentIdentity() ?: return false
        if (BuildConfig.FLAVOR == "staging") {
            return aiCloudConsentPrefs.edit().putString("consent_identity", identity).commit()
        }
        return ConsentClient.grant(aiCloudConsentPrefs, uid, shownPolicy, identity)
    }

    fun blockCloud(uid: String): Boolean {
        if (firebaseAuth?.currentUser?.uid != uid) return false
        if (BuildConfig.FLAVOR == "staging") return aiCloudConsentPrefs.edit().remove("consent_identity").commit()
        remoteConsentUid = null
        return ConsentClient.blockLocally(aiCloudConsentPrefs, uid)
    }

    suspend fun syncWithdrawal(uid: String) = ConsentClient.syncWithdrawal(aiCloudConsentPrefs, uid)

    private fun cloudConsentIdentity(): String? = AiCloudConsent.identity(
        firebaseAuth?.currentUser?.uid,
        CloudRoutes.identity(firebaseAuth?.currentUser?.uid),
        BuildConfig.GEMINI_BASE_URL
    )

    /**
     * Kategori dibaca dari tabel Room, bukan dari string CSV di prefs.
     *
     * Sebelumnya tiap layar menyimpan daftarnya sendiri-sendiri di prefs, sehingga
     * kategori yang ditambah lewat chat tidak terkirim ke cloud dan tidak muncul
     * di perangkat lain. Sekarang semuanya lewat [CategoryRepository].
     */
    private val categoryRepository = CategoryRepository(
        AppDatabase.getDatabase(application).categoryDao(),
        prefs
    )

    /**
     * Daftar kategori yang dikirim ke AI dan dipakai untuk pencocokan.
     *
     * WAJIB [SharingStarted.Eagerly], bukan WhileSubscribed. Aliran ini dibaca
     * lewat `.value` dari beberapa tempat yang bukan composable -- saat membangun
     * prompt dan saat menyimpan transaksi. Dengan WhileSubscribed,
     * aliran hanya hidup selama ada collector, dan collector-nya yang ada
     * (dialog konfirmasi) hanya tersusun ketika dialog itu terbuka. Akibatnya
     * saat chat biasa, `.value` selalu kosong: prompt terkirim dengan
     * "Daftar expense: []" dan AI tidak pernah melihat kategori milik user.
     *
     * Jangan dikembalikan ke WhileSubscribed tanpa menaikkan juga semua tempat
     * yang membacanya ke collector.
     */
    val incomeCategories: StateFlow<List<String>> = categoryRepository.observeByType("income")
        .map { list -> list.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val expenseCategories: StateFlow<List<String>> = categoryRepository.observeByType("expense")
        .map { list -> list.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ---- Engine AI lokal Qwen3 (hasil fine-tune, GGUF via llama.cpp) ----

    private val downloadManager = com.example.data.local.ModelDownloadManager(application)
    val modelState: StateFlow<com.example.data.local.ModelState> = downloadManager.state

    private val qwenEngineLazy = lazy { com.example.data.local.Qwen3Engine(downloadManager.modelFile) }
    private val qwenEngine: com.example.data.local.Qwen3Engine by qwenEngineLazy
    private val qwenParser by lazy { com.example.domain.Qwen3TransactionParser(qwenEngine) }

    private val _engineMode = MutableStateFlow(
        if (BuildConfig.FLAVOR == "production") com.example.ui.config.Qwen3Config.ENGINE_QWEN3
        else prefs.getString(com.example.ui.config.Qwen3Config.PREF_ENGINE, com.example.ui.config.Qwen3Config.ENGINE_GEMINI)
            ?: com.example.ui.config.Qwen3Config.ENGINE_GEMINI
    )
    val engineMode: StateFlow<String> = _engineMode.asStateFlow()

    private var downloadJob: Job? = null

    init {
        warmUpLocalEngineIfReady()
    }

    /**
     * Menyalakan model lokal lebih awal supaya pesan pertama user tidak menunggu
     * load 396 MB + prefill prompt sistem.
     *
     * Hanya jalan bila engine lokal dipilih, model sudah terunduh, dan perangkat
     * bukan kelas RAM rendah. Sengaja TIDAK lewat [sendMessage]: tidak ada bubble
     * chat, tidak ada indikator mengetik, dan [_isAiProcessing] tidak disentuh.
     *
     * ponytail: satu warm-up per proses (ViewModel dibuat sekali per proses).
     * Kalau baterai jadi masalah, batasi lewat pref "terakhir pakai AI lokal".
     */
    private fun warmUpLocalEngineIfReady() {
        if (_engineMode.value != com.example.ui.config.Qwen3Config.ENGINE_QWEN3) return
        if (downloadManager.state.value !is com.example.data.local.ModelState.Ready) return
        if (isLowRamDevice()) return

        viewModelScope.launch {
            // Beri napas ke frame pertama dan pemuatan dashboard dulu.
            kotlinx.coroutines.delay(1_500)
            if (_engineMode.value != com.example.ui.config.Qwen3Config.ENGINE_QWEN3) return@launch
            if (_isAiProcessing.value) return@launch

            // Kategori dibaca langsung dari Room, bukan menunggu StateFlow:
            // prompt sistem memuat daftar kategori, dan kalau warm-up memakai
            // daftar kosong sementara pesan asli sudah terisi, cache prefix
            // putus di tengah blok sistem (terukur: cache 198/339 token).
            val income = activeCategories("income")
            val expense = activeCategories("expense")

            val started = System.currentTimeMillis()
            qwenParser.warmUp(income, expense)
            com.example.util.SecureLog.i(
                "ChatVM",
                "warm-up AI lokal ${System.currentTimeMillis() - started} ms"
            )
        }
    }

    /** RAM kelas rendah tidak sanggup menahan model ±0,8 GB selama app hidup. */
    private fun isLowRamDevice(): Boolean {
        val am = application.getSystemService(android.content.Context.ACTIVITY_SERVICE)
            as android.app.ActivityManager
        return am.isLowRamDevice || am.memoryClass < 256
    }

    /** Sisa transaksi dari jawaban array Qwen3; dikonfirmasi satu per satu. */
    private val _pendingQueue = MutableStateFlow<List<ExtractionResult>>(emptyList())
    private var queueUserText = ""
    private var queueTotal = 0

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _pendingClarificationContext = MutableStateFlow<String?>(null)
    val pendingClarificationContext: StateFlow<String?> = _pendingClarificationContext.asStateFlow()

    private val _clarificationAttempts = MutableStateFlow(0)
    val clarificationAttempts: StateFlow<Int> = _clarificationAttempts.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<ExtractionResult?>(null)
    val pendingConfirmation: StateFlow<ExtractionResult?> = _pendingConfirmation.asStateFlow()

    fun updatePendingTransaction(updated: ExtractionResult) {
        _pendingConfirmation.value = updated
    }

    fun confirmPendingTransaction() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        
        // Add user-like message to maintain conversational flow history
        val currentList = _messages.value.toMutableList()
        currentList.add(ChatMessage.UserMessage("Ya, simpan"))
        _messages.value = currentList

        viewModelScope.launch {
            saveAndConfirmTransaction(pending, "ya")
            advanceQueue()
        }
    }

    /** Lanjut ke transaksi berikutnya dari jawaban multi Qwen3, bila ada. */
    private suspend fun advanceQueue() {
        val queue = _pendingQueue.value
        if (queue.isEmpty()) return
        _pendingQueue.value = queue.drop(1)
        val position = queueTotal - queue.size + 1
        showConfirmation(queue.first(), queueUserText, position = position, total = queueTotal)
    }

    fun cancelPendingTransaction() {
        _pendingConfirmation.value = null

        // Konteks klarifikasi ikut dibuang: kalau tidak, pesan berikutnya masih
        // dibaca AI sebagai lanjutan percakapan lama yang sudah dibatalkan user.
        _pendingClarificationContext.value = null
        _clarificationAttempts.value = 0

        // Add user-like message to maintain conversational flow history
        val currentList = _messages.value.toMutableList()
        currentList.add(ChatMessage.UserMessage("Batal"))
        _messages.value = currentList

        addAiMessage("Oke, transaksi dibatalkan.")

        // Multi transaksi (Qwen3): batal satu item, lanjut menawarkan item berikutnya.
        if (_pendingQueue.value.isNotEmpty()) {
            viewModelScope.launch { advanceQueue() }
        }
    }

    /** Nilai lama "gemini" menandai mode cloud, terlepas dari penyedia. */
    fun setEngine(mode: String) {
        val cfg = com.example.ui.config.Qwen3Config
        if (mode == cfg.ENGINE_GEMINI && !isAiCloudAvailable()) return
        if (mode != cfg.ENGINE_GEMINI && mode != cfg.ENGINE_QWEN3) return
        prefs.edit().putString(cfg.PREF_ENGINE, mode).apply()
        _engineMode.value = mode
        // Pindah ke cloud: bebaskan RAM model lokal bila sedang ter-load.
        if (mode == cfg.ENGINE_GEMINI && qwenEngineLazy.isInitialized()) {
            viewModelScope.launch { qwenEngine.unload() }
        }
    }

    fun downloadModel() {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch { downloadManager.download() }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    fun deleteModel() {
        viewModelScope.launch {
            if (qwenEngineLazy.isInitialized()) qwenEngine.unload()
            downloadManager.deleteModel()
        }
    }

    private val _pendingReceiptConfirmation = MutableStateFlow<ParsedReceipt?>(null)
    val pendingReceiptConfirmation: StateFlow<ParsedReceipt?> = _pendingReceiptConfirmation.asStateFlow()

    fun updatePendingReceipt(updated: ParsedReceipt) {
        if (savingReceipt) return
        _receiptSaveError.value = null
        _pendingReceiptConfirmation.value = updated.copy(total = receiptGroupTotal(updated.grouped))
    }

    private var lastRequestTime = 0L
    private val _isAiProcessing = MutableStateFlow(false)
    val isAiProcessing: StateFlow<Boolean> = _isAiProcessing.asStateFlow()

    /** Job AI yang sedang berjalan; disimpan supaya bisa dibatalkan user. */
    private var aiJob: Job? = null

    /**
     * Membatalkan permintaan AI yang sedang berjalan (tombol "Batalkan" di layar chat).
     * Pembatalan menjalar lewat CancellationException sampai panggilan HTTP.
     */
    fun cancelAiProcessing() {
        if (!_isAiProcessing.value) return
        aiJob?.cancel()
        aiJob = null
        _isAiProcessing.value = false
        lastRequestTime = 0L
        removeTypingIndicator()
        addAiMessage("Permintaan AI dibatalkan.")
    }

    /**
     * Thumbnail untuk bubble chat; bitmap asli (sampai 2048 px) tidak boleh ikut
     * tersimpan.
     *
     * 768 px, bukan 160 px seperti sebelumnya: gelembung menampilkan gambar
     * sampai 250 dp, dan di layar berkerapatan 3x itu butuh sekitar 750 px.
     * Dengan 160 px gambar di-zoom lebih dari 4x sehingga terlihat pecah.
     * 768 px ARGB_8888 kira-kira 1,8 MB per foto -- jauh di bawah 12-16 MB
     * bitmap asli yang dulu membuat aplikasi kehabisan memori.
     */
    private fun createThumbnail(source: Bitmap): Bitmap {
        val maxDimension = 768
        val scale = minOf(
            maxDimension / source.width.toFloat(),
            maxDimension / source.height.toFloat(),
            1f
        )
        return if (scale < 1f) {
            Bitmap.createScaledBitmap(
                source,
                (source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            source
        }
    }

    private val receiptUseCase = com.example.domain.ReceiptParserUseCase()

    fun scanReceipt(bitmap: Bitmap) {
        if (!hasAiCloudConsent()) {
            if (!bitmap.isRecycled) bitmap.recycle()
            _messages.value += ChatMessage.ReceiptError(
                if (isAiCloudAvailable()) "Izin AI Cloud diperlukan untuk mengirim foto struk."
                else "AI Cloud belum tersedia. Foto struk tidak dikirim."
            )
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastRequestTime < 600L || _isAiProcessing.value) {
            if (!bitmap.isRecycled) bitmap.recycle()
            return
        }
        lastRequestTime = now
        _isAiProcessing.value = true

        // Bubble chat hanya menyimpan thumbnail: chatViewModel ber-scope Activity,
        // sedangkan bitmap struk ≤2048x2048 ARGB_8888 bisa 12–16 MB per foto dan
        // dulu menumpuk sampai OOM.
        val thumbnail = createThumbnail(bitmap)

        // Tampilkan scanning receipt indicator
        val currentList = _messages.value.toMutableList()
        currentList.add(ChatMessage.UserImageMessage(thumbnail))
        _messages.value = currentList

        val listWithTyping = _messages.value.toMutableList()
        listWithTyping.add(ChatMessage.ScanningReceiptIndicator)
        _messages.value = listWithTyping

        aiJob = viewModelScope.launch {
            try {
                if (!hasAiCloudConsent()) {
                    removeTypingIndicator()
                    _messages.value += ChatMessage.ReceiptError("Izin AI Cloud sudah dicabut. Foto struk tidak dikirim.")
                    return@launch
                }
                val resultStatus = receiptUseCase.parseReceipt(
                    bitmap = bitmap,
                    expenseCategories = expenseCategories.value
                )

                removeTypingIndicator()

                when (resultStatus) {
                    is com.example.domain.RequestResult.Error -> {
                        val msg = if (resultStatus.message == "Sesi login bermasalah, silakan coba lagi") {
                            resultStatus.message
                        } else {
                            "Gagal memproses struk: ${resultStatus.message}"
                        }
                        _messages.value += ChatMessage.ReceiptError(msg)
                    }
                    is com.example.domain.RequestResult.Success -> {
                        val parsed = resultStatus.data
                        if (parsed.error == "bukan_struk") {
                            _messages.value += ChatMessage.ReceiptError(
                                "Pilih foto struk yang lebih terang dan jelas."
                            )
                        } else {
                            showReceiptConfirmation(parsed)
                        }
                    }
                }
            } finally {
                _isAiProcessing.value = false
                // Bitmap besar selesai dipakai (compress+base64 terjadi di dalam
                // parseReceipt); lepaskan sekarang, jangan menunggu GC.
                if (bitmap !== thumbnail && !bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }
    }

    private fun showReceiptConfirmation(parsed: ParsedReceipt) {
        _pendingReceiptConfirmation.value = parsed
        
        val dateStr = java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale("id", "ID")).format(java.util.Date(parsed.dateMillis))
        val breakdown = java.lang.StringBuilder()
        breakdown.append("Aku sudah membaca struk ${parsed.title} ($dateStr).\nTotal: ${FormatUtils.formatRupiah(parsed.total)}.\n\nRincian transaksi:\n")
        
        parsed.grouped.forEach { grp ->
            val typeStr = if (grp.type == "income") "[Pemasukan]" else "[Pengeluaran]"
            breakdown.append("- $typeStr ${grp.category} (${grp.description}): ${FormatUtils.formatRupiah(grp.amount)}\n")
        }
        
        // Kategori hasil bacaan struk yang tidak cocok dengan kategori milik user
        // akan masuk ke kategori penampung, bukan dibuatkan kategori baru.
        // Dicek dari hasil pencocokan, bukan dari beda nama: kategori user bisa
        // punya emoji, jadi namanya tidak akan sama persis dengan jawaban AI
        // meskipun sebenarnya sudah cocok.
        val kePenampung = parsed.grouped
            .filter { grp ->
                val tersedia = if (grp.type == "income") incomeCategories.value else expenseCategories.value
                CategoryResolver.resolve(grp.category, tersedia) is
                    com.example.domain.CategoryResolution.NeedsNewCategory
            }
            .map { it.category }
            .distinct()
        if (kePenampung.isNotEmpty()) {
            breakdown.append(
                "\nKategori yang tidak cocok masuk ke ${CategoryResolver.CATCH_ALL_NAME}: " +
                    kePenampung.joinToString(", ")
            )
        }
        
        breakdown.append("\nMau catat transaksi di atas?")
        
        addAiMessage(breakdown.toString())
    }

    private var savingReceipt = false
    private val _receiptSaveError = MutableStateFlow<String?>(null)
    val receiptSaveError: StateFlow<String?> = _receiptSaveError.asStateFlow()

    fun confirmPendingReceipt() {
        val pending = _pendingReceiptConfirmation.value ?: return
        if (savingReceipt) return
        savingReceipt = true
        _receiptSaveError.value = null
        viewModelScope.launch {
            try {
                val fewItems = pending.items.size <= 3
                val records = pending.grouped.filter { it.amount > 0L }.map { group ->
                    val category = resolveCategory(group.type, group.category)
                    FinancialRecord(
                        description = if (fewItems && group.description.isNotEmpty()) {
                            group.description
                        } else {
                            "${pending.title} - $category"
                        },
                        amount = group.amount,
                        type = group.type,
                        category = category,
                        date = pending.dateMillis,
                        notes = if (fewItems) pending.title else group.description
                    )
                }
                require(records.isNotEmpty()) { "Masukkan nominal struk lebih dari Rp 0." }
                repository.insertAll(records)
                _pendingReceiptConfirmation.value = null
                _messages.value += ChatMessage.UserMessage("Ya, simpan")
                _messages.value += ChatMessage.ReceiptSaved(pending.title, records.size, pending.total)
                pushPendingToCloud()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _receiptSaveError.value = if (e is IllegalArgumentException) {
                    e.message ?: "Periksa data struk."
                } else {
                    "Struk gagal disimpan. Coba lagi."
                }
            } finally {
                savingReceipt = false
            }
        }
    }

    /** Dorong antrean PENDING ke Firestore setelah tulis lokal (diamkan bila gagal). */
    private suspend fun pushPendingToCloud() {
        if (!com.example.util.FirebaseSyncHelper.isUserSignedIn()) return
        runCatching { com.example.util.FirebaseSyncHelper.pushPending(application) }
    }

    fun cancelPendingReceipt() {
        if (savingReceipt) return
        _receiptSaveError.value = null
        _pendingReceiptConfirmation.value = null

        val currentList = _messages.value.toMutableList()
        currentList.add(ChatMessage.UserMessage("Batal"))
        _messages.value = currentList

        addAiMessage("Siap, pencatatan struk dibatalkan.")
    }

    private val useCase = com.example.domain.TransactionParserUseCase()

    fun sendMessage(userText: String) {
        val now = System.currentTimeMillis()
        if (now - lastRequestTime < 600L || _isAiProcessing.value) return
        if (userText.trim().isEmpty()) return
        lastRequestTime = now

        // 1. Tambahkan pesan user ke list, lalu minta jawaban AI
        val currentList = _messages.value.toMutableList()
        currentList.add(ChatMessage.UserMessage(userText))
        _messages.value = currentList

        runAiRequest(userText)
    }

    /**
     * Mengulang permintaan AI yang gagal memakai teks yang sama.
     *
     * Gelembung error dibuang supaya percakapan tidak menumpuk pesan kegagalan,
     * dan gelembung pesan user TIDAK ditambahkan lagi: teks yang diulang adalah
     * pesan yang sudah ada di layar.
     */
    fun retryMessage(failed: ChatMessage.AiMessage) {
        val userText = failed.retryText ?: return
        if (_isAiProcessing.value) return

        val currentList = _messages.value.toMutableList()
        currentList.remove(failed)
        _messages.value = currentList

        runAiRequest(userText)
    }

    /**
     * Menjalankan permintaan parsing ke AI beserta indikator prosesnya.
     *
     * Dipisah dari [sendMessage] supaya jalur "Coba lagi" memakai kode yang sama
     * persis tanpa menambah gelembung pesan user baru.
     */
    private fun runAiRequest(userText: String) {
        _isAiProcessing.value = true

        // 2. Tampilkan typing indicator
        val listWithTyping = _messages.value.toMutableList()
        listWithTyping.add(ChatMessage.TypingIndicator)
        _messages.value = listWithTyping

        aiJob = viewModelScope.launch {
            try {
            val pendingContext = _pendingClarificationContext.value

            if (_engineMode.value != com.example.ui.config.Qwen3Config.ENGINE_QWEN3 && !hasAiCloudConsent()) {
                removeTypingIndicator()
                addAiMessage(
                    if (isAiCloudAvailable()) "Izin AI Cloud diperlukan. Pesan tidak dikirim."
                    else "AI Cloud belum tersedia. Pesan tidak dikirim.",
                    isError = true
                )
                return@launch
            }

            val resultStatus: com.example.domain.RequestResult<List<ExtractionResult>> =
                if (_engineMode.value == com.example.ui.config.Qwen3Config.ENGINE_QWEN3) {
                    if (downloadManager.state.value !is com.example.data.local.ModelState.Ready) {
                        com.example.domain.RequestResult.Error(
                            "Model AI lokal belum diunduh. Buka info di judul Chat untuk mengunduh model.",
                            null
                        )
                    } else {
                        qwenParser.parse(
                            userText = userText,
                            pendingContext = pendingContext,
                            incomeCategories = incomeCategories.value,
                            expenseCategories = expenseCategories.value
                        )
                    }
                } else {
                    when (val r = useCase.parseTransaction(
                        userText = userText,
                        pendingContext = pendingContext,
                        incomeCategories = incomeCategories.value,
                        expenseCategories = expenseCategories.value
                    )) {
                        is com.example.domain.RequestResult.Success ->
                            com.example.domain.RequestResult.Success(listOf(r.data))
                        is com.example.domain.RequestResult.Error -> r
                    }
                }

            removeTypingIndicator()

            when (resultStatus) {
                is com.example.domain.RequestResult.Error -> {
                    val e = resultStatus.e
                    // Pesan dari use case sudah menerjemahkan penyebabnya (timeout,
                    // model ditolak, rate limit, dst). Pemetaan kedua di sini dulu
                    // membuat semuanya jadi "Terjadi kesalahan" yang tidak membantu.
                    val errorMessage = resultStatus.message.ifBlank {
                        if (e is IOException) {
                            "Gagal terhubung. Periksa koneksi internetmu."
                        } else {
                            "Terjadi kesalahan. Coba lagi atau pakai tab 'Transaksi Baru'."
                        }
                    }
                    com.example.util.SecureLog.e("ChatVM", "AI request failed", e)
                    addAiMessage(
                        text = "$errorMessage\n\n(Catatan: kamu tetap bisa mencatat lewat tab 'Transaksi Baru'.)",
                        isError = true,
                        retryText = userText
                    )
                }
                is com.example.domain.RequestResult.Success -> {
                    val items = resultStatus.data
                    val result = items.first()
                    when {
                        result.error == "bukan_transaksi" -> {
                            addAiMessage("Aku hanya bisa mencatat transaksi keuangan.")
                            _pendingClarificationContext.value = null
                            _clarificationAttempts.value = 0
                        }
                        result.error == "klarifikasi" || result.error == "tanya" -> {
                            val currentAttempts = _clarificationAttempts.value + 1
                            _clarificationAttempts.value = currentAttempts
                            if (currentAttempts >= 3) {
                                _pendingClarificationContext.value = null
                                _clarificationAttempts.value = 0
                                addAiMessage("Sepertinya aku kesulitan memahami transaksi ini. Coba catat manual lewat tab 'Transaksi Baru'.")
                            } else {
                                addAiMessage(result.pertanyaan ?: "Bisa tolong jelaskan kembali transaksimu?")
                                _pendingClarificationContext.value = pendingContext ?: userText
                            }
                        }
                        else -> {
                            queueUserText = userText
                            queueTotal = items.size
                            _pendingQueue.value = items.drop(1)
                            showConfirmation(result, userText, position = 1, total = items.size)
                        }
                    }
                }
            }
            } finally {
                _isAiProcessing.value = false
            }
        }
    }

    /**
     * Daftar kategori aktif untuk satu tipe, dibaca langsung dari Room.
     *
     * Sengaja tidak memakai `.value` dari [incomeCategories]/[expenseCategories].
     * Kategori yang benar-benar tersimpan adalah keputusan akhir, jadi tidak
     * boleh bergantung pada apakah sebuah StateFlow sempat ter-cache atau belum.
     */
    private suspend fun activeCategories(type: String): List<String> =
        categoryRepository.getByType(type).map { it.name }

    /**
     * Menentukan kategori transaksi dari jawaban AI.
     *
     * AI tidak pernah boleh membuat kategori dari jawabannya. Kalau boleh, model
     * akan mengarang kategori umum dari pengetahuannya sendiri ("Belanja",
     * "Hiburan") lalu aplikasi menyimpannya sebagai kategori aktif. Akibatnya
     * kategori yang SUDAH DIHAPUS user muncul kembali, karena pengecekan duplikat
     * hanya membandingkan kategori aktif.
     *
     * Jadi jawaban yang tidak cocok langsung ke "Lainnya".
     *
     * Hanya kategori SESUAI TIPE yang dicocokkan. Kalau income dan expense digabung,
     * jawaban "Bonus" untuk sebuah pengeluaran akan nyangkut ke kategori income.
     *
     * Nama kategori penampung sengaja tidak dibuatkan diam-diam kalau user sudah
     * menghapusnya: nama "Lainnya" sudah dipakai sebagai penanda di beberapa tempat
     * lain, termasuk saat kategori dihapus lalu transaksinya dipindahkan.
     *
     * Aturannya sendiri ada di [CategoryResolver.finalCategory], supaya kartu
     * konfirmasi dan penyimpanan tidak pernah berbeda hasil.
     */
    private suspend fun resolveCategory(type: String, aiCategory: String?): String =
        CategoryResolver.finalCategory(aiCategory, activeCategories(type))

    private suspend fun saveAndConfirmTransaction(result: ExtractionResult, userText: String) {
        val recordType = TransactionCorrector.normalizeType(result.type)
        val recordCategory = resolveCategory(recordType, result.category)

        val recordAmount = result.amount ?: 0L
        if (recordAmount <= 0L) {
            addAiMessage("Nominal tidak valid, coba tulis ulang.")
            return
        }
        val recordDescription = result.description ?: "Transaksi AI"
        val recordDate = result.date ?: System.currentTimeMillis()

        val finalNotes = if (!result.notes.isNullOrBlank()) {
            result.notes
        } else {
            val cleanedUserText = userText.trim()
            if (cleanedUserText.length > 50) cleanedUserText.take(50) + "..." else cleanedUserText
        }

        val record = FinancialRecord(
            description = recordDescription,
            amount = recordAmount,
            type = recordType,
            category = recordCategory,
            date = recordDate,
            notes = finalNotes
        )

        // Simpan ke database
        val rowId = repository.insert(record)
        val savedRecord = record.copy(id = rowId.toInt())
        pushPendingToCloud()

        // Format teks konfirmasi
        val displayType = if (recordType == "income") "Pemasukan" else "Pengeluaran"
        val readableAmount = FormatUtils.formatRupiah(recordAmount)
        val confirmText = "Berhasil mencatat $displayType: $recordDescription sebesar $readableAmount!"

        addAiMessage(confirmText, savedRecord)
        
        // Reset pending clarification context setelah transaksi sukses
        _pendingClarificationContext.value = null
        _clarificationAttempts.value = 0
    }

    private fun removeTypingIndicator() {
        val current = _messages.value.toMutableList()
        current.removeAll { it is ChatMessage.TypingIndicator || it is ChatMessage.ScanningReceiptIndicator }
        _messages.value = current
    }

    private fun addAiMessage(
        text: String,
        record: FinancialRecord? = null,
        isError: Boolean = false,
        retryText: String? = null
    ) {
        val current = _messages.value.toMutableList()
        current.add(ChatMessage.AiMessage(text, record, isError, retryText))
        _messages.value = current
    }

    private suspend fun showConfirmation(
        result: ExtractionResult,
        userText: String,
        position: Int = 1,
        total: Int = 1
    ) {
        _pendingConfirmation.value = result
        
        val dateVal = result.date ?: System.currentTimeMillis()
        val tanggal = java.text.SimpleDateFormat(
            "EEE, dd MMM yyyy", 
            java.util.Locale.forLanguageTag("id")
        ).format(java.util.Date(dateVal))
        
        val recordType = TransactionCorrector.normalizeType(result.type)
        val tipe = if (recordType == TransactionCorrector.TYPE_INCOME) "Pemasukan" else "Pengeluaran"
        val nominal = FormatUtils.formatRupiah(result.amount ?: 0L)

        // Kategori di kartu memakai jalur yang sama dengan penyimpanan: yang
        // ditampilkan ke user harus sama dengan yang nanti tersimpan.
        val recordCategory = resolveCategory(recordType, result.category)

        // Model mencatat SATU transaksi per kalimat, jadi kalimat yang memuat
        // beberapa nominal tetap jadi satu catatan. Sisanya bukan urusan model:
        // user yang diberi tahu, supaya tidak mengira semuanya sudah tercatat.
        val catatanBanyak = if (total <= 1 && AmountReader.looksLikeMultiple(userText)) {
            "\nKamu menyebut lebih dari satu nominal. Yang ini dicatat dulu, sisanya catat sendiri."
        } else {
            ""
        }

        addAiMessage(
            """
            Mau catat ini?
            ${result.description ?: "Transaksi"}
            $tipe $nominal
            $recordCategory
            $tanggal$catatanBanyak${if (total > 1) "\nTransaksi $position dari $total, dikonfirmasi satu per satu" else ""}
            
            Pilih 'Ya, simpan' atau 'Batal' di bawah ini.
            """.trimIndent()
        )
    }




    private val firebaseAuth = com.example.util.FirebaseSyncHelper.authIfConfigured(application)
    private val _signedInUid = MutableStateFlow(firebaseAuth?.currentUser?.uid)
    val signedInUid = _signedInUid.asStateFlow()

    private val authListener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { auth ->
        val uid = auth.currentUser?.uid
        if (_signedInUid.value != uid) {
            aiJob?.cancel()
            aiJob = null
            _isAiProcessing.value = false
            lastRequestTime = 0L
            _messages.value = emptyList()
            _pendingConfirmation.value = null
            _pendingReceiptConfirmation.value = null
            _pendingQueue.value = emptyList()
            _pendingClarificationContext.value = null
            _clarificationAttempts.value = 0
            _signedInUid.value = uid
        }
    }

    init {
        firebaseAuth?.addAuthStateListener(authListener)
    }

    override fun onCleared() {
        firebaseAuth?.removeAuthStateListener(authListener)
        super.onCleared()
        // Bebaskan RAM native (±0,8 GB) saat ViewModel mati. viewModelScope sudah
        // cancel, jadi jalankan sinkron singkat; hanya bila engine pernah dipakai.
        if (qwenEngineLazy.isInitialized()) {
            try {
                kotlinx.coroutines.runBlocking { qwenEngine.unload() }
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        fun provideFactory(application: Application): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val database = AppDatabase.getDatabase(application)
                val repository = FinancialRecordRepository.create(database)
                return ChatViewModel(application, repository) as T
            }
        }
    }
}


