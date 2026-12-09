package com.example.ui.transaction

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

/**
 * Formulir transaksi memakai kartu struk terpadu (desain terpilih): satu
 * kartu berisi pemilih jenis, baris Kategori, Deskripsi, Tanggal, dan
 * Catatan opsional dengan label redup di kolom kiri. Nominal diletakkan
 * terakhir sebagai total di kaki kartu setelah garis putus-putus, dan
 * tetap bisa diubah langsung di tempat itu.
 */

/** Pil kategori: yang terpilih terisi tinta, sisanya hanya berbingkai rambut. */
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
    onSave: () -> Boolean,
    onReset: () -> Unit
) {
    val incomeSelected = type == "income"
    val amountColor = if (incomeSelected) ForestGreen else BurntOrange
    var categoryExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Card(
            shape = RoundedCornerShape(CornerRadius.lg),
            colors = CardDefaults.cardColors(containerColor = CardCore),
            border = BorderStroke(1.dp, Hairline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing.card)
            ) {
                Text(
                    text = if (isEditing) "Ubah catatan" else "Catatan baru",
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink
                )
                Spacer(modifier = Modifier.height(Spacing.md))

                // ── Jenis transaksi: dua pil terbagi rata di dalam kartu ──
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    EditorialPill(
                        text = "Pengeluaran",
                        selected = !incomeSelected,
                        onClick = { onTypeChanged("expense") },
                        modifier = Modifier.weight(1f),
                        textStyle = MaterialTheme.typography.labelLarge,
                        contentPadding = Spacing.sm,
                        testTag = "form_type_expense_radio"
                    )
                    EditorialPill(
                        text = "Pemasukan",
                        selected = incomeSelected,
                        onClick = { onTypeChanged("income") },
                        modifier = Modifier.weight(1f),
                        textStyle = MaterialTheme.typography.labelLarge,
                        contentPadding = Spacing.sm,
                        testTag = "form_type_income_radio"
                    )
                }
                Spacer(modifier = Modifier.height(Spacing.sm))

                // ── Kategori: nilai terpilih, Kelola merah, ketuk untuk ganti ──
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(onClickLabel = "Klik untuk pilih kategori") { categoryExpanded = !categoryExpanded },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StrukLabel("Kategori")
                    // Barisnya selalu mengajak memilih: kategori yang sedang
                    // terpilih terlihat dari chip yang menyala setelah diketuk.
                    Text(
                        text = "Klik untuk pilih kategori",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable(onClick = onManageCategoriesClick)
                            .padding(horizontal = Spacing.sm)
                            .testTag("manage_categories_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Kelola",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = BurntOrange
                        )
                    }
                }
                if (categoryExpanded) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = Spacing.sm)
                            .testTag("form_category_selection_grid"),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        categories.forEach { cat ->
                            CategorySelectionChip(
                                selected = category == cat,
                                label = cat,
                                onClick = {
                                    onCategoryChanged(cat)
                                    categoryExpanded = false
                                }
                            )
                        }
                    }
                }

                HairlineDivider()

                // ── Deskripsi: ketik langsung di barisnya ──
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StrukLabel("Deskripsi")
                    BasicTextField(
                        value = description,
                        onValueChange = { if (it.length <= 20) onDescriptionChanged(it) },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = Ink,
                            fontWeight = FontWeight.SemiBold
                        ),
                        cursorBrush = SolidColor(BurntOrange),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("form_description_input"),
                        decorationBox = { inner ->
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (description.isEmpty()) {
                                    Text(
                                        text = "cth: Makan siang",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = InkMuted,
                                        maxLines = 1
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }
                if (descriptionError != null) FieldError(descriptionError)

                HairlineDivider()

                // ── Tanggal: satu-satunya penanda tanggal, dengan ikon kalender ──
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(onClickLabel = "Pilih tanggal", onClick = onDateClick)
                        .testTag("form_date_picker_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StrukLabel("Tanggal")
                    Text(
                        text = if (date == 0L) "Pilih tanggal" else FormatUtils.formatDate(date),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (date == 0L) InkMuted else Ink,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Default.DateRange,
                        contentDescription = null,
                        tint = InkMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (dateError != null) FieldError(dateError)

                HairlineDivider()

                // ── Catatan opsional ──
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StrukLabel("Catatan")
                    BasicTextField(
                        value = notes,
                        onValueChange = { if (it.length <= 100) onNotesChanged(it) },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink),
                        cursorBrush = SolidColor(BurntOrange),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("form_notes_input"),
                        decorationBox = { inner ->
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (notes.isEmpty()) {
                                    Text(
                                        text = "Tambah catatan",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = InkMuted,
                                        maxLines = 1
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(Spacing.sm))
                DashedDivider()
                Spacer(modifier = Modifier.height(Spacing.md))

                // ── Total di kaki kartu: angka besar yang bisa diketuk dan diubah ──
                Text(
                    text = if (incomeSelected) "Total pemasukan" else "Total pengeluaran",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = InkMuted
                )
                var fieldValue by remember {
                    mutableStateOf(TextFieldValue(text = amount, selection = TextRange(amount.length)))
                }
                // Nilai bisa datang dari luar komposisi ini (mode ubah, atau form
                // yang di-reset), jadi isian disamakan lagi saat berubah.
                LaunchedEffect(amount) {
                    if (fieldValue.text != amount) {
                        fieldValue = TextFieldValue(
                            text = amount,
                            selection = TextRange(amount.length)
                        )
                    }
                }
                val amountTextStyle = MaterialTheme.typography.displaySmall.copy(
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.SemiBold,
                    color = amountColor
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    Text(
                        text = if (incomeSelected) "+" else "−",
                        style = amountTextStyle
                    )
                    BasicTextField(
                        value = fieldValue,
                        onValueChange = { raw ->
                            // Posisi kursor dipertahankan lewat pemformat yang sama
                            // dengan isian nominal di tempat lain.
                            FormatUtils.formatAmountInput(raw)?.let { next ->
                                fieldValue = next
                                onAmountChanged(next.text)
                            }
                        },
                        textStyle = amountTextStyle,
                        cursorBrush = SolidColor(amountColor),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        decorationBox = { inner ->
                            Box(modifier = Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                                if (fieldValue.text.isEmpty()) {
                                    Text(
                                        text = "Rp 0",
                                        style = amountTextStyle.copy(color = InkMuted)
                                    )
                                }
                                inner()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = "Jumlah dalam rupiah, ketuk untuk mengubah" }
                            .testTag("form_amount_input")
                    )
                }
                if (amountError != null) FieldError(amountError)
            }
        }

        // ── Aksi: Batal di kiri, Catat transaksi selebar sisa ruang ──
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EditorialButton(
                text = "Batal",
                onClick = onReset,
                modifier = Modifier.weight(0.42f).height(48.dp),
                style = EditorialButtonStyle.Ghost,
                trailingArrow = false,
                accent = InkMuted,
                testTag = "form_reset_button"
            )
            EditorialButton(
                text = if (isEditing) "Simpan perubahan" else "Catat transaksi",
                onClick = { onSave() },
                modifier = Modifier.weight(1f).height(48.dp),
                trailingArrow = false,
                testTag = "form_submit_button"
            )
        }
    }
}
