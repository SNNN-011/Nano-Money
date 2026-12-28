package com.example.ui.common

import androidx.compose.runtime.produceState

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import com.example.ui.onboarding.OnboardingAnchor
import com.example.ui.onboarding.OnboardingSpotlight
import com.example.ui.onboarding.OnboardingStep
import com.example.ui.onboarding.blockForOnboarding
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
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
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CornerRadius.lg),
            colors = CardDefaults.cardColors(containerColor = CreamRaised),
            border = BorderStroke(1.dp, Hairline)
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(Spacing.card),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = BurntOrange)
                    Text("Hapus transaksi?", style = MaterialTheme.typography.headlineSmall, color = Ink)
                }
                HairlineDivider()
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(record.description.ifBlank { "Transaksi" }, style = MaterialTheme.typography.titleMedium, color = Ink)
                    Text(FormatUtils.formatRupiah(record.amount), style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                }
                Text(
                    "Kamu bisa memulihkannya lewat Pengaturan → Sampah.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )
                val shape = RoundedCornerShape(CornerRadius.sm)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("cancel_delete_button"),
                        shape = shape,
                        border = BorderStroke(1.dp, HairlineStrong),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)
                    ) { Text("Batal") }
                    Button(
                        onClick = onConfirm,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("confirm_delete_button"),
                        shape = shape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) { Text("Hapus") }
                }
            }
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
    onAddCategory: suspend (String, String) -> Boolean,
    onDeleteCategory: suspend (String) -> Boolean,
    onRenameCategory: suspend (String, String, String) -> Boolean,
    onChooseType: ((String) -> Unit)? = null,
    categoryRecordCounts: Map<String, Int> = emptyMap()
) {
    var newWords by remember { mutableStateOf("") }
    var editWords by remember { mutableStateOf("") }
    var newCategoryName by remember { mutableStateOf("") }
    var categoryNameError by remember { mutableStateOf<String?>(null) }

    // H7: hapus kategori butuh konfirmasi; kategori yang menunggu konfirmasi disimpan di sini.
    var pendingDeleteCategory by remember { mutableStateOf<String?>(null) }

    // Rename inline: ID kategori tidak berubah, hanya nama + updatedAt, sehingga
    // anggaran dan transaksi lama tetap tertaut dan ikut ikut nama baru.
    var renamingCategory by remember { mutableStateOf<String?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }
    val renameScope = rememberCoroutineScope()

    fun startRename(category: String) {
        renamingCategory = category
        renameInput = category
        editWords = keywordsFor(category)
        renameError = null
        categoryNameError = null
    }

    fun cancelRename() {
        renamingCategory = null
        renameInput = ""
        renameError = null
    }

    fun confirmRename(category: String) {
        val trimmed = renameInput.trim()
        when {
            trimmed.isEmpty() -> renameError = "Nama tidak boleh kosong"
            currentCategories.any { it != category && it.equals(trimmed, ignoreCase = true) } ->
                renameError = "Kategori sudah ada"
            else -> renameScope.launch {
                renameError = if (onRenameCategory(category, trimmed, editWords)) {
                    cancelRename()
                    null
                } else {
                    "Gagal mengubah nama kategori"
                }
            }
        }
    }

    if (pendingDeleteCategory == null) EditorialDialog(onDismissRequest = onDismissRequest) {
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
                if (onChooseType != null) com.example.ui.components.Segments(
                    listOf("Pengeluaran", "Pemasukan"), if (formType == "income") 1 else 0
                ) {
                    cancelRename()
                    newCategoryName = ""
                    newWords = ""
                    onChooseType(if (it == 0) "expense" else "income")
                }
                Text(
                    text = "Kelola kategori",
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.Medium,
                    color = Ink
                )
                Text(
                    text = "Daftar kategori ${if (formType == "income") "pendapatan" else "pengeluaran"}. Tambah, ubah nama, atau hapus.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )

                // Tambah kategori: isian dan tombol sebaris, sama tinggi. Dulu
                // isiannya kotak Material gelap dengan tombol ikon 52 dp di
                // sebelahnya, jadi kelihatan seperti dua benda beda keluarga.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    EditorialTextField(
                        value = newCategoryName,
                        onValueChange = {
                            if (it.length <= 20) {
                                newCategoryName = it
                                categoryNameError = null
                            }
                        },
                        placeholder = "Nama kategori baru",
                        testTag = "new_category_input",
                        modifier = Modifier.weight(1f)
                    )
                    EditorialButton(
                        text = "Tambah",
                        onClick = {
                            val trimmed = newCategoryName.trim()
                            when {
                                trimmed.isEmpty() -> categoryNameError = "Nama tidak boleh kosong"
                                // M13: cek duplikat case-insensitive SEBELUM submit.
                                currentCategories.any { it.equals(trimmed, ignoreCase = true) } ->
                                    categoryNameError = "Kategori sudah ada"
                                else -> renameScope.launch {
                                    val added = onAddCategory(trimmed, newWords)
                                    if (added) {
                                        newCategoryName = ""
                                        newWords = ""
                                        categoryNameError = null
                                    } else {
                                        categoryNameError = "Gagal menambah kategori (mungkin sudah ada)"
                                    }
                                }
                            }
                        },
                        trailingArrow = false,
                        testTag = "add_category_confirm_button"
                    )
                }
                EditorialTextField(
                    value = newWords,
                    onValueChange = { if (it.length <= 240) newWords = it },
                    placeholder = "Kata yang sering dipakai (opsional)",
                    testTag = "new_category_keywords",
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Pisahkan dengan koma, misalnya whiskas, pasir kucing. Catbit mengingat koreksimu di HP ini.",
                    style = MaterialTheme.typography.bodySmall, color = InkMuted)
                if (categoryNameError != null) {
                    Text(
                        text = categoryNameError ?: "",
                        color = BurntOrange,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                HairlineDivider()

                Eyebrow(text = "Daftar kategori")

                // Satu baris per kategori, dipisah garis rambut. Kartu per
                // kategori cuma menambah bingkai di dalam bingkai dialog.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    currentCategories.forEachIndexed { index, cat ->
                        val isRenaming = renamingCategory == cat

                        if (isRenaming) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Spacing.sm),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                                ) {
                                    EditorialTextField(
                                        value = renameInput,
                                        onValueChange = {
                                            if (it.length <= 30) {
                                                renameInput = it
                                                renameError = null
                                            }
                                        },
                                        placeholder = "Nama baru",
                                        testTag = "rename_category_input",
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { cancelRename() },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("cancel_rename_category_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Batal ubah nama",
                                            tint = InkMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { confirmRename(cat) },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("confirm_rename_category_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Simpan nama kategori",
                                            tint = Ink,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                EditorialTextField(
                                    value = editWords,
                                    onValueChange = { if (it.length <= 240) editWords = it },
                                    placeholder = "Kata yang sering dipakai",
                                    testTag = "edit_category_keywords",
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = "Anggaran & transaksi lama tetap tertaut",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
                                )
                                if (renameError != null) {
                                    Text(
                                        text = renameError ?: "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BurntOrange
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Spacing.xs),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = cat,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = Ink,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { startRename(cat) },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("rename_category_button_${cat.lowercase(Locale.ROOT)}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit kategori $cat dan kata kunci",
                                        tint = InkMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (currentCategories.size <= 1) {
                                            categoryNameError = "Tidak bisa menghapus kategori terakhir"
                                        } else {
                                            // H7: selalu lewat dialog konfirmasi,
                                            // jangan langsung eksekusi.
                                            pendingDeleteCategory = cat
                                        }
                                    },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("delete_category_button_${cat.lowercase(Locale.ROOT)}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Hapus kategori $cat",
                                        tint = BurntOrange,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        if (index != currentCategories.lastIndex) HairlineDivider()
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    EditorialButton(
                        text = "Selesai",
                        onClick = onDismissRequest,
                        trailingArrow = false,
                        testTag = "close_category_dialog_button"
                    )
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
                                    categoryNameError = if (deleted) null else "Gagal menghapus kategori"
                                }
                            },
                            modifier = Modifier.weight(1f),
                            accent = BurntOrange,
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
 * M12: parse nominal anggaran. Hanya digit yang diterima (titik dianggap
 * pemisah ribuan dari formatter), wajib 1..MAX_AMOUNT. Kosong, NaN, negatif,
 * maupun nilai tak terbatas semuanya menghasilkan null.
 */
private fun parseBudgetInput(raw: String): Long? {
    val clean = raw.replace(".", "").trim()
    if (raw.isBlank()) return 0L
    if (clean.isEmpty() || !clean.all { it.isDigit() }) return null
    val parsed = clean.toLongOrNull() ?: return null
    return if (parsed in 1..com.example.data.FinancialRecordRepository.MAX_AMOUNT) parsed else null
}

internal data class BudgetOnboardingPreview(
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onSkip: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MonthlyBudgetDialog(
    currentBudgetLimit: Long,
    categoryBudgets: Map<String, Long>,
    expenseCategories: List<com.example.data.Category>,
    onConfirm: (Long, Map<String, Long>) -> Unit,
    onDismiss: () -> Unit,
    preview: BudgetOnboardingPreview? = null,
    monthLabel: String? = null
) {
    if (preview == null) {
        EditorialDialog(onDismissRequest = onDismiss) {
            MonthlyBudgetDialogContent(
                currentBudgetLimit = currentBudgetLimit,
                categoryBudgets = categoryBudgets,
                expenseCategories = expenseCategories,
                onConfirm = onConfirm,
                onDismiss = onDismiss,
                monthLabel = monthLabel,
                preview = null
            )
        }
    } else {
        // Back sistem = Lewati; sentuhan di luar dialog tidak menutup preview.
        EditorialDialog(onDismissRequest = preview.onSkip, dismissible = false) {
            MaterialTheme(typography = EditorialTypography) {
                MonthlyBudgetDialogContent(
                    currentBudgetLimit = currentBudgetLimit,
                    categoryBudgets = categoryBudgets,
                    expenseCategories = expenseCategories,
                    onConfirm = onConfirm,
                    onDismiss = onDismiss,
                    monthLabel = monthLabel,
                    preview = preview
                )
            }
        }
    }
}

/**
 * Isi dialog anggaran tanpa jendela platform.
 *
 * Dipisah dari [MonthlyBudgetDialog] supaya tes JVM bisa menguji isi ini tanpa
 * jendela `Dialog` milik platform. Di Robolectric, jendela dialog berukuran
 * wrap-content yang berisi `OutlinedTextField`/`BasicTextField` terus
 * meng-invalidate layout sehingga Compose tidak pernah idle; penyebabnya ada
 * pada jendela platform, bukan pada isi dialog ini. Komposisi isi di dalam
 * jendela tetap memakai jalur yang sama seperti sebelumnya.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MonthlyBudgetDialogContent(
    currentBudgetLimit: Long,
    categoryBudgets: Map<String, Long>,
    expenseCategories: List<com.example.data.Category>,
    onConfirm: (Long, Map<String, Long>) -> Unit,
    onDismiss: () -> Unit,
    preview: BudgetOnboardingPreview?,
    modifier: Modifier = Modifier,
    monthLabel: String? = null
) {
    val previewOnly = preview != null
    val pickerAnchor = remember(previewOnly) { if (previewOnly) OnboardingAnchor() else null }
    // Kunci state = categoryId (stabil saat kategori di-rename); label = nama terbaru.
    val categoryNameById = remember(expenseCategories) {
        expenseCategories.associate { it.id to it.name }
    }

    var budgetInput by remember {
        val initial = if (currentBudgetLimit > 0L) {
            FormatUtils.formatInputNumber(currentBudgetLimit.toString())
        } else ""
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    var budgetError by remember { mutableStateOf<String?>(null) }

    // Map input states for category budgets in a mutable map
    val localCategoryBudgets = remember {
        mutableStateMapOf<String, String>().apply {
            expenseCategories.forEach { category ->
                val value = categoryBudgets[category.id]
                put(category.id, if (value != null && value > 0L) value.toString() else "")
            }
        }
    }

    val selectedEnabledCategories = remember {
        mutableStateListOf<String>().apply {
            expenseCategories.forEach { category ->
                val value = categoryBudgets[category.id]
                if (value != null && value > 0L) {
                    add(category.id)
                }
            }
        }
    }

    var showCategoryPickerPopup by remember { mutableStateOf(false) }
    var showMonthlyBudgetInfo by remember { mutableStateOf(false) }
    var showCategoryBudgetInfo by remember { mutableStateOf(false) }

    val form: @Composable () -> Unit = {
        Card(
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth().blockForOnboarding(previewOnly),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = CreamRaised),
            border = BorderStroke(1.dp, Hairline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Box(modifier = Modifier.background(CreamRaised)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp)
                .background(HairlineStrong, RoundedCornerShape(2.dp)))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Atur anggaran bulanan",
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    enabled = !previewOnly,
                    onClick = { showMonthlyBudgetInfo = !showMonthlyBudgetInfo },
                    modifier = Modifier.size(48.dp).padding(start = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Informasi anggaran bulanan",
                        tint = BurntOrange,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (showMonthlyBudgetInfo) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Cream),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineStrong),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(Spacing.md),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                        ) {
                            Text(
                                text = "Mengenai anggaran bulanan",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = BurntOrange
                            )
                            Text(
                                text = "Batas ini berlaku setiap bulan. Kamu bisa mengubahnya kapan saja.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                if (monthLabel != null) {
                    Text(monthLabel, color = InkMuted, style = MaterialTheme.typography.bodySmall)
                }

                OutlinedTextField(
                    value = budgetInput,
                    enabled = !previewOnly,
                    onValueChange = { field ->
                        // Sama seperti field transaksi: hanya digit, kursor terjaga,
                        // dan batas 12 digit ditangani satu helper.
                        val next = FormatUtils.formatAmountInput(field, previous = budgetInput)
                        budgetInput = next ?: field
                        budgetError = if (next == null) "Masukkan rupiah bulat, misalnya 15000." else null
                    },
                    label = { Text("Batas anggaran", style = MaterialTheme.typography.bodyMedium) },
                    placeholder = { Text("Kosongkan untuk tanpa batas", style = MaterialTheme.typography.bodyMedium) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    ),
                    isError = budgetError != null,
                    modifier = Modifier.fillMaxWidth().testTag("budget_limit_input"),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Ink,
                        unfocusedTextColor = Ink,
                        focusedLabelColor = Ink,
                        unfocusedLabelColor = InkMuted,
                        focusedPlaceholderColor = InkMuted,
                        unfocusedPlaceholderColor = InkMuted,
                        focusedBorderColor = Ink,
                        unfocusedBorderColor = HairlineStrong,
                        focusedContainerColor = Hairline,
                        unfocusedContainerColor = Cream,
                        cursorColor = Ink,
                        errorBorderColor = BurntOrange,
                        errorTextColor = Ink
                    )
                )

                if (budgetError != null) {
                    Text(
                        text = budgetError ?: "",
                        color = BurntOrange,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                    )
                }

                // Preset options for better user experience

                val presets = listOf(
                    1_000_000L to "1 juta",
                    2_000_000L to "2 juta",
                    5_000_000L to "5 juta",
                    10_000_000L to "10 juta"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    presets.forEach { (value, label) ->
                        val isSelected = budgetInput.text.replace(".", "") == value.toString()
                        val containerCol = if (isSelected) Ink else Cream
                        val borderCol = if (isSelected) Ink else Hairline
                        val textCol = if (isSelected) Cream else InkMuted

                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = !previewOnly) {
                                    val formatted = FormatUtils.formatInputNumber(value.toLong().toString())
                                    budgetInput = TextFieldValue(formatted, TextRange(formatted.length))
                                    budgetError = null
                                }
                                .testTag("budget_preset_${value.toLong()}"),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = containerCol),
                            border = BorderStroke(1.dp, borderCol)
                        ) {
                            Box(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = textCol
                                )
                            }
                        }
                    }
                }

                // Section for category budget targeting
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Batas per kategori",
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = SerifFamily,
                        color = Ink,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        enabled = !previewOnly,
                        onClick = { showCategoryBudgetInfo = !showCategoryBudgetInfo },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Informasi anggaran kategori",
                            tint = BurntOrange,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (showCategoryBudgetInfo) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Cream),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineStrong),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(Spacing.md),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                        ) {
                            Text(
                                text = "Mengenai anggaran kategori",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = BurntOrange
                            )
                            Text(
                                text = "Anggaran kategori memberi batas khusus untuk kategori pengeluaran tertentu, misalnya Makanan atau Hiburan.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Cream, RoundedCornerShape(12.dp))
                        .border(1.dp, Hairline, RoundedCornerShape(12.dp))
                        .then(pickerAnchor?.modifier() ?: Modifier)
                        .then(if (previewOnly) Modifier else Modifier.clickable { showCategoryPickerPopup = true })
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Pilih kategori", color = Ink, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f))
                    Text("${selectedEnabledCategories.size} dipilih", color = InkMuted,
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = InkMuted,
                        modifier = Modifier.size(18.dp))
                }

                if (selectedEnabledCategories.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (category in selectedEnabledCategories) {
                            val localState = remember(category) {
                                val raw = localCategoryBudgets[category] ?: ""
                                val initial = if (raw.isNotEmpty()) FormatUtils.formatInputNumber(raw) else ""
                                mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
                            }
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = Cream
                                ),
                                border = BorderStroke(1.dp, Hairline)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = categoryNameById[category] ?: category,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Ink
                                        )
                                    }

                                    OutlinedTextField(
                                        value = localState.value,
                                        isError = localCategoryBudgets[category] == "!",
                                        enabled = !previewOnly,
                                        onValueChange = { field ->
                                            // Hanya digit, kursor terjaga, batas 12 digit.
                                            FormatUtils.formatAmountInput(field, previous = localState.value)?.let { next ->
                                                localState.value = next
                                                localCategoryBudgets[category] =
                                                    FormatUtils.amountDigits(next.text)
                                            } ?: run {
                                                localState.value = field
                                                localCategoryBudgets[category] = "!"
                                            }
                                        },
                                        placeholder = {
                                            Text(
                                                text = "Limit Rp",
                                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                                color = InkMuted
                                            )
                                        },
                                        singleLine = true,
                                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                                        ),
                                        textStyle = MaterialTheme.typography.bodySmall.copy(color = Ink, fontSize = 12.sp),
                                        modifier = Modifier
                                            .width(120.dp)
                                            .height(46.dp)
                                            .testTag("category_budget_input_${category.lowercase()}"),
                                        shape = RoundedCornerShape(8.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = Ink,
                                            unfocusedTextColor = Ink,
                                            focusedBorderColor = Ink,
                                            unfocusedBorderColor = Hairline,
                                            focusedContainerColor = Cream,
                                            unfocusedContainerColor = Cream,
                                            cursorColor = Ink
                                        )
                                    )

                                    IconButton(
                                        enabled = !previewOnly,
                                        onClick = {
                                            selectedEnabledCategories.remove(category)
                                            localCategoryBudgets[category] = ""
                                        },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("delete_category_budget_button_${category.lowercase()}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Hapus batas kategori $category",
                                            tint = BurntOrange.copy(alpha = 0.8f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BerandaAction(
                    "Batal", preview?.onSkip ?: onDismiss,
                    Modifier.weight(0.8f).testTag("cancel_budget_button"),
                    primary = false, enabled = !previewOnly
                )
                val parsedBudget = parseBudgetInput(budgetInput.text)
                BerandaAction(
                    "Simpan anggaran",
                    onClick = {
                        if (parsedBudget != null) {
                            val result = selectedEnabledCategories.mapNotNull { id ->
                                val limit = localCategoryBudgets[id]?.toLongOrNull()?.takeIf { it > 0L }
                                limit?.let { id to it }
                            }.toMap()
                            onConfirm(parsedBudget, result)
                        }
                    },
                    modifier = Modifier.weight(1.2f).testTag("save_budget_button"),
                    enabled = !previewOnly && parsedBudget != null && budgetError == null &&
                        selectedEnabledCategories.none { localCategoryBudgets[it] == "!" }
                )
            }
        }
    }
}
}

    Box(modifier) {
        if (!showCategoryPickerPopup || previewOnly) form()
        if (showCategoryPickerPopup && !previewOnly) {
            androidx.activity.compose.BackHandler { showCategoryPickerPopup = false }
            Column {
                BerandaCategoryPicker(
                    title = "Pilih kategori anggaran",
                    options = expenseCategories.map { it.id to it.name },
                    selectedKeys = selectedEnabledCategories.toSet(),
                    multiple = true,
                    onSelect = { id, checked ->
                        if (checked) {
                            selectedEnabledCategories.add(id)
                        } else {
                            selectedEnabledCategories.remove(id)
                        }
                    },
                    actionLabel = "Selesai",
                    onAction = { showCategoryPickerPopup = false }
                )
            }
        }
        if (preview != null) {
            OnboardingSpotlight(
                step = OnboardingStep.CATEGORY_BUDGET,
                anchor = pickerAnchor,
                onPrevious = preview.onPrevious,
                onNext = preview.onNext,
                onSkip = preview.onSkip
            )
        }
    }
    if (preview != null) {
        LaunchedEffect(pickerAnchor) { pickerAnchor?.reveal() }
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
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = null,
                    tint = BurntOrange,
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
                        accent = BurntOrange,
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
            adding -> adding = false
            else -> onDismissRequest()
        }
    }

    val title = when {
        choosingCategory -> "Pilih kategori"
        adding -> "Tambah jadwal"
        else -> "Transaksi rutin"
    }
    if (showDayPicker) {
        TanggalRutinitasDialog(day, { day = it; showDayPicker = false }, { showDayPicker = false })
        return
    }
    EditorialDialog(onDismissRequest = ::goBack) {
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
                Text(when {
                    live != picked -> "Jadwal sudah berubah. Buka kembali untuk memeriksa."
                    removeSchedule -> "Catatan yang sudah ada tetap tersimpan. Jadwal ini tidak membuat catatan baru."
                    picked.isActive -> "Saat diaktifkan lagi, tanggal yang terlewat bisa membuat catatan susulan."
                    count == null -> "Menghitung catatan susulan…"
                    count == -1 -> "Jumlah belum bisa diperiksa. Coba lagi."
                    else -> "$count transaksi susulan akan dicatat. Tidak ada uang yang ditransfer."
                }, color = InkMuted)
                BerandaAction(if (removeSchedule) "Hapus jadwal" else if (picked.isActive) "Jeda" else "Aktifkan", {
                    selectedSchedule = null
                    if (removeSchedule) onDeleteRecurring(picked) else onToggleRecurringActive(picked)
                }, Modifier.fillMaxWidth(), enabled = live == picked && (count ?: -1) >= 0)
                BerandaAction("Batal", ::goBack, Modifier.fillMaxWidth(), primary = false)
            }
            return@EditorialDialog
        }
        if (choosingCategory) {
            BerandaCategoryPicker(
                title = "Pilih kategori rutinitas",
                options = categories.map { it to it },
                selectedKeys = setOfNotNull(validCategory),
                multiple = false,
                onSelect = { option, _ ->
                    category = option
                    choosingCategory = false
                },
                actionLabel = "Batal",
                onAction = ::goBack
            )
            return@EditorialDialog
        }

        BerandaPanel(title, onInfo = onInfoClick.takeUnless { adding }) {
            when {
                adding -> {
                    Column(
                        Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Catbit mencatatnya tiap bulan. Tidak ada uang yang ditransfer.", color = InkMuted, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BerandaAction("Pengeluaran", { type = "expense" }, Modifier.weight(1f), primary = type == "expense")
                            BerandaAction("Pemasukan", { type = "income" }, Modifier.weight(1f), primary = type == "income")
                        }
                        BerandaField("Deskripsi") {
                            EditorialTextField(description, { if (it.length <= 20) description = it },
                                placeholder = "cth: Sewa kos", testTag = "recurring_desc_input")
                        }
                        BerandaField("Jumlah") {
                            EditorialNumberField(amountInput, { amountInput = it }, placeholder = "Rp 0",
                                testTag = "recurring_amount_input")
                        }
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val categoryField: @Composable (Modifier) -> Unit = { fieldModifier ->
                                Column(fieldModifier) {
                                    BerandaField("Kategori") {
                                        BerandaChoice(validCategory ?: "Pilih kategori", { choosingCategory = true },
                                            Modifier.testTag("recurring_category_input"))
                                    }
                                }
                            }
                            val dayField: @Composable (Modifier) -> Unit = { fieldModifier ->
                                Column(fieldModifier) {
                                    BerandaField("Tanggal") {
                                        BerandaChoice(day.toString(), { showDayPicker = true }, Modifier.testTag("recurring_day_input"))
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BerandaAction("Batal", ::goBack, Modifier.weight(0.8f), primary = false)
                        BerandaAction(
                            "Simpan rutinitas",
                            {
                                if (amount != null && validCategory != null && description.isNotBlank()) {
                                    onAddRecurring(description.trim(), amount, type, validCategory, day, notes.trim())
                                    description = ""
                                    amountInput = ""
                                    notes = ""
                                    day = java.time.LocalDate.now().dayOfMonth
                                    adding = false
                                }
                            },
                            Modifier.weight(1.2f).testTag("recurring_save_submit"),
                            enabled = amount != null && validCategory != null && description.isNotBlank()
                        )
                    }
                }
                else -> {
                    if (recurringTransactions.isEmpty()) {
                        Text("Belum ada transaksi rutin.", color = InkMuted, style = MaterialTheme.typography.bodyMedium)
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
                                            IconButton(onClick = { removeSchedule = true; selectedSchedule = item },
                                                modifier = Modifier.testTag("delete_recurring_${item.id}")) {
                                                Icon(Icons.Default.DeleteOutline, "Hapus ${item.description}", tint = BurntOrange)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BerandaAction("Tutup", onDismissRequest, Modifier.weight(0.8f), primary = false)
                        BerandaAction("Tambah jadwal", { adding = true },
                            Modifier.weight(1.2f).testTag("add_recurring_trigger_button"))
                    }
                }
            }
        }
    }
}

@Composable
internal fun BerandaCategoryPicker(
    title: String,
    options: List<Pair<String, String>>,
    selectedKeys: Set<String>,
    multiple: Boolean,
    onSelect: (String, Boolean) -> Unit,
    actionLabel: String,
    onAction: () -> Unit
) {
    BerandaPanel(title) {
        if (options.isEmpty()) {
            Text("Belum ada kategori.", color = InkMuted)
        } else {
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                options.forEach { (key, label) ->
                    val selected = key in selectedKeys
                    val selection = if (multiple) {
                        Modifier.toggleable(selected, role = Role.Checkbox) { onSelect(key, it) }
                    } else {
                        Modifier.selectable(selected, role = Role.RadioButton, onClick = { onSelect(key, true) })
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (selected) Cream else Color.Transparent)
                            .then(selection).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, color = Ink, style = NanoTabTypography.bodyMedium, modifier = Modifier.weight(1f))
                        Checkbox(
                            checked = selected,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(
                                checkedColor = Ink, uncheckedColor = InkMuted, checkmarkColor = Cream
                            )
                        )
                    }
                }
            }
        }
        BerandaAction(actionLabel, onAction, Modifier.fillMaxWidth())
    }
}

@Composable
private fun BerandaPanel(
    title: String,
    onInfo: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth(),
        color = CreamRaised,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Hairline)
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp)
                .background(HairlineStrong, RoundedCornerShape(2.dp)))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontFamily = SerifFamily,
                    color = Ink, modifier = Modifier.weight(1f))
                if (onInfo != null) IconButton(onClick = onInfo) {
                    Icon(Icons.Default.Info, "Info transaksi rutin", tint = InkMuted)
                }
            }
            content()
        }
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
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (primary) Ink else Cream,
            contentColor = if (primary) Cream else Ink,
            disabledContainerColor = Hairline,
            disabledContentColor = InkMuted
        )
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun BerandaField(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = InkMuted, style = MaterialTheme.typography.bodySmall)
        content()
    }
}

@Composable
private fun BerandaChoice(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), color = Cream,
        shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Hairline)) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = InkMuted)
        }
    }
}
