package com.example.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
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
internal fun CategoryArt(category: String, description: String = "", large: Boolean = false, picked: Boolean = false, type:String="expense") {
    val custom = LocalCategoryIcons.current[type to category]
    val symbol = custom ?: defaultSymbol(if ("kopi" in description.lowercase()) "kopi" else category)
    if (large) {
        Box(Modifier.size(62.dp).border(2.dp,if(picked) ActionFill else Color.Transparent,CircleShape)
            .padding(4.dp).background(if(picked) Mango else CreamRaised,CircleShape),contentAlignment=Alignment.Center) {
            SymbolArt(symbol, Modifier.size(33.dp), tile = false, onAccent = picked)
        }
    } else SymbolArt(symbol,Modifier.size(44.dp))
}

@Composable
internal fun BookRow(record: FinancialRecord, names: Map<String,String>, visible: Boolean = true,
    onOpen: (FinancialRecord) -> Unit) {
    val category = record.displayCategoryName(names)
    val income = record.type == "income"
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(role = Role.Button) { onOpen(record) }
        .padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CategoryArt(category, if (visible) record.description else "", type=record.type)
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
    var sorting by rememberSaveable { mutableStateOf(false) }
    val sortOptions = listOf("Terbaru", "Terlama", "Terbesar", "Terkecil")
    Column(Modifier.fillMaxWidth().fillMaxHeight(.91f).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetTitle("Semua transaksi", close)
        BezelCard(contentPadding = 10.dp) {
            EditorialTextField(search, onSearch, "Nama, kategori, atau catatan", "history_search_input",
                leadingIcon = Icons.Outlined.Search, onClear = { onSearch("") })
            val filters = listOf("Semua", "Pemasukan", "Pengeluaran")
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                filters.forEach { filter ->
                    CatbitChoice(filter, filter == type, { onFilter(filter) }, Modifier.weight(1f))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditorialButton(
                if (sorting) "Tutup urutan" else sortOptions.getOrElse(order) { sortOptions.first() },
                { sorting = !sorting }, Modifier.weight(1f), style = EditorialButtonStyle.Ghost,
                leadingIcon = Icons.Outlined.SwapVert, testTag = "history_sort_button"
            )
            EditorialButton("Sampah", trash, Modifier.weight(1f), style = EditorialButtonStyle.Ghost,
                leadingIcon = Icons.Outlined.DeleteOutline)
        }
        androidx.compose.animation.AnimatedVisibility(sorting) {
            BezelCard(contentPadding = 10.dp) {
                Text("Urutkan transaksi", Modifier.padding(bottom = 8.dp), color = Ink,
                    style = MaterialTheme.typography.titleSmall)
                sortOptions.chunked(2).forEachIndexed { row, options ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        options.forEachIndexed { column, label ->
                            val index = row * 2 + column
                            CatbitChoice(label, index == order, { sort(index); sorting = false }, Modifier.weight(1f))
                        }
                    }
                    if (row == 0) Spacer(Modifier.height(6.dp))
                }
            }
        }
        Text(if (search.isEmpty() && type == "Semua") "$count transaksi" else "${records.size} ditampilkan",
            color = InkMuted, style = MaterialTheme.typography.bodySmall)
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
        val category = record.displayCategoryName(names)
        val income = record.type == "income"
        BezelCard(contentPadding = 16.dp) {
            Text(if (income) "Pemasukan" else "Pengeluaran", style = MaterialTheme.typography.labelMedium,
                color = InkMuted)
            Text((if (income) "+" else "−") + rupiah(record.amount), Modifier.padding(top = 3.dp, bottom = 12.dp),
                style = MaterialTheme.typography.headlineMedium, color = if (income) ForestGreen else Ink)
            HairlineDivider()
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CategoryArt(category, record.description, type = record.type)
                Column(Modifier.weight(1f)) {
                    Text(record.description, style = MaterialTheme.typography.titleMedium, color = Ink)
                    Text(category + " · " + FormatUtils.formatDate(record.date),
                        style = MaterialTheme.typography.bodySmall, color = InkMuted)
                }
            }
        }
        if (record.notes.isNotBlank()) BezelCard(contentPadding = 14.dp) {
            Text("Catatan", color = InkMuted, style = MaterialTheme.typography.labelMedium)
            Text(record.notes, Modifier.padding(top = 4.dp), color = Ink)
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            EditorialButton("Ubah", edit, Modifier.weight(1f), leadingIcon = Icons.Outlined.Edit)
            EditorialButton("Pindahkan ke Sampah", delete, Modifier.weight(1f), style = EditorialButtonStyle.Danger)
        }
    }
}
