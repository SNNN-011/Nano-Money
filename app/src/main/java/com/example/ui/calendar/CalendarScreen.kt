package com.example.ui.calendar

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
import com.example.ui.components.NanoTabHeader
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
    modifier: Modifier = Modifier
) {
    val selectedDate by calendarViewModel.selectedDate.collectAsState()
    val currentYm by calendarViewModel.currentMonthYear.collectAsState()
    val transactionsByDate by calendarViewModel.transactionsByDate.collectAsState()
    val selectedDateTransactions by calendarViewModel.selectedDateTransactions.collectAsState()

    val analysis by analysisViewModel.calendarAnalysis.collectAsState()

    LaunchedEffect(currentYm) {
        analysisViewModel.setCalendarMonth(currentYm)
    }

    var showBottomSheet by remember { mutableStateOf(false) }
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
                    .padding(top = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                NanoTabHeader("Kalender")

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
                    CalendarTrendBackdrop(
                        trends = analysis.trends,
                        modifier = Modifier.matchParentSize().padding(top = 26.dp, bottom = Spacing.sm)
                    )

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
                                            .aspectRatio(1f)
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
                                                    .clip(CircleShape)
                                                    .then(
                                                        if (isSelected) Modifier.background(Ink)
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
                                                        color = if (isSelected) Cream else Ink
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
                                                                            if (isSelected) Cream else ForestGreen,
                                                                            CircleShape
                                                                        )
                                                                )
                                                            }
                                                            if (hasExpense) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(4.dp)
                                                                        .background(
                                                                            if (isSelected) Cream else BurntOrange,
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

                CalendarTrendLegend(
                    periodLabel = analysis.month?.let {
                        getIndonesianMonthName(it.monthValue).take(3) + " " + it.year
                    } ?: analysis.period.displayName
                )

                PeriodFilterRow(
                    selectedPeriod = analysis.period,
                    onPeriodSelect = analysisViewModel::setPeriod
                )

                AnalysisTabContent(analysis)

                Spacer(modifier = Modifier.height(Spacing.xxl))
            }

            // Latar redup saat lembar tanggal terbuka.
            AnimatedVisibility(
                visible = showBottomSheet,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // Redup memakai lapisan gelap tema, bukan tinta: di mode
                        // gelap tinta berwarna terang dan akan menutupi layar.
                        .background(Scrim.copy(alpha = 0.35f))
                        // Ketuk latar untuk menutup; tanpa riak karena
                        // lapisannya selebar layar.
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = "Tutup"
                        ) { showBottomSheet = false }
                )
            }

            // Lembar transaksi per tanggal: krem, sudut atas membulat, satu
            // tombol aksi di bawah.
            AnimatedVisibility(
                visible = showBottomSheet,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(
                        topStart = CornerRadius.bezel,
                        topEnd = CornerRadius.bezel
                    ),
                    colors = CardDefaults.cardColors(containerColor = CreamRaised),
                    border = BorderStroke(1.dp, Hairline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = Spacing.lg, vertical = Spacing.lg)
                    ) {
                        // Pegangan lembar: garis rambut di tengah.
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .width(36.dp)
                                .height(4.dp)
                                .background(HairlineStrong, RoundedCornerShape(2.dp))
                        )

                        Spacer(modifier = Modifier.height(Spacing.md))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = getFormattedIndonesianHeaderDate(selectedDate),
                                style = MaterialTheme.typography.headlineSmall,
                                color = Ink,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { showBottomSheet = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Tutup rincian tanggal", tint = InkMuted)
                            }
                        }

                        if (selectedDateTransactions.isEmpty()) {
                            // Bentuk keadaan kosong mengikuti tab Beranda: ikon
                            // redup, judul serif, keterangan, lalu aksi.
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Spacing.lg),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CalendarToday,
                                    contentDescription = null,
                                    tint = InkMuted.copy(alpha = 0.45f),
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.height(Spacing.md))
                                Text(
                                    text = "Belum ada transaksi",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Ink,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(Spacing.xs))
                                Text(
                                    text = "Catat pemasukan atau pengeluaran pertama di tanggal ini",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = InkMuted,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(Spacing.lg))
                                EditorialButton(
                                    text = "Tambah transaksi",
                                    onClick = {
                                        onNavigateToNewTransaction(selectedDate)
                                        showBottomSheet = false
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    expanded = true,
                                    testTag = "bottom_sheet_add_trans_empty_btn"
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 240.dp)
                            ) {
                                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                                    itemsIndexed(
                                        selectedDateTransactions,
                                        key = { _, record -> record.id }
                                    ) { index, record ->
                                        TransactionListItem(
                                            record = record,
                                            onEdit = {
                                                onNavigateToEditTransaction(record)
                                                showBottomSheet = false
                                            },
                                            onDelete = {
                                                onDeleteRecord(record)
                                            }
                                        )
                                        if (index < selectedDateTransactions.lastIndex) {
                                            HairlineDivider()
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(Spacing.md))

                            EditorialButton(
                                text = "Tambah transaksi",
                                onClick = {
                                    onNavigateToNewTransaction(selectedDate)
                                    showBottomSheet = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                                expanded = true,
                                testTag = "bottom_sheet_add_trans_btn"
                            )
                        }
                    }
                }
            }
        }
    }
}

// Helpers
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarTrendLegend(periodLabel: String) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        for ((label, isIncome) in listOf("Pemasukan" to true, "Pengeluaran" to false)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                CalendarLegendStroke(isIncome, Modifier.size(width = 22.dp, height = 12.dp))
                Text(label, color = InkMuted, style = MaterialTheme.typography.labelSmall)
            }
        }
        Text(
            periodLabel,
            modifier = Modifier.weight(1f, fill = true),
            textAlign = TextAlign.End,
            color = InkMuted,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

fun getIndonesianMonthName(month: Int): String {
    val months = listOf("", "Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")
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
