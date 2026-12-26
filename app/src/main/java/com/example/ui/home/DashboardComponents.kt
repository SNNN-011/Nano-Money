package com.example.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.FinancialRecord
import com.example.ui.components.EditorialButton
import com.example.ui.components.EditorialButtonStyle
import com.example.ui.components.EditorialDialog
import com.example.ui.components.EditorialPill
import com.example.ui.components.EditorialProgress
import com.example.ui.components.Eyebrow
import com.example.ui.components.HairlineDivider
import com.example.ui.components.NanoTabHeader
import com.example.ui.components.Tag
import com.example.ui.common.PilihBulanDialog
import com.example.ui.config.FormatUtils
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import com.example.ui.theme.*
import com.example.ui.util.CategoryIconMapper
import com.example.ui.util.displayCategoryName
import java.util.Locale

/**
 * Pemasukan memakai hijau hutan, pengeluaran memakai terakota: dua aksen yang
 * sama dengan referensi (--accent-2 dan --accent).
 */
val AmountIncomeColor: Color @Composable @ReadOnlyComposable get() = ForestGreen
val AmountExpenseColor: Color @Composable @ReadOnlyComposable get() = BurntOrange

/** Kartu ringkasan Beranda dan akses ke rincian anggaran. */
@Composable
fun DashboardStatsSection(
    totalIncome: Long,
    totalExpense: Long,
    currentBalance: Long,
    monthlySpendingTotal: Long,
    monthlyBudgetLimit: Long,
    categoryBudgets: Map<String, Long> = emptyMap(),
    // Tanpa default: peta ini wajib dikirim, kalau tidak label anggaran menampilkan
    // id mentah (mis. "cat:expense:game") dan pemakaian kategorinya selalu nol.
    categoryNameById: Map<String, String>,
    categorySpending: Map<String, Long> = emptyMap(),
    selectedBudgetOffset: Int = 0,
    onBudgetOffsetChange: (Int) -> Unit = {},
    onSetBudgetClick: () -> Unit,
    onDeleteBudgetClick: () -> Unit,
    onRecurringClick: () -> Unit,
    welcomeMessage: String = "",
    welcomeMessageColor: String = "",
    showNewFeature: Boolean = false,
    // Jangan pakai remember di sini: status saldo yang disembunyikan harus bertahan
    // saat aplikasi ditutup dan dibuka lagi, bukan reset tiap scope dibuat ulang.
    balanceVisible: Boolean,
    onToggleBalanceVisible: () -> Unit,
    modifier: Modifier = Modifier,
    budgetTourAnchor: Modifier = Modifier,
    recurringTourAnchor: Modifier = Modifier,
    recurringInfoDialogOpen: MutableState<Boolean> = remember { mutableStateOf(false) },
    budgetMonthNavigationEnabled: Boolean = true
) {
    var showRutinInfo by recurringInfoDialogOpen
    DisposableEffect(recurringInfoDialogOpen) {
        onDispose { recurringInfoDialogOpen.value = false }
    }

    val displayBalance = if (balanceVisible) {
        FormatUtils.formatRupiah(currentBalance)
    } else {
        "Rp ••••••"
    }

    val displayIncome = if (balanceVisible) {
        "+" + FormatUtils.formatRupiah(totalIncome)
    } else {
        "+Rp ••••••"
    }

    val displayExpense = if (balanceVisible) {
        "-" + FormatUtils.formatRupiah(totalExpense)
    } else {
        "-Rp ••••••"
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (welcomeMessage.isNotEmpty()) {
            val fallbackAccent = BurntOrange
            val parsedColor = remember(welcomeMessageColor, fallbackAccent) {
                try {
                    if (welcomeMessageColor.isBlank()) fallbackAccent
                    else Color(android.graphics.Color.parseColor(welcomeMessageColor))
                } catch (e: Exception) {
                    fallbackAccent
                }
            }
            Text(
                text = welcomeMessage,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = parsedColor,
                modifier = Modifier.padding(bottom = Spacing.sm)
            )
        }
        if (showNewFeature) {
            Tag(
                text = "Fitur baru tersedia",
                color = Amber,
                borderColor = Amber.copy(alpha = 0.45f),
                modifier = Modifier.padding(bottom = Spacing.sm)
            )
        }

        BudgetSlip(
            monthlySpendingTotal = monthlySpendingTotal,
            monthlyBudgetLimit = monthlyBudgetLimit,
            balanceVisible = balanceVisible,
            balanceText = displayBalance,
            incomeText = displayIncome,
            expenseText = displayExpense,
            onToggleBalanceVisible = onToggleBalanceVisible,
            onRecurringClick = onRecurringClick,
            selectedBudgetOffset = selectedBudgetOffset,
            onBudgetOffsetChange = onBudgetOffsetChange,
            categoryBudgets = categoryBudgets,
            categoryNameById = categoryNameById,
            categorySpending = categorySpending,
            onSetBudgetClick = onSetBudgetClick,
            onDeleteBudgetClick = onDeleteBudgetClick,
            budgetTourAnchor = budgetTourAnchor,
            recurringTourAnchor = recurringTourAnchor,
            budgetMonthNavigationEnabled = budgetMonthNavigationEnabled
        )
    }

    if (showRutinInfo) {
        RutinInfoDialog(onDismiss = { showRutinInfo = false })
    }
}

/**
 * Satu kolom fakta: label mono kecil di atas nilainya (.hero-facts).
 *
 * Tanpa ikon panah: tanda + dan − di nominalnya sudah membawa arti yang sama,
 * jadi panah berwarna di atas label cuma menambah hiasan. Warna tetap dipakai
 * karena uang masuk dan uang keluar memang beda arti.
 *
 * [horizontalAlignment] dipakai kolom kanan supaya nominalnya nempel ke tepi
 * kartu, bukan menggantung di tengah antar-kolom.
 */
@Composable
private fun FactCell(
    label: String,
    value: String,
    valueColor: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start
) {
    Column(
        modifier = modifier.testTag(testTag),
        horizontalAlignment = horizontalAlignment
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = InkMuted)
        Spacer(modifier = Modifier.height(Spacing.xs))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.tabularFigures(),
            color = valueColor,
            maxLines = 1
        )
    }
}

/**
 * Angka uang memakai lebar digit tetap supaya kolom nominal tidak bergeser
 * saat nilainya berubah (0 -> 1 -> 7), dan supaya nominal di daftar yang
 * ditumpuk rata kanan.
 */
private fun androidx.compose.ui.text.TextStyle.tabularFigures() =
    copy(fontFeatureSettings = "tnum")

/**
 * Kartu anggaran bulan berjalan, sekaligus ringkasan halaman ini.
 *
 * Bentuknya mengikuti "build slip" di referensi: bagian saldo (saldo total,
 * pendapatan, pengeluaran) di atas, lalu bagian anggaran bulan yang dikendalikan
 * panah bulan, isi yang dipisah garis titik-titik, dan kaki berisi sisa dan
 * stempel persentase.
 *
 * Bagian saldo sengaja tidak ikut berubah saat bulan anggaran diganti: panah
 * bulan hanya menggeser batas belanja bulanan, sedangkan saldo total tetap
 * saldo berjalan sampai hari ini.
 */
@Composable
private fun BudgetSlip(
    monthlySpendingTotal: Long,
    monthlyBudgetLimit: Long,
    balanceVisible: Boolean,
    balanceText: String,
    incomeText: String,
    expenseText: String,
    onToggleBalanceVisible: () -> Unit,
    onRecurringClick: () -> Unit,
    selectedBudgetOffset: Int,
    onBudgetOffsetChange: (Int) -> Unit,
    categoryBudgets: Map<String, Long>,
    categoryNameById: Map<String, String>,
    categorySpending: Map<String, Long>,
    onSetBudgetClick: () -> Unit,
    onDeleteBudgetClick: () -> Unit,
    budgetTourAnchor: Modifier,
    recurringTourAnchor: Modifier,
    budgetMonthNavigationEnabled: Boolean
) {
    var showBudget by rememberSaveable { mutableStateOf(false) }
    val hasBudget = monthlyBudgetLimit > 0L
    val remaining = monthlyBudgetLimit - monthlySpendingTotal
    val budgetSummary = when {
        !hasBudget -> "Atur batas belanja"
        !balanceVisible -> "Sisa Rp ••••••"
        remaining < 0L -> "Lebih " + FormatUtils.formatRupiah(-remaining)
        else -> "Sisa " + FormatUtils.formatRupiah(remaining)
    }

    NanoTabHeader("Beranda") {
        IconButton(
            onClick = onRecurringClick,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(CreamRaised)
                .then(recurringTourAnchor).testTag("recurring_transactions_inline_button")
        ) {
            Icon(Icons.Default.Repeat, contentDescription = "Transaksi berulang", tint = InkMuted)
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        color = CardCore,
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Hairline)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Saldo total", color = InkMuted, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f).testTag("total_balance_label"))
                IconButton(onClick = onToggleBalanceVisible,
                    modifier = Modifier.size(48.dp).testTag("toggle_balance_visibility")) {
                    Icon(
                        if (balanceVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = if (balanceVisible) "Sembunyikan Saldo" else "Tampilkan Saldo",
                        tint = InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                balanceText,
                style = (if (balanceText.length > 16) MaterialTheme.typography.headlineLarge
                    else MaterialTheme.typography.displayLarge).tabularFigures(),
                color = Ink
            )
            HairlineDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                FactCell("Pemasukan", incomeText, AmountIncomeColor, "total_income_card", Modifier.weight(1f))
                FactCell("Pengeluaran", expenseText, AmountExpenseColor, "total_expense_card", Modifier.weight(1f))
            }
            Surface(
                onClick = { if (budgetMonthNavigationEnabled) showBudget = true else onSetBudgetClick() },
                modifier = Modifier.fillMaxWidth().then(budgetTourAnchor)
                    .testTag(if (hasBudget) "edit_budget_button" else "set_budget_cta_button"),
                color = Cream,
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Anggaran " + monthLabel(selectedBudgetOffset),
                            style = MaterialTheme.typography.titleSmall, color = Ink)
                        Text(budgetSummary, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = InkMuted)
                }
            }
        }
    }

    if (showBudget) {
        DashboardBudgetDetails(
            selectedBudgetOffset = selectedBudgetOffset,
            onBudgetOffsetChange = onBudgetOffsetChange,
            spent = monthlySpendingTotal,
            limit = monthlyBudgetLimit,
            balanceVisible = balanceVisible,
            categoryBudgets = categoryBudgets,
            categoryNameById = categoryNameById,
            categorySpending = categorySpending,
            onDismiss = { showBudget = false },
            onEdit = { showBudget = false; onSetBudgetClick() },
            onDelete = { showBudget = false; onDeleteBudgetClick() }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardBudgetDetails(
    selectedBudgetOffset: Int,
    onBudgetOffsetChange: (Int) -> Unit,
    spent: Long,
    limit: Long,
    balanceVisible: Boolean,
    categoryBudgets: Map<String, Long>,
    categoryNameById: Map<String, String>,
    categorySpending: Map<String, Long>,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var showMonthPicker by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CreamRaised,
        contentColor = Ink
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Anggaran bulanan", style = MaterialTheme.typography.headlineSmall,
                    color = Ink, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Tutup rincian anggaran", tint = InkMuted)
                }
            }
            Surface(color = Cream, shape = RoundedCornerShape(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onBudgetOffsetChange(selectedBudgetOffset - 1) },
                        modifier = Modifier.testTag("prev_budget_month_button")) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Bulan Sebelumnya", tint = InkMuted)
                    }
                    Text(monthLabel(selectedBudgetOffset), color = Ink, textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).testTag("budget_current_month_label")
                            .clickable(onClickLabel = "Pilih bulan") { showMonthPicker = true })
                    IconButton(onClick = { onBudgetOffsetChange(selectedBudgetOffset + 1) },
                        modifier = Modifier.testTag("next_budget_month_button")) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Bulan Selanjutnya", tint = InkMuted)
                    }
                }
            }
            if (limit > 0L) {
                BudgetUsage(spent, limit, balanceVisible, "budget_progress_bar_fill", showPercent = false)
            } else {
                Text("Belum ada batas belanja untuk bulan ini.", color = InkMuted, style = MaterialTheme.typography.bodyMedium)
            }
            val activeCategories = categoryBudgets.filterValues { it > 0L }
            if (activeCategories.isNotEmpty()) {
                Text("Per kategori", style = MaterialTheme.typography.titleLarge, color = Ink)
                activeCategories.forEach { (categoryId, categoryLimit) ->
                    val category = categoryNameById[categoryId] ?: categoryId
                    val categorySpent = categorySpending[category] ?: 0L
                    Surface(color = CardCore, shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Hairline)) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(category, color = Ink, style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f))
                                Text(budgetRemainingLabel(categorySpent, categoryLimit, balanceVisible),
                                    color = InkMuted, style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                IconButton(onClick = onEdit) {
                                    Icon(Icons.Default.Edit, "Edit anggaran ${category}", tint = InkMuted,
                                        modifier = Modifier.size(18.dp))
                                }
                            }
                            BudgetUsage(categorySpent, categoryLimit, balanceVisible,
                                "category_budget_progress_fill_${category.lowercase(Locale.ROOT)}",
                                showRemaining = false)
                        }
                    }
                }
            }
            EditorialButton(text = "Atur anggaran", onClick = onEdit, expanded = true,
                trailingArrow = false, testTag = "budget_details_edit")
            if (limit > 0L || activeCategories.isNotEmpty()) {
                TextButton(onClick = onDelete, modifier = Modifier.align(Alignment.CenterHorizontally)
                    .testTag("delete_budget_button")) {
                    Text("Hapus batas anggaran", color = BurntOrange)
                }
            }
            if (showMonthPicker) {
                PilihBulanDialog(
                    initial = YearMonth.now().plusMonths(selectedBudgetOffset.toLong()),
                    onSelected = { chosen ->
                        onBudgetOffsetChange(
                            ChronoUnit.MONTHS.between(YearMonth.now(), chosen).toInt()
                        )
                        showMonthPicker = false
                    },
                    onDismissRequest = { showMonthPicker = false }
                )
            }
        }
    }
}

private fun budgetRemainingLabel(spent: Long, limit: Long, visible: Boolean): String = when {
    !visible -> "Rp ••••••"
    spent > limit -> "Lebih " + FormatUtils.formatRupiah(spent - limit)
    else -> "Sisa " + FormatUtils.formatRupiah(limit - spent)
}

@Composable
private fun BudgetUsage(
    spent: Long,
    limit: Long,
    visible: Boolean,
    testTag: String,
    showPercent: Boolean = true,
    showRemaining: Boolean = true
) {
    val ratio = if (visible) spent.toDouble() / limit else 0.0
    val color = when {
        !visible -> HairlineStrong
        ratio > 1.0 -> AmountExpenseColor
        ratio >= 0.8 -> Amber
        else -> ForestGreen
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showRemaining) {
            Text(budgetRemainingLabel(spent, limit, visible), color = Ink,
                style = MaterialTheme.typography.headlineSmall.tabularFigures())
        }
        EditorialProgress(progress = ratio.coerceIn(0.0, 1.0).toFloat(), color = color,
            height = 5.dp, testTag = testTag)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (visible) "${FormatUtils.formatRupiah(spent)} dari ${FormatUtils.formatRupiah(limit)}"
                else "Rp •••••• dari Rp ••••••",
                style = MaterialTheme.typography.bodySmall.tabularFigures(),
                color = InkMuted,
                modifier = Modifier.weight(1f)
            )
            if (showPercent) Text(if (visible) "${(ratio * 100).toInt()}%" else "••%",
                style = MaterialTheme.typography.bodySmall.tabularFigures(), color = InkMuted)
        }
    }
}

/** "Agustus 2026" untuk selisih bulan [offset] dari bulan berjalan. */
internal fun monthLabel(offset: Int): String {
    val cal = java.util.Calendar.getInstance()
    cal.add(java.util.Calendar.MONTH, offset)
    val monthNames = arrayOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni",
        "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    )
    // Huruf besar semua dibuang: label mono berhuruf besar dengan tracking
    // lebar adalah salah satu tanda tampilan hasil generator, dan bulan di
    // bahasa Indonesia sudah nama diri.
    return "${monthNames[cal.get(java.util.Calendar.MONTH)]} ${cal.get(java.util.Calendar.YEAR)}"
}

/** Dialog penjelasan transaksi rutin. */
@Composable
private fun RutinInfoDialog(onDismiss: () -> Unit) {
    EditorialDialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(CornerRadius.bezel))
                .background(CreamRaised)
                .border(1.dp, Hairline, RoundedCornerShape(CornerRadius.bezel))
                .padding(Spacing.xl)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                Eyebrow(text = "Transaksi rutin")
                Text(
                    text = "Catat otomatis tiap bulan",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Ink
                )
                Text(
                    text = "Transaksi Rutin memungkinkan Anda membuat transaksi yang otomatis tercatat setiap bulan tanpa perlu input manual.\n\nContoh penggunaan:\n• Gaji masuk setiap tanggal 1\n• Cicilan atau tagihan rutin setiap bulan\n• Uang jajan mingguan\n\nTransaksi akan otomatis ditambahkan ke catatan sesuai tanggal dan frekuensi yang Anda tentukan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )
                EditorialButton(
                    text = "Mengerti",
                    onClick = onDismiss,
                    // Tombol penutup: cukup selebar labelnya dan rata kanan,
                    // tidak melebar sampai tepi kiri dialog.
                    modifier = Modifier.align(Alignment.End),
                    testTag = "rutin_info_understand_button"
                )
            }
        }
    }
}

/**
 * Judul bagian riwayat plus pilihan filter.
 *
 * Ketiga pilihan dibagi rata selebar baris supaya labelnya benar-benar di tengah
 * dan "Pengeluaran" rata dengan tepi kanan. Padding dalam pil dikecilkan karena
 * "Pengeluaran" label terpanjang: dengan padding bawaan 14 dp labelnya turun
 * baris di layar 360 dp saat ikut dibesarkan.
 */
@Composable
fun DashboardHistoryFilter(
    currentFilter: String,
    onFilterSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    showHeading: Boolean = true
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (showHeading) {
            Text("Riwayat transaksi", style = MaterialTheme.typography.titleLarge, color = Ink)
            Spacer(Modifier.height(Spacing.md))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("history_filter_dropdown"),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("Semua", "Pemasukan", "Pengeluaran").forEach { opt ->
                EditorialPill(
                    text = opt,
                    selected = currentFilter == opt,
                    onClick = { onFilterSelected(opt) },
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.labelLarge,
                    contentPadding = Spacing.sm
                )
            }
        }
    }
}

/** Kolom cari, tombol urut, dan tombol hapus semua. */
@Composable
fun DashboardSearchActions(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    sortByNewest: Boolean,
    onSortToggled: () -> Unit,
    onDeleteAllClick: () -> Unit,
    modifier: Modifier = Modifier,
    showActions: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(CornerRadius.pill))
                .background(CreamRaised)
                .border(1.dp, Hairline, RoundedCornerShape(CornerRadius.pill))
                .padding(horizontal = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Cari",
                tint = InkMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(Spacing.sm))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = "Cari transaksi",
                        color = InkMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_input"),
                    cursorBrush = SolidColor(BurntOrange)
                )
            }
            if (searchQuery.isNotEmpty()) {
                IconButton(onClick = { onSearchQueryChange("") }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Hapus",
                        tint = InkMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        if (showActions) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(CornerRadius.pill))
                    .border(1.dp, HairlineStrong, RoundedCornerShape(CornerRadius.pill))
                    .clickable { onSortToggled() }
                    .padding(horizontal = Spacing.lg)
                    .testTag("history_sort_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                Text(
                    text = if (sortByNewest) "Terbaru" else "Terlama",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink
                )
                Icon(
                    imageVector = if (sortByNewest) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                    contentDescription = "Urutkan",
                    tint = Ink,
                    modifier = Modifier.size(16.dp)
                )
            }

            // Tombol hapus semua transaksi. Ikon saja supaya tidak memakan lebar
            // baris cari. Bingkainya garis rambut netral seperti tombol kedua yang
            // lain, bukan kotak berwarna: aksi berbahaya cukup diberi penekanan di
            // dialog konfirmasinya (DeleteAllRecordsDialog), bukan di layar ini.
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(CornerRadius.pill))
                    .border(1.dp, HairlineStrong, RoundedCornerShape(CornerRadius.pill))
                    .clickable { onDeleteAllClick() }
                    .testTag("delete_all_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Hapus Semua Transaksi",
                    tint = InkMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** Satu baris transaksi: deskripsi di kiri, jumlah dan aksi di kanan. */
@Composable
fun DashboardTransactionRow(
    record: FinancialRecord,
    categoryNameById: Map<String, String>,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    showDate: Boolean = true
) {
    val isIncome = record.type == "income"
    // Nama kategori me-resolve dari categoryId supaya rename ikut tercermin.
    val resolvedCategory = record.displayCategoryName(categoryNameById)
    val (_, cleanCategory) = CategoryIconMapper.extractEmojiAndLabel(resolvedCategory)
    val amountColor = if (isIncome) AmountIncomeColor else AmountExpenseColor

    // Huruf besar di awal tiap kata, sama seperti daftar transaksi di tab lain.
    val capitalizedDescription = record.description.trim().split(WHITESPACE_REGEX)
        .filter { it.isNotEmpty() }
        .joinToString(" ") { word ->
            word.lowercase(Locale.getDefault())
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.md)
            .testTag("record_item_card_${record.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = capitalizedDescription,
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
                maxLines = 2
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = if (showDate) "$cleanCategory · ${FormatUtils.formatDate(record.date)}" else cleanCategory,
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted
            )
            if (record.notes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Catatan: ${record.notes}",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
            }
        }

        Spacer(modifier = Modifier.width(Spacing.md))

        Text(
            text = (if (isIncome) "+" else "−") + FormatUtils.formatRupiah(record.amount),
            style = MaterialTheme.typography.titleSmall.tabularFigures(),
            color = amountColor,
            maxLines = 1
        )
        Box {
            var showActions by remember { mutableStateOf(false) }
            IconButton(onClick = { showActions = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.MoreVert, "Aksi transaksi", tint = InkMuted, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                DropdownMenuItem(
                    text = { Text("Edit transaksi") },
                    onClick = { showActions = false; onEdit() },
                    modifier = Modifier.testTag("edit_record_button")
                )
                DropdownMenuItem(
                    text = { Text("Hapus transaksi", color = BurntOrange) },
                    onClick = { showActions = false; onDelete() },
                    modifier = Modifier.testTag("delete_record_button")
                )
            }
        }
    }
}

/**
 * Dipakai untuk memecah kata pada judul transaksi.
 *
 * Sengaja dibuat sekali di level file: `String.toRegex()` menyusun ulang objek Pattern
 * setiap kali dipanggil, dan pemanggilnya ada di dalam item daftar yang terus
 * recomposition saat scroll. Menyusunnya per item terasa sebagai freeze saat digulir.
 */
private val WHITESPACE_REGEX = "\\s+".toRegex()

/** Keadaan kosong: belum ada transaksi, atau filter tidak menemukan apa pun. */
@Composable
fun DashboardEmptyState(
    isFiltered: Boolean,
    onSeedData: () -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
    seedDataTourAnchor: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.xxxl),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = if (isFiltered) Icons.Default.Search else Icons.Outlined.AddCircleOutline,
            contentDescription = null,
            tint = InkMuted.copy(alpha = 0.45f),
            modifier = Modifier.size(36.dp)
        )
        Spacer(modifier = Modifier.height(Spacing.md))
        Text(
            text = if (isFiltered) "Tidak ada yang cocok" else "Belum ada transaksi",
            style = MaterialTheme.typography.headlineSmall,
            color = Ink
        )
        Spacer(modifier = Modifier.height(Spacing.xs))
        Text(
            text = if (isFiltered) {
                "Coba ubah atau hapus filter di atas"
            } else {
                "Catat pemasukan atau pengeluaran pertama, atau isi dengan data contoh"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = InkMuted,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(Spacing.lg))
        if (isFiltered) {
            EditorialButton(
                text = "Hapus Filter",
                onClick = onClearFilters,
                style = EditorialButtonStyle.Ghost,
                testTag = "clear_filters_button"
            )
        } else {
            EditorialButton(
                text = "Isi Data Contoh",
                onClick = onSeedData,
                modifier = seedDataTourAnchor,
                testTag = "seed_data_button"
            )
        }
    }
}
