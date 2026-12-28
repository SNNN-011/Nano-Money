package com.example.ui.calendar

import java.time.YearMonth

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.FinancialRecord
import com.example.ui.theme.*
import com.example.ui.components.EditorialButton
import com.example.ui.components.HairlineDivider
import com.example.ui.components.*
import com.example.ui.home.BookRow
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.common.PilihBulanDialog
import com.example.ui.common.FinancialTrackerViewModel
import com.example.ui.analysis.AnalysisViewModel
import com.example.ui.analysis.AnalysisTabContent
import com.example.ui.analysis.PeriodFilterRow
import com.example.ui.transaction.TransactionListItem
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarTabContent(
    calendarViewModel: CalendarViewModel,
    mainViewModel: FinancialTrackerViewModel,
    analysisViewModel: AnalysisViewModel,
    onNavigateToNewTransaction: (LocalDate) -> Unit,
    onNavigateToEditTransaction: (FinancialRecord) -> Unit,
    onDeleteRecord: (FinancialRecord) -> Unit,
    modifier: Modifier = Modifier,
    onSettings: () -> Unit = {},
    onReport: (YearMonth) -> Unit = {},
    overlay: Boolean = false,
    onOpen: (FinancialRecord) -> Unit = onNavigateToEditTransaction
) {
    val selectedDate by calendarViewModel.selectedDate.collectAsStateWithLifecycle()
    val currentYm by calendarViewModel.currentMonthYear.collectAsStateWithLifecycle()
    val transactionsByDate by calendarViewModel.transactionsByDate.collectAsStateWithLifecycle()
    val selectedDateTransactions = transactionsByDate[selectedDate].orEmpty()

    val names by mainViewModel.categoryNameById.collectAsStateWithLifecycle()
    var showBottomSheet by rememberSaveable { mutableStateOf(false) }
    var showMonthPicker by remember { mutableStateOf(false) }

    // Prepare calendar grid
    val today = LocalDate.now()
    val firstOfMonth = currentYm.atDay(1)
    val dayOfWeekValue = firstOfMonth.dayOfWeek.value // 1 (Monday) to 7 (Sunday)
    val totalDaysInMonth = currentYm.lengthOfMonth()

    val daysInGrid = remember(currentYm) {
        val list = ArrayList<LocalDate?>()
        // Leading empty cells
        for (i in 0 until (dayOfWeekValue - 1)) {
            list.add(null)
        }
        // Actual month days
        for (day in 1..totalDaysInMonth) {
            list.add(currentYm.atDay(day))
        }
        // Trailing empty cells
        while (list.size % 7 != 0) {
            list.add(null)
        }
        list
    }

    MaterialTheme(typography = NanoTabTypography) {
        Box(
            modifier = modifier.fillMaxSize().background(Cream)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.lg)
                    ,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                PageTitle("Kalender", onSettings)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { calendarViewModel.setCurrentMonthYear(currentYm.minusMonths(1)) },
                        modifier = Modifier.size(48.dp).testTag("prev_month_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Bulan sebelumnya", tint = Ink)
                    }

                    Row(
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            .testTag("current_month_title")
                            .clickable(role = Role.Button, onClickLabel = "Pilih bulan") { showMonthPicker = true }
                            .padding(vertical = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally)
                    ) {
                        Text(
                            "${getIndonesianMonthName(currentYm.monthValue)} ${currentYm.year}",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            color = Ink,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = InkMuted,
                            modifier = Modifier.size(16.dp))
                    }

                    IconButton(
                        onClick = { calendarViewModel.setCurrentMonthYear(currentYm.plusMonths(1)) },
                        modifier = Modifier.size(48.dp).testTag("next_month_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Bulan berikutnya", tint = Ink)
                    }
                }

                if (showMonthPicker) {
                    PilihBulanDialog(
                        initial = currentYm,
                        onSelected = { chosen ->
                            calendarViewModel.setCurrentMonthYear(chosen)
                            showMonthPicker = false
                        },
                        onDismissRequest = { showMonthPicker = false }
                    )
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val daysOfWeek = listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")
                        Row(modifier = Modifier.fillMaxWidth()) {
                            daysOfWeek.forEach { dayName ->
                                Text(
                                    text = dayName,
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
                                )
                            }
                        }

                        HairlineDivider(Modifier.padding(top = Spacing.sm))

                        val rowsCount = daysInGrid.size / 7
                        for (r in 0 until rowsCount) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                            ) {
                                for (c in 0..6) {
                                    val dayDate = daysInGrid[r * 7 + c]
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp).height(48.dp)
                                            .padding(2.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (dayDate != null) {
                                            val isToday = dayDate == today
                                            val isSelected = dayDate == selectedDate
                                            val dateRecords = transactionsByDate[dayDate] ?: emptyList()
                                            val hasIncome = dateRecords.any { it.type == "income" }
                                            val hasExpense = dateRecords.any { it.type == "expense" }

                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .then(if (isSelected || isToday) Modifier.clip(CircleShape) else Modifier)
                                                    .then(
                                                        if (isSelected) Modifier.background(Mango)
                                                        else Modifier
                                                    )
                                                    .clickable {
                                                        calendarViewModel.setSelectedDate(dayDate)
                                                        showBottomSheet = true
                                                    }
                                                    .then(
                                                        if (isToday && !isSelected) {
                                                            Modifier.border(1.dp, Ink, CircleShape)
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                                    .semantics { contentDescription = getFormattedIndonesianHeaderDate(dayDate) + ", " + dateRecords.size + " transaksi" }
                                                    .testTag("calendar_day_${dayDate.dayOfMonth}"),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center
                                                ) {
                                                    Text(
                                                        text = dayDate.dayOfMonth.toString(),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = if (isSelected || isToday) {
                                                            FontWeight.SemiBold
                                                        } else {
                                                            FontWeight.Normal
                                                        },
                                                        color = if (isSelected) Cocoa else Ink
                                                    )

                                                    // Titik penanda: hijau pemasukan, jingga
                                                    // pengeluaran. Hanya penanda, angkanya ada
                                                    // di lembar bawah.
                                                    if (dateRecords.isNotEmpty()) {
                                                        Row(
                                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            modifier = Modifier.padding(top = 2.dp)
                                                        ) {
                                                            if (hasIncome) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(4.dp)
                                                                        .background(
                                                                            if (isSelected) Cocoa else ForestGreen,
                                                                            CircleShape
                                                                        )
                                                                )
                                                            }
                                                            if (hasExpense) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(4.dp)
                                                                        .background(
                                                                            if (isSelected) Cocoa else BurntOrange,
                                                                            CircleShape
                                                                        )
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            Spacer(modifier = Modifier.fillMaxSize())
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({
                        calendarViewModel.setCurrentMonthYear(YearMonth.from(today))
                        calendarViewModel.setSelectedDate(today)
                    }) { Text("Hari ini", color = BurntOrange) }
                    TextButton({ onReport(currentYm) }) { Text("Laporan bulan ini  ›", color = BurntOrange) }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(getFormattedIndonesianHeaderDate(selectedDate), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton({ onNavigateToNewTransaction(selectedDate) }) { Text("+ Catat") }
                }
                DayTotals(selectedDateTransactions)
                selectedDateTransactions.take(3).forEach { row -> BookRow(row, names, onOpen = onOpen) }
                if (selectedDateTransactions.size > 3) TextButton({ showBottomSheet = true }) { Text("Lihat semua") }
                Spacer(Modifier.height(28.dp))
            }

            if (showBottomSheet && !overlay) EditorialDialog({ showBottomSheet = false }) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SheetTitle(getFormattedIndonesianHeaderDate(selectedDate)) { showBottomSheet = false }
                    DayTotals(selectedDateTransactions)
                    if (selectedDateTransactions.isEmpty()) Text("Belum ada transaksi di tanggal ini.", color = InkMuted)
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        items(selectedDateTransactions, key = { it.id }) { row -> BookRow(row, names, onOpen = onOpen) }
                    }
                    EditorialButton("Catat di tanggal ini", { onNavigateToNewTransaction(selectedDate) },
                        Modifier.fillMaxWidth(), testTag = if (selectedDateTransactions.isEmpty()) "bottom_sheet_add_trans_empty_btn" else "bottom_sheet_add_trans_btn")
                }
            }
        }
    }
}

@Composable
private fun DayTotals(records: List<FinancialRecord>) {
    val sums = remember(records) { records.fold(0L to 0L) { sum, row ->
        if (row.type == "income") sum.first + row.amount to sum.second else sum.first to sum.second + row.amount
    } }
    BezelCard(contentPadding = 14.dp) {
        Row {
            Column(Modifier.weight(1f)) { Text("Masuk", color = InkMuted); Text(rupiah(sums.first), style = MaterialTheme.typography.titleMedium) }
            Column(Modifier.weight(1f)) { Text("Keluar", color = InkMuted); Text(rupiah(sums.second), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

private val monthNames = listOf("", "Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")

fun getIndonesianMonthName(month: Int): String {
    val months = monthNames
    return if (month in 1..12) months[month] else ""
}

fun getFormattedIndonesianHeaderDate(date: LocalDate): String {
    val dayOfWeekIndonesian = when (date.dayOfWeek.value) {
        1 -> "Senin"
        2 -> "Selasa"
        3 -> "Rabu"
        4 -> "Kamis"
        5 -> "Jumat"
        6 -> "Sabtu"
        7 -> "Minggu"
        else -> ""
    }
    return "$dayOfWeekIndonesian, ${date.dayOfMonth} ${getIndonesianMonthName(date.monthValue)} ${date.year}"
}
