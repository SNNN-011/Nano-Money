package com.example.ui.analysis

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import com.example.ui.components.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.FinancialRecord
import com.example.ui.home.BookRow
import com.example.ui.common.PilihBulanDialog
import com.example.ui.export.ReportMonthsSaver
import com.example.ui.config.FormatUtils
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.CancellationException

@Composable
internal fun ReportScreen(model: AnalysisViewModel, available: List<YearMonth>, names: Map<String,String>,
    month: YearMonth, choose: (YearMonth) -> Unit, initialCategory: String?, clearCategory: () -> Unit,
    settings: () -> Unit, calendar: (YearMonth) -> Unit, open: (FinancialRecord) -> Unit, overlay: Boolean,
    export: (List<YearMonth>, Boolean) -> Unit, importCsv: () -> Unit, budget: () -> Unit) {
    var period by rememberSaveable(month) { mutableStateOf(Interval.MONTH) }
    var end by rememberSaveable(month) { mutableStateOf(if (month == YearMonth.now()) LocalDate.now() else month.atEndOfMonth()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var saving by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable(month, initialCategory) { mutableStateOf(initialCategory) }
    var segment by rememberSaveable(period, month, end) { mutableStateOf<String?>(null) }
    var details by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember(month, period, end, retry) { mutableStateOf(false) }
    val flow = remember(month, period, end, retry, names) {
        model.report(period, month, end, names).catch { if (it is CancellationException) throw it else failed = true }
    }
    val result = key(flow) { flow.collectAsStateWithLifecycle(initialValue = null).value }
    val focus = result?.groups?.firstOrNull { it.caption == segment }
        ?: result?.groups?.lastOrNull { it.records.isNotEmpty() }
    val detail = if (category != null) result?.expenses?.firstOrNull { it.label == category } else if (details) focus else null
    val covered = if (period == Interval.WEEK) weekMonths(end) else listOf(month)
    val inset = Modifier.padding(horizontal = 20.dp)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item("title") {
            PageTitle("Laporan", settings)
            Row(inset.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                val title = when {
                    period == Interval.ALL -> "Semua bulan"
                    covered.size == 1 -> covered.first().format(monthFormat)
                    else -> covered.joinToString(" – ") { it.format(DateTimeFormatter.ofPattern("MMM yy", indonesia)) }
                }
                TextButton({ picking = true }, Modifier.weight(1f, fill = false)) {
                    Text(title + "\u00a0›", color = Ink)
                }
                TextButton({ saving = true }) { Text("Simpan  ↗", color = BurntOrange) }
            }
        }
        item("chart") {
            Column(inset) {
                if (result != null) {
                    Text("Selisih · ${result.totals.records.size} transaksi", color = InkMuted, style = MaterialTheme.typography.bodySmall)
                    Text(rupiah(result.totals.income - result.totals.expense), color = Ink, style = MaterialTheme.typography.headlineLarge)
                }
                Spacer(Modifier.height(16.dp))
                BezelCard(contentPadding = 14.dp) {
                    Segments(listOf(month.format(monthFormat).substringBefore(" "), "7 hari", "Semua"), period.ordinal) {
                        period = Interval.entries[it]
                    }
                    if (period == Interval.WEEK) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            RoundAction(Icons.Outlined.ChevronLeft, "7 hari sebelumnya") { end = end.minusWeeks(1) }
                            Text("${end.minusDays(6).format(dayLabel)} – ${end.format(dayLabel)}", style = MaterialTheme.typography.bodySmall)
                            RoundAction(Icons.Outlined.ChevronRight, "7 hari berikutnya") { end = end.plusWeeks(1) }
                        }
                    }
                    when {
                        failed -> TextButton({ retry++ }) { Text("Laporan belum dimuat. Coba lagi") }
                        result == null -> LinearProgressIndicator(Modifier.padding(18.dp))
                        else -> {
                            CashChart(result, focus) { segment = it.caption }
                            if (focus != null) ActionRow(focus.caption, "${rupiah(focus.income)} masuk · ${rupiah(focus.expense)} keluar",
                                Icons.Outlined.BarChart) { details = true }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Pengeluaran", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Ink)
                    TextButton({ calendar(covered.last()) }) { Text("Kalender", color = BurntOrange) }
                }
                if (result != null && result.expenses.isEmpty()) Text(
                    if (result.totals.records.isEmpty()) "Belum ada transaksi pada periode ini." else "Baru ada pemasukan pada periode ini.",
                    style = MaterialTheme.typography.bodyMedium, color = InkMuted)
            }
        }
        items(result?.expenses.orEmpty(), key = { "cat:" + it.label }) { group ->
            val total = result?.totals?.expense ?: 0L
            val share = if (total > 0) (group.expense.toDouble() * 100 / total).toInt() else 0
            ActionRow(group.label, "${rupiah(group.expense)} · $share% · ${group.records.size} transaksi",
                Icons.Outlined.PieChartOutline, inset) { category = group.label }
        }
        item("tools") {
            ActionRow("Anggaran", "Atur batas setiap bulan", Icons.Outlined.Savings, inset, budget)
            ActionRow("Impor CSV", null, Icons.Outlined.FileUpload, inset, importCsv)
        }
    }
    if (picking) EditorialDialog({ picking = false }) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            SheetTitle("Bulan laporan") { picking = false }
            LazyColumn(Modifier.heightIn(max = 480.dp)) {
                items((available + covered + YearMonth.now()).distinct().sortedDescending(), key = { it.toString() }) { m ->
                    ActionRow(m.format(monthFormat), null, Icons.Outlined.CalendarToday) {
                        choose(m); period = Interval.MONTH; picking = false
                    }
                }
            }
        }
    }
    if (saving) ExportPanel(available, if (period == Interval.ALL) null else covered.last(), { saving = false }, covered.toSet()) { months, pdf ->
        saving = false
        export(months, pdf)
    }
    if (detail != null && !overlay) {
        val close = { category = null; details = false; clearCategory() }
        EditorialDialog(close) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                SheetTitle(detail.caption, close)
                LazyColumn(Modifier.heightIn(max = 560.dp)) {
                    items(detail.records, key = { it.id }) { BookRow(it, names, onOpen = open) }
                }
            }
        }
    }
}

private val dayLabel = java.time.format.DateTimeFormatter.ofPattern("d MMM yy", indonesia)

@Composable
internal fun CashChart(data: CashFlow, focus: FlowGroup?, select: (FlowGroup) -> Unit) {
    val income = if (LocalEditorial.isDark) Color(0xFFFFE0B6) else Color(0xFF713C23)
    val expense = if (LocalEditorial.isDark) Color(0xFFFF9C33) else Color(0xFFFFAB3B)
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        listOf(Triple("Pemasukan", income, data.totals.income), Triple("Pengeluaran", expense, data.totals.expense)).forEach { (label, shade, value) ->
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(11.dp).background(shade, RoundedCornerShape(4.dp)))
                    Text(label, Modifier.padding(start = 6.dp), color = Ink, style = MaterialTheme.typography.bodySmall)
                }
                Text(rupiah(value), style = MaterialTheme.typography.labelLarge, color = Ink)
            }
        }
    }
    if (data.totals.records.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(114.dp), contentAlignment = Alignment.Center) {
            Text("Belum ada transaksi pada periode ini.", style = MaterialTheme.typography.bodyMedium, color = InkMuted)
        }
        return
    }
    val line = Hairline
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.height(151.dp).padding(end = 5.dp), verticalArrangement = Arrangement.SpaceBetween) {
            for (level in 3 downTo 0) Text(FormatUtils.formatRupiahCompact((data.peak * (level / 3.0)).toLong())
                .removePrefix("Rp "), color = InkMuted, fontSize = 10.sp, lineHeight = 12.sp)
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val width = (maxWidth / data.groups.size.coerceAtLeast(1)).coerceIn(48.dp, 86.dp)
            Canvas(Modifier.fillMaxWidth().height(143.dp).padding(top = 6.dp)) {
                for (i in 0..3) {
                    val y = size.height * i/3
                    drawLine(line, androidx.compose.ui.geometry.Offset(0f,y), androidx.compose.ui.geometry.Offset(size.width,y))
                }
            }
            val state = rememberLazyListState(initialFirstVisibleItemIndex = (data.groups.size - 5).coerceAtLeast(0))
            LazyRow(state = state) {
                items(data.groups, key = { it.caption }) { group ->
                    val chosen = group.caption == focus?.caption
                    Column(Modifier.width(width).clip(RoundedCornerShape(14.dp))
                        .background(if (chosen) Mango.copy(.17f) else Color.Transparent)
                        .semantics {
                            selected = chosen
                            contentDescription = "${group.caption}, pemasukan ${rupiah(group.income)}, pengeluaran ${rupiah(group.expense)}"
                        }.clickable { select(group) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.height(143.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                            listOf(group.income to income, group.expense to expense).forEach { (value, shade) ->
                                val h = (137 * value.toDouble() / data.peak).toFloat()
                                Box(Modifier.width((width * .32f).coerceAtMost(19.dp)).height(h.dp)
                                    .background(shade, RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp)))
                            }
                        }
                        Text(group.label, Modifier.padding(vertical = 7.dp), color = Ink, fontSize = 10.sp, lineHeight = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExportPanel(available: List<YearMonth>, month: YearMonth?, close: () -> Unit, covered: Set<YearMonth> = setOfNotNull(month), save: (List<YearMonth>, Boolean) -> Unit) {
    var months by rememberSaveable(available, stateSaver = ReportMonthsSaver) {
        mutableStateOf(if (month == null) available.toSet() else covered)
    }
    var pdf by rememberSaveable { mutableStateOf(true) }
    EditorialDialog(close) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SheetTitle("Simpan laporan", close)
            Text("Ekspor mencakup satu bulan penuh untuk setiap bulan yang dipilih.", color = InkMuted)
            LazyColumn(Modifier.weight(1f, fill = false).clip(RoundedCornerShape(20.dp)).background(CardCore)) {
                items((available + covered).distinct().sortedDescending(), key = { it.toString() }) { m ->
                    Row(Modifier.fillMaxWidth().toggleable(m in months, role = Role.Checkbox) {
                        months = if (it) months + m else months - m
                    }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(m in months, null)
                        Text(m.format(monthFormat), Modifier.padding(start = 12.dp))
                    }
                }
            }
            Segments(listOf("PDF", "CSV untuk Excel"), if (pdf) 0 else 1) { pdf = it == 0 }
            EditorialButton(if (pdf) "Simpan PDF" else "Simpan CSV", { save(months.sorted(), pdf) },
                Modifier.fillMaxWidth(), enabled = months.isNotEmpty())
        }
    }
}

internal fun weekMonths(end: LocalDate) = listOf(YearMonth.from(end.minusDays(6)), YearMonth.from(end)).distinct()
