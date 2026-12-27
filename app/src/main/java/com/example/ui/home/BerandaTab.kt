package com.example.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.FinancialRecord
import com.example.data.RecurringTransaction
import com.example.ui.common.RecurringTransactionManagementDialog
import com.example.ui.components.BezelCard
import com.example.ui.components.Eyebrow
import com.example.ui.components.HairlineDivider
import com.example.ui.config.FormatUtils
import com.example.ui.theme.NanoTabTypography
import com.example.ui.theme.Ink
import com.example.ui.theme.BurntOrange
import com.example.ui.theme.InkMuted
import com.example.ui.theme.Spacing
import com.example.ui.onboarding.OnboardingAnchor
import kotlinx.coroutines.flow.first

/**
 * Tab Dashboard.
 *
 * Kartu ringkasan diikuti riwayat transaksi dan filter.
 */
@Composable
internal fun BerandaTabContent(
    isWideScreen: Boolean,
    totalIncome: Long,
    totalExpense: Long,
    currentBalance: Long,
    monthlySpendingTotal: Long,
    monthlyBudgetLimit: Long,
    categoryBudgets: Map<String, Long> = emptyMap(),
    // Tanpa default, lihat catatan di DashboardStatsSection.
    categoryNameById: Map<String, String>,
    balanceVisible: Boolean = true,
    onToggleBalanceVisible: () -> Unit = {},
    categorySpending: Map<String, Long> = emptyMap(),
    selectedBudgetOffset: Int = 0,
    onBudgetOffsetChange: (Int) -> Unit = {},
    onSetBudgetClick: () -> Unit,
    onDeleteBudgetClick: () -> Unit,
    filteredRecords: List<FinancialRecord>,
    onLoadMore: (Int) -> Unit = {},
    filterType: String,
    sortByNewest: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onFilterSelected: (String) -> Unit,
    onSortToggled: () -> Unit,
    isFilterActive: Boolean = false,
    onClearFilters: () -> Unit = {},
    onEditRecord: (FinancialRecord) -> Unit,
    onDeleteRecord: (FinancialRecord) -> Unit,
    onDeleteAllClick: () -> Unit = {},
    onSeedSampleData: () -> Unit = {},
    recurringTransactions: List<RecurringTransaction> = emptyList(),
    incomeCategories: List<String> = emptyList(),
    expenseCategories: List<String> = emptyList(),
    onAddRecurring: (description: String, amount: Long, type: String, category: String, dayOfMonth: Int, notes: String) -> Unit = { _, _, _, _, _, _ -> },
    onDeleteRecurring: (RecurringTransaction) -> Unit = {},
    onToggleRecurringActive: (RecurringTransaction) -> Unit = {},
    welcomeMessage: String = "",
    welcomeMessageColor: String = "",
    showNewFeature: Boolean = false,
    modifier: Modifier = Modifier,
    monthlyTourAnchor: OnboardingAnchor? = null,
    recurringTourAnchor: OnboardingAnchor? = null,
    seedDataTourAnchor: OnboardingAnchor? = null,
    recurringDialogOpen: MutableState<Boolean>,
    recurringInfoDialogOpen: MutableState<Boolean>,
    budgetMonthNavigationEnabled: Boolean = true
) {
    var showRecurringDialog by recurringDialogOpen
    DisposableEffect(recurringDialogOpen) {
        onDispose { recurringDialogOpen.value = false }
    }

    // Skala tipe editorial hanya dipasang untuk tab ini sampai tab lain ikut
    // di-redesign. Setelah seluruh aplikasi memakai palet editorial, pindahkan
    // EditorialTypography ke MyApplicationTheme lalu hapus pembungkus ini.
    MaterialTheme(typography = NanoTabTypography) {

        val budgetTourModifier = remember(monthlyTourAnchor) { monthlyTourAnchor?.modifier() ?: Modifier }
        val recurringTourModifier = remember(recurringTourAnchor) { recurringTourAnchor?.modifier() ?: Modifier }
        val seedDataTourModifier = remember(seedDataTourAnchor) { seedDataTourAnchor?.modifier() ?: Modifier }
        if (isWideScreen) {
            LaunchedEffect(monthlyTourAnchor) { monthlyTourAnchor?.reveal() }
            LaunchedEffect(recurringTourAnchor) { recurringTourAnchor?.reveal() }
            LaunchedEffect(seedDataTourAnchor) { seedDataTourAnchor?.reveal() }
            // TABLET / WIDE SCREENS LAYOUT
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .padding(Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.lg)
            ) {
                // Left column: stats & brief overview
                Column(
                    modifier = Modifier
                        .weight(4f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xl)
                ) {
                    DashboardStatsSection(
                        totalIncome = totalIncome,
                        totalExpense = totalExpense,
                        currentBalance = currentBalance,
                        monthlySpendingTotal = monthlySpendingTotal,
                        monthlyBudgetLimit = monthlyBudgetLimit,
                        categoryBudgets = categoryBudgets,
                        categoryNameById = categoryNameById,
                        balanceVisible = balanceVisible,
                        onToggleBalanceVisible = onToggleBalanceVisible,
                        categorySpending = categorySpending,
                        selectedBudgetOffset = selectedBudgetOffset,
                        onBudgetOffsetChange = onBudgetOffsetChange,
                        onSetBudgetClick = onSetBudgetClick,
                        onDeleteBudgetClick = onDeleteBudgetClick,
                        onRecurringClick = { showRecurringDialog = true },
                        welcomeMessage = welcomeMessage,
                        welcomeMessageColor = welcomeMessageColor,
                        showNewFeature = showNewFeature,
                        budgetTourAnchor = budgetTourModifier,
                        recurringTourAnchor = recurringTourModifier,
                        recurringInfoDialogOpen = recurringInfoDialogOpen,
                        budgetMonthNavigationEnabled = budgetMonthNavigationEnabled
                    )

                    // Penjelas singkat untuk kolom kiri di layar lebar. Isinya
                    // fakta tentang halaman ini dan di mana ekspor berada, bukan
                    // kalimat jualan: "aman & modern" tidak memberi tahu apa pun.
                    BezelCard {
                        Eyebrow(text = "Catatan keuangan")
                        Spacer(modifier = Modifier.height(Spacing.sm))
                        Text(
                            text = "Saldo total, batas belanja bulan berjalan, dan seluruh riwayat transaksi. Berkas cadangan dan ekspor ada di tab Simpan.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkMuted
                        )
                    }
                }

                // Right column: complete filter + searchable transaction list tables
                BezelCard(
                    modifier = Modifier
                        .weight(6f)
                        .fillMaxHeight()
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        DashboardHistoryFilter(
                            currentFilter = filterType,
                            onFilterSelected = onFilterSelected,
                            modifier = Modifier.padding(bottom = Spacing.md)
                        )
                        DashboardSearchActions(
                            searchQuery = searchQuery,
                            onSearchQueryChange = onSearchQueryChange,
                            sortByNewest = sortByNewest,
                            onSortToggled = onSortToggled,
                            onDeleteAllClick = onDeleteAllClick,
                            modifier = Modifier.padding(bottom = Spacing.sm)
                        )

                        if (filteredRecords.isEmpty()) {
                            DashboardEmptyState(
                                isFiltered = isFilterActive,
                                onSeedData = onSeedSampleData,
                                onClearFilters = onClearFilters,
                                seedDataTourAnchor = seedDataTourModifier
                            )
                        } else {
                            LazyColumn(modifier = Modifier.weight(1f)) {
                                itemsIndexed(
                                    items = filteredRecords,
                                    key = { _, record -> record.id },
                                    contentType = { _, _ -> "transaction" }
                                ) { index, record ->
                                    if (searchQuery.isBlank() && index == filteredRecords.lastIndex) {
                                        LaunchedEffect(filteredRecords.size) { onLoadMore(filteredRecords.size) }
                                    }
                                    DashboardTransactionRow(
                                        record = record,
                                        categoryNameById = categoryNameById,
                                        onEdit = { onEditRecord(record) },
                                        onDelete = { onDeleteRecord(record) }
                                    )
                                    if (index < filteredRecords.lastIndex) HairlineDivider()
                                }
                            }
                        }
                    }
                }
            }
        } else {
            var showSearch by rememberSaveable { mutableStateOf(false) }
            var showHistoryOptions by remember { mutableStateOf(false) }
            // MOBILE COMFORT LAYOUT
            // Satu permukaan scroll untuk seluruh halaman. Sebelumnya header memakai banyak
            // ruang dan daftar transaksi memakai weight(1f), jadi sisa ruang untuk daftar
            // bisa tinggal setinggi satu-dua baris. Semua transaksi jadi item dalam satu
            // LazyColumn supaya halaman bisa digulir utuh.
            val listState = rememberLazyListState()
            LaunchedEffect(searchQuery, filterType, sortByNewest, filteredRecords.firstOrNull()?.id) {
                if (filteredRecords.isNotEmpty()) listState.scrollToItem(0)
            }

            LaunchedEffect(monthlyTourAnchor) {
                monthlyTourAnchor?.reveal {
                    // Item lazy yang masih di luar viewport harus ditempatkan dulu.
                    val layout = snapshotFlow { listState.layoutInfo }.first { it.totalItemsCount > 0 }
                    if (layout.visibleItemsInfo.none { it.key == "dashboard_stats" }) {
                        listState.scrollToItem(0)
                    }
                }
            }

            LaunchedEffect(seedDataTourAnchor) {
                seedDataTourAnchor?.reveal {
                    // Item kosong ada di bawah daftar; gulir dulu supaya tombolnya terpasang.
                    val layout = snapshotFlow { listState.layoutInfo }.first { it.totalItemsCount > 0 }
                    if (layout.visibleItemsInfo.none { it.key == "empty_state" }) {
                        listState.scrollToItem(layout.totalItemsCount - 1)
                    }
                }
            }
            LaunchedEffect(recurringTourAnchor) { recurringTourAnchor?.reveal() }

            // Tanpa verticalArrangement: jarak antar blok diatur di dalam tiap item,
            // karena baris transaksi harus rapat (dipisah garis rambut, bukan jarak).
            LazyColumn(
                state = listState,
                modifier = modifier
                    .fillMaxSize()
                    .padding(horizontal = Spacing.lg),
                contentPadding = PaddingValues(top = Spacing.lg, bottom = Spacing.xxl)
            ) {
                // Item header dipisah dari daftar transaksi. Kalau satu item memuat seluruh
                // blok statistik beserta anggaran per kategori, setiap perubahan data di
                // dashboard membuat subtree besar itu ikut recomposition.
                item(key = "dashboard_stats", contentType = "header") {
                    DashboardStatsSection(
                        totalIncome = totalIncome,
                        totalExpense = totalExpense,
                        currentBalance = currentBalance,
                        monthlySpendingTotal = monthlySpendingTotal,
                        monthlyBudgetLimit = monthlyBudgetLimit,
                        categoryBudgets = categoryBudgets,
                        categoryNameById = categoryNameById,
                        balanceVisible = balanceVisible,
                        onToggleBalanceVisible = onToggleBalanceVisible,
                        categorySpending = categorySpending,
                        selectedBudgetOffset = selectedBudgetOffset,
                        onBudgetOffsetChange = onBudgetOffsetChange,
                        onSetBudgetClick = onSetBudgetClick,
                        onDeleteBudgetClick = onDeleteBudgetClick,
                        onRecurringClick = { showRecurringDialog = true },
                        welcomeMessage = welcomeMessage,
                        welcomeMessageColor = welcomeMessageColor,
                        showNewFeature = showNewFeature,
                        modifier = Modifier.padding(bottom = Spacing.xl),
                        budgetTourAnchor = budgetTourModifier,
                        recurringTourAnchor = recurringTourModifier,
                        recurringInfoDialogOpen = recurringInfoDialogOpen,
                        budgetMonthNavigationEnabled = budgetMonthNavigationEnabled
                    )
                }

                item(key = "filter_sort", contentType = "header") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Riwayat transaksi", color = Ink, style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f))
                        val searchOpen = showSearch || searchQuery.isNotEmpty()
                        IconButton(onClick = {
                            if (searchOpen) onSearchQueryChange("")
                            showSearch = !searchOpen
                        }) {
                            Icon(Icons.Default.Search, if (searchOpen) "Tutup pencarian" else "Cari transaksi", tint = InkMuted)
                        }
                        Box {
                            IconButton(onClick = { showHistoryOptions = true },
                                modifier = Modifier.testTag("history_sort_button")) {
                                Icon(Icons.AutoMirrored.Filled.Sort, "Urutkan dan kelola riwayat", tint = InkMuted)
                            }
                            DropdownMenu(expanded = showHistoryOptions, onDismissRequest = { showHistoryOptions = false }) {
                                DropdownMenuItem(
                                    text = { Text("Terbaru") },
                                    onClick = { showHistoryOptions = false; if (!sortByNewest) onSortToggled() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Terlama") },
                                    onClick = { showHistoryOptions = false; if (sortByNewest) onSortToggled() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Hapus semua transaksi", color = BurntOrange) },
                                    onClick = {
                                        showHistoryOptions = false
                                        onDeleteAllClick()
                                    },
                                    modifier = Modifier.testTag("delete_all_button")
                                )
                            }
                        }
                    }
                    DashboardHistoryFilter(
                        currentFilter = filterType,
                        onFilterSelected = onFilterSelected,
                        modifier = Modifier.padding(bottom = Spacing.md),
                        showHeading = false
                    )
                }

                if (showSearch || searchQuery.isNotEmpty()) item(key = "search_actions", contentType = "header") {
                    DashboardSearchActions(
                        searchQuery = searchQuery,
                        onSearchQueryChange = onSearchQueryChange,
                        sortByNewest = sortByNewest,
                        onSortToggled = onSortToggled,
                        onDeleteAllClick = onDeleteAllClick,
                        modifier = Modifier.padding(bottom = Spacing.sm),
                        showActions = false
                    )
                }

                if (filteredRecords.isEmpty()) {
                    item(key = "empty_state", contentType = "header") {
                        DashboardEmptyState(
                            isFiltered = isFilterActive,
                            onSeedData = onSeedSampleData,
                            onClearFilters = onClearFilters,
                            seedDataTourAnchor = seedDataTourModifier
                        )
                    }
                } else {
                    // contentType wajib diisi: tanpa itu Compose menganggap semua slot
                    // item berbeda jenis dan tidak bisa memakai ulang node yang sama
                    // saat item berganti masuk viewport, sehingga setiap gulir menyusun
                    // ulang subtree dari nol.
                    itemsIndexed(
                        items = filteredRecords,
                        key = { _, record -> record.id },
                        contentType = { _, _ -> "transaction" }
                    ) { index, record ->
                        if (searchQuery.isBlank() && index == filteredRecords.lastIndex) {
                            LaunchedEffect(filteredRecords.size) { onLoadMore(filteredRecords.size) }
                        }
                        val date = FormatUtils.formatDate(record.date)
                        if (index == 0 || date != FormatUtils.formatDate(filteredRecords[index - 1].date)) {
                            Text(date, color = InkMuted, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                        }
                        DashboardTransactionRow(
                            record = record,
                            categoryNameById = categoryNameById,
                            onEdit = { onEditRecord(record) },
                            onDelete = { onDeleteRecord(record) },
                            showDate = false
                        )
                        if (index < filteredRecords.lastIndex) HairlineDivider()
                    }
                }
            }
        }

        if (showRecurringDialog) {
            RecurringTransactionManagementDialog(
                recurringTransactions = recurringTransactions,
                incomeCategories = incomeCategories,
                expenseCategories = expenseCategories,
                onAddRecurring = onAddRecurring,
                onDeleteRecurring = onDeleteRecurring,
                onToggleRecurringActive = onToggleRecurringActive,
                onDismissRequest = { showRecurringDialog = false },
                onInfoClick = { recurringInfoDialogOpen.value = true }
            )
        }
    }
}
