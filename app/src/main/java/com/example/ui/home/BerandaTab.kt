package com.example.ui.home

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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import com.example.data.FinancialRecord
import com.example.data.RecurringTransaction
import com.example.ui.common.PilihBulanDialog
import com.example.ui.common.RecurringTransactionManagementDialog
import com.example.ui.onboarding.OnboardingAnchor
import com.example.ui.util.CategoryIconMapper
import java.time.YearMonth
import java.time.temporal.ChronoUnit

@Composable
internal fun BerandaTabContent(
    totalIncome: Long, totalExpense: Long, currentBalance: Long, monthlyBudgetLimit: Long,
    categoryNameById: Map<String, String>, balanceVisible: Boolean, onToggleBalanceVisible: () -> Unit,
    categorySpending: Map<String, Long>, selectedBudgetOffset: Int, onBudgetOffsetChange: (Int) -> Unit,
    onSetBudgetClick: () -> Unit, onDeleteBudgetClick: () -> Unit,
    recent: List<FinancialRecord>, count: Int, onHistory: () -> Unit, onOpen: (FinancialRecord) -> Unit,
    onSettings: () -> Unit, onDrive: () -> Unit, onChat: () -> Unit, onManual: () -> Unit,
    onReport: (String?) -> Unit, claimFlight: () -> Boolean, active: Boolean,
    pendingOccurrences: suspend (RecurringTransaction) -> Int = { 0 },
    recurringTransactions: List<RecurringTransaction> = emptyList(),
    incomeCategories: List<String> = emptyList(),
    expenseCategories: List<String> = emptyList(),
    onAddRecurring: (description: String, amount: Long, type: String, category: String, dayOfMonth: Int, notes: String) -> Unit = { _, _, _, _, _, _ -> },
    onDeleteRecurring: (RecurringTransaction) -> Unit = {},
    onToggleRecurringActive: (RecurringTransaction) -> Unit = {},
    welcomeMessage: String = "", showNewFeature: Boolean = false,
    modifier: Modifier = Modifier,
    monthlyTourAnchor: OnboardingAnchor? = null,
    recurringTourAnchor: OnboardingAnchor? = null,
    seedDataTourAnchor: OnboardingAnchor? = null,
    recurringDialogOpen: MutableState<Boolean>,
    recurringInfoDialogOpen: MutableState<Boolean>,
    limits: Map<String, Long> = emptyMap(),
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf("") }
    var showRecurringDialog by recurringDialogOpen
    val state = rememberLazyListState()
    LaunchedEffect(monthlyTourAnchor, recurringTourAnchor, seedDataTourAnchor) {
        if (monthlyTourAnchor != null || recurringTourAnchor != null) state.scrollToItem((state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        if (seedDataTourAnchor != null) state.scrollToItem(0)
    }
    val atTop by remember { derivedStateOf { state.firstVisibleItemIndex == 0 } }
    val options = remember(expenseCategories, categorySpending) {
        (categorySpending.keys + expenseCategories).distinct().sortedByDescending { categorySpending[it] ?: 0 }.take(4)
    }
    val current = category.takeIf { it in options } ?: options.firstOrNull()
    val inset = Modifier.padding(horizontal = 20.dp)
    val ym = YearMonth.now().plusMonths(selectedBudgetOffset.toLong())
    LazyColumn(modifier.widthIn(max = 680.dp).fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 32.dp)) {
        item("landscape") {
            BalanceLandscape(currentBalance, totalIncome, totalExpense, balanceVisible, onToggleBalanceVisible,
                onSettings, { onReport(null) }, claimFlight, active && atTop && !choosing && !showRecurringDialog,
                settingsAnchor = seedDataTourAnchor?.modifier() ?: Modifier)
        }
        if (showNewFeature && welcomeMessage.isNotBlank() && balanceVisible) item("news") {
            Text(welcomeMessage, inset.padding(vertical = 8.dp), color = InkMuted)
        }
        if (count == 0) item("new") {
            Column(inset.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Mau catat apa hari ini?", style = MaterialTheme.typography.headlineSmall, color = Ink)
                EditorialButton("Catat lewat Chat", onChat, Modifier.fillMaxWidth())
                EditorialButton("Isi sendiri", onManual, Modifier.fillMaxWidth(), EditorialButtonStyle.Ghost)
                EditorialButton("Pulihkan dari Drive", onDrive, style = EditorialButtonStyle.Ghost, leadingIcon = Icons.Outlined.CloudDownload)
            }
        } else {
            item("categories") {
                Column(inset) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { choosing = true },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Text("Pengeluaran " + monthLabel(selectedBudgetOffset).let {
                            if (ym.year == YearMonth.now().year) it.substringBefore(" ") else it
                        }, style = MaterialTheme.typography.titleLarge, color = Ink)
                        Icon(Icons.Outlined.ChevronRight, "Pilih bulan", tint = Ink)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        options.forEachIndexed { i, key ->
                            val picked = key == current
                            val name = CategoryIconMapper.extractEmojiAndLabel(key).second
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(22.dp))
                                .semantics { selected = picked; contentDescription = name }
                                .clickable { category = key }
                                .padding(top = if (i == 0 || i == 3) 11.dp else 0.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                CategoryArt(key, large = true, picked = picked)
                                Text(when { name.startsWith("Makan") -> "Makan"; name == "Transportasi" -> "Transpor"; else -> name },
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = Ink, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if (current != null) {
                        Row(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardCore)
                            .clickable { onReport(current) }.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(current, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                                Text(if (balanceVisible) rupiah(categorySpending[current] ?: 0) else "••••",
                                    style = MaterialTheme.typography.titleLarge, color = Ink)
                            }
                            Icon(Icons.Outlined.ChevronRight, "Lihat transaksi kategori", tint = Ink)
                        }
                    }
                }
            }
            item("title") {
                Row(inset.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Transaksi terbaru", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Ink)
                    SmallAction(Icons.Outlined.List,"Lihat semua transaksi",onHistory)
                }
            }
            items(recent, key = { it.id }, contentType = { "recent" }) { row ->
                Box(inset) { BookRow(row, categoryNameById, balanceVisible, onOpen) }
            }
        }
        item("budget") {
            Column(inset.padding(top = 16.dp).then(monthlyTourAnchor?.modifier() ?: Modifier)
                .clip(RoundedCornerShape(22.dp)).background(CardCore)) {
                ActionRow("Anggaran", when {
                    monthlyBudgetLimit <= 0 -> "Atur batas setiap bulan"
                    !balanceVisible -> "••••"
                    else -> rupiah(totalExpense) + " dari " + rupiah(monthlyBudgetLimit)
                }, Icons.Outlined.BarChart, onClick = onSetBudgetClick)
                if (monthlyBudgetLimit > 0 && balanceVisible) {
                    LinearProgressIndicator(progress = { (totalExpense.toFloat() / monthlyBudgetLimit).coerceIn(0f,1f) },
                        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(8.dp), color = Mango, trackColor = InputFill)
                    val remaining = monthlyBudgetLimit - totalExpense
                    Text(if (remaining >= 0L) "Sisa " + rupiah(remaining) else "Melebihi batas " + rupiah(-remaining),
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = InkMuted)
                }
                if (balanceVisible) limits.forEach { (id, limit) ->
                    val label = categoryNameById[id] ?: return@forEach
                    val spent = categorySpending[label] ?: 0L
                    ActionRow(label, rupiah(spent) + " dari " + rupiah(limit),
                        Icons.Outlined.BarChart, onClick = onSetBudgetClick)
                }
                if (monthlyBudgetLimit > 0 || limits.isNotEmpty()) {
                    EditorialButton("Hapus semua batas", onDeleteBudgetClick, style = EditorialButtonStyle.Danger)
                }
            }
        }
        item("routine") {
            ActionRow("Transaksi rutin", "${recurringTransactions.count { it.isActive }} aktif", Icons.Outlined.Schedule,
                inset.then(recurringTourAnchor?.modifier() ?: Modifier)) { showRecurringDialog = true }
        }
    }
    if (choosing) PilihBulanDialog(ym, { choice ->
        onBudgetOffsetChange(ChronoUnit.MONTHS.between(YearMonth.now(), choice).toInt())
        choosing = false
    }, { choosing = false })
    if (recurringInfoDialogOpen.value) RutinInfoDialog { recurringInfoDialogOpen.value = false }
    if (showRecurringDialog && !recurringInfoDialogOpen.value) {
        RecurringTransactionManagementDialog(recurringTransactions, incomeCategories, expenseCategories,
            onAddRecurring, onDeleteRecurring, onToggleRecurringActive,
            pendingOccurrences = pendingOccurrences, onDismissRequest = { showRecurringDialog = false }, onInfoClick = { recurringInfoDialogOpen.value = true })
    }
}
