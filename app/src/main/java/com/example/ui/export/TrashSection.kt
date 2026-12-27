package com.example.ui.export

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FinancialRecord
import com.example.ui.components.EditorialButton
import com.example.ui.components.EditorialButtonStyle
import com.example.ui.components.EditorialDialog
import com.example.ui.components.EditorialDialogCard
import com.example.ui.components.EditorialTextField
import com.example.ui.config.FormatUtils
import com.example.ui.theme.*
import com.example.ui.theme.Typography
import java.util.Locale

/**
 * Bagian Sampah di dalam tab Simpan.
 *
 * Penghapusan di app ini bersifat soft delete (isDeleted = 1), jadi transaksi
 * yang "dihapus" tidak benar-benar hilang dan masih bisa dipulihkan dari sini.
 */

/**
 * Dialog hapus semua transaksi dengan dua kali konfirmasi.
 *
 * Tahap 1: peringatan biasa. Tahap 2: pengguna harus mengetik HAPUS
 * sebelum tombol konfirmasi aktif. Dipakai dari Beranda (ikon sampah) dan
 * dari tab Simpan, sehingga logikanya tidak terduplikasi.
 *
 * Transaksi tidak dihapus permanen, melainkan dipindahkan ke Sampah.
 */
@Composable
fun DeleteAllRecordsDialog(
    activeCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    var confirmText by remember { mutableStateOf("") }

    if (step == 0) {
        AppConfirmDialog(
            title = "Hapus semua transaksi?",
            message = "$activeCount transaksi akan dihapus dari daftar utama dan dipindahkan ke Sampah. Saldo dan statistik ikut direset.",
            confirmText = "Lanjutkan",
            onConfirm = { step = 1 },
            onDismiss = onDismiss,
            confirmTestTag = "delete_all_step1_confirm",
            dismissTestTag = "delete_all_step1_cancel"
        )
    } else {
        EditorialDialog(onDismissRequest = onDismiss) {
            EditorialDialogCard(title = "Yakin sekali lagi?") {
                Text(
                    text = "Ketik HAPUS untuk mengonfirmasi. $activeCount transaksi akan dipindahkan ke Sampah dan masih bisa dipulihkan.",
                    color = InkMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    lineHeight = 20.sp
                )

                EditorialTextField(
                    value = confirmText,
                    onValueChange = { if (it.length <= 5) confirmText = it.uppercase() },
                    placeholder = "HAPUS",
                    testTag = "delete_all_confirm_input"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    EditorialButton(
                        text = "Batal",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        testTag = "delete_all_step2_cancel"
                    )
                    EditorialButton(
                        text = "Pindahkan semua",
                        onClick = {
                            onDismiss()
                            onConfirm()
                        },
                        // Nonaktif sampai kata kuncinya diketik benar.
                        enabled = confirmText == "HAPUS",
                        // Aksi merusak memakai aksen jingga, sama dengan
                        // nominal pengeluaran di Dashboard.
                        accent = BurntOrange,
                        trailingArrow = false,
                        modifier = Modifier.weight(1.2f),
                        testTag = "delete_all_step2_confirm"
                    )
                }
            }
        }
    }
}

/**
 * Dialog konfirmasi dua tombol dengan palet editorial yang sama dengan tab
 * Dashboard (krem + garis rambut + sudut bezel + tombol pil).
 *
 * Untuk aksi yang tidak bisa dibatalkan, gunakan isDestructive = true supaya
 * tombol konfirmasi memakai aksen jingga. Bila aksi sangat berisiko, tambahkan
 * lagi langkah kedua yang meminta pengguna mengetik kata kunci.
 */
@Composable
fun AppConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    dismissText: String = "Batal",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isDestructive: Boolean = false,
    confirmTestTag: String = "",
    dismissTestTag: String = ""
) {
    EditorialDialog(onDismissRequest = onDismiss) {
        EditorialDialogCard(title = title) {
            Text(
                text = message,
                color = InkMuted,
                style = MaterialTheme.typography.bodyMedium,
                lineHeight = 20.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                EditorialButton(
                    text = dismissText,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    style = EditorialButtonStyle.Ghost,
                    trailingArrow = false,
                    testTag = dismissTestTag
                )
                EditorialButton(
                    text = confirmText,
                    onClick = onConfirm,
                    // Aksen jingga untuk aksi merusak, tinta untuk yang aman.
                    accent = if (isDestructive) BurntOrange else Ink,
                    trailingArrow = false,
                    modifier = Modifier.weight(1.2f),
                    testTag = confirmTestTag
                )
            }
        }
    }
}

@Composable
fun TrashSection(
    deletedRecords: List<FinancialRecord>,
    onRestore: (FinancialRecord) -> Unit,
    onRestoreAll: () -> Unit,
    onEmptyTrash: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showEmptyConfirm by remember { mutableStateOf(false) }
    var showRestoreAllConfirm by remember { mutableStateOf(false) }
    var showTrashInfo by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxWidth().testTag("trash_card"),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        if (deletedRecords.isEmpty()) {
            item {
                SimpanPanel(tinted = true) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SimpanIcon(Icons.Outlined.DeleteOutline)
                        Text("Sampah kosong", style = Typography.bodyMedium, color = Ink)
                    }
                }
            }
        } else {
            item {
                Text(
                    "${deletedRecords.size} transaksi dapat dipulihkan",
                    style = Typography.bodyMedium,
                    color = InkMuted,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }
            itemsIndexed(deletedRecords, key = { _, record -> record.id }) { index, record ->
                val top = if (index == 0) 16.dp else 0.dp
                val bottom = if (index == deletedRecords.lastIndex) 16.dp else 0.dp
                Surface(
                    color = CreamRaised,
                    shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
                ) {
                    Column {
                        if (index > 0) HorizontalDivider(color = Hairline, modifier = Modifier.padding(start = 56.dp, end = 12.dp))
                        TrashItem(record = record, onRestore = { onRestore(record) })
                    }
                }
            }
            item {
                Spacer(Modifier.height(16.dp))
                SimpanAction(
                    text = "Pulihkan semua",
                    icon = Icons.Default.Restore,
                    onClick = { showRestoreAllConfirm = true },
                    primary = false,
                    modifier = Modifier.testTag("restore_all_button")
                )
            }
            item {
                TextButton(
                    onClick = { showEmptyConfirm = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("empty_trash_button")
                ) {
                    Text("Kosongkan sampah", style = Typography.titleMedium, color = BurntOrange)
                }
            }
        }
        item {
            TextButton(onClick = { showTrashInfo = true }) {
                Text("Tentang Sampah", color = InkMuted)
            }
        }
    }

    if (showTrashInfo) {
        EditorialDialog(onDismissRequest = { showTrashInfo = false }) {
            EditorialDialogCard(title = "Tentang sampah") {
                Text(
                    text = "Transaksi yang dihapus pindah ke Sampah, bukan langsung hilang. " +
                        "Pulihkan satu per satu, atau semuanya sekaligus.\n\n" +
                        "Mengosongkan Sampah menghapus permanen dan tidak bisa dibatalkan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted,
                    lineHeight = 20.sp
                )
                EditorialButton(
                    text = "Mengerti",
                    onClick = { showTrashInfo = false },
                    modifier = Modifier.fillMaxWidth(),
                    trailingArrow = false,
                    expanded = true
                )
            }
        }
    }

    if (showRestoreAllConfirm) {
        AppConfirmDialog(
            title = "Pulihkan semua?",
            message = "${
                deletedRecords.size
            } transaksi di Sampah akan dikembalikan ke daftar transaksi.",
            confirmText = "Pulihkan",
            onConfirm = {
                showRestoreAllConfirm = false
                onRestoreAll()
            },
            onDismiss = { showRestoreAllConfirm = false },
            confirmTestTag = "confirm_restore_all_button",
            dismissTestTag = "cancel_restore_all_button"
        )
    }

    if (showEmptyConfirm) {
        AppConfirmDialog(
            title = "Kosongkan sampah?",
            message = "${
                deletedRecords.size
            } transaksi akan dihapus permanen dan tidak bisa dipulihkan.",
            confirmText = "Hapus",
            onConfirm = {
                showEmptyConfirm = false
                onEmptyTrash()
                Toast.makeText(context, "Sampah dikosongkan", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showEmptyConfirm = false },
            isDestructive = true,
            confirmTestTag = "confirm_empty_trash_button",
            dismissTestTag = "cancel_empty_trash_button"
        )
    }
}

@Composable
private fun TrashItem(
    record: FinancialRecord,
    onRestore: () -> Unit
) {
    val isIncome = record.type == "income"
    val formatted = record.description.replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SimpanIcon(Icons.Outlined.DeleteOutline)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = formatted,
                style = Typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Ink
            )
            Spacer(modifier = Modifier.height(Spacing.xs))
            Text(
                text = (if (isIncome) "+" else "-") + FormatUtils.formatRupiah(record.amount),
                style = Typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (isIncome) ForestGreen else BurntOrange
            )
        }

        TextButton(
            onClick = onRestore,
            contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = Spacing.xs),
            modifier = Modifier.testTag("restore_record_button_${record.id}")
        ) {
            Icon(
                imageVector = Icons.Default.Restore,
                contentDescription = null,
                tint = BurntOrange,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(Spacing.xs))
            Text(
                text = "Pulihkan",
                style = Typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = BurntOrange
            )
        }
    }
}
