package com.example.ui.export

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.EditorialButton
import com.example.ui.components.EditorialButtonStyle
import com.example.ui.components.EditorialDialog
import com.example.ui.components.EditorialDialogCard
import com.example.ui.theme.*
import com.example.ui.theme.Typography
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val ReportMonthsSaver = listSaver<Set<YearMonth>, String>(
    save = { months -> months.map(YearMonth::toString) },
    restore = { months -> months.map { YearMonth.parse(it) }.toSet() }
)

@Composable
internal fun UnifiedExportCard(
    selectedMonths: Set<YearMonth>,
    onPickMonths: () -> Unit,
    onExportPdfFile: (List<YearMonth>) -> Unit,
    onExportCsvFile: (List<YearMonth>) -> Unit,
    onImportCsvFile: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SimpanPanel(tinted = true) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SimpanPanel {
                    SimpanRow(
                        labelAboveTitle = "Periode laporan",
                        title = if (selectedMonths.isEmpty()) "Pilih bulan laporan"
                            else "${selectedMonths.size} bulan dipilih",
                        icon = Icons.Default.DateRange,
                        trailingIcon = Icons.Default.KeyboardArrowDown,
                        onClick = onPickMonths,
                        modifier = Modifier.testTag("month_picker_field")
                    )
                }
                SimpanAction(
                    text = "Unduh PDF",
                    icon = Icons.Default.PictureAsPdf,
                    onClick = { onExportPdfFile(selectedMonths.sorted()) },
                    enabled = selectedMonths.isNotEmpty(),
                    modifier = Modifier.testTag("export_pdf_button")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { onExportCsvFile(selectedMonths.sorted()) },
                        enabled = selectedMonths.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("export_csv_button"),
                        colors = ButtonDefaults.textButtonColors(contentColor = Ink, disabledContentColor = InkMuted)
                    ) {
                        Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Ekspor Excel", style = Typography.titleMedium)
                    }
                    TextButton(
                        onClick = onImportCsvFile,
                        modifier = Modifier.weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("import_csv_button"),
                        colors = ButtonDefaults.textButtonColors(contentColor = Ink, disabledContentColor = InkMuted)
                    ) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Impor Excel", style = Typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun ReportPeriodPage(
    availableMonths: List<YearMonth>,
    selectedMonths: Set<YearMonth>,
    onApply: (Set<YearMonth>) -> Unit
) {
    var draft by rememberSaveable(availableMonths, selectedMonths, stateSaver = ReportMonthsSaver) {
        mutableStateOf(selectedMonths)
    }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    val locale = remember { Locale.forLanguageTag("id-ID") }
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("MMMM yyyy", locale) }
    Text(
        text = if (availableMonths.isEmpty()) "Belum ada transaksi untuk dilaporkan."
            else "Pilih bulan yang ingin disertakan dalam laporan.",
        style = Typography.bodyMedium,
        color = InkMuted,
        modifier = Modifier.fillMaxWidth()
    )
    if (availableMonths.isNotEmpty()) {
        SimpanPanel {
            availableMonths.sorted().forEachIndexed { index, month ->
                if (index > 0) HorizontalDivider(color = Hairline, modifier = Modifier.padding(horizontal = 14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .toggleable(value = month in draft, role = Role.Checkbox) { checked ->
                            draft = if (checked) draft + month else draft - month
                        }
                        .testTag("month_chip_${month.year}_${month.monthValue}")
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = month.format(formatter).replaceFirstChar { it.titlecase(locale) },
                        color = Ink,
                        style = Typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Checkbox(
                        checked = month in draft,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(
                            checkedColor = Ink,
                            checkmarkColor = Cream,
                            uncheckedColor = InkMuted
                        )
                    )
                }
            }
        }
        Text(
            "${draft.size} dari ${availableMonths.size} bulan dipilih",
            color = InkMuted,
            style = Typography.bodySmall,
            modifier = Modifier.testTag("month_picker_count")
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = { draft = availableMonths.toSet() },
                modifier = Modifier.testTag("select_all_months")
            ) {
                Text("Pilih semua", color = BurntOrange)
            }
            TextButton(
                onClick = { draft = emptySet() },
                modifier = Modifier.testTag("clear_all_months")
            ) {
                Text("Kosongkan", color = InkMuted)
            }
        }
    }
    SimpanAction(
        text = "Terapkan periode",
        onClick = { onApply(draft) },
        modifier = Modifier.testTag("month_picker_done")
    )
    TextButton(onClick = { showHelp = true }) {
        Text("Tentang format laporan", color = InkMuted)
    }
    if (showHelp) {
        EditorialDialog(onDismissRequest = { showHelp = false }) {
            EditorialDialogCard(title = "Tentang format laporan") {
                Text(
                    "PDF berisi ringkasan, grafik, dan tabel transaksi per bulan. Ekspor Excel menyimpan transaksi bulan terpilih sebagai CSV yang bisa dibuka di aplikasi lembar kerja.",
                    style = Typography.bodyMedium,
                    color = InkMuted
                )
                SimpanAction("Tutup", onClick = { showHelp = false })
            }
        }
    }
}

/**
 * Konfirmasi sebelum impor Excel/CSV dijalankan.
 *
 * Impor lama langsung mengganti seluruh data (hard delete), jadi user harus memilih
 * mode dulu: "Gabung" hanya menambah baris baru, "Ganti Semua" memindahkan transaksi
 * aktif ke Sampah (masih bisa dipulihkan) sebelum baris impor dimasukkan.
 *
 * [rowCount] = jumlah baris valid di file, [activeCount] = jumlah transaksi aktif saat ini.
 */
@Composable
fun ImportCsvConfirmDialog(
    rowCount: Int,
    activeCount: Int,
    onMerge: () -> Unit,
    onReplace: () -> Unit,
    onDismiss: () -> Unit
) {
    EditorialDialog(onDismissRequest = onDismiss) {
        EditorialDialogCard(title = "Impor data Excel/CSV") {
            Text(
                text = "$rowCount baris siap diimpor. Saat ini ada $activeCount transaksi aktif.",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink
            )
            Text(
                text = "Gabung (aman): $rowCount baris ditambahkan ke data yang ada. Data lama tidak diubah.",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
                lineHeight = 18.sp
            )
            Text(
                text = "Ganti semua: $activeCount transaksi aktif dipindah ke Sampah (masih bisa dipulihkan), lalu $rowCount baris dari file dimasukkan.",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(Spacing.xs))

            EditorialButton(
                text = "Gabung (aman)",
                onClick = onMerge,
                modifier = Modifier.fillMaxWidth(),
                trailingArrow = false,
                expanded = true,
                testTag = "import_confirm_merge"
            )
            EditorialButton(
                text = "Ganti semua",
                onClick = onReplace,
                modifier = Modifier.fillMaxWidth(),
                style = EditorialButtonStyle.Ghost,
                // Aksi paling berisiko di dialog ini: aksen jingga.
                accent = BurntOrange,
                trailingArrow = false,
                expanded = true,
                testTag = "import_confirm_replace"
            )
            EditorialButton(
                text = "Batal",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                style = EditorialButtonStyle.Ghost,
                trailingArrow = false,
                accent = InkMuted,
                expanded = true,
                testTag = "import_confirm_cancel"
            )
        }
    }
}
