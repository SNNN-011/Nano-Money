package com.example.ui.home

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.example.R
import com.example.data.FinancialRecord
import com.example.ui.config.FormatUtils
import com.example.ui.util.CategoryIconMapper
import com.example.ui.util.displayCategoryName

@Composable
internal fun CategoryArt(category: String, description: String = "", large: Boolean = false, picked: Boolean = false) {
    val key = category.lowercase()
    val art = when {
        "kopi" in description.lowercase() -> R.drawable.catbit_coffee to 0xFFF7E3CB
        "makan" in key || "kuliner" in key -> R.drawable.catbit_food to 0xFFFFEBC8
        "transpor" in key || "kendaraan" in key -> R.drawable.catbit_ride to 0xFFDDF1EB
        "belanja" in key -> R.drawable.catbit_bag to 0xFFFFE0D3
        "tagihan" in key || "utilitas" in key -> R.drawable.catbit_bill to 0xFFF4E7D8
        "gaji" in key || "bonus" in key || "pemasukan" in key -> R.drawable.catbit_income to 0xFFE1EED2
        else -> null
    }
    val fill = when {
        picked -> Mango
        large -> if (LocalEditorial.isDark) Color(0xFFF9E0BF) else CreamRaised
        else -> Color(art?.second ?: 0xFFF5E2CB)
    }
    Box(Modifier.size(if (large) 62.dp else 46.dp)
        .then(if (large) Modifier.border(2.dp, if (picked) ActionFill else Color.Transparent, CircleShape).padding(4.dp) else Modifier)
        .background(fill, if (large) CircleShape else RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
        val icon = Modifier.size(if (large) 33.dp else 26.dp)
        if (art != null) Image(painterResource(art.first), null, icon)
        else Icon(CategoryIconMapper.getIcon(category), null, icon, tint = Cocoa)
    }
}

@Composable
internal fun BookRow(record: FinancialRecord, names: Map<String,String>, visible: Boolean = true,
    onOpen: (FinancialRecord) -> Unit) {
    val category = record.displayCategoryName(names)
    val income = record.type == "income"
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(role = Role.Button) { onOpen(record) }
        .padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CategoryArt(category, if (visible) record.description else "")
        Column(Modifier.weight(1f)) {
            Text(if (visible) record.description else "••••", color = Ink, style = MaterialTheme.typography.labelLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text((if (visible) CategoryIconMapper.extractEmojiAndLabel(category).second + " · " else "") +
                FormatUtils.formatDate(record.date), color = InkMuted, style = MaterialTheme.typography.bodySmall)
        }
        Text(if (visible) (if (income) "+" else "−") + rupiah(record.amount) else "••••",
            style = MaterialTheme.typography.titleSmall, color = if (income && visible) ForestGreen else Ink,
            textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 154.dp))
    }
    HairlineDivider()
}

@Composable
internal fun BookHistory(records: List<FinancialRecord>, names: Map<String,String>, count: Int, type: String,
    order: Int, search: String, onSearch: (String)->Unit, onFilter: (String)->Unit,
    sort: (Int)->Unit, more: (Int)->Unit, open: (FinancialRecord)->Unit, trash: ()->Unit,
    close: ()->Unit, state: LazyListState) {
    Column(Modifier.fillMaxWidth().fillMaxHeight(.91f).padding(horizontal = 20.dp)) {
        SheetTitle("Semua transaksi", close)
        EditorialTextField(search, onSearch, "Nama, kategori, atau catatan", "history_search_input")
        val filters = listOf("Semua","Pemasukan","Pengeluaran")
        Segments(filters, filters.indexOf(type), Modifier.padding(top = 10.dp)) { onFilter(filters[it]) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (search.isEmpty() && type == "Semua") "$count transaksi" else "${records.size} ditampilkan",
                Modifier.weight(1f), color = InkMuted, style = MaterialTheme.typography.bodySmall)
            Box {
                val options = listOf("Terbaru", "Terlama", "Terbesar", "Terkecil")
                var expanded by remember { mutableStateOf(false) }
                TextButton({ expanded = true }, Modifier.testTag("history_sort_button")) { Text(options[order] + " ▾") }
                DropdownMenu(expanded, { expanded = false }) {
                    options.forEachIndexed { i, label ->
                        DropdownMenuItem({ Text(label) }, { expanded = false; sort(i) })
                    }
                }
            }
            TextButton(trash) { Text("Sampah") }
        }
        LaunchedEffect(type, order, search) {
            if (state.firstVisibleItemIndex > records.lastIndex && records.isNotEmpty()) state.scrollToItem(0)
        }
        LazyColumn(Modifier.weight(1f), state = state) {
            if (records.isEmpty()) item { Text("Tidak ada transaksi yang cocok.", color = InkMuted) }
            itemsIndexed(records, key = { _, row -> row.id }, contentType = { _, _ -> "row" }) { i, row ->
                if (i == records.lastIndex) LaunchedEffect(records.size, search, order, type) { more(records.size) }
                BookRow(row, names, onOpen = open)
            }
        }
    }
}

@Composable
internal fun RecordSheet(record: FinancialRecord, names: Map<String,String>, edit: () -> Unit, delete: () -> Unit, close: () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetTitle("Detail transaksi", close)
        CategoryArt(record.displayCategoryName(names), record.description)
        Text(record.description, style = MaterialTheme.typography.headlineSmall)
        Text((if (record.type == "income") "Pemasukan  +" else "Pengeluaran  −") + rupiah(record.amount),
            style = MaterialTheme.typography.titleLarge)
        Text(record.displayCategoryName(names) + " · " + FormatUtils.formatDate(record.date), color = InkMuted)
        if (record.notes.isNotBlank()) Text(record.notes)
        EditorialButton("Ubah", edit, Modifier.fillMaxWidth())
        TextButton(delete, Modifier.fillMaxWidth()) { Text("Pindahkan ke Sampah", color = MaterialTheme.colorScheme.error) }
    }
}
