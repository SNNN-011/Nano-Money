package com.example.ui.transaction

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.FinancialRecord
import com.example.ui.config.FormatUtils
import com.example.ui.theme.*
import com.example.ui.util.CategoryIconMapper
import com.example.ui.util.displayCategoryName
import java.util.*

/**
 * Dipakai untuk memecah kata pada judul transaksi.
 *
 * Sengaja dibuat sekali di level file: `String.toRegex()` menyusun ulang objek Pattern
 * setiap kali dipanggil, dan pemanggilnya ada di dalam item daftar yang terus
 * recomposition saat scroll. Menyusunnya per item terasa sebagai freeze saat digulir.
 */
private val WHITESPACE_REGEX = "\\s+".toRegex()

@Composable
fun TransactionListItem(
    record: FinancialRecord,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    categoryNameById: Map<String, String> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val isIncome = record.type == "income"
    // Nama kategori me-resolve dari categoryId supaya rename ikut tercermin.
    val resolvedCategory = record.displayCategoryName(categoryNameById)
    // Emoji dari nama kategori dibuang; baris memakai ikon garis dari set yang
    // sudah dipakai aplikasi.
    val (_, cleanCategory) = CategoryIconMapper.extractEmojiAndLabel(resolvedCategory)
    val categoryIcon = CategoryIconMapper.getIcon(resolvedCategory)
    val amountColor = if (isIncome) ForestGreen else BurntOrange

    // Huruf besar di awal tiap kata, sama seperti daftar transaksi di tab lain.
    val capitalizedDescription = record.description.trim().split(WHITESPACE_REGEX)
        .filter { it.isNotEmpty() }
        .joinToString(" ") { word ->
            word.lowercase(Locale.getDefault())
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.md)
            .testTag("record_item_card_${record.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = categoryIcon,
            contentDescription = null,
            tint = InkMuted,
            modifier = Modifier.size(16.dp)
        )

        Spacer(modifier = Modifier.width(Spacing.md))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = capitalizedDescription,
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                    maxLines = 2,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(Spacing.sm))
                Text(
                    text = (if (isIncome) "+" else "-") + FormatUtils.formatRupiah(record.amount),
                    style = MaterialTheme.typography.titleMedium,
                    color = amountColor,
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.height(Spacing.xs))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = cleanCategory,
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = Spacing.sm)
                            .size(3.dp)
                            .background(HairlineStrong, CircleShape)
                    )
                    Text(
                        text = FormatUtils.formatDate(record.date),
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("edit_record_button"),
                        colors = IconButtonDefaults.iconButtonColors(contentColor = InkMuted)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Ubah transaksi",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("delete_record_button"),
                        colors = IconButtonDefaults.iconButtonColors(contentColor = InkMuted)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Hapus transaksi",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (record.notes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(Spacing.xs))
                Text(
                    text = "Catatan: ${record.notes}",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
