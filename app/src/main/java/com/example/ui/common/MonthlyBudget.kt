package com.example.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.Category
import com.example.data.FinancialRecordRepository
import com.example.ui.components.*
import com.example.ui.onboarding.OnboardingAnchor
import com.example.ui.onboarding.OnboardingSpotlight
import com.example.ui.onboarding.OnboardingStep
import com.example.ui.onboarding.blockForOnboarding
import com.example.ui.theme.*

internal data class BudgetOnboardingPreview(
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onSkip: () -> Unit
)

@Composable
internal fun MonthlyBudgetDialog(
    currentBudgetLimit: Long,
    categoryBudgets: Map<String, Long>,
    expenseCategories: List<Category>,
    onConfirm: (Long, Map<String, Long>) -> Unit,
    onDismiss: () -> Unit,
    preview: BudgetOnboardingPreview? = null,
    monthLabel: String? = null
) {
    val choosingCategory = rememberSaveable { mutableStateOf(false) }
    val dismiss = preview?.onSkip ?: onDismiss
    EditorialDialog(
        onDismissRequest = dismiss,
        dismissible = preview == null && !choosingCategory.value,
        scrimOpacity = if (preview == null) .36f else .24f,
        onSheetBack = {
            if (choosingCategory.value) choosingCategory.value = false else dismiss()
        }
    ) {
        MonthlyBudgetDialogContent(
            currentBudgetLimit, categoryBudgets, expenseCategories, onConfirm, onDismiss, preview,
            monthLabel = monthLabel, categoryPicker = choosingCategory
        )
    }
}

// Shared by the live sheet and the onboarding spotlight. The state lives above both pages.
@Composable
internal fun MonthlyBudgetDialogContent(
    currentBudgetLimit: Long,
    categoryBudgets: Map<String, Long>,
    expenseCategories: List<Category>,
    onConfirm: (Long, Map<String, Long>) -> Unit,
    onDismiss: () -> Unit,
    preview: BudgetOnboardingPreview?,
    modifier: Modifier = Modifier,
    monthLabel: String? = null,
    categoryPicker: MutableState<Boolean> = rememberSaveable { mutableStateOf(false) }
) {
    val enabled = preview == null
    val pickerAnchor = remember(preview != null) { if (preview != null) OnboardingAnchor() else null }
    val formScroll = rememberScrollState()
    var monthly by rememberSaveable { mutableStateOf(currentBudgetLimit.takeIf { it > 0 }?.toString().orEmpty()) }
    var monthlyError by rememberSaveable { mutableStateOf(false) }
    val amounts = remember {
        mutableStateMapOf<String, String>().apply {
            categoryBudgets.filterValues { it > 0 }.forEach { (id, amount) -> put(id, amount.toString()) }
        }
    }
    val chosen = remember {
        mutableStateListOf<String>().apply { addAll(categoryBudgets.filterValues { it > 0 }.keys) }
    }
    val invalidAmounts = remember { mutableStateMapOf<String, Boolean>() }
    val categoriesById = remember(expenseCategories) { expenseCategories.associateBy { it.id } }
    val selectedCategories = chosen.mapNotNull(categoriesById::get)

    Box(modifier.fillMaxWidth()) {
        if (categoryPicker.value && enabled) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CategoryPickerTitle("Pilih kategori anggaran", "Kembali ke anggaran") {
                    categoryPicker.value = false
                }
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CategoryPickerGrid(expenseCategories.map { it.id to it.name }, chosen.toSet(), "expense") { id, select ->
                        if (select) chosen.add(id) else chosen.remove(id)
                    }
                }
                EditorialButton("Selesai", { categoryPicker.value = false }, Modifier.fillMaxWidth())
            }
        } else {
            val monthlyLimit = if (monthly.isEmpty()) 0L else monthly.toLongOrNull()
                ?.takeIf { it in 1..FinancialRecordRepository.MAX_AMOUNT }
            Column(
                Modifier.fillMaxWidth().blockForOnboarding(!enabled)
                    .padding(horizontal = 18.dp).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Anggaran bulanan", Modifier.weight(1f), color = Ink,
                        style = MaterialTheme.typography.headlineSmall)
                    IconButton(
                        enabled = enabled, onClick = onDismiss,
                        modifier = Modifier.testTag("cancel_budget_button"),
                        colors = IconButtonDefaults.iconButtonColors(containerColor = CreamRaised, contentColor = Ink)
                    ) { Icon(Icons.Outlined.Close, "Tutup anggaran", Modifier.size(22.dp)) }
                }
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(formScroll),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MonthlyLimitCard(
                        monthLabel, monthly, monthlyError || monthlyLimit == null, enabled,
                        onAmount = { monthly = it; monthlyError = false },
                        onInvalid = { monthlyError = true }
                    )
                    BezelCard(contentPadding = 14.dp) {
                        Text("Batas per kategori", color = Ink, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (selectedCategories.isEmpty()) "Atur batas khusus untuk kategori pengeluaran."
                            else "Isi jumlah untuk kategori yang ingin dibatasi.",
                            Modifier.padding(top = 3.dp, bottom = 10.dp), color = InkMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                        selectedCategories.forEach { category ->
                            key(category.id) {
                                val id = category.id
                                CategoryLimitInput(
                                    category, amounts[id].orEmpty(), invalidAmounts[id] == true, enabled,
                                    onAmount = { amounts[id] = it; invalidAmounts.remove(id) },
                                    onInvalid = { invalidAmounts[id] = true },
                                    onRemove = { chosen.remove(id); amounts.remove(id); invalidAmounts.remove(id) }
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                        EditorialButton(
                            "Pilih kategori", { categoryPicker.value = true },
                            modifier = Modifier.fillMaxWidth().then(pickerAnchor?.modifier() ?: Modifier),
                            style = EditorialButtonStyle.Ghost, leadingIcon = Icons.Outlined.Add,
                            enabled = enabled, testTag = "budget_category_picker"
                        )
                    }
                }
                EditorialButton(
                    "Simpan anggaran",
                    onClick = {
                        if (monthlyLimit != null) {
                            val limits = selectedCategories.mapNotNull { category ->
                                amounts[category.id]?.toLongOrNull()?.takeIf { it > 0 }?.let { category.id to it }
                            }.toMap()
                            onConfirm(monthlyLimit, limits)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(), testTag = "save_budget_button",
                    enabled = enabled && !monthlyError && monthlyLimit != null &&
                        selectedCategories.none { invalidAmounts[it.id] == true }
                )
            }
        }
        if (preview != null) {
            OnboardingSpotlight(
                OnboardingStep.CATEGORY_BUDGET, pickerAnchor,
                onPrevious = preview.onPrevious, onNext = preview.onNext, onSkip = preview.onSkip
            )
            LaunchedEffect(pickerAnchor) { pickerAnchor?.reveal() }
        }
    }
}

private val monthlyPresets = listOf(
    "1000000" to "1 juta", "2000000" to "2 juta", "5000000" to "5 juta", "10000000" to "10 juta"
)

@Composable
private fun MonthlyLimitCard(
    monthLabel: String?,
    amount: String,
    invalid: Boolean,
    enabled: Boolean,
    onAmount: (String) -> Unit,
    onInvalid: () -> Unit
) {
    BezelCard(contentPadding = 14.dp) {
        if (monthLabel != null) {
            Row(
                Modifier.clip(RoundedCornerShape(12.dp)).background(InputFill)
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.CalendarToday, null, Modifier.size(15.dp), tint = InkMuted)
                Text(monthLabel, color = Ink, style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(10.dp))
        }
        Text("Batas bulanan", color = Ink, style = MaterialTheme.typography.titleMedium)
        EditorialNumberField(
            amount, onAmount, "0", "budget_limit_input",
            modifier = Modifier.padding(top = 6.dp).semantics { contentDescription = "Batas bulanan" },
            enabled = enabled, prefix = "Rp", amountStyle = MaterialTheme.typography.headlineSmall,
            onInvalid = onInvalid
        )
        Text(
            if (invalid) "Masukkan jumlah rupiah lebih dari nol." else "Berlaku setiap bulan. Boleh dikosongkan.",
            Modifier.padding(top = 6.dp, bottom = 10.dp), color = if (invalid) MaterialTheme.colorScheme.error else InkMuted,
            style = MaterialTheme.typography.bodySmall
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth.value / LocalDensity.current.fontScale < 260f) 2 else 4
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                monthlyPresets.chunked(columns).forEach { presets ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        presets.forEach { (preset, label) ->
                            val active = amount.toLongOrNull() == preset.toLong()
                            val shape = RoundedCornerShape(12.dp)
                            Surface(
                                Modifier.weight(1f).clip(shape)
                                    .selectable(active, enabled = enabled, role = Role.RadioButton) { onAmount(preset) }
                                    .testTag("budget_preset_$preset"),
                                color = if (active) Mango else InputFill,
                                border = if (active) BorderStroke(1.dp, BurntOrange) else null,
                                shape = shape
                            ) {
                                Box(Modifier.heightIn(min = 48.dp).padding(4.dp), contentAlignment = Alignment.Center) {
                                    Text(label, color = if (active) Cocoa else Ink, textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryLimitInput(
    category: Category,
    amount: String,
    invalid: Boolean,
    enabled: Boolean,
    onAmount: (String) -> Unit,
    onInvalid: () -> Unit,
    onRemove: () -> Unit
) {
    val label = "Batas ${category.name}"
    val icon = LocalCategoryIcons.current["expense" to category.name] ?: defaultSymbol(category.name)
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SymbolArt(icon)
            Text(category.name, Modifier.weight(1f), color = Ink, style = MaterialTheme.typography.labelLarge)
            IconButton(
                onClick = onRemove, enabled = enabled,
                modifier = Modifier.testTag("delete_category_budget_button_" + category.id.lowercase()),
                colors = IconButtonDefaults.iconButtonColors(containerColor = DangerFill, contentColor = DangerInk)
            ) {
                Icon(Icons.Outlined.DeleteOutline, "Hapus batas " + category.name, Modifier.size(18.dp))
            }
        }
        EditorialNumberField(
            amount, onAmount, "0", "category_budget_input_${category.id.lowercase()}",
            modifier = Modifier.semantics { contentDescription = label },
            enabled = enabled, prefix = "Rp", onInvalid = onInvalid
        )
        if (invalid) Text("Masukkan jumlah rupiah bulat.", Modifier.padding(top = 4.dp),
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}
