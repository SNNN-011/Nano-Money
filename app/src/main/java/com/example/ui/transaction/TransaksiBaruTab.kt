package com.example.ui.transaction

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import com.example.ui.components.SheetTitle
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.components.NanoTabHeader
import com.example.ui.theme.EditorialTypography
import com.example.ui.theme.Spacing

/**
 * Tab Tambah (transaksi baru).
 *
 * Kepala halamannya memakai [NanoTabHeader] yang sama dengan Beranda dan
 * Chat. Isinya satu kartu struk terpadu (lihat TransactionFormComponents);
 * di layar lebar kartunya dibatasi selebar kolom baca supaya baris isian
 * tidak melebar mengikuti layar.
 */
@Composable
fun TransaksiBaruTabContent(
    isWideScreen: Boolean,
    formDescription: String,
    formAmount: String,
    formType: String,
    formCategory: String,
    formDate: Long,
    formNotes: String,
    descriptionError: String?,
    amountError: String?,
    dateError: String?,
    isEditing: Boolean,
    categoriesState: List<String>,
    onManageCategoriesClick: () -> Unit,
    onDescriptionChanged: (String) -> Unit,
    onAmountChanged: (String) -> Unit,
    onTypeChanged: (String) -> Unit,
    onCategoryChanged: (String) -> Unit,
    onDateClick: () -> Unit,
    onNotesChanged: (String) -> Unit,
    onSaveSuccess: () -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit = onReset,
    onChat: (() -> Unit)? = null,
    onSaveRecord: suspend () -> Boolean,
    modifier: Modifier = Modifier
) {
    // Skala tipe editorial dipasang untuk tab ini, sama seperti tab Dashboard
    // dan tab Chat. Setelah semua tab memakai palet editorial, pembungkus ini
    // bisa dipindah ke MyApplicationTheme.
    MaterialTheme(typography = EditorialTypography) {

        val scope = rememberCoroutineScope()
        val saveRecord: () -> Unit = {
            scope.launch { if (onSaveRecord()) onSaveSuccess() }
        }

        Column(
            modifier = modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = if (isWideScreen) Spacing.xl else Spacing.lg)
            ) {
                SheetTitle(if (isEditing) "Ubah transaksi" else "Catat transaksi", onClose)
                TransactionFormCard(
                    description = formDescription,
                    amount = formAmount,
                    type = formType,
                    category = formCategory,
                    date = formDate,
                    notes = formNotes,
                    descriptionError = descriptionError,
                    amountError = amountError,
                    dateError = dateError,
                    isEditing = isEditing,
                    categories = categoriesState,
                    onManageCategoriesClick = { onManageCategoriesClick() },
                    onDescriptionChanged = onDescriptionChanged,
                    onAmountChanged = onAmountChanged,
                    onTypeChanged = onTypeChanged,
                    onCategoryChanged = onCategoryChanged,
                    onDateClick = onDateClick,
                    onNotesChanged = onNotesChanged,
                    onSave = saveRecord,
                    onReset = onReset
                )
                if (!isEditing && onChat != null) androidx.compose.material3.TextButton(onChat, Modifier.fillMaxWidth()) {
                    androidx.compose.material3.Text("Catat lewat Chat")
                }
                Spacer(modifier = Modifier.height(Spacing.xxl))
            }
        }
    }
}
