package com.example.ui.analysis

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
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
import com.example.ui.calendar.CalendarTabContent
import com.example.ui.calendar.CalendarViewModel
import com.example.ui.common.PilihBulanDialog
import com.example.ui.export.ReportMonthsSaver
import com.example.ui.config.FormatUtils
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.CancellationException

@Composable
internal fun ReportScreen(model: AnalysisViewModel, available: List<YearMonth>, names: Map<String,String>,
    month: YearMonth, initialCategory: String?, clearCategory: () -> Unit,
    settings: () -> Unit, open: (FinancialRecord) -> Unit, overlay: Boolean,
    export: (List<YearMonth>, Boolean) -> Unit, importCsv: () -> Unit, budget: () -> Unit, calendarModel: CalendarViewModel? = null) {
    var period by rememberSaveable(month) { mutableStateOf(Interval.MONTH) }
    var end by rememberSaveable(month) { mutableStateOf(if (month == YearMonth.now()) LocalDate.now() else month.atEndOfMonth()) }

    var saving by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable(month, initialCategory) { mutableStateOf(initialCategory) }
    var segment by rememberSaveable(period, month, end) { mutableStateOf<String?>(null) }
    var showChart by rememberSaveable { mutableStateOf(false) }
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
    LazyColumn(Modifier.fillMaxSize().testTag("calendar_scroll"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item("title") {
            PageTitle("Kalender", settings)
            Row(inset.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Selisih" + (result?.let { " · ${it.totals.records.size} transaksi" } ?: ""), color=InkMuted, style=MaterialTheme.typography.bodySmall)
                    Text(result?.let {
                        val delta = it.totals.income - it.totals.expense
                        if (delta < 0) "−" + rupiah(-delta) else rupiah(delta)
                    } ?: "—", color=Ink, style=MaterialTheme.typography.titleLarge)
                }
            EditorialButton("Ekspor", { saving = true }, style = EditorialButtonStyle.Ghost,
                leadingIcon = Icons.Outlined.Download)
            }
        }
        item("chart") {
            Column(inset) {
                Spacer(Modifier.height(12.dp))
                BezelCard(contentPadding = 14.dp) {
                    Segments(listOf("Bulanan", "7 hari", "Semua"), period.ordinal) {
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
                        failed -> EditorialButton("Laporan belum dimuat. Coba lagi", { retry++ }, style = EditorialButtonStyle.Ghost)
                        result == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical=12.dp))
                        else -> if (calendarModel != null) CashTotals(result) else Unit
                    }
                    if (calendarModel != null) CalendarTabContent(calendarModel,names,overlay,open,
                        backdrop = { if (result != null) CalendarBars(result) },
                        chartDetails = if (result == null || result.totals.records.isEmpty()) null else ({ showChart = true }))
                    else if (result != null) CashChart(result,focus) { segment = it.caption }
                }
                Text("Pengeluaran", Modifier.padding(top=16.dp), style=MaterialTheme.typography.titleLarge, color=Ink)
                if (result != null && result.expenses.isEmpty()) Text(
                    if (result.totals.records.isEmpty()) "Belum ada transaksi pada periode ini." else "Baru ada pemasukan pada periode ini.",
                    style = MaterialTheme.typography.bodyMedium, color = InkMuted)
            }
        }
        items(result?.expenses.orEmpty().chunked(3)) { groups ->
            Row(inset.fillMaxWidth().padding(top=8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                groups.forEach { group ->
                    val icons=LocalCategoryIcons.current
                    Surface(onClick={ category=group.label },modifier=Modifier.weight(1f),shape=RoundedCornerShape(16.dp),color=CreamRaised) {
                        Column(Modifier.padding(6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                            SymbolArt(icons["expense" to group.label] ?: defaultSymbol(group.label),Modifier.size(34.dp))
                            Text(group.label,style=MaterialTheme.typography.labelMedium,textAlign=TextAlign.Center,color=Ink)
                            Text(rupiah(group.expense),style=MaterialTheme.typography.bodySmall,color=InkMuted)
                            val share=(group.expense.toDouble()*100/(result?.totals?.expense ?: 1L).coerceAtLeast(1)).toInt()
                            Text("$share% · ${group.records.size} transaksi",style=MaterialTheme.typography.labelSmall,color=InkMuted)
                        }
                    }
                }
                repeat(3-groups.size){ Spacer(Modifier.weight(1f)) }
            }
        }
        if (result != null || failed) item("tools") {
            ActionRow("Anggaran", "Atur batas setiap bulan", Icons.Outlined.Savings, inset, budget)
            ActionRow("Impor CSV", null, Icons.Outlined.FileUpload, inset, importCsv)
        }
    }
    if (showChart && result != null && !overlay && detail == null) EditorialDialog({ showChart=false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=10.dp)) {
            SheetTitle("Rincian grafik") { showChart=false }
            CashChart(result,focus) { segment=it.caption }
            if (focus != null) ActionRow(focus.caption, "${rupiah(focus.income)} masuk · ${rupiah(focus.expense)} keluar",
                Icons.Outlined.BarChart) { details=true }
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
private fun BoxScope.CalendarBars(data: CashFlow) {
    val income = androidx.compose.ui.graphics.lerp(Color(0xFF713C23), Color(0xFFFFE0B6), LocalEditorial.night)
    val expense = androidx.compose.ui.graphics.lerp(Color(0xFFFFAB3B), Color(0xFFFF9C33), LocalEditorial.night)
    Canvas(Modifier.matchParentSize().padding(top=26.dp).testTag("calendar_chart_background")) {
        val step=size.width/data.groups.size.coerceAtLeast(1)
        val width=step*.23f
        data.groups.forEachIndexed { i,group ->
            fun bar(value:Long,x:Float,color:Color) {
                if(value<=0)return
                val h=(size.height*value.toDouble()/data.peak).toFloat()
                drawRoundRect(color,androidx.compose.ui.geometry.Offset(x,size.height-h),
                    androidx.compose.ui.geometry.Size(width,h),androidx.compose.ui.geometry.CornerRadius(width*.3f))
            }
            bar(group.income,step*(i+.5f)-width*1.08f,income.copy(alpha=.21f))
            bar(group.expense,step*(i+.5f)+width*.08f,expense.copy(alpha=.31f))
        }
    }
}

@Composable
private fun CashTotals(data:CashFlow) {
    val income = androidx.compose.ui.graphics.lerp(Color(0xFF713C23), Color(0xFFFFE0B6), LocalEditorial.night)
    val expense = androidx.compose.ui.graphics.lerp(Color(0xFFFFAB3B), Color(0xFFFF9C33), LocalEditorial.night)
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
}

@Composable
internal fun CashChart(data: CashFlow, focus: FlowGroup?, select: (FlowGroup) -> Unit) {
    val income = androidx.compose.ui.graphics.lerp(Color(0xFF713C23), Color(0xFFFFE0B6), LocalEditorial.night)
    val expense = androidx.compose.ui.graphics.lerp(Color(0xFFFFAB3B), Color(0xFFFF9C33), LocalEditorial.night)
    CashTotals(data)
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
                .removePrefix("Rp "), color = InkMuted, fontSize = 12.sp, lineHeight = 15.sp)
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
                        Text(group.label, Modifier.padding(vertical = 7.dp), color = Ink, fontSize = 12.sp, lineHeight = 15.sp)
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
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SheetTitle("Ekspor laporan", close)
            Text("Bulan laporan", color = Ink, style = MaterialTheme.typography.titleMedium)
            Text(if (months.isEmpty()) "Pilih minimal satu bulan" else "${months.size} bulan dipilih · Bulan penuh",
                color = InkMuted, style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items((available + covered).distinct().sortedDescending(), key = { it.toString() }) { m ->
                    val selected = m in months
                    CatbitChoice(m.format(monthFormat), selected,
                        { months = if (selected) months - m else months + m }, Modifier.fillMaxWidth(),
                        icon = Icons.Outlined.CalendarToday, detail = if (selected) "Dipilih" else null,
                        multiSelect = true)
                }
            }
            BezelCard(contentPadding = 10.dp) {
                Text("Format file", Modifier.padding(bottom = 7.dp), color = Ink,
                    style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CatbitChoice("PDF", pdf, { pdf = true }, Modifier.weight(1f),
                        icon = Icons.Outlined.Description)
                    CatbitChoice("CSV untuk Excel", !pdf, { pdf = false }, Modifier.weight(1f),
                        icon = Icons.Outlined.TableChart)
                }
            }
            EditorialButton(if (pdf) "Simpan PDF" else "Simpan CSV", { save(months.sorted(), pdf) },
                Modifier.fillMaxWidth(), enabled = months.isNotEmpty(), leadingIcon = Icons.Outlined.FileDownload)
        }
    }
}

internal fun weekMonths(end: LocalDate) = listOf(YearMonth.from(end.minusDays(6)), YearMonth.from(end)).distinct()
