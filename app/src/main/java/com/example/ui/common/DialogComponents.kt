package com.example.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.ui.components.*

import androidx.compose.runtime.produceState

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.FinancialRecord
import com.example.ui.theme.*
import com.example.ui.components.EditorialButton
import com.example.ui.components.EditorialButtonStyle
import com.example.ui.components.EditorialDialog
import com.example.ui.components.EditorialDialogCard
import com.example.ui.components.EditorialNumberField
import com.example.ui.components.EditorialPill
import com.example.ui.components.EditorialTextField
import com.example.ui.components.Eyebrow
import com.example.ui.components.HairlineDivider
import com.example.ui.components.LabeledField
import com.example.ui.components.TapField
import com.example.ui.config.FormatUtils
import java.util.*

@Composable
fun MessageAlertDialog(
    title: String,
    message: String,
    onDismissRequest: () -> Unit
) {
    // Dialog ini muncul untuk kabar gagal (simpan/hapus/impor), jadi pakai
    // permukaan editorial yang sama dengan dialog lain: krem, garis rambut,
    // judul serif. Sebelumnya kartunya gelap dan hanya muncul saat error,
    // sehingga layar tiba-tiba berubah hitam.
    EditorialDialog(onDismissRequest = onDismissRequest) {
        EditorialDialogCard(title = title) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = InkMuted,
                lineHeight = 20.sp
            )
            EditorialButton(
                text = "OK",
                onClick = onDismissRequest,
                trailingArrow = false,
                expanded = true,
                testTag = "message_dialog_ok"
            )
        }
    }
}

@Composable
fun DeleteTransactionDialog(
    record: FinancialRecord,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    EditorialDialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetTitle("Pindahkan ke Sampah?", onDismiss)
            BezelCard(contentPadding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionRowIcon(Icons.Outlined.DeleteOutline, destructive = true)
                    Column(Modifier.weight(1f)) {
                        Text(record.description.ifBlank { "Transaksi" }, style = MaterialTheme.typography.labelLarge, color = Ink)
                        Text(rupiah(record.amount), style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                    }
                }
            }
            Text("Transaksi ini bisa dipulihkan dari Sampah.", color = InkMuted)
            EditorialButton("Pindahkan", onConfirm, Modifier.fillMaxWidth(),
                style = EditorialButtonStyle.Danger, testTag = "confirm_delete_button")
            EditorialButton("Batal", onDismiss, Modifier.fillMaxWidth(), style = EditorialButtonStyle.Ghost,
                testTag = "cancel_delete_button")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryManagementDialog(
    formType: String,
    currentCategories: List<String>,
    onDismissRequest: () -> Unit,
    keywordsFor: (String) -> String,
    onAddCategory: suspend (String, String, Int) -> Boolean,
    onDeleteCategory: suspend (String) -> Boolean,
    onRenameCategory: suspend (String, String, String, Int) -> Boolean,
    onChooseType: ((String) -> Unit)? = null,
    categoryRecordCounts: Map<String, Int> = emptyMap()
) {
    var editing by rememberSaveable(formType) { mutableStateOf<String?>(null) }
    var categoryNameError by remember { mutableStateOf<String?>(null) }
    var pendingDeleteCategory by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val renameScope = rememberCoroutineScope()
    val icons = LocalCategoryIcons.current
    fun back() { editing = null; categoryNameError = null }
    if (pendingDeleteCategory == null) EditorialDialog(
        onDismissRequest = onDismissRequest,
        dismissible = !busy && editing == null,
        onSheetBack = { if (!busy) { if (editing != null) back() else onDismissRequest() } }
    ) {
        val old = editing
        Column(Modifier.fillMaxWidth().animateContentSize()) {
            if (old == null) {
                Column(Modifier.fillMaxWidth().imePadding().padding(horizontal=16.dp).padding(bottom=18.dp),
                    verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("Kelola kategori",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                        RoundAction(Icons.Default.Close,"Tutup",Modifier.testTag("close_category_dialog_button"),action=onDismissRequest)
                    }
                    if (onChooseType != null) Segments(listOf("Pengeluaran","Pemasukan"),if(formType=="income")1 else 0){
                        onChooseType(if(it==0)"expense" else "income")
                    }
                    CategoryPickerGrid(currentCategories.map { it to it }, emptySet(), formType, managing = true) { cat, _ ->
                        editing = cat
                        categoryNameError = null
                    }
                    EditorialButton("Kategori baru",{editing="";categoryNameError=null},Modifier.fillMaxWidth(),
                        testTag="new_category_button",leadingIcon=Icons.Default.Add)
                }
            } else {
                CategoryEditor(old,if(old.isEmpty()) "" else keywordsFor(old),icons[formType to old],categoryNameError,
                    close={if(!busy) back()},remove={
                        if(!busy) {
                            if(currentCategories.size<=1) categoryNameError="Tidak bisa menghapus kategori terakhir"
                            else pendingDeleteCategory=old
                        }
                    }) { name,words,icon ->
                    when {
                        busy -> Unit
                        name.isEmpty() -> categoryNameError="Nama tidak boleh kosong"
                        currentCategories.any { it!=old && it.equals(name,true) } -> categoryNameError="Kategori sudah ada"
                        else -> {
                            busy=true
                            renameScope.launch {
                                try {
                                    val saved=if(old.isEmpty()) onAddCategory(name,words,icon) else onRenameCategory(old,name,words,icon)
                                    if(saved) back() else categoryNameError="Kategori belum tersimpan. Coba lagi."
                                } finally { busy=false }
                            }
                        }
                    }
                }
            }
        }
    }


    // H7: konfirmasi sebelum menghapus; sebutkan berapa transaksi yang ikut dipindah.
    val deletingCategory = pendingDeleteCategory
    if (deletingCategory != null) {
        val movedCount = categoryRecordCounts[deletingCategory] ?: 0
        val fallbackName = FinancialTrackerViewModel.FALLBACK_CATEGORY_NAME
        EditorialDialog(onDismissRequest = { pendingDeleteCategory = null }) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
                shape = RoundedCornerShape(CornerRadius.bezel),
                colors = CardDefaults.cardColors(containerColor = CreamRaised),
                border = BorderStroke(1.dp, Hairline),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing.xl),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    Text(
                        text = "Hapus kategori?",
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = SerifFamily,
                        fontWeight = FontWeight.Medium,
                        color = Ink
                    )
                    Text(
                        text = if (movedCount > 0) {
                            "Kategori \"$deletingCategory\" akan dihapus. $movedCount transaksi akan dipindah ke \"$fallbackName\"."
                        } else {
                            "Kategori \"$deletingCategory\" akan dihapus. Transaksi pada kategori ini akan dipindah ke \"$fallbackName\"."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        EditorialButton(
                            text = "Batal",
                            onClick = { pendingDeleteCategory = null },
                            modifier = Modifier.weight(1f),
                            style = EditorialButtonStyle.Ghost,
                            trailingArrow = false,
                            accent = InkMuted,
                            testTag = "dismiss_delete_category_button"
                        )
                        EditorialButton(
                            text = "Ya, hapus",
                            onClick = {
                                renameScope.launch {
                                    val deleted = onDeleteCategory(deletingCategory)
                                    pendingDeleteCategory = null
                                    if (deleted) back()
                            categoryNameError = if (deleted) null else "Gagal menghapus kategori"
                                }
                            },
                            modifier = Modifier.weight(1f),
                            style = EditorialButtonStyle.Danger,
                            trailingArrow = false,
                            testTag = "confirm_delete_category_button"
                        )
                    }
                }
            }
        }
    }
}

/**
 * Konfirmasi hapus batas anggaran bulanan beserta semua batas kategori.
 *
 * Dipanggil dari ikon tong sampah di kartu anggaran tab Beranda. Dulu isinya
 * hidup di dalam [MonthlyBudgetDialog] dengan penanda `showDeleteConfirmation`,
 * tapi tidak ada satu pun tombol yang menyalakannya, jadi dialognya mustahil
 * dibuka dan anggaran bulanan tidak bisa dihapus.
 */
@Composable
fun DeleteBudgetConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    EditorialDialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
            shape = RoundedCornerShape(CornerRadius.bezel),
            colors = CardDefaults.cardColors(containerColor = CreamRaised),
            border = BorderStroke(1.dp, Hairline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = DangerInk,
                    modifier = Modifier.size(40.dp).padding(bottom = Spacing.sm)
                )
                Text(
                    text = "Hapus batas anggaran?",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                    fontFamily = SerifFamily,
                    color = Ink,
                    modifier = Modifier.padding(bottom = Spacing.sm)
                )
                Text(
                    text = "Semua batas anggaran bulanan dan batas kategori yang sudah diatur akan dihapus.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = Spacing.xl)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    EditorialButton(
                        text = "Batal",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        testTag = "dismiss_delete_budget_confirm"
                    )
                    EditorialButton(
                        text = "Ya, hapus",
                        onClick = onConfirm,
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Danger,
                        trailingArrow = false,
                        testTag = "confirm_delete_budget_confirm"
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringTransactionManagementDialog(
    recurringTransactions: List<com.example.data.RecurringTransaction>,
    incomeCategories: List<String>,
    expenseCategories: List<String>,
    onAddRecurring: (description: String, amount: Long, type: String, category: String, dayOfMonth: Int, notes: String) -> Unit,
    onDeleteRecurring: (com.example.data.RecurringTransaction) -> Unit,
    onToggleRecurringActive: (com.example.data.RecurringTransaction) -> Unit,
    onDismissRequest: () -> Unit,
    pendingOccurrences: suspend (com.example.data.RecurringTransaction) -> Int = { 0 },
    onInfoClick: (() -> Unit)? = null
) {
    var selectedSchedule by remember { mutableStateOf<com.example.data.RecurringTransaction?>(null) }
    var removeSchedule by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var choosingCategory by remember { mutableStateOf(false) }
    var showDayPicker by remember { mutableStateOf(false) }
    var description by remember { mutableStateOf("") }
    var amountInput by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("expense") }
    var day by remember { mutableIntStateOf(java.time.LocalDate.now().dayOfMonth) }
    var notes by remember { mutableStateOf("") }
    val categories = if (type == "income") incomeCategories else expenseCategories
    var category by remember(type) { mutableStateOf("") }
    val validCategory = category.takeIf { it in categories }
    val amount = amountInput.toLongOrNull()?.takeIf {
        it in 1..com.example.data.FinancialRecordRepository.MAX_AMOUNT
    }

    fun goBack() {
        when {
            selectedSchedule != null -> selectedSchedule = null
            choosingCategory -> choosingCategory = false
            showDayPicker -> showDayPicker = false
            adding -> adding = false
            else -> onDismissRequest()
        }
    }

    val title = if (adding) "Tambah jadwal" else "Transaksi rutin"
    val draftScroll = rememberScrollState()
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    EditorialDialog(
        onDismissRequest = onDismissRequest,
        dismissible = !adding && selectedSchedule == null,
        onSheetBack = ::goBack
    ) {
        val picked = selectedSchedule
        if (picked != null) {
            val live = recurringTransactions.firstOrNull { it.id == picked.id }
            val count by produceState<Int?>(null, live) {
                if (live != null && !live.isActive && !removeSchedule) {
                    value = try { pendingOccurrences(live) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { -1 }
                } else value = 0
            }
            BerandaPanel(when {
                removeSchedule -> "Hapus jadwal?"
                picked.isActive -> "Jeda jadwal?"
                else -> "Aktifkan lagi?"
            }) {
                Text(picked.description, style = MaterialTheme.typography.titleMedium)
                if (count == null && live == picked && !removeSchedule && !picked.isActive) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(when {
                    live != picked -> "Jadwal sudah berubah. Buka kembali untuk memeriksa."
                    removeSchedule -> "Catatan yang sudah ada tetap tersimpan. Jadwal ini tidak membuat catatan baru."
                    picked.isActive -> "Saat diaktifkan lagi, tanggal yang terlewat bisa membuat catatan susulan."
                    count == null -> "Menghitung catatan susulan…"
                    count == -1 -> "Jumlah belum bisa diperiksa. Coba lagi."
                    else -> "$count transaksi susulan akan dicatat. Tidak ada uang yang ditransfer."
                }, color = InkMuted)
                EditorialButton(if (removeSchedule) "Hapus jadwal" else if (picked.isActive) "Jeda" else "Aktifkan", {
                    selectedSchedule = null
                    if (removeSchedule) onDeleteRecurring(picked) else onToggleRecurringActive(picked)
                }, Modifier.fillMaxWidth(), enabled = live == picked && (count ?: -1) >= 0,
                    style = if (removeSchedule) EditorialButtonStyle.Danger else EditorialButtonStyle.Filled)
                BerandaAction("Batal", ::goBack, Modifier.fillMaxWidth(), primary = false)
            }
            return@EditorialDialog
        }
        if (choosingCategory) {
            BerandaCategoryPicker(
                title = "Pilih kategori rutinitas",
                type = type,
                options = categories.map { it to it },
                selectedKeys = setOfNotNull(validCategory),
                onSelect = { option, _ ->
                    category = option
                    choosingCategory = false
                },
                onBack = ::goBack
            )
            return@EditorialDialog
        }

        BerandaPanel(title, onInfo = onInfoClick.takeUnless { adding }, close = ::goBack) {
            when {
                adding -> {
                    Column(
                        Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(draftScroll)
                            .clip(RoundedCornerShape(22.dp)).background(CardCore).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Segments(listOf("Pengeluaran", "Pemasukan"), if (type == "expense") 0 else 1) {
                            type = if (it == 0) "expense" else "income"
                        }
                        BerandaField("Deskripsi") {
                            EditorialTextField(description, { if (it.length <= 20) description = it },
                                placeholder = "cth: Sewa kos", testTag = "recurring_desc_input")
                        }
                        BerandaField("Jumlah") {
                            EditorialNumberField(amountInput, { amountInput = it }, placeholder = "0",
                                testTag = "recurring_amount_input", prefix = "Rp")
                        }
                        HairlineDivider()
                        Text("Jadwal bulanan", style = MaterialTheme.typography.titleMedium, color = Ink)
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val categoryField: @Composable (Modifier) -> Unit = { fieldModifier ->
                                Column(fieldModifier) {
                                    BerandaField("Kategori") {
                                        BerandaChoice(validCategory ?: "Pilih kategori", { focus.clearFocus(); choosingCategory = true },
                                            Modifier.testTag("recurring_category_input"),
                                            symbol = validCategory?.let { LocalCategoryIcons.current[type to it] ?: defaultSymbol(it) })
                                    }
                                }
                            }
                            val dayField: @Composable (Modifier) -> Unit = { fieldModifier ->
                                Column(fieldModifier) {
                                    BerandaField("Tanggal") {
                                        BerandaChoice(day.toString(), { focus.clearFocus(); showDayPicker = !showDayPicker },
                                            Modifier.testTag("recurring_day_input"), expanded = showDayPicker)
                                    }
                                }
                            }
                            if (maxWidth < 230.dp) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    categoryField(Modifier.fillMaxWidth())
                                    dayField(Modifier.fillMaxWidth())
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    categoryField(Modifier.weight(1.75f))
                                    dayField(Modifier.weight(1f))
                                }
                            }
                        }
                        val animate = motionEnabled()
                        AnimatedVisibility(
                            visible = showDayPicker,
                            enter = if (animate) expandVertically() else androidx.compose.animation.EnterTransition.None,
                            exit = if (animate) shrinkVertically() else androidx.compose.animation.ExitTransition.None
                        ) {
                            RecurringDays(day) { day = it; showDayPicker = false }
                        }
                        val today = java.time.LocalDate.now()
                        val thisMonth = java.time.YearMonth.from(today)
                        val first = thisMonth.atDay(minOf(day, thisMonth.lengthOfMonth()))
                        Text("Catatan pertama " + first.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.forLanguageTag("id-ID"))) +
                            (if (!first.isAfter(today)) " akan dibuat saat disimpan." else ".") +
                            (if (day >= 29) " Di bulan pendek, dipakai hari terakhir." else ""),
                            color = InkMuted, style = MaterialTheme.typography.bodySmall)
                        BerandaField("Catatan (opsional)") {
                            EditorialTextField(notes, { if (it.length <= 100) notes = it }, placeholder = "cth: token listrik", testTag = "recurring_notes_input")
                        }
                    }
                    EditorialButton(
                            "Simpan rutinitas",
                            {
                                if (amount != null && validCategory != null && description.isNotBlank()) {
                                    onAddRecurring(description.trim(), amount, type, validCategory, day, notes.trim())
                                    description = ""
                                    amountInput = ""
                                    notes = ""
                                    day = java.time.LocalDate.now().dayOfMonth
                                    showDayPicker = false
                                    adding = false
                                }
                            },
                            Modifier.fillMaxWidth().testTag("recurring_save_submit"),
                            enabled = amount != null && validCategory != null && description.isNotBlank()
                        )
                }
                else -> {
                    if (recurringTransactions.isEmpty()) {
                        BezelCard(contentPadding = 14.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ActionRowIcon(Icons.Outlined.Schedule)
                                Column {
                                    Text("Belum ada transaksi rutin.", color = Ink, style = MaterialTheme.typography.labelLarge)
                                    Text("Jadwalkan catatan yang berulang setiap bulan.", color = InkMuted,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    } else {
                        Column(
                            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            recurringTransactions.forEach { item ->
                                Surface(color = CardCore, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Hairline)) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val icon = LocalCategoryIcons.current[item.type to item.category] ?: defaultSymbol(item.category)
                                        SymbolArt(icon, Modifier.size(38.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            val income = item.type == "income"
                                            Text(item.description, fontWeight = FontWeight.SemiBold, color = Ink)
                                            Text((if (income) "+" else "−") + FormatUtils.formatRupiah(item.amount),
                                                color = if (income) ForestGreen else BurntOrange)
                                            Text("Tanggal ${item.dayOfMonth} setiap bulan", color = InkMuted,
                                                style = MaterialTheme.typography.bodySmall)
                                            Text(item.category, color = InkMuted, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Switch(
                                                checked = item.isActive,
                                                onCheckedChange = { removeSchedule = false; selectedSchedule = item },
                                                colors = SwitchDefaults.colors(checkedThumbColor = Cream, checkedTrackColor = Ink,
                                                    uncheckedThumbColor = CreamRaised, uncheckedTrackColor = HairlineStrong),
                                                modifier = Modifier.testTag("recurring_toggle_active_${item.id}")
                                            )
                                            DangerIcon("Hapus " + item.description,
                                                Modifier.testTag("delete_recurring_" + item.id)) {
                                                removeSchedule = true
                                                selectedSchedule = item
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                EditorialButton("Tambah jadwal", { adding = true }, Modifier.fillMaxWidth(),
                    testTag = "add_recurring_trigger_button", leadingIcon = Icons.Default.Add)
                }
            }
        }
    }
}

@Composable
private fun BerandaCategoryPicker(
    title: String,
    type: String,
    options: List<Pair<String, String>>,
    selectedKeys: Set<String>,
    onSelect: (String, Boolean) -> Unit,
    onBack: () -> Unit,
    onDone: (() -> Unit)? = null
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CategoryPickerTitle(title, "Kembali", onBack)
        CategoryPickerGrid(options, selectedKeys, type, onSelect = onSelect)
        if (onDone != null) EditorialButton("Selesai", onDone, Modifier.fillMaxWidth())
    }
}

@Composable
private fun RecurringDays(selected: Int, onSelect: (Int) -> Unit) {
    BezelCard(Modifier.testTag("recurring_day_grid"), contentPadding = 10.dp) {
        Text("Tanggal setiap bulan", style = MaterialTheme.typography.labelLarge, color = Ink)
        Spacer(Modifier.height(6.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = (maxWidth.value / 46).toInt().coerceIn(4, 7)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..31).chunked(columns).forEach { days ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        days.forEach { day ->
                            val active = day == selected
                            Surface(
                                onClick = { onSelect(day) },
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                                    .testTag("recurring_day_$day").semantics { this.selected = active },
                                color = if (active) Mango else InputFill, shape = RoundedCornerShape(12.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(day.toString(), color = if (active) Cocoa else Ink,
                                        style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                        repeat(columns - days.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BerandaPanel(
    title: String,
    onInfo: (() -> Unit)? = null,
    close: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.headlineSmall,
                    color = Ink, modifier = Modifier.weight(1f))
                if (onInfo != null) IconButton(onClick = onInfo) {
                    Icon(Icons.Default.Info, "Info transaksi rutin", tint = InkMuted)
                }
            if (close != null) IconButton(onClick = close) {
                Icon(Icons.Default.Close, "Tutup", tint = Ink)
            }
            }
            content()
        }
}

@Composable
private fun BerandaAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true
) {
    EditorialButton(label, onClick, modifier, enabled = enabled,
        style = if (primary) EditorialButtonStyle.Filled else EditorialButtonStyle.Ghost)
}

@Composable
private fun BerandaField(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = InkMuted, style = MaterialTheme.typography.bodySmall)
        content()
    }
}

@Composable
private fun BerandaChoice(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, expanded: Boolean = false, symbol: Int? = null) {
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(),
        color = if (expanded) CreamRaised else InputFill,
        shape = RoundedCornerShape(15.dp), border = if (expanded) BorderStroke(1.dp, BurntOrange) else null) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (symbol != null) SymbolArt(symbol, Modifier.padding(end=5.dp).size(24.dp), false)
            Text(label, color = Ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = InkMuted)
        }
    }
}
