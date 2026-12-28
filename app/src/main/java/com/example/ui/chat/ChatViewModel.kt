package com.example.ui.chat

import android.app.Application
import com.example.data.SyncKeys
import kotlinx.coroutines.CancellationException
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
    private val repository: FinancialRecordRepository,
    private val prefs: android.content.SharedPreferences = com.example.util.SecurePrefsHelper.getEncryptedPrefs(application, "financial_tracker_prefs"),
    private val categoryRepository: CategoryRepository = CategoryRepository(AppDatabase.getDatabase(application).categoryDao(), prefs),
    private val afterWrite: suspend () -> Unit = {
        if (com.example.util.FirebaseSyncHelper.isUserSignedIn()) {
            runCatching { com.example.util.FirebaseSyncHelper.requestPush(application) }
        }
    }
) : ViewModel() {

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

    private val downloadManager = com.example.data.local.ModelDownloadManager(application)
    val modelState: StateFlow<com.example.data.local.ModelState> = downloadManager.state

    private val localEngine = com.example.data.local.IndoBertEngine(application, downloadManager)

    val draft = MutableStateFlow("")
    val review = MutableStateFlow(ReviewState())
    val preview = MutableStateFlow<Bitmap?>(null)
    private var operationKey = ""
    private var session = 0L

    data class ReviewState(val position: Int = 1, val total: Int = 1, val saved: Int = 0,
        val writing: Boolean = false, val failure: String? = null, val checkDate: Boolean = false)

    private var downloadJob: Job? = null

    /** Sisa transaksi dari pesan lokal; dikonfirmasi satu per satu. */
    private val _pendingQueue = MutableStateFlow<List<ExtractionResult>>(emptyList())
    private var queueUserText = ""
    private var queueTotal = 0

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _pendingClarificationContext = MutableStateFlow<String?>(null)
    val pendingClarificationContext: StateFlow<String?> = _pendingClarificationContext.asStateFlow()

    private val _clarificationAttempts = MutableStateFlow(0)
    val clarificationAttempts: StateFlow<Int> = _clarificationAttempts.asStateFlow()

    private val personalization = com.example.domain.LocalCategoryPreferences(prefs)
    private var localQueue = false
    private var originalSuggestion: ExtractionResult? = null

    private val _pendingConfirmation = MutableStateFlow<ExtractionResult?>(null)
    val pendingConfirmation: StateFlow<ExtractionResult?> = _pendingConfirmation.asStateFlow()

    fun updatePendingTransaction(updated: ExtractionResult) {
        if (review.value.writing) return
        _pendingConfirmation.value = updated
        review.value = review.value.copy(failure = null)
    }

    suspend fun latest(record: FinancialRecord) = repository.findBySyncKey(record.syncKey)

    fun confirmPendingTransaction() {
        val pending = _pendingConfirmation.value ?: return
        if (review.value.writing) return
        if ((pending.amount ?: 0) <= 0 || pending.description.isNullOrBlank()) {
            review.value = review.value.copy(failure = "Periksa nama dan jumlah transaksi.")
            return
        }
        val suggestion = originalSuggestion
        val key = operationKey
        val generation = session
        review.value = review.value.copy(writing = true, failure = null)
        viewModelScope.launch {
            try {
                val saved = saveAndConfirmTransaction(pending, key, generation)
                if (generation != session) return@launch
                // Commit first. Learning and background sync must never trigger a second insert.
                _pendingConfirmation.value = null
                originalSuggestion = null
                review.value = review.value.copy(saved = review.value.saved + 1)
                addAiMessage("Tercatat", saved)
                _pendingClarificationContext.value = null
                _clarificationAttempts.value = 0
                advanceQueue()
                afterWrite()
                if (generation == session && suggestion != null && suggestion.category != saved.category &&
                    TransactionCorrector.normalizeType(suggestion.type) == saved.type && pending.category == saved.category) {
                    val active = categoryRepository.getByType(saved.type)
                    if (generation == session) active.firstOrNull { it.name == saved.category }?.let {
                        personalization.learn(active, it, suggestion.description.orEmpty())
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (generation == session && _pendingConfirmation.value != null && operationKey == key)
                    review.value = review.value.copy(failure = "Belum tersimpan. Periksa isian dan coba lagi.")
            } finally {
                if (generation == session && operationKey == key) review.value = review.value.copy(writing = false)
            }
        }
    }

    private suspend fun advanceQueue() {
        val queue = _pendingQueue.value
        if (queue.isEmpty()) return
        showConfirmation(queue.first(), queueUserText, queueTotal - queue.size + 1, queueTotal)
        _pendingQueue.value = queue.drop(1)
    }

    fun cancelPendingTransaction(discardRest: Boolean = false) {
        if (review.value.writing || _pendingConfirmation.value == null) return
        originalSuggestion = null
        _pendingConfirmation.value = null
        _pendingClarificationContext.value = null
        _clarificationAttempts.value = 0
        if (discardRest) _pendingQueue.value = emptyList()
        if (_pendingQueue.value.isNotEmpty()) {
            review.value = review.value.copy(writing = true)
            viewModelScope.launch { advanceQueue() }
        } else {
            review.value = ReviewState()
            addAiMessage(if (discardRest) "Sisa transaksi dibuang." else "Dibatalkan.")
        }
    }

    fun downloadModel() {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch { downloadManager.download(localEngine::validate) }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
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
        addAiMessage("Permintaan dihentikan. Data yang sudah dikirim mungkin tetap diproses.")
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
        if (_pendingConfirmation.value != null || _pendingReceiptConfirmation.value != null ||
            _isAiProcessing.value || review.value.writing) return
        if (!hasAiCloudConsent()) {
            _messages.value += ChatMessage.ReceiptError(
                if (isAiCloudAvailable()) "Perlu izin untuk mengirim struk lewat internet."
                else "Struk belum bisa dikirim. Periksa koneksi internet."
            )
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastRequestTime < 600L || _isAiProcessing.value) {
            return
        }
        preview.value = null
        lastRequestTime = now
        _isAiProcessing.value = true

        // Bubble chat hanya menyimpan thumbnail: chatViewModel ber-scope Activity,
        // sedangkan bitmap struk ≤2048x2048 ARGB_8888 bisa 12–16 MB per foto dan
        // dulu menumpuk sampai OOM.
        aiJob = viewModelScope.launch {
            var retainedOriginal = false
            try {
                val thumbnail = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    createThumbnail(bitmap)
                }
                retainedOriginal = thumbnail === bitmap
                _messages.value = _messages.value + listOf(
                    ChatMessage.UserImageMessage(thumbnail), ChatMessage.ScanningReceiptIndicator
                )
                if (!hasAiCloudConsent()) {
                    removeTypingIndicator()
                    _messages.value += ChatMessage.ReceiptError("Izin sudah dicabut. Foto tidak dikirim.")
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
                if (!retainedOriginal && !bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }
    }

    private fun showReceiptConfirmation(parsed: ParsedReceipt) {
        _pendingReceiptConfirmation.value = parsed
        
    }

    private var savingReceipt = false
    val receiptWriting = MutableStateFlow(false)
    private val _receiptSaveError = MutableStateFlow<String?>(null)
    val receiptSaveError: StateFlow<String?> = _receiptSaveError.asStateFlow()

    fun confirmPendingReceipt() {
        val pending = _pendingReceiptConfirmation.value ?: return
        if (savingReceipt) return
        if (pending.grouped.isEmpty() || pending.grouped.any { it.amount <= 0L }) {
            _receiptSaveError.value = "Perbaiki jumlah yang masih nol sebelum mencatat."
            return
        }
        val generation = session
        savingReceipt = true
        receiptWriting.value = true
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
                if (generation != session) return@launch
                repository.insertAll(records)
                if (generation != session) return@launch
                _pendingReceiptConfirmation.value = null
                _messages.value += ChatMessage.ReceiptSaved(pending.title, records.size, pending.total)
                try { afterWrite() } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { com.example.util.SecureLog.w("Chat", "Sinkronisasi struk tertunda.") }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (session != generation) return@launch
                _receiptSaveError.value = if (e is IllegalArgumentException) {
                    e.message ?: "Periksa data struk."
                } else {
                    "Struk gagal disimpan. Coba lagi."
                }
            } finally {
                savingReceipt = false
                receiptWriting.value = false
            }
        }
    }

    fun cancelPendingReceipt() {
        if (savingReceipt) return
        _receiptSaveError.value = null
        _pendingReceiptConfirmation.value = null

        addAiMessage("Hasil pembacaan struk dibuang.")
    }

    private val useCase = com.example.domain.TransactionParserUseCase()

    fun sendMessage(userText: String): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastRequestTime < 600L || _isAiProcessing.value || userText.isBlank() ||
            _pendingConfirmation.value != null || _pendingReceiptConfirmation.value != null || review.value.writing) return false
        lastRequestTime = now
        _messages.value += ChatMessage.UserMessage(userText)
        draft.value = ""
        when (questionDestination(userText)) {
            QuestionTarget.BALANCE -> addAiMessage("Lihat saldo di Beranda")
            QuestionTarget.LAST_MONTH -> addAiMessage("Lihat laporan bulan lalu")
            QuestionTarget.REPORT -> addAiMessage("Buka Laporan")
            null -> runAiRequest(userText)
        }
        return true
    }

    fun requestOnline(text: String, uid: String) {
        if (_signedInUid.value != uid || !hasAiCloudConsent() || withdrawalPending(uid) ||
            _isAiProcessing.value || _pendingConfirmation.value != null ||
            _pendingReceiptConfirmation.value != null || review.value.writing) return
        runAiRequest(text, online = true)
    }

    fun retryMessage(failed: ChatMessage.AiMessage) {
        val userText = failed.retryText ?: return
        if (_isAiProcessing.value || review.value.writing || _pendingReceiptConfirmation.value != null ||
            _pendingConfirmation.value != null || _messages.value.lastOrNull() !== failed) return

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
    private fun runAiRequest(userText: String, online: Boolean = false) {
        _isAiProcessing.value = true

        // 2. Tampilkan typing indicator
        val listWithTyping = _messages.value.toMutableList()
        listWithTyping.add(ChatMessage.TypingIndicator)
        _messages.value = listWithTyping

        aiJob = viewModelScope.launch {
            try {
            val local = !online
            val pendingContext = if (online) null else _pendingClarificationContext.value
            if (online && !hasAiCloudConsent()) {
                removeTypingIndicator()
                addAiMessage(
                    if (isAiCloudAvailable()) "Periksa izin di Privasi Chat. Pesan tidak dikirim."
                    else "Bantuan internet belum tersedia. Pesan tidak dikirim.",
                    isError = true
                )
                return@launch
            }

            val resultStatus: com.example.domain.RequestResult<List<ExtractionResult>> =
                if (local) {
                    localEngine.parse(userText, pendingContext)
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
                            "Pesan belum terbaca. Coba lagi atau isi sendiri."
                        }
                    }
                    com.example.util.SecureLog.e("ChatVM", "AI request failed", e)
                    addAiMessage(
                        text = if (local) "Pesan belum terbaca. Ulangi atau isi sendiri." else errorMessage,
                        isError = true,
                        retryText = userText
                    )
                }
                is com.example.domain.RequestResult.Success -> {
                    val items = resultStatus.data
                    val result = items.first()
                    when {
                        result.error == "pisahkan" -> {
                            addAiMessage("Pisahkan pesan. Kirim satu jumlah untuk setiap transaksi.", isError = true, retryText = userText)
                            _pendingClarificationContext.value = null
                            _clarificationAttempts.value = 0
                        }
                        result.error == "bukan_transaksi" -> {
                            addAiMessage("Belum terbaca sebagai transaksi. Isi sendiri atau coba cara lain.", isError = true, retryText = userText)
                            _pendingClarificationContext.value = null
                            _clarificationAttempts.value = 0
                        }
                        result.error == "klarifikasi" || result.error == "tanya" -> {
                            val currentAttempts = _clarificationAttempts.value + 1
                            _clarificationAttempts.value = currentAttempts
                            if (currentAttempts >= 2) {
                                _pendingClarificationContext.value = null
                                _clarificationAttempts.value = 0
                                addAiMessage("Lengkapi jumlah dan nama transaksi.", isError = true, retryText = pendingContext ?: userText)
                            } else {
                                addAiMessage(result.pertanyaan ?: "Bisa tolong jelaskan kembali transaksimu?")
                                _pendingClarificationContext.value = if (local) userText else pendingContext ?: userText
                            }
                        }
                        else -> {
                            localQueue = local
                            queueUserText = userText
                            review.value = ReviewState(total = items.size)
                            queueTotal = items.size
                            _pendingQueue.value = items.drop(1)
                            showConfirmation(result, userText, position = 1, total = items.size)
                        }
                    }
                }
            }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                removeTypingIndicator()
                addAiMessage("Belum terbaca. Coba lagi atau isi sendiri.", isError = true, retryText = userText)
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

    private suspend fun saveAndConfirmTransaction(
        result: ExtractionResult, key: String, generation: Long
    ): FinancialRecord {
        require(key.isNotBlank())
        repository.findBySyncKey(key)?.let { return it }
        val type = TransactionCorrector.normalizeType(result.type)
        val category = resolveCategory(type, result.category)
        val record = FinancialRecord(
            description = result.description.orEmpty().trim(), amount = requireNotNull(result.amount),
            type = type, category = category, date = result.date ?: System.currentTimeMillis(),
            notes = result.notes.orEmpty(), syncKey = key
        )
        check(session == generation)
        val id = repository.insert(record)
        check(id > 0)
        return record.copy(id = id.toInt())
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
        
        val generation = session
        val recordType = TransactionCorrector.normalizeType(result.type)
        val personal = if (localQueue) {
            personalization.suggest(categoryRepository.getByType(recordType), recordType,
                result.description.orEmpty(), result.notes ?: userText)
        } else null
        val recordCategory = personal ?: resolveCategory(recordType, result.category)
        if (generation != session) return
        operationKey = SyncKeys.newTransactionKey()
        review.value = ReviewState(position, total, review.value.saved, checkDate =
            Regex("(?i)(minggu|bulan|senin|selasa|rabu|kamis|jumat|sabtu|tanggal|kemarin dulu|lusa|besok)").containsMatchIn(userText))
        val displayed = result.copy(category = recordCategory)
        originalSuggestion = if (localQueue) displayed else null
        _pendingConfirmation.value = displayed

        if (total <= 1 && AmountReader.looksLikeMultiple(userText))
            addAiMessage("Ada beberapa jumlah. Periksa yang ini dulu, lalu catat sisanya terpisah.")
    }

    private val firebaseAuth = com.example.util.FirebaseSyncHelper.authIfConfigured(application)
    private val _signedInUid = MutableStateFlow(firebaseAuth?.currentUser?.uid)
    val signedInUid = _signedInUid.asStateFlow()

    private val authListener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { auth ->
        val uid = auth.currentUser?.uid
        if (_signedInUid.value != uid) {
            session++
            preview.value = null
            draft.value = ""
            queueUserText = ""
            originalSuggestion = null
            operationKey = ""
            review.value = ReviewState()
            _receiptSaveError.value = null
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
        localEngine.close()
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




internal enum class QuestionTarget { BALANCE, REPORT, LAST_MONTH }
internal fun questionDestination(input: String): QuestionTarget? {
    val text = input.lowercase().trim()
    if (!text.contains("berapa") && !text.startsWith("lihat ") && !text.endsWith("?")) return null
    return when {
        "saldo" in text -> QuestionTarget.BALANCE
        "pengeluaran" in text || "pemasukan" in text || "laporan" in text ->
            if ("bulan lalu" in text) QuestionTarget.LAST_MONTH else QuestionTarget.REPORT
        else -> null
    }
}
