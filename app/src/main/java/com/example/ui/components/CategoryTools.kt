package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*

internal val LocalCategoryIcons = compositionLocalOf<Map<Pair<String,String>,Int>> { emptyMap() }
private val outlines = listOf(
    "M3 11h18c-2 11-16 11-18 0ZM8 20h8M10 10l7-7M14 10l7-5",
    "M5 8h14l2 13H3zM9 10V6a3 3 0 0 1 6 0v4",
    "M5 16V6q0-3 7-3t7 3v10q0 3-7 3t-7-3ZM7 7h10v5H7zM8 15h1m6 0h1M8 19l-2 3m10-3 2 3",
    "M2 7q0-3 3-3h14q3 0 3 3v10q0 3-3 3H5q-3 0-3-3zM10 8l6 4-6 4z",
    "M3 6h18v4q-4 2 0 4v4H3v-4q4-2 0-4zM15 7v2m0 3v1m0 3v1",
    "M2 8Q12-1 22 8M5 12q7-7 14 0M8 16q4-4 8 0M10 19a2 2 0 1 1 4 0 2 2 0 1 1-4 0",
    "M5 2l3 2 4-2 4 2 3-2v20l-3-2-4 2-4-2-3 2zM8 9h8m-8 4h6",
    "M9 3h6v6h6v6h-6v6H9v-6H3V9h6z",
    "M2 5q5-2 10 1 5-3 10-1v15q-5-2-10 1-5-3-10-1ZM12 6v15",
    "M9 16a3.5 3.5 0 1 1-7 0 3.5 3.5 0 1 1 7 0M22 16a3.5 3.5 0 1 1-7 0 3.5 3.5 0 1 1 7 0M5 16l4-7h6l-4 7H5m13 0-4-11h-3",
    "M12 21L3 12C-2 4 8 1 12 7C16 1 26 4 21 12Z",
    "M3 11l9-8 9 8m-15-2v11h12V9",
    "M7 8h10v13H7zM10 8V4h4v4M9 3h8m-7 11h4",
    "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z",
    "M3 6h18v13H3zM15 10h6v5h-6a2.5 2.5 0 0 1 0-5ZM4 6l13-4v4",
    "M12 2l3 6 7 1-5 5 1 7-6-3-6 3 1-7-5-5 7-1Z",
    "M3 7h18v13H3zM9 7V4h6v3M3 12h18M11 12v2h2v-2",
    "M4 4h16v13H4zM2 20h20",
    "M4 10h16v11H4zM2 7h20v4H2zM12 7V21M12 7Q3 7 6 3Q10 0 12 7Q14 0 18 3Q21 7 12 7",
    "M3 20V5m0 15h18M6 15l5-6 4 3 6-8M16 4h5v5",
    "M12 2a10 10 0 1 1-.1 0M9 14q3 4 6 0M9 9h.1m6 0h.1",
    "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z",
    "M3 8h14v6a7 6 0 0 1-14 0zM17 9h2a3 3 0 0 1 0 6h-2M7 5V2m5 3V3M3 21h16",
    "M3 6Q12-1 21 6L12 22ZM5 9Q12 4 19 9M10 11h1m3 3h.5",
    "M8 3q4 6 8 0l6 4-3 5-2-1v10H7V11l-2 1-3-5z",
    "M2 7h5l2-3h6l2 3h5v13H2zM16 13a4 4 0 1 1-8 0 4 4 0 1 1 8 0",
    "M9 17V6l11-3v12M9 10l11-3M9 17a3.5 3 0 1 1-7 0 3.5 3 0 1 1 7 0M20 15a3.5 3 0 1 1-7 0 3.5 3 0 1 1 7 0",
    "M9 6h6q5-1 6 5l1 6q-1 5-6-1H8q-5 6-6 1l1-6q1-6 6-5ZM6 11h4M8 9v4m7-1h.3m2-2h.3",
    "M12 14Q2 14 2 4Q12 4 12 14Q12 2 22 2Q22 12 12 14M6 14h12l-2 8H8Z",
    "M3 11V3l6 4h6l6-4v10q0 8-9 8t-9-10ZM8 12v2m8-2v2m-5 2h2",
    "M4 7h4v10H4zM16 7h4v10h-4zM8 11h8v2H8zM2 10v4m20-4v4",
    "M3 10l3-6h12l3 6v9h-3v-2H6v2H3ZM3 10h18M6 13h2m8 0h2",
    "M4 21V3h11v18ZM7 6h5v5H7zM15 13q3 0 3 3v1a2 2 0 0 0 4 0V9l-4-5M2 21h15",
    "M10 10V5q2-6 4 0v5l8 5v2l-8-2v4l3 2v1l-5-1-5 1v-1l3-2v-4l-8 2v-2z",
    "M4 6h16v14H4zM9 6V3h6v3M8 10v6m8-6v6M7 20v2m10-2v2",
    "M7 2h10q2 0 2 2v16q0 2-2 2H7q-2 0-2-2V4q0-2 2-2ZM10 5h4m-3 14h2",
    "M14 2L4 14h7l-1 8 10-13h-7Z",
    "M12 2Q5 11 5 15a7 7 0 0 0 14 0Q19 11 12 2ZM8 15q0 3 3 3",
    "M2 5h20v14H2ZM2 9h20v2H2ZM6 15h4",
    "M2 9l10-6 10 6ZM5 10v8h3v-8m3 0v8h2v-8m3 0v8h3v-8M2 18h20v3H2Z",
    "M3 7l9-5 9 5v10l-9 5-9-5ZM3 7l9 5 9-5M12 12v10M8 5l9 5v4"
)
private val names = listOf("Makan", "Belanja", "Kereta", "Video", "Tiket", "Wi-Fi", "Tagihan", "Kesehatan", "Buku", "Motor", "Donasi", "Rumah", "Perawatan", "Lainnya", "Dompet", "Bintang", "Bisnis", "Laptop", "Hadiah", "Grafik", "Senyum", "Lainnya", "Kopi", "Pizza", "Kaos", "Kamera", "Musik", "Game", "Tanaman", "Kucing", "Olahraga", "Mobil", "Bensin", "Pesawat", "Koper", "Ponsel", "Listrik", "Air", "Kartu", "Bank", "Paket")
private val groups = listOf(listOf(0, 1, 22, 23, 24, 7, 12, 28, 29, 10),listOf(2, 9, 31, 32, 33, 34, 11, 36, 37, 40),listOf(3, 4, 25, 26, 27, 30, 8, 15, 18, 20),listOf(14, 16, 17, 19, 38, 39, 6, 5, 35, 13))
private val colors = listOf(0xFFFFB456,0xFFFA9B7E,0xFF8DC9C6,0xFFB5A2E6,0xFFF598A3,0xFF8ABFE9,0xFFFFCE74,0xFF94D2AB)
private val aliases = listOf("makan|kuliner|jajan","belanja","transpor|kereta|ojek","langgan|netflix","hibur|bioskop","internet|pulsa|wifi","tagihan","sehat|obat","pendidikan|kuliah","motor","donasi","rumah","perawatan","lainnya","gaji","bonus","bisnis","freelance","hadiah","investasi","saku","","kopi","pizza","pakaian","foto","musik","game","tanaman","kucing","olahraga","mobil","bensin","pesawat","liburan","ponsel","listrik","air","kartu","bank","paket").map { it.split("|").filter(String::isNotBlank) }
private val symbolPaths = outlines.map { data ->
    lazy { androidx.core.graphics.PathParser.createPathFromPathData(data)!!.asComposePath() }
}

internal fun defaultSymbol(name:String):Int {
    val key = name.lowercase()
    return aliases.indexOfFirst { words -> words.any { it in key } }.takeIf { it >= 0 } ?: 13
}
internal data class CategorySymbolPaint(val fill: Color, val outline: Color, val tile: Color)

internal fun categorySymbolPaint(id: Int, palette: EditorialPalette, onAccent: Boolean = false): CategorySymbolPaint {
    val hue = Color(colors[id % colors.size])
    if (palette.night < .5f || onAccent) {
        return CategorySymbolPaint(hue, Color(0xFF513525), hue.copy(alpha = .20f))
    }
    return CategorySymbolPaint(
        fill = lerp(DarkEditorialPalette.bg, hue, .30f),
        outline = readableInk(palette.input, lerp(hue, Color.White, .32f)),
        tile = hue.copy(alpha = .18f)
    )
}

@Composable
internal fun SymbolArt(
    id: Int,
    modifier: Modifier = Modifier.size(38.dp),
    tile: Boolean = true,
    onAccent: Boolean = false
) {
    val index = id.takeIf { it in outlines.indices } ?: 13
    val path = symbolPaths[index].value
    val paint = categorySymbolPaint(index, LocalEditorial, onAccent)
    val artModifier = if (tile) {
        modifier.background(paint.tile, RoundedCornerShape(13.dp)).padding(6.dp)
    } else modifier
    Canvas(artModifier) {
        scale(size.minDimension / 24f, size.minDimension / 24f, androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path, paint.fill)
            drawPath(path, paint.outline, style = Stroke(1.45f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
@Composable
internal fun CategoryEditor(initial:String, initialWords:String, icon:Int?, error:String?, close:()->Unit,
    remove:()->Unit, save:(String,String,Int)->Unit) {
    val adding=initial.isEmpty()
    var name by rememberSaveable { mutableStateOf(initial) }
    var words by rememberSaveable { mutableStateOf(initialWords) }
    var open by rememberSaveable { mutableStateOf(words.isNotEmpty()) }
    var chosen by rememberSaveable { mutableIntStateOf(icon ?: -1) }
    val current=if(chosen < 0) defaultSymbol(name) else chosen
    var group by rememberSaveable { mutableIntStateOf(groups.indexOfFirst { current in it }.coerceAtLeast(0)) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(bottom=18.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            RoundAction(Icons.Outlined.ChevronLeft,"Kembali",Modifier.testTag("cancel_rename_category_button"),action=close)
            Text(if(adding) "Kategori baru" else "Edit kategori",Modifier.padding(start=10.dp),style=MaterialTheme.typography.titleLarge)
        }
        Text("Nama kategori",style=MaterialTheme.typography.labelMedium)
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            SymbolArt(current, Modifier.size(34.dp))
            EditorialTextField(name,{ if(it.length <= (if(adding) 20 else 30)) name=it },"Contoh, Hobi",
                if(adding)"new_category_input" else "rename_category_input",Modifier.weight(1f))
        }
        Segments(listOf("Harian","Mobilitas","Hobi","Lainnya"),group){group=it}
        groups[group].chunked(5).forEach { line ->
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                line.forEach { id ->
                    val picked=id==current
                    Surface(onClick={chosen=id}, modifier=Modifier.weight(1f).height(50.dp)
                        .semantics { selected=picked; contentDescription=names[id] }.testTag("symbol_$id"),
                        shape=RoundedCornerShape(14.dp),color=if(picked) Mango.copy(alpha=.23f) else CreamRaised,
                        border=if(picked) BorderStroke(2.dp,BurntOrange) else null) {
                        Box(contentAlignment=Alignment.Center){ SymbolArt(id,Modifier.size(26.dp),false) }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().animateContentSize()) {
            Surface(onClick={open=!open},color=InputFill,shape=RoundedCornerShape(15.dp),modifier=Modifier.testTag("toggle_keywords")) {
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp).padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Sell,null,Modifier.size(20.dp))
                    Text("Kata kunci",Modifier.weight(1f).padding(start=10.dp),style=MaterialTheme.typography.labelLarge)
                    Icon(if(open) Icons.Outlined.Remove else Icons.Outlined.Add,if(open)"Tutup kata kunci" else "Tambah kata kunci")
                }
            }
            if(open) EditorialTextField(words,{if(it.length<=240) words=it},"Contoh, kopi, kafe",
                if(adding)"new_category_keywords" else "edit_category_keywords",Modifier.fillMaxWidth().padding(top=6.dp))
        }
        if(error!=null) Text(error,color=MaterialTheme.colorScheme.error)
        HairlineDivider()
        EditorialButton("Simpan", { save(name.trim(), words, current) }, Modifier.fillMaxWidth(),
            testTag = if (adding) "add_category_confirm_button" else "confirm_rename_category_button")
        if (!adding) EditorialButton("Hapus kategori", remove, Modifier.fillMaxWidth(),
            style = EditorialButtonStyle.Danger, testTag = "delete_category_button_" + initial.lowercase())
    }
}
@Composable
internal fun PickCategory(categories: List<String>, current: String, type: String, pick: (String) -> Unit,
    manage: () -> Unit, back: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = back)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CategoryPickerTitle("Pilih kategori", "Kembali ke formulir", back)
        CategoryPickerGrid(categories.map { it to it }, setOf(current), type) { key, _ -> pick(key) }
        EditorialButton("Kelola kategori", manage, Modifier.fillMaxWidth(), style = EditorialButtonStyle.Ghost,
            leadingIcon = Icons.Outlined.Category, testTag = "manage_categories_button")
    }
}

@Composable
internal fun CategoryPickerTitle(title: String, backLabel: String, back: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RoundAction(Icons.Outlined.ChevronLeft, backLabel, action = back)
        Text(title, style = MaterialTheme.typography.titleMedium, color = Ink)
    }
}

@Composable
internal fun CategoryPickerGrid(
    options: List<Pair<String, String>>,
    selectedKeys: Set<String>,
    type: String,
    managing: Boolean = false,
    onSelect: (String, Boolean) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val choices = remember(options, query) { options.filter { (_, label) -> label.contains(query.trim(), ignoreCase = true) } }
    val icons = LocalCategoryIcons.current
    val shape = RoundedCornerShape(15.dp)
    EditorialTextField(query, { query = it }, "Cari kategori", "category_search")
    Column(
        Modifier.fillMaxWidth().heightIn(max = 238.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (choices.isEmpty()) Text("Kategori tidak ditemukan", color = InkMuted)
        choices.chunked(3).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                line.forEach { (id, label) ->
                    val active = id in selectedKeys
                    Surface(
                        onClick = { onSelect(id, !active) },
                        modifier = Modifier.weight(1f).heightIn(min = 76.dp).then(
                            if (managing) Modifier.testTag("rename_category_button_" + label.lowercase(java.util.Locale.ROOT))
                            else Modifier.semantics { selected = active }),
                        shape = shape,
                        color = if (active) InputFill else CreamRaised,
                        border = if (active) BorderStroke(2.dp, BurntOrange) else null
                    ) {
                        Column(Modifier.padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            SymbolArt(icons[type to label] ?: defaultSymbol(label), Modifier.size(34.dp))
                            Text(label, style = MaterialTheme.typography.labelSmall, color = Ink, textAlign = TextAlign.Center,
                                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
                repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun SmallAction(icon:ImageVector,label:String,click:()->Unit) {
    Surface(onClick=click,shape=RoundedCornerShape(15.dp),color=InputFill,modifier=Modifier.size(46.dp)) {
        Box(contentAlignment=Alignment.Center){Icon(icon,label,Modifier.size(21.dp),tint=Ink)}
    }
}
