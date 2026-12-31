package com.example.ui.transaction

import androidx.compose.animation.animateContentSize

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.ui.components.DashedDivider
import com.example.ui.components.EditorialButton
import com.example.ui.components.EditorialButtonStyle
import com.example.ui.components.EditorialPill
import com.example.ui.components.HairlineDivider
import com.example.ui.config.FormatUtils
import com.example.ui.theme.BurntOrange
import com.example.ui.theme.CardCore
import com.example.ui.theme.CornerRadius
import com.example.ui.theme.Cream
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.Hairline
import com.example.ui.theme.Ink
import com.example.ui.theme.InkMuted
import com.example.ui.theme.SerifFamily
import com.example.ui.theme.Spacing
import com.example.ui.util.CategoryIconMapper

import com.example.ui.components.*
import com.example.ui.theme.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.outlined.*

@Composable
fun CategorySelectionChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (_, cleanLabel) = CategoryIconMapper.extractEmojiAndLabel(label)
    val shape = RoundedCornerShape(CornerRadius.pill)

    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) Ink else Color.Transparent)
            .then(
                if (selected) Modifier
                else Modifier.border(1.dp, Hairline, shape)
            )
            .clickable { onClick() }
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Icon(
            imageVector = CategoryIconMapper.getIcon(label),
            contentDescription = null,
            modifier = Modifier.size(13.dp),
            tint = if (selected) Cream else InkMuted
        )
        Text(
            text = cleanLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Cream else InkMuted
        )
    }
}

/** Galat isian: kecil dan merah, tepat di bawah baris yang bermasalah. */
@Composable
private fun FieldError(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = ErrorRed,
        modifier = Modifier.padding(top = Spacing.xs)
    )
}

/** Lebar kolom label di dalam kartu struk, sama untuk semua baris. */
private val StrukLabelWidth = 104.dp

@Composable
private fun StrukLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = InkMuted,
        modifier = Modifier.width(StrukLabelWidth)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionFormCard(
    description: String,
    amount: String,
    type: String,
    category: String,
    date: Long,
    notes: String,
    descriptionError: String?,
    amountError: String?,
    dateError: String?,
    isEditing: Boolean,
    categories: List<String>,
    onManageCategoriesClick: () -> Unit,
    onDescriptionChanged: (String) -> Unit,
    onAmountChanged: (String) -> Unit,
    onTypeChanged: (String) -> Unit,
    onCategoryChanged: (String) -> Unit,
    onDateClick: () -> Unit,
    onNotesChanged: (String) -> Unit,
    onSave: () -> Unit,
    onChat: (() -> Unit)? = null,
    onReset: () -> Unit
) {
    val income = type == "income"
    var expanded by rememberSaveable { mutableStateOf(false) }
    var notesOpen by rememberSaveable { mutableStateOf(notes.isNotBlank()) }
    var badAmount by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (expanded) {
            PickCategory(categories,category,type,{onCategoryChanged(it);expanded=false},
                {expanded=false;onManageCategoriesClick()},{expanded=false})
        } else {
        Segments(listOf("Pengeluaran", "Pemasukan"), if (income) 1 else 0) {
            onTypeChanged(if (it == 0) "expense" else "income")
        }
        LabeledField("Jumlah (Rp)") {
            EditorialNumberField(amount, { badAmount = false; onAmountChanged(it) },
                "0", "form_amount_input", onInvalid = { badAmount = true })
        }
        if (badAmount || amountError != null) Text(if (badAmount) "Ketik angka lengkap, misalnya 15000." else amountError.orEmpty(),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        LabeledField("Nama transaksi") {
            EditorialTextField(description, onDescriptionChanged, if (income) "Contoh, gaji" else "Contoh, makan siang", "form_description_input")
        }
        descriptionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                LabeledField("Kategori") {
                    TapField(category.ifBlank { "Pilih kategori" }, { expanded = !expanded }, "form_category_selection_grid", symbol = LocalCategoryIcons.current[type to category] ?: defaultSymbol(category))
                }
            }
            Column(Modifier.weight(1f)) {
                LabeledField("Tanggal") {
                    TapField(FormatUtils.formatDate(date), onDateClick, "form_date_picker_button")
                }
            }
        }

        dateError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Surface(onClick = { notesOpen = !notesOpen }, shape = RoundedCornerShape(14.dp),
            color = InputFill, contentColor = Ink, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.Description, null, Modifier.size(20.dp))
                Text("Catatan", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Icon(if (notesOpen) Icons.Outlined.Remove else Icons.Outlined.Add,
                    if (notesOpen) "Tutup catatan" else "Tambah catatan")
            }
        }
        if (notesOpen) EditorialTextField(notes, onNotesChanged, "Catatan", "form_notes_input")
        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            EditorialButton(if (isEditing) "Simpan perubahan" else "Catat", onSave, Modifier.weight(1f).fillMaxHeight(),
                enabled = !badAmount, testTag = "form_submit_button")
            if (!isEditing && onChat != null) EditorialButton("Catat lewat Chat",onChat,
                Modifier.weight(1f).fillMaxHeight(),style=EditorialButtonStyle.Ghost,leadingIcon=Icons.Outlined.ChatBubbleOutline)
        }
        if (description.isNotBlank() || notes.isNotBlank() || amount.isNotBlank() || isEditing)
            EditorialButton("Buang draf",onReset,Modifier.fillMaxWidth(),style=EditorialButtonStyle.Ghost,
                testTag="form_reset_button",leadingIcon=Icons.Outlined.DeleteOutline)
        }
    }
}
