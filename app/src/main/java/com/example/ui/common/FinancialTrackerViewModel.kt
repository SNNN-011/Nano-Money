package com.example.ui.common

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.AppSettingsRepository
import com.example.data.Category
import com.example.data.CategoryBudgetRepository
import com.example.data.CategoryCascadeService
import com.example.data.CategoryRepository
import com.example.data.FinancialRecord
import com.example.data.FinancialRecordRepository
import com.example.data.ImportMode
import com.example.data.RecurringTransaction
import com.example.data.RecurringTransactionRepository
import com.example.data.SyncableSettings
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.YearMonth
import com.example.ui.config.FormatUtils

/** Saldo kumulatif sepanjang riwayat; tidak dibatasi bulan. */
data class DashboardTotals(val income: Long, val expense: Long, val activeCount: Int = 0) {
    val balance: Long get() = income - expense
}

/** Pendapatan dan pengeluaran dalam satu bulan; mengikuti bulan yang sedang dipilih. */
data class MonthTotals(val income: Long, val expense: Long)

/**
 * Menjumlah pendapatan dan pengeluaran dalam rentang tanggal tertentu.
 *
 * Fungsi murni supaya bisa diuji. Dipakai untuk angka PENDAPATAN dan PENGELUARAN di
 * header, yang sengaja mengikuti bulan terpilih, bukan saldo kumulatif.
 */
/**
 * Preferensi tampilan saldo tersembunyi.
 *
 * Murni lokal, tidak pernah ikut sinkron ke Firestore.
 *
 * Disimpan di SharedPreferences biasa, bukan encrypted prefs. Ini bukan rahasia,
 * dan `SecurePrefsHelper` punya jalur recovery yang menghapus seluruh file prefs
 * bila Keystore bermasalah — yang berarti preferensi tampilan ikut hilang padahal
 * tidak ada hubungannya dengan PIN.
 */
const val PREF_SHOW_BALANCE = "show_balance"

private const val UI_PREFS_NAME = "ui_prefs"

internal fun computeMonthTotals(
    records: List<FinancialRecord>,
    startMs: Long,
    endMs: Long
): MonthTotals {
    var income = 0L
    var expense = 0L
    for (record in records) {
        if (record.date < startMs || record.date > endMs) continue
        if (record.type == "income") income += record.amount else if (record.type == "expense") expense += record.amount
    }
    return MonthTotals(income, expense)
}

/**
 * Menjumlah seluruh transaksi tanpa batas tanggal.
 *
 * Fungsi murni supaya bisa diuji. Pernah versi sebelumnya ikut difilter per bulan
 * terpilih, sehingga "saldo total" ikut berubah kalau user memutar bulan.
 */
internal fun computeDashboardTotals(records: List<FinancialRecord>): DashboardTotals =
    DashboardTotals(
        income = records.filter { it.type == "income" }.sumOf { it.amount },
        expense = records.filter { it.type == "expense" }.sumOf { it.amount }
    )

class FinancialTrackerViewModel(
    application: Application,
    private val repository: FinancialRecordRepository
) : AndroidViewModel(application) {

    // ---------------------------------------------------------------
    // Filter. Satu objek FilterState adalah satu-satunya sumber
    // kebenaran, supaya menambah dimensi filter di kemudian hari tidak
    // membuat cabang kondisi baru di banyak tempat.
    // ---------------------------------------------------------------
    data class FilterState(
        val type: String = "Semua",           // "Semua", "Pemasukan", "Pengeluaran"
        val searchQuery: String = "",
        val sortOrder: Int = 0
    ) {
        val isDefault: Boolean
            get() = type == "Semua" && searchQuery.isEmpty() && sortOrder == 0
    }

    private val _filterState = MutableStateFlow(FilterState())
    val filterState: StateFlow<FilterState> = _filterState.asStateFlow()

    // Dibaca UI yang hanya butuh satu bagian saja.
    val filterType: StateFlow<String> = _filterState
        .map { it.type }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Semua")
    val sortOrder: StateFlow<Int> = _filterState
        .map { it.sortOrder }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val searchQuery: StateFlow<String> = _filterState
        .map { it.searchQuery }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")
    fun updateFilterType(type: String) {
        _filterState.value = _filterState.value.copy(type = type)
    }

    fun setHistoryOrder(order: Int) {
        _filterState.value = _filterState.value.copy(sortOrder = order)
    }

    /**
     * Reset semua filter. Dipanggil saat berpindah tab supaya Beranda tidak
     * dibuka dengan tampilan sisa tab sebelumnya.
     */
    fun resetFilters() {
        _filterState.value = FilterState()
    }

    fun updateSearchQuery(query: String) {
        _filterState.value = _filterState.value.copy(searchQuery = query)
    }

    private val appDb = AppDatabase.getDatabase(application)
    private val pageSize = 75
    private val pageLimit = MutableStateFlow(pageSize)
    internal fun releaseHistoryPages() { pageLimit.value = pageSize }
    fun loadMore(displayed: Int) {
        // Ignore stale requests after a filter change or the last partial page.
        if (displayed == pageLimit.value) pageLimit.compareAndSet(displayed, displayed + pageSize)
    }

    private val recurringRepository =
        com.example.data.RecurringTransactionRepository(AppDatabase.getDatabase(application).recurringTransactionDao())

    val recurringTransactions: StateFlow<List<RecurringTransaction>> = recurringRepository.allRecurring
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // One visit per activity ViewModel, independent of tab and theme recompositions.
    private var seenLandscape = false
    internal fun claimFlight(): Boolean {
        if (seenLandscape) return false
        seenLandscape = true
        return true
    }

    internal val latestFour = appDb.financialRecordDao().newest(null, 4)

    // Growing, ordered prefix. Search filters the complete set and retains Unicode matching.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal val dashboardRows: StateFlow<List<FinancialRecord>?> = _filterState
        .flatMapLatest { f ->
            pageLimit.value = pageSize
            val needle = f.searchQuery.trim().lowercase()
            val type = when (f.type) {
                "Pemasukan" -> "income"
                "Pengeluaran" -> "expense"
                else -> null
            }
            val dao = appDb.financialRecordDao()
            fun query(limit: Int) = when (f.sortOrder) {
                1 -> dao.oldest(type, limit)
                2 -> dao.largest(type, limit)
                3 -> dao.smallest(type, limit)
                else -> dao.newest(type, limit)
            }
            if (needle.isEmpty()) pageLimit.flatMapLatest { query(it) }
            else flow {
                kotlinx.coroutines.delay(180)
                if (needle.all { it.code < 128 }) {
                    emitAll(pageLimit.flatMapLatest { dao.searchAscii(needle, type, f.sortOrder, it) })
                    return@flow
                }
                // Keep locale-independent Kotlin case folding for non-ASCII queries.
                emitAll(combine(query(-1), categoryNameById, pageLimit) { records, names, limit ->
                    records.asSequence().filter {
                        it.description.lowercase().contains(needle) ||
                            (names[it.categoryId] ?: it.category).lowercase().contains(needle) ||
                            it.notes.lowercase().contains(needle)
                    }.take(limit).toList()
                })
            }
        }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val availableMonths = appDb.analysisDao().reportDates().map { dates ->
        val zone = ZoneId.systemDefault()
        dates.mapTo(linkedSetOf()) { YearMonth.from(Instant.ofEpochMilli(it).atZone(zone)) }
            .toList().ifEmpty { listOf(YearMonth.now()) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashCount = appDb.financialRecordDao().trashCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // Form inputs state
    // L11: satu sumber kebenaran sebagai StateFlow supaya header "EDIT TRANSAKSI"
    // dan tombol simpan ikut recompose saat mode edit berubah.
    private var editingSyncKey = ""
    private var editingRevision = 0L
    private val _editingRecordId = MutableStateFlow<Int?>(null)
    val editingRecordId: StateFlow<Int?> = _editingRecordId.asStateFlow()

    val formDescription = MutableStateFlow("")
    val formAmount = MutableStateFlow("")
    val formType = MutableStateFlow("expense") // "income" or "expense"
    val formCategory = MutableStateFlow("Makanan & Minuman") // Default based on type
    val formDate = MutableStateFlow(System.currentTimeMillis())
    val formNotes = MutableStateFlow("")

    // Form validation messages (empty/null means valid)
    val descriptionError = MutableStateFlow<String?>(null)
    val amountError = MutableStateFlow<String?>(null)
    val dateError = MutableStateFlow<String?>(null)

    // General messages (Toast or Alerts)
    val uiEvent = MutableSharedFlow<UiEvent>()

    sealed interface UiEvent {
        data class Trashed(val record: FinancialRecord) : UiEvent
        data class ShowToast(val message: String) : UiEvent
        data class ShowAlert(val title: String, val message: String) : UiEvent
    }

    private val prefs = com.example.util.SecurePrefsHelper.getEncryptedPrefs(application, "financial_tracker_prefs")



    /** Sumber tunggal kategori, anggaran, dan pengaturan (tabel Room, bukan prefs lagi). */
    private val categoryRepository = CategoryRepository(appDb.categoryDao(), prefs)
    private val categoryBudgetRepository = CategoryBudgetRepository(appDb.categoryBudgetDao())
    private val appSettingsRepository = AppSettingsRepository(appDb.appSettingDao())
    private val categoryCascade = CategoryCascadeService(appDb.financialRecordDao())

    val incomeCategoryEntities: StateFlow<List<Category>> =
        categoryRepository.observeByType("income")
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenseCategoryEntities: StateFlow<List<Category>> =
        categoryRepository.observeByType("expense")
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Nama kategori untuk parser AI & chip form.
    val incomeCategories: StateFlow<List<String>> = incomeCategoryEntities
        .map { list -> list.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenseCategories: StateFlow<List<String>> = expenseCategoryEntities
        .map { list -> list.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Peta categoryId -> nama terbaru; tampilan transaksi me-resolve lewat peta ini. */
    val categoryNameById: StateFlow<Map<String, String>> = categoryRepository.nameById
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * Jumlah transaksi aktif per nama kategori. Dipakai dialog hapus kategori (H7)
     * untuk menyebut berapa transaksi yang akan dipindah ke "Lainnya".
     */
    val categoryRecordCounts = appDb.analysisDao().categoryCounts()
        .map { counts -> counts.associate { it.category to it.total } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * Apakah nominal saldo ditampilkan.
     *
     * Disimpan di prefs, bukan hanya di state: kalau hanya di remember, statusnya
     * kembali ke "terlihat" setiap aplikasi ditutup dan dibuka ulang.
     */
    private val uiPrefs = application.getSharedPreferences(UI_PREFS_NAME, android.content.Context.MODE_PRIVATE)

    private val balanceVisibleState = MutableStateFlow(
        uiPrefs.getBoolean(PREF_SHOW_BALANCE, true)
    )
    val isBalanceVisible: StateFlow<Boolean> = balanceVisibleState.asStateFlow()

    fun toggleBalanceVisibility() {
        val next = !balanceVisibleState.value
        balanceVisibleState.value = next
        // commit(), bukan apply(): apply() menunda penulisan ke disk, jadi kalau
        // proses langsung mati prefs belum tentu sudah tersimpan.
        uiPrefs.edit().putBoolean(PREF_SHOW_BALANCE, next).commit()
    }

    val monthlyBudgetLimit = MutableStateFlow(0L)
    val selectedBudgetOffset = MutableStateFlow(0)

    init {
        // Migrasi kategori, anggaran, dan anggaran bulanan dari prefs lama ke Room.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                var migrated = CategoryRepository.runIfNeeded(
                    appDb.categoryDao(), appDb.categoryBudgetDao(), prefs
                )
                migrated = AppSettingsRepository.runIfNeeded(appDb.appSettingDao(), prefs) || migrated

                // Transaksi hasil migrasi DB lama belum punya categoryId, padahal
                // kategorinya sudah ada. Diisi sekarang supaya rename/hapus kategori
                // juga berefek ke transaksi lama.
                val recordRepo = FinancialRecordRepository.create(appDb)
                val backfilled = recordRepo.backfillCategoryIds() > 0

                if (migrated || backfilled) pushPendingToCloud()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // Anggaran bulanan mengikuti tabel app_settings (allow-list), bukan prefs.
        appSettingsRepository.observe(SyncableSettings.MONTHLY_BUDGET_LIMIT)
            .onEach { setting -> setting?.valueLong?.let { monthlyBudgetLimit.value = it } }
            .launchIn(viewModelScope)
    }

    // Batas anggaran per kategori, dikunci dengan categoryId (bukan nama).
    val categoryBudgets: StateFlow<Map<String, Long>> = categoryBudgetRepository.observeAll()
        .map { list ->
            list.filter { !it.isDeleted && it.budgetLimit > 0L }.associate { it.categoryId to it.budgetLimit }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    // Map of category name to current month's expenses for that category
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val categorySpending = selectedBudgetOffset.flatMapLatest { offset ->
        val (start, end) = getMonthRange(offset)
        appDb.analysisDao().getExpenseAggregation(start, end)
    }.map { list -> list.associate { it.category to it.totalAmount } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private var budgetSaving = false

    fun saveBudget(limit: Long, budgets: Map<String, Long>, categoryIds: List<String>, done: () -> Unit) {
        if (budgetSaving) return
        budgetSaving = true
        viewModelScope.launch {
            try {
                val changed = writeBudget(appDb, limit, budgets, categoryIds)
                if (changed) pushPendingToCloud()
                done()
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                uiEvent.emit(UiEvent.ShowToast("Anggaran belum tersimpan. Draf masih ada, coba lagi."))
            } finally { budgetSaving = false }
        }
    }

    fun changeBudgetMonthOffset(offset: Int) {
        selectedBudgetOffset.value = offset
    }

    internal val dashboardTotals = appDb.analysisDao().bookTotals()
        .map { DashboardTotals(it.income, it.expense, it.activeCount) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val currentBalance: StateFlow<Long> = dashboardTotals.filterNotNull()
        .map { it.balance }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    // PENDAPATAN & PENGELUARAN: mengikuti bulan yang sedang dipilih, sama seperti
    // bagian anggaran. Jadi memutar bulan ikut mengubah kedua angka ini, sedangkan
    // SALDO TOTAL di atasnya tetap.
    // M2: agregat bulanan dihitung SQL (AnalysisDao) dan berhenti memuat seluruh tabel.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal val monthTotals: StateFlow<MonthTotals?> = selectedBudgetOffset
        .flatMapLatest { offset ->
            val (rangeStart, rangeEnd) = getMonthRange(offset)
            appDb.analysisDao().monthTotals(rangeStart, rangeEnd)
                .map { MonthTotals(it.income, it.expense) }
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val totalIncome: StateFlow<Long> = monthTotals.filterNotNull()
        .map { it.income }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val totalExpense: StateFlow<Long> = monthTotals.filterNotNull()
        .map { it.expense }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    private fun getMonthRange(offset: Int): Pair<Long, Long> {
        val now = java.time.Instant.now()
            .atZone(java.time.ZoneId.systemDefault())
            .toLocalDate()
        val target = now.plusMonths(offset.toLong())
        val start = target.withDayOfMonth(1)
            .atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        val end = target.withDayOfMonth(target.lengthOfMonth())
            .plusDays(1)
            .atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli() - 1
        return start to end
    }

    init {
        // Automatically keep category logic sensible when type changes
        formType.onEach { type ->
            if (type == "income") {
                if (!incomeCategories.value.contains(formCategory.value)) {
                    formCategory.value = incomeCategories.value.firstOrNull() ?: "Gaji"
                }
            } else {
                if (!expenseCategories.value.contains(formCategory.value)) {
                    formCategory.value = expenseCategories.value.firstOrNull() ?: "Makanan & Minuman"
                }
            }
        }.launchIn(viewModelScope)

        // One-time cleanup for old categories that were saved with emojis:
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val hasCleaned = prefs.getBoolean("has_cleaned_emojis_categories", false)
            if (!hasCleaned) {
                try {
                    val rawRecordsFlow = repository.allRecords
                    val records = rawRecordsFlow.first()
                    for (record in records) {
                        val (_, cleanCategory) = com.example.ui.util.CategoryIconMapper.extractEmojiAndLabel(record.category)
                        if (record.category != cleanCategory && cleanCategory.isNotBlank()) {
                            repository.update(record.copy(category = cleanCategory))
                        }
                    }
                    prefs.edit().putBoolean("has_cleaned_emojis_categories", true).apply()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
        checkAndProcessRecurringTransactions()
    }

    /**
     * Debug helper to seed sample transaction data when database is empty.
     */
    fun seedSampleData() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                if (repository.getRecordCount() == 0) {
                    val sampleData = mutableListOf<FinancialRecord>()
                    val cal = java.util.Calendar.getInstance()

                    // --- CURRENT MONTH ---
                    cal.set(java.util.Calendar.DAY_OF_MONTH, 10)
                    sampleData.add(FinancialRecord(0, "Gaji Bulanan", 5000000L, "income", "Gaji", cal.timeInMillis, "Gaji pokok"))
                    cal.set(java.util.Calendar.DAY_OF_MONTH, 8)
                    sampleData.add(FinancialRecord(0, "Makan Siang", 25000L, "expense", "Makanan & Minuman", cal.timeInMillis, "Bakso"))
                    cal.set(java.util.Calendar.DAY_OF_MONTH, 5)
                    sampleData.add(FinancialRecord(0, "Beli Buku", 150000L, "expense", "Belanja", cal.timeInMillis, "Buku Android"))
                    cal.set(java.util.Calendar.DAY_OF_MONTH, 3)
                    sampleData.add(FinancialRecord(0, "Transportasi Gojek", 20000L, "expense", "Transportasi", cal.timeInMillis, "Ke kantor"))

                    // --- LAST MONTH (1 Month Ago) ---
                    val lastMonthCal = java.util.Calendar.getInstance()
                    lastMonthCal.add(java.util.Calendar.MONTH, -1)
                    lastMonthCal.set(java.util.Calendar.DAY_OF_MONTH, 10)
                    sampleData.add(FinancialRecord(0, "Gaji Bulanan", 5000000L, "income", "Gaji", lastMonthCal.timeInMillis, "Gaji pokok"))
                    lastMonthCal.set(java.util.Calendar.DAY_OF_MONTH, 15)
                    sampleData.add(FinancialRecord(0, "Belanja Sepatu Baru", 450000L, "expense", "Belanja", lastMonthCal.timeInMillis, "Sepatu lari"))
                    lastMonthCal.set(java.util.Calendar.DAY_OF_MONTH, 18)
                    sampleData.add(FinancialRecord(0, "Makan Malam Bersama", 180000L, "expense", "Makanan & Minuman", lastMonthCal.timeInMillis, "Restoran"))
                    lastMonthCal.set(java.util.Calendar.DAY_OF_MONTH, 22)
                    sampleData.add(FinancialRecord(0, "Langganan Netflix", 54000L, "expense", "Langganan", lastMonthCal.timeInMillis, "Paket Standard"))

                    // --- 2 MONTHS AGO ---
                    val twoMonthsAgoCal = java.util.Calendar.getInstance()
                    twoMonthsAgoCal.add(java.util.Calendar.MONTH, -2)
                    twoMonthsAgoCal.set(java.util.Calendar.DAY_OF_MONTH, 10)
                    sampleData.add(FinancialRecord(0, "Gaji Bulanan", 5000000L, "income", "Gaji", twoMonthsAgoCal.timeInMillis, "Gaji pokok"))
                    twoMonthsAgoCal.set(java.util.Calendar.DAY_OF_MONTH, 5)
                    sampleData.add(FinancialRecord(0, "Servis Motor", 350000L, "expense", "Transportasi", twoMonthsAgoCal.timeInMillis, "Ganti oli & ban"))
                    twoMonthsAgoCal.set(java.util.Calendar.DAY_OF_MONTH, 12)
                    sampleData.add(FinancialRecord(0, "Makan Bakso Lapangan", 30000L, "expense", "Makanan & Minuman", twoMonthsAgoCal.timeInMillis, ""))
                    twoMonthsAgoCal.set(java.util.Calendar.DAY_OF_MONTH, 20)
                    sampleData.add(FinancialRecord(0, "Tagihan Internet Wifi", 150000L, "expense", "Internet & Pulsa", twoMonthsAgoCal.timeInMillis, "Bulanan"))
                    twoMonthsAgoCal.set(java.util.Calendar.DAY_OF_MONTH, 25)
                    sampleData.add(FinancialRecord(0, "Tiket Bioskop", 65000L, "expense", "Hiburan", twoMonthsAgoCal.timeInMillis, "Nonton film"))

                    repository.insertAll(sampleData)
                    uiEvent.emit(UiEvent.ShowToast("Transaksi contoh ditambahkan."))
                } else {
                    uiEvent.emit(UiEvent.ShowToast("Data contoh hanya bisa ditambahkan ke buku kosong."))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private val localCategories = com.example.domain.LocalCategoryPreferences(prefs)

    private val iconUpdates = kotlinx.coroutines.flow.MutableStateFlow(0)
    internal val iconRevision = iconUpdates as kotlinx.coroutines.flow.StateFlow<Int>
    internal fun iconForId(id: String) = prefs.getInt("category_art:$id", -1)
    private fun setIcon(id: String, icon: Int?) {
        if (icon == null) return
        val editor = prefs.edit()
        if (icon < 0) editor.remove("category_art:$id") else editor.putInt("category_art:$id", icon)
        editor.apply()
        iconUpdates.value++
    }

    fun categoryKeywords(type: String, name: String): String {
        val categories = if (type == "income") incomeCategoryEntities else expenseCategoryEntities
        return categories.value.firstOrNull { it.name == name }?.let { localCategories.keywords(it.id) }.orEmpty()
    }

    /**
     * Menambah kategori. Hasil nyata dikembalikan (bukan selalu `true`) supaya
     * dialog bisa menampilkan kegagalan, mis. duplikat beda huruf besar-kecil.
     */
    suspend fun addCategory(type: String, category: String, keywords: String = "", icon: Int? = null): Boolean {
        val (_, cleanName) = com.example.ui.util.CategoryIconMapper.extractEmojiAndLabel(category.trim())
        val trimmed = cleanName.ifBlank { category.trim() }.trim()
        if (trimmed.isEmpty()) return false
        return withContext(Dispatchers.IO) {
            val created = categoryRepository.add(type, trimmed)
            val added = created != null
            if (created != null) {
                localCategories.setKeywords(created.id, keywords)
                setIcon(created.id, icon)
                pushPendingToCloud()
                uiEvent.emit(UiEvent.ShowToast("Kategori \"$trimmed\" ditambahkan."))
            }
            added
        }
    }

    /**
     * Menghapus kategori: soft delete kategori + pindah transaksi (termasuk isi
     * Sampah) + cabut anggaran, semuanya dalam SATU transaksi (H7). Gagal di
     * tengah = rollback penuh; tidak ada transaksi yang menunjuk kategori mati.
     */
    suspend fun deleteCategory(type: String, category: String): Boolean {
        val trimmed = category.trim()
        return try {
            val deletedId = appDb.withTransaction {
                val existing = categoryRepository.findByName(type, trimmed) ?: return@withTransaction null
                if (!categoryRepository.softDelete(existing.id)) return@withTransaction null

                val fallback = categoryRepository.findByName(type, FALLBACK_CATEGORY_NAME)
                    ?: categoryRepository.add(type, FALLBACK_CATEGORY_NAME)
                if (fallback != null) categoryCascade.applyMove(existing.id, fallback)
                categoryBudgetRepository.setLimit(existing.id, 0L)
                existing.id
            }
            val ok = deletedId != null
            if (deletedId != null) {
                localCategories.forget(deletedId)
                setIcon(deletedId, -1)
                if (formCategory.value == trimmed) {
                    val replacement = categoryRepository.getByType(type).firstOrNull()
                    if (replacement != null) formCategory.value = replacement.name
                }
                pushPendingToCloud()
                uiEvent.emit(UiEvent.ShowToast("Kategori \"$trimmed\" dihapus."))
            }
            ok
        } catch (e: Exception) {
            uiEvent.emit(
                UiEvent.ShowAlert(
                    "Gagal Menghapus Kategori",
                    "Kategori tidak dihapus. Coba lagi."
                )
            )
            false
        }
    }

    /**
     * Mengubah nama kategori. ID kategori tetap sama, jadi anggaran tetap tertaut,
     * dan nama yang tersimpan di transaksi ikut diperbarui. Kategori + cascade
     * dijalankan dalam satu transaksi Room supaya gagal di tengah tidak
     * meninggalkan nama kategori baru dengan transaksi yang masih nama lama.
     */
    suspend fun renameCategory(type: String, currentName: String, newName: String, keywords: String? = null, icon: Int? = null): Boolean {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return false

        return try {
            val renamedId = appDb.withTransaction {
                val existing = categoryRepository.findByName(type, currentName.trim())
                    ?: return@withTransaction null
                if (existing.name == trimmed) return@withTransaction existing.id
                if (!categoryRepository.rename(existing.id, trimmed)) return@withTransaction null

                categoryCascade.applyRename(existing, trimmed)
                existing.id
            }
            val renamed = renamedId != null
            if (renamedId != null) {
                setIcon(renamedId, icon)
                if (keywords != null) localCategories.setKeywords(renamedId, keywords)
                if (currentName == trimmed) return true
                if (formCategory.value == currentName.trim()) formCategory.value = trimmed
                pushPendingToCloud()
            }
            renamed
        } catch (e: Exception) {
            uiEvent.emit(
                UiEvent.ShowAlert(
                    "Gagal Mengubah Nama Kategori",
                    "Nama kategori tidak diubah. Coba lagi."
                )
            )
            false
        }
    }

    val editConflict = MutableStateFlow(false)
    fun copyDraft() {
        editingSyncKey = ""
        editingRevision = 0L
        _editingRecordId.value = null
        editConflict.value = false
    }

    suspend fun latestEdit(): FinancialRecord? = _editingRecordId.value?.let {
        appDb.financialRecordDao().findById(it)?.takeIf { row -> row.syncKey == editingSyncKey && !row.isDeleted }
    }

    fun setEditingRecord(record: FinancialRecord?) {
        editConflict.value = false
        if (record != null) {
            editingSyncKey = record.syncKey
            editingRevision = record.updatedAt
            _editingRecordId.value = record.id
            formDescription.value = record.description
            val rawAmt = record.amount.toString()
            formAmount.value = FormatUtils.formatInputNumber(rawAmt)
            formType.value = record.type
            formCategory.value = record.category
            formDate.value = record.date
            formNotes.value = record.notes
            
            // Clear prior form errors
            clearFormErrors()
        } else {
            resetForm()
        }
    }

    fun resetForm() {
        editingSyncKey = ""
        editingRevision = 0L
        _editingRecordId.value = null
        formDescription.value = ""
        formAmount.value = ""
        formType.value = "expense"
        formCategory.value = expenseCategories.value.firstOrNull { it == "Makanan & Minuman" } ?: expenseCategories.value.firstOrNull() ?: "Makanan & Minuman"
        formDate.value = System.currentTimeMillis()
        formNotes.value = ""
        clearFormErrors()
    }

    private fun clearFormErrors() {
        descriptionError.value = null
        amountError.value = null
        dateError.value = null
    }

    private var saving = false
    private var bookOwner = com.example.util.FirebaseSyncHelper.authIfConfigured(application)?.currentUser?.uid
    private val accountListener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { auth ->
        if (bookOwner != auth.currentUser?.uid) {
            bookOwner = auth.currentUser?.uid
            resetForm()
            resetFilters()
            uiGeneration.value++
        }
    }
    internal val uiGeneration = MutableStateFlow(0L)
    init { com.example.util.FirebaseSyncHelper.authIfConfigured(application)?.addAuthStateListener(accountListener) }
    override fun onCleared() {
        com.example.util.FirebaseSyncHelper.authIfConfigured(getApplication())?.removeAuthStateListener(accountListener)
        super.onCleared()
    }


    private fun draft() = listOf(_editingRecordId.value, editingSyncKey, editingRevision, formDescription.value, formAmount.value,
        formType.value, formCategory.value, formDate.value, formNotes.value)

    suspend fun validateAndSave(): Boolean {
        if (saving) return false
        var isValid = true

        val desc = formDescription.value.trim()
        if (desc.isEmpty()) {
            descriptionError.value = "Isi nama transaksi."
            isValid = false
        } else {
            descriptionError.value = null
        }

        val amtStr = formAmount.value.trim().replace(".", "")
        val amt = amtStr.toLongOrNull()
        if (amtStr.isEmpty()) {
            amountError.value = "Isi jumlah transaksi."
            isValid = false
        } else if (amt == null || amt <= 0L) {
            amountError.value = "Masukkan jumlah lebih dari nol."
            isValid = false
        } else if (amt > FinancialRecordRepository.MAX_AMOUNT) {
            // M12: batas atas eksplisit, bukan hanya toLongOrNull (overflow).
            amountError.value = "Jumlah melebihi batas maksimum"
            isValid = false
        } else {
            amountError.value = null
        }

        // Tanggal validation
        if (formDate.value <= 0) {
            dateError.value = "Tanggal tidak valid"
            isValid = false
        } else {
            dateError.value = null
        }

        if (!isValid) return false

        // Ambil sekali supaya mode edit tidak berubah di tengah proses simpan.
        val editingId = _editingRecordId.value
        val record = FinancialRecord(
            id = editingId ?: 0,
            syncKey = editingSyncKey,
            updatedAt = editingRevision,
            description = desc,
            amount = amt ?: 0L,
            type = formType.value,
            category = formCategory.value,
            date = formDate.value,
            notes = formNotes.value.trim()
        )

        val submitted = draft()
        saving = true
        // The write belongs to the VM. Returning to another screen cancels only navigation.
        return viewModelScope.async {
            try {
                if (editingId != null) repository.update(record) else repository.insert(record)
                val same = submitted == draft()
                if (same) resetForm()
                pushPendingToCloud()
                com.example.util.TelemetryHelper.trackTransactionAction(
                    if (editingId != null) "edit" else "add", record.type, record.category, record.amount
                )
                uiEvent.emit(UiEvent.ShowToast(if (editingId != null)
                    "Perubahan tersimpan" else "Tercatat"))
                same
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: com.example.data.EditConflict) {
                editConflict.value = true
                false
            } catch (e: Exception) {
                uiEvent.emit(UiEvent.ShowAlert("Gagal Menyimpan", "Belum tersimpan. Periksa transaksi terbaru sebelum mencoba lagi. Draf masih tersedia."))
                false
            } finally {
                saving = false
            }
        }.await()
    }

    private fun pushPendingToCloud() {
        try { com.example.util.FirebaseSyncHelper.requestPush(getApplication()) }
        catch (_: Exception) { com.example.util.SecureLog.w("Catbit", "Sinkronisasi tertunda.") }
    }

    fun deleteRecord(record: FinancialRecord) {
        viewModelScope.launch {
            try {
                if (!repository.delete(record)) {
                    uiEvent.emit(UiEvent.ShowToast("Transaksi sudah tidak tersedia."))
                    return@launch
                }
                pushPendingToCloud()
                com.example.util.TelemetryHelper.trackTransactionAction("delete", record.type, record.category, record.amount)
                uiEvent.emit(UiEvent.Trashed(record))
                if (_editingRecordId.value == record.id) {
                    resetForm()
                }
            } catch (e: Exception) {
                uiEvent.emit(UiEvent.ShowAlert("Gagal Menghapus", "Gagal menghapus transaksi. Coba lagi."))
            }
        }
    }

    // ---- Sampah (trash) ----
    // Penghapusan bersifat soft delete, jadi record yang "dihapus" masih
    // bisa dipulihkan dari sini.
    val deletedRecords: StateFlow<List<FinancialRecord>> = repository.getDeletedRecords()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun restoreFromTrash(record: FinancialRecord) {
        viewModelScope.launch {
            try {
                repository.restore(record)
                pushPendingToCloud()
                uiEvent.emit(UiEvent.ShowToast("${record.description} berhasil dipulihkan!"))
            } catch (e: Exception) {
                uiEvent.emit(UiEvent.ShowAlert("Gagal Memulihkan", "Gagal memulihkan transaksi. Coba lagi."))
            }
        }
    }

    fun restoreAllFromTrash() {
        viewModelScope.launch {
            try {
                val items = repository.getDeletedRecords().first()
                if (items.isEmpty()) {
                    uiEvent.emit(UiEvent.ShowToast("Sampah sudah kosong."))
                    return@launch
                }
                repository.restore(items)
                pushPendingToCloud()
                uiEvent.emit(UiEvent.ShowToast("${items.size} transaksi berhasil dipulihkan!"))
            } catch (e: Exception) {
                uiEvent.emit(UiEvent.ShowAlert("Gagal Memulihkan", "Gagal memulihkan transaksi. Coba lagi."))
            }
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            try {
                val trashed = repository.getDeletedRecords().first()
                if (trashed.isEmpty()) {
                    uiEvent.emit(UiEvent.ShowToast("Sampah sudah kosong."))
                    return@launch
                }
                val context = getApplication<Application>()
                val forCloud = com.example.data.sync.SyncCursors.getLastUid(context) != null
                repository.emptyTrash(forCloud)
                if (forCloud) {
                    try {
                        com.example.util.FirebaseSyncHelper.purgeRecordsFromFirestore(context)
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        uiEvent.emit(UiEvent.ShowToast("Sampah di HP sudah kosong. Penghapusan di perangkat lain menunggu sinkronisasi."))
                        return@launch
                    }
                }
                uiEvent.emit(UiEvent.ShowToast("Sampah dikosongkan."))
            } catch (e: Exception) {
                uiEvent.emit(UiEvent.ShowAlert("Gagal Mengosongkan", "Gagal mengosongkan sampah. Coba lagi."))
            }
        }
    }

    /**
     * Hapus semua transaksi aktif: dipindahkan ke Sampah, bukan dihapus
     * permanen, sehingga masih bisa dipulihkan dari tab Simpan.
     */
    fun deleteAllRecords() {
        viewModelScope.launch {
            try {
                val count = repository.getRecordCount()
                if (count == 0) {
                    uiEvent.emit(UiEvent.ShowToast("Belum ada transaksi untuk dihapus."))
                    return@launch
                }
                repository.moveAllActiveToTrash()
                pushPendingToCloud()
                com.example.util.TelemetryHelper.trackBackupAction("delete_all", true, "$count transaksi dipindahkan ke Sampah")
                uiEvent.emit(UiEvent.ShowToast("$count transaksi dipindahkan ke Sampah."))
            } catch (e: Exception) {
                uiEvent.emit(UiEvent.ShowAlert("Gagal Menghapus", "Gagal menghapus transaksi. Coba lagi."))
            }
        }
    }

    // Export validation and logic
    /** Kategori yang muncul di data impor otomatis ditambahkan ke tabel kategori. */
    private suspend fun importCategoriesFromRecords(records: List<FinancialRecord>) {
        // M20: muat kategori sekali per tipe (hindari satu query per baris impor).
        val knownByType = HashMap<String, MutableSet<String>>()
        for (type in listOf("income", "expense")) {
            knownByType[type] = categoryRepository.getByType(type)
                .mapTo(HashSet()) { it.name.trim().lowercase() }
        }
        for (record in records) {
            val (_, cat) = com.example.ui.util.CategoryIconMapper.extractEmojiAndLabel(record.category.trim())
            val cleanCat = cat.ifBlank { record.category.trim() }.trim()
            if (cleanCat.isEmpty()) continue
            val known = knownByType[record.type] ?: continue

            if (known.add(cleanCat.lowercase())) {
                categoryRepository.add(record.type, cleanCat)
            }
        }
    }

    /**
     * Escape nilai CSV + netralkan formula spreadsheet (M9), sama seperti sisi impor:
     * nilai berawalan `=`, `+`, `-`, `@`, tab, CR, LF diberi awalan apostrof supaya
     * tidak dieksekusi sebagai formula saat file dibuka Excel/Sheets.
     */
    private fun escapeCsvField(field: String): String {
        val neutralized = if (field.isNotEmpty() && field[0] in setOf('=', '+', '-', '@', '\t', '\r', '\n')) {
            "'" + field
        } else {
            field
        }
        return "\"" + neutralized.replace("\"", "\"\"") + "\""
    }

    private suspend fun reportRows(month: YearMonth, zone: ZoneId) =
        appDb.financialRecordDao().reportRows(
            month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        )

    suspend fun writeCsv(output: OutputStream, selectedMonths: List<YearMonth>) {
        val zone = ZoneId.systemDefault()
        val rows = appDb.withTransaction {
            selectedMonths.distinct().sorted().flatMap { reportRows(it, zone) }
        }
        val sb = output.bufferedWriter(Charsets.UTF_8)
        // BOM UTF-8 supaya Excel membaca file sebagai UTF-8, diikuti baris header.
        sb.append('\uFEFF')
        sb.append("Deskripsi,Jumlah,Tipe,Kategori,Tanggal,Catatan\n")
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        
        sdf.timeZone = java.util.TimeZone.getTimeZone(zone)
        rows.forEach { record ->
            sb.append(escapeCsvField(record.description)).append(",")
            sb.append(record.amount.toString()).append(",")
            val typeLabel = if (record.type == "income") "Pemasukan" else "Pengeluaran"
            sb.append(escapeCsvField(typeLabel)).append(",")
            sb.append(escapeCsvField(record.category)).append(",")
            val formattedDate = sdf.format(java.util.Date(record.date))
            sb.append(escapeCsvField(formattedDate)).append(",")
            sb.append(escapeCsvField(record.notes)).append("\n")
        }
        sb.flush()
    }

    /**
     * Impor baris dari file Excel/CSV.
     *
     * [mode] menentukan nasib data lama: [ImportMode.MERGE] hanya menambahkan baris
     * baru, sedangkan [ImportMode.REPLACE] memindahkan semua transaksi aktif ke
     * Sampah (masih bisa dipulihkan) lalu memasukkan baris impor. Tidak ada jalur
     * yang menghapus data secara permanen.
     *
     * Parsing dan tulis database dijalankan di [Dispatchers.IO] karena file bisa besar.
     * Hasil sukses/gagal dilaporkan lewat uiEvent, bukan lewat nilai balik.
     */
    fun importCsvRecords(parsedList: List<FinancialRecord>, mode: ImportMode) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    appDb.withTransaction {
                        importCategoriesFromRecords(parsedList)
                        if (mode == ImportMode.REPLACE) {
                            repository.replaceAllSoft(parsedList)
                        } else {
                            repository.mergeAll(parsedList)
                        }
                    }
                }
                pushPendingToCloud()
                uiEvent.emit(
                    UiEvent.ShowToast(
                        if (mode == ImportMode.REPLACE) {
                            "Berhasil mengganti data aktif dengan ${parsedList.size} transaksi dari Excel/CSV. Data lama dipindah ke Sampah dan masih bisa dipulihkan."
                        } else {
                            "Berhasil menambahkan ${parsedList.size} transaksi dari Excel/CSV ke data yang ada."
                        }
                    )
                )
            } catch (e: Exception) {
                uiEvent.emit(UiEvent.ShowAlert("Impor Gagal", "Impor belum tersimpan. Coba lagi."))
            }
        }
    }

    // Generate Monthly PDF Report
    suspend fun generatePdfReport(outputStream: OutputStream, selectedMonths: List<YearMonth>) {
        val document = PdfDocument()
        try {
            renderPdf(document, outputStream, selectedMonths)
        } finally {
            document.close()
        }
    }

    private data class ReportSnapshot(
        val rows: Map<YearMonth, List<FinancialRecord>>,
        val limits: Map<String, Long>,
        val names: Map<String, String>,
        val monthlyLimit: Long
    )

    private suspend fun renderPdf(pdfDocument: PdfDocument, outputStream: OutputStream, selectedMonths: List<YearMonth>) {
        var pageNumber = 1

        val sortedMonths = if (selectedMonths.isEmpty()) {
            listOf(YearMonth.now())
        } else {
            selectedMonths.sorted()
        }

        fun getMonthNameIndo(monthVal: Int): String {
            return when (monthVal) {
                1 -> "Januari"
                2 -> "Februari"
                3 -> "Maret"
                4 -> "April"
                5 -> "Mei"
                6 -> "Juni"
                7 -> "Juli"
                8 -> "Agustus"
                9 -> "September"
                10 -> "Oktober"
                11 -> "November"
                12 -> "Desember"
                else -> ""
            }
        }

        val zone = ZoneId.systemDefault()
        // Get one consistent snapshot. Do not hold a Room transaction while drawing.
        val (reports, limits, names, budgetLimitSnapshot) = appDb.withTransaction {
            ReportSnapshot(
                sortedMonths.associateWith { reportRows(it, zone) },
                appDb.categoryBudgetDao().reportBudgets().associate { it.categoryId to it.budgetLimit },
                appDb.categoryDao().getByType("expense").associate { it.id to it.name },
                appDb.appSettingDao().find(SyncableSettings.MONTHLY_BUDGET_LIMIT)?.valueLong ?: 0L
            )
        }
        val stripe = Paint().apply { color = android.graphics.Color.parseColor("#F8FAFC") }
        for ((ym, monthRecords) in reports) {
            var pageInfo = PdfDocument.PageInfo.Builder(595, 842, pageNumber).create()
            var currentPage = pdfDocument.startPage(pageInfo)
            var canvas = currentPage.canvas
            var y = 60f

            fun fit(text: String, width: Float, style: Paint): String {
                if (style.measureText(text) <= width) return text
                val suffix = "..."
                val count = style.breakText(text, true, width - style.measureText(suffix), null)
                return text.take(count).trimEnd { it.isHighSurrogate() } + suffix
            }

            fun drawPageHeader(canvas: Canvas, page: Int) {
                val hPaint = Paint().apply {
                    isAntiAlias = true
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textSize = 9f
                    color = android.graphics.Color.parseColor("#475569")
                }
                val mLabel = "${getMonthNameIndo(ym.monthValue)} ${ym.year}"
                canvas.drawText("CATBIT - LAPORAN KEUANGAN [$mLabel]", 40f, 35f, hPaint)
                
                hPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                val pageStr = "Halaman $page"
                val textWidth = hPaint.measureText(pageStr)
                canvas.drawText(pageStr, 555f - textWidth, 35f, hPaint)
                
                hPaint.color = android.graphics.Color.parseColor("#E2E8F0")
                hPaint.strokeWidth = 1f
                canvas.drawLine(40f, 42f, 555f, 42f, hPaint)
            }

            fun checkPageBreak(requiredHeight: Float) {
                if (y + requiredHeight > 780f) {
                    pdfDocument.finishPage(currentPage)
                    pageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(595, 842, pageNumber).create()
                    currentPage = pdfDocument.startPage(pageInfo)
                    canvas = currentPage.canvas
                    y = 60f
                    drawPageHeader(canvas, pageNumber)
                }
            }

            drawPageHeader(canvas, pageNumber)

            val paint = Paint().apply { isAntiAlias = true }

            // Logo and Title Header
            paint.color = android.graphics.Color.parseColor("#4F46E5") // Indigo Accent
            canvas.drawRect(40f, y, 55f, y + 25f, paint)

            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 20f
            paint.color = android.graphics.Color.parseColor("#0F172A")
            canvas.drawText("CATBIT", 65f, y + 20f, paint)

            y += 35f

            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
            paint.textSize = 12f
            paint.color = android.graphics.Color.parseColor("#475569")
            canvas.drawText("mencatat keuangan semudah chat dengan teman", 40f, y, paint)

            // Print date
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.textSize = 10f
            val printDateStr = "Dicetak: " + FormatUtils.formatDate(System.currentTimeMillis())
            val dateWidth = paint.measureText(printDateStr)
            canvas.drawText(printDateStr, 555f - dateWidth, y, paint)

            y += 22f

            paint.color = android.graphics.Color.parseColor("#0F172A")
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 10f
            canvas.drawText("Laporan Keuangan Bulanan", 40f, y, paint)
            
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.color = android.graphics.Color.parseColor("#64748B")
            val periodLabel = "Periode: ${getMonthNameIndo(ym.monthValue)} ${ym.year}"
            canvas.drawText(periodLabel, 40f, y + 14f, paint)

            y += 24f
            paint.color = android.graphics.Color.parseColor("#E2E8F0")
            canvas.drawLine(40f, y, 555f, y, paint)

            var totalIn = 0L
            var totalOut = 0L
            monthRecords.forEach { record ->
                if (record.type == "income") totalIn += record.amount else totalOut += record.amount
            }
            val netBalance = totalIn - totalOut

            y += 15f

            // Draw Summary Box background
            paint.color = android.graphics.Color.parseColor("#F8FAFC")
            canvas.drawRect(40f, y, 555f, y + 55f, paint)

            // Summary Box border
            paint.color = android.graphics.Color.parseColor("#E2E8F0")
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            canvas.drawRect(40f, y, 555f, y + 55f, paint)
            paint.style = Paint.Style.FILL

            // Total In
            paint.color = android.graphics.Color.parseColor("#64748B")
            paint.textSize = 8.5f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText("TOTAL PEMASUKAN", 60f, y + 18f, paint)
            paint.color = android.graphics.Color.parseColor("#15803D")
            paint.textSize = 11f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(FormatUtils.formatRupiah(totalIn), 60f, y + 35f, paint)

            // Total Out
            paint.color = android.graphics.Color.parseColor("#64748B")
            paint.textSize = 8.5f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText("TOTAL PENGELUARAN", 230f, y + 18f, paint)
            paint.color = android.graphics.Color.parseColor("#B91C1C")
            paint.textSize = 11f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(FormatUtils.formatRupiah(totalOut), 230f, y + 35f, paint)

            // Net Balance
            paint.color = android.graphics.Color.parseColor("#64748B")
            paint.textSize = 8.5f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText("SALDO BERSIH", 400f, y + 18f, paint)
            paint.color = if (netBalance >= 0) android.graphics.Color.parseColor("#0F172A") else android.graphics.Color.parseColor("#B91C1C")
            paint.textSize = 11f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(FormatUtils.formatRupiah(netBalance), 400f, y + 35f, paint)

            y += 70f

            // --- SECTION BANNER: ANALISIS DAN ANGGARAN & KATEGORI ---
            paint.color = android.graphics.Color.parseColor("#0F172A")
            paint.textSize = 10f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("ANALISIS GRAFIK ARUS KAS, ANGGARAN & KATEGORI", 40f, y, paint)

            y += 8f

            // Clean Outer analytics card
            paint.color = android.graphics.Color.parseColor("#F1F5F9")
            canvas.drawRect(40f, y, 555f, y + 140f, paint)

            paint.color = android.graphics.Color.parseColor("#CBD5E1")
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            canvas.drawRect(40f, y, 555f, y + 140f, paint)
            paint.style = Paint.Style.FILL

            // Left Column: cashflow and budget bars
            paint.color = android.graphics.Color.parseColor("#1E293B")
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 8f
            canvas.drawText("Perbandingan Pemasukan vs Pengeluaran:", 55f, y + 18f, paint)

            val totalFlow = totalIn + totalOut
            val inRatio = if (totalFlow > 0) (totalIn.toDouble() / totalFlow).toFloat() else 0.5f
            val outRatio = if (totalFlow > 0) (totalOut.toDouble() / totalFlow).toFloat() else 0.5f

            val barY = y + 25f
            paint.color = android.graphics.Color.parseColor("#10B981") // Income
            canvas.drawRect(55f, barY, 55f + 220f * inRatio, barY + 8f, paint)
            
            paint.color = android.graphics.Color.parseColor("#EF4444") // Expense
            canvas.drawRect(55f + 220f * inRatio, barY, 275f, barY + 8f, paint)

            paint.color = android.graphics.Color.parseColor("#047857")
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 7f
            canvas.drawText("Pemasukan: ${String.format(java.util.Locale.forLanguageTag("id-ID"), "%.0f%%", inRatio * 100)}", 55f, barY + 16f, paint)
            
            paint.color = android.graphics.Color.parseColor("#B91C1C")
            val expRatioLabel = "Pengeluaran: ${String.format(java.util.Locale.forLanguageTag("id-ID"), "%.0f%%", outRatio * 100)}"
            val expRatioWidth = paint.measureText(expRatioLabel)
            canvas.drawText(expRatioLabel, 275f - expRatioWidth, barY + 16f, paint)

            // Budget limits underneath
            val activeLimit = budgetLimitSnapshot
            paint.color = android.graphics.Color.parseColor("#1E293B")
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 8f
            canvas.drawText("Laporan Realisasi Anggaran:", 55f, y + 62f, paint)

            val budgetTextY = y + 71f
            if (activeLimit <= 0L) {
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                paint.color = android.graphics.Color.parseColor("#64748B")
                paint.textSize = 7f
                canvas.drawText("Batas anggaran bulanan belum diatur.", 55f, budgetTextY, paint)
                canvas.drawText("Silakan atur di Dashboard.", 55f, budgetTextY + 10f, paint)
            } else {
                val budgetRatio = (totalOut.toDouble() / activeLimit).coerceAtMost(1.0).toFloat()
                val overBudget = totalOut > activeLimit

                paint.color = android.graphics.Color.parseColor("#E2E8F0") 
                canvas.drawRect(55f, budgetTextY, 275f, budgetTextY + 8f, paint)

                val fillColor = if (overBudget) "#DC2626" else "#4F46E5"
                paint.color = android.graphics.Color.parseColor(fillColor)
                canvas.drawRect(55f, budgetTextY, 55f + 220f * budgetRatio, budgetTextY + 8f, paint)

                paint.color = android.graphics.Color.parseColor("#334155")
                paint.textSize = 6.5f
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                canvas.drawText("Limit: ${FormatUtils.formatRupiah(activeLimit)}", 55f, budgetTextY + 16f, paint)
                canvas.drawText("Terpakai: ${FormatUtils.formatRupiah(totalOut)}", 55f, budgetTextY + 23f, paint)

                val remainingBudget = activeLimit - totalOut
                if (overBudget) {
                    paint.color = android.graphics.Color.parseColor("#DC2626")
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 6.5f
                    canvas.drawText("Overbudget!", 55f, budgetTextY + 31f, paint)
                } else {
                    paint.color = android.graphics.Color.parseColor("#15803D")
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 6.5f
                    canvas.drawText("Sisa: ${FormatUtils.formatRupiah(remainingBudget)}", 55f, budgetTextY + 31f, paint)
                }
            }

            // Right Column: Category breakdown Pie Chart
            val expenseRecords = monthRecords.filter { it.type == "expense" }
            val totalExpense = expenseRecords.sumOf { it.amount }

            if (totalExpense > 0L) {
                paint.color = android.graphics.Color.parseColor("#1E293B")
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8f
                canvas.drawText("Analisis Pengeluaran Kategori:", 310f, y + 18f, paint)

                val categoryStats = expenseRecords.groupBy { it.category }
                    .map { (cat, recs) -> cat to recs.sumOf { it.amount } }
                    .sortedByDescending { it.second }

                val topSlices = mutableListOf<Pair<String, Long>>()
                var otherSum = 0L
                categoryStats.forEachIndexed { sIdx, pair ->
                    if (sIdx < 4) {
                        topSlices.add(pair)
                    } else {
                        otherSum += pair.second
                    }
                }
                if (otherSum > 0L) {
                    topSlices.add("Lainnya" to otherSum)
                }

                val sliceColors = listOf(
                    "#6366F1", // Indigo
                    "#10B981", // Emerald
                    "#F59E0B", // Amber
                    "#EC4899", // Pink
                    "#8B5CF6", // Violet
                    "#64748B"  // Slate for other
                )

                var currentAngle = -90f
                val pieRect = android.graphics.RectF(310f, y + 30f, 390f, y + 110f)

                topSlices.forEachIndexed { sIdx, slice ->
                    val ratio = (slice.second.toDouble() / totalExpense).toFloat()
                    val sweepAngle = ratio * 360f
                    val colorHex = if (slice.first == "Lainnya") "#64748B" else sliceColors[sIdx % sliceColors.size]
                    
                    paint.color = android.graphics.Color.parseColor(colorHex)
                    paint.style = Paint.Style.FILL
                    canvas.drawArc(pieRect, currentAngle, sweepAngle, true, paint)

                    paint.color = android.graphics.Color.WHITE
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 1f
                    canvas.drawArc(pieRect, currentAngle, sweepAngle, true, paint)
                    paint.style = Paint.Style.FILL

                    currentAngle += sweepAngle
                }

                // Legend
                var legendY = y + 34f
                topSlices.forEachIndexed { sIdx, slice ->
                    val ratio = slice.second.toDouble() / totalExpense
                    val colorHex = if (slice.first == "Lainnya") "#64748B" else sliceColors[sIdx % sliceColors.size]

                    paint.color = android.graphics.Color.parseColor(colorHex)
                    canvas.drawRect(405f, legendY - 5f, 411f, legendY + 1f, paint)

                    paint.color = android.graphics.Color.parseColor("#334155")
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 6.5f

                    val pctStr = String.format(java.util.Locale.forLanguageTag("id-ID"), "%.0f%%", ratio * 100)
                    val suffix = " ($pctStr)"
                    val fullLabel = fit(slice.first, 115f - paint.measureText(suffix), paint) + suffix
                    canvas.drawText(fullLabel, 416f, legendY, paint)

                    paint.color = android.graphics.Color.parseColor("#64748B")
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                    paint.textSize = 5.5f
                    canvas.drawText(FormatUtils.formatRupiah(slice.second), 416f, legendY + 6f, paint)

                    legendY += 15f
                }
            } else {
                paint.color = android.graphics.Color.parseColor("#1E293B")
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 8f
                canvas.drawText("Analisis Pengeluaran Kategori:", 310f, y + 18f, paint)

                paint.color = android.graphics.Color.parseColor("#CBD5E1")
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.5f
                canvas.drawCircle(350f, y + 70f, 25f, paint)
                paint.style = Paint.Style.FILL

                paint.color = android.graphics.Color.parseColor("#64748B")
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                paint.textSize = 7f
                canvas.drawText("Tidak ada pengeluaran", 390f, y + 68f, paint)
                canvas.drawText("pada bulan ini.", 390f, y + 76f, paint)
            }

            y += 155f

            val activeCatBudgets = reportBudgetLines(monthRecords, limits, names)
            if (activeCatBudgets.isNotEmpty()) {
                fun drawBudgetHeader() {
                    paint.color = android.graphics.Color.parseColor("#0F172A")
                    paint.textSize = 10f
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    canvas.drawText("ANGGARAN KATEGORI DETAIL", 40f, y, paint)

                    y += 10f

                    paint.color = android.graphics.Color.parseColor("#475569")
                    canvas.drawRect(40f, y, 555f, y + 16f, paint)

                    paint.color = android.graphics.Color.WHITE
                    paint.textSize = 8f
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    canvas.drawText("Kategori", 45f, y + 11f, paint)
                    canvas.drawText("Terpakai", 200f, y + 11f, paint)
                    canvas.drawText("Limit Anggaran", 310f, y + 11f, paint)
                    canvas.drawText("Status / Sisa", 430f, y + 11f, paint)

                    y += 16f
                }
                checkPageBreak(50f)
                drawBudgetHeader()

                activeCatBudgets.forEach { (cat, limit, spent) ->
                    if (y + 16f > 780f) {
                        checkPageBreak(16f)
                        drawBudgetHeader()
                    }
                    val isOver = spent > limit
                    val remaining = limit - spent
                    
                    paint.color = android.graphics.Color.parseColor("#F8FAFC")
                    canvas.drawRect(40f, y, 555f, y + 14f, paint)
                    
                    paint.textSize = 7.5f
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                    
                    paint.color = android.graphics.Color.parseColor("#0F172A")
                    canvas.drawText(fit(cat, 145f, paint), 45f, y + 10f, paint)
                    canvas.drawText(FormatUtils.formatRupiah(spent), 200f, y + 10f, paint)
                    canvas.drawText(FormatUtils.formatRupiah(limit), 310f, y + 10f, paint)
                    
                    if (isOver) {
                        paint.color = android.graphics.Color.parseColor("#B91C1C")
                        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        canvas.drawText("Overbudget (${FormatUtils.formatRupiah(spent - limit)})", 430f, y + 10f, paint)
                    } else {
                        paint.color = android.graphics.Color.parseColor("#15803D")
                        canvas.drawText("Sisa: ${FormatUtils.formatRupiah(remaining)}", 430f, y + 10f, paint)
                    }
                    
                    paint.color = android.graphics.Color.parseColor("#E2E8F0")
                    canvas.drawLine(40f, y + 14f, 555f, y + 14f, paint)
                    
                    y += 14f
                }
                y += 20f
            }

            fun drawTableHeader() {
                // Table title
                paint.color = android.graphics.Color.parseColor("#0F172A")
                paint.textSize = 10f
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                canvas.drawText("DAFTAR TRANSAKSI DETAIL", 40f, y, paint)

                y += 10f

                // Drawing Table Headers
                paint.color = android.graphics.Color.parseColor("#334155")
                canvas.drawRect(40f, y, 555f, y + 18f, paint)

                paint.color = android.graphics.Color.WHITE
                paint.textSize = 8.5f
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                canvas.drawText("No", 45f, y + 12f, paint)
                canvas.drawText("Tanggal", 75f, y + 12f, paint)
                canvas.drawText("Deskripsi", 145f, y + 12f, paint)
                canvas.drawText("Kategori", 300f, y + 12f, paint)
                canvas.drawText("Tipe", 390f, y + 12f, paint)
                val amountTitleWidth = paint.measureText("Jumlah")
                canvas.drawText("Jumlah", 550f - amountTitleWidth, y + 12f, paint)

                y += 18f
            }
            checkPageBreak(58f)
            drawTableHeader()

            if (monthRecords.isEmpty()) {
                checkPageBreak(30f)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                paint.textSize = 9.5f
                paint.color = android.graphics.Color.parseColor("#64748B")
                canvas.drawText("Tidak ada transaksi untuk bulan yang dipilih.", 45f, y + 14f, paint)
            } else {
                monthRecords.forEachIndexed { idx, rec ->
                    if (y + 22f > 780f) {
                        checkPageBreak(22f)
                        drawTableHeader()
                    }

                    // Alternating rows bg
                    if (idx % 2 == 1) {
                        canvas.drawRect(40f, y, 555f, y + 18f, stripe)
                    }

                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                    paint.textSize = 8f
                    paint.color = android.graphics.Color.parseColor("#334155")

                    // Index
                    canvas.drawText((idx + 1).toString(), 45f, y + 12f, paint)

                    // Date
                    canvas.drawText(FormatUtils.formatDate(rec.date), 75f, y + 12f, paint)

                    canvas.drawText(fit(rec.description, 145f, paint), 145f, y + 12f, paint)
                    canvas.drawText(fit(rec.category, 85f, paint), 300f, y + 12f, paint)

                    // Type
                    val typeLabel = if (rec.type == "income") "Pemasukan" else "Pengeluaran"
                    canvas.drawText(typeLabel, 390f, y + 12f, paint)

                    // Amount
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.color = if (rec.type == "income") {
                        android.graphics.Color.parseColor("#166534")
                    } else {
                        android.graphics.Color.parseColor("#991B1B")
                    }
                    val amtStr = FormatUtils.formatRupiah(rec.amount)
                    val amtW = paint.measureText(amtStr)
                    canvas.drawText(amtStr, 550f - amtW, y + 12f, paint)

                    y += 18f
                }
            }

            pdfDocument.finishPage(currentPage)
            pageNumber++
        }

        pdfDocument.writeTo(outputStream)
    }

    fun addRecurringTransaction(
        description: String,
        amount: Long,
        type: String,
        category: String,
        dayOfMonth: Int,
        notes: String
    ) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val recurring = RecurringTransaction(
                    description = description,
                    amount = amount,
                    type = type,
                    category = category,
                    dayOfMonth = dayOfMonth,
                    notes = notes,
                    lastRunDate = null,
                    isActive = true
                )
                recurringRepository.insert(recurring)

                checkAndProcessRecurringTransactions()
                // L8: mutasi recurring juga harus mendorong antrean PENDING ke cloud,
                // sama seperti transaksi biasa.
                pushPendingToCloud()
                uiEvent.emit(UiEvent.ShowToast("Jadwal ditambahkan."))
            } catch (e: Exception) {
                e.printStackTrace()
                uiEvent.emit(UiEvent.ShowToast("Jadwal belum ditambahkan. Coba lagi."))
            }
        }
    }

    fun deleteRecurringTransaction(item: RecurringTransaction) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                // Soft delete: aksi hapus ikut tersinkron ke perangkat lain.
                recurringRepository.softDelete(item)
                pushPendingToCloud()
                uiEvent.emit(UiEvent.ShowToast("Jadwal dihapus."))
            } catch (e: Exception) {
                e.printStackTrace()
                uiEvent.emit(UiEvent.ShowToast("Jadwal belum dihapus. Coba lagi."))
            }
        }
    }

    // Use the same dates and deterministic keys as reconciliation. A previously generated
    // (even trashed) entry must not be counted as a new catch-up transaction.
    internal suspend fun pendingOccurrences(item: RecurringTransaction): Int = withContext(Dispatchers.IO) {
        val today = java.time.LocalDate.now()
        val zone = java.time.ZoneId.systemDefault()
        val last = item.lastRunDate
        val end = java.time.YearMonth.from(today)
        var month = last?.let { java.time.YearMonth.from(java.time.Instant.ofEpochMilli(it).atZone(zone)) } ?: end
        var count = 0
        while (month <= end) {
            val day = month.atDay(minOf(month.lengthOfMonth(), item.dayOfMonth))
            if (day <= today && (last == null || day.atTime(12,0).atZone(zone).toInstant().toEpochMilli() > last)) {
                val key = com.example.data.SyncKeys.recurringGenerated(item, month)
                if (repository.findBySyncKey(key) == null) count++
            }
            month = month.plusMonths(1)
        }
        count
    }

    fun toggleRecurringTransactionActive(item: RecurringTransaction) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val updated = appDb.withTransaction {
                    val current = recurringRepository.findBySyncKey(item.syncKey)
                        ?.takeIf { !it.isDeleted && it.isActive == item.isActive && it.updatedAt == item.updatedAt }
                        ?: return@withTransaction null
                    val changed = current.copy(isActive = !current.isActive)
                    recurringRepository.update(changed)
                    changed
                } ?: return@launch
                pushPendingToCloud()
                
                if (updated.isActive) {
                    checkAndProcessRecurringTransactions()
                }
                
                uiEvent.emit(UiEvent.ShowToast("Jadwal diperbarui."))
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                uiEvent.emit(UiEvent.ShowToast("Jadwal belum berubah. Coba lagi."))
            }
        }
    }

    fun checkAndProcessRecurringTransactions() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val activeList = recurringRepository.getActive()
                val now = java.time.LocalDate.now()
                val zoneId = java.time.ZoneId.systemDefault()
                var processedAny = false
                
                for (scheduled in activeList) {
                    appDb.withTransaction {
                        val recurring = recurringRepository.findBySyncKey(scheduled.syncKey)
                            ?.takeIf { it.isActive && !it.isDeleted } ?: return@withTransaction
                        val startYM = if (recurring.lastRunDate != null) {
                            val lastLocalDate = java.time.Instant.ofEpochMilli(recurring.lastRunDate)
                                .atZone(zoneId)
                                .toLocalDate()
                            java.time.YearMonth.of(lastLocalDate.year, lastLocalDate.monthValue)
                        } else {
                            java.time.YearMonth.of(now.year, now.monthValue)
                        }

                        val endYM = java.time.YearMonth.of(now.year, now.monthValue)
                        var currentYM = startYM
                        var lastSelectedRunMs = recurring.lastRunDate

                        while (!currentYM.isAfter(endYM)) {
                            val targetDay = minOf(recurring.dayOfMonth, currentYM.lengthOfMonth())
                            val targetDate = currentYM.atDay(targetDay)

                            val targetTs = targetDate.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()

                            val isPastOrToday = !targetDate.isAfter(now)
                            val isNewerThanLastRun = lastSelectedRunMs == null || targetTs > lastSelectedRunMs

                            if (isPastOrToday && isNewerThanLastRun) {
                                // Kunci deterministik: dua perangkat yang memproses recurring
                                // yang sama pada bulan yang sama harus menghasilkan satu baris.
                                val generatedKey = com.example.data.SyncKeys.recurringGenerated(recurring, currentYM)
                                if (repository.findBySyncKey(generatedKey) == null) {
                                    val record = FinancialRecord(
                                        description = recurring.description,
                                        amount = recurring.amount,
                                        type = recurring.type,
                                        category = recurring.category,
                                        date = targetTs,
                                        notes = recurring.notes.ifBlank { "Diproses otomatis dari transaksi berulang" }
                                    )
                                    repository.insert(record.copy(syncKey = generatedKey))
                                }

                                lastSelectedRunMs = targetTs
                                processedAny = true
                            }

                            currentYM = currentYM.plusMonths(1)
                        }

                        if (lastSelectedRunMs != recurring.lastRunDate) {
                            val updated = recurring.copy(lastRunDate = lastSelectedRunMs)
                            recurringRepository.update(updated)
                        }
                    }
                }

                if (processedAny) {
                    // Transaksi hasil recurring + perubahan lastRunDate ikut ter-push (L8).
                    pushPendingToCloud()
                    uiEvent.emit(UiEvent.ShowToast("Transaksi berulang baru berhasil dimasukkan otomatis!"))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    companion object {
        /** Tujuan transaksi saat kategorinya dihapus. */
        const val FALLBACK_CATEGORY_NAME = "Lainnya"

        fun provideFactory(application: Application): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val database = AppDatabase.getDatabase(application)
                val repository = FinancialRecordRepository.create(database)
                return FinancialTrackerViewModel(application, repository) as T
            }
        }
    }
}


internal suspend fun writeBudget(db: AppDatabase, limit: Long, budgets: Map<String,Long>, categoryIds: List<String>): Boolean {
    val appSettingsRepository = com.example.data.AppSettingsRepository(db.appSettingDao())
    val categoryBudgetRepository = com.example.data.CategoryBudgetRepository(db.categoryBudgetDao())
    return db.withTransaction {
        val max = FinancialRecordRepository.MAX_AMOUNT
        require(limit in 0..max && budgets.values.all { it in 0..max })
        val key = SyncableSettings.MONTHLY_BUDGET_LIMIT
        var dirty = appSettingsRepository.getLong(key) != limit
        if (dirty) appSettingsRepository.setLong(key, limit)
        for (id in categoryIds) {
            val previous = categoryBudgetRepository.findByCategoryId(id)?.takeUnless { it.isDeleted }?.budgetLimit ?: 0L
            val next = budgets[id] ?: 0L
            if (next != previous) {
                categoryBudgetRepository.setLimit(id, next)
                dirty = true
            }
        }
        dirty
    }
}
