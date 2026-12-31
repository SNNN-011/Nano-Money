package com.example.ui.chat

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.semantics.*
import androidx.compose.animation.animateContentSize
import kotlinx.coroutines.launch
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.SolidColor
import com.example.data.remote.ExtractionResult
import com.example.ui.config.FormatUtils
import com.example.ui.home.CategoryArt
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale

// Draw one cached, low-contrast tile behind the list, independent of scrolling.
@Composable
internal fun Modifier.chatPaper(): Modifier {
    val ink = Ink.copy(alpha = .075f + .02f * LocalEditorial.night)
    return drawWithCache {
        val paths = listOf(
            "M37 21L56 29L45 56L41 50L35 52L32 46L26 48ZM39 30L49 34M37 35L44 38",
            "M128 94H163Q158 113 145 113Q132 113 128 94ZM138 116H153M149 93L161 78M155 93L168 83",
            "M30 166H64V188H30ZM30 166L57 159V166M64 174H55V181H64",
            "M92 58C88 67 110 64 106 57Q100 46 92 58ZM87 52a2 3 0 1 0 4 0a2 3 0 1 0-4 0M92 46a2 3 0 1 0 4 0a2 3 0 1 0-4 0M99 45a2 3 0 1 0 4 0a2 3 0 1 0-4 0M106 49a2 3 0 1 0 4 0a2 3 0 1 0-4 0"
        ).map { androidx.compose.ui.graphics.vector.PathParser().parsePathString(it).toPath() }
        val stroke = Stroke(1.6f)
        val unit = density
        val columns = (size.width / (210 * unit)).toInt()
        val rows = (size.height / (210 * unit)).toInt()
        onDrawBehind {
            scale(unit, unit, androidx.compose.ui.geometry.Offset.Zero) {
                for (y in 0..rows) for (x in 0..columns) translate(x * 210f, y * 210f) {
                    paths.forEach { drawPath(it, ink, style = stroke) }
                    translate(55f, 109f) { drawPath(paths.last(), ink, style = stroke) }
                }
            }
        }
    }
}
@Composable
internal fun ChatHeader(scrolled: Boolean, motion: PawMotion, event: Int, tap: () -> Unit,
    privacy: () -> Unit, settings: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("catbit_chat_display", 0) }
    var name by remember { mutableStateOf(prefs.getString("name", null) ?: "Catbit") }
    var rename by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        if (scrolled) Box(Modifier.matchParentSize().blur(6.dp).background(CreamRaised.copy(.85f)))
        Row(Modifier.fillMaxWidth().padding(18.dp, 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            RoundAction(Icons.Outlined.Menu, "Privasi Chat", action = privacy)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Teddy(motion, event, name, tap)
                Row(Modifier.heightIn(min = 40.dp).clip(CircleShape).clickable { rename = true }.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (name == "Catbit") Pillow(63.dp)
                    else Text(name, color = Ink, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    Icon(Icons.Outlined.Edit, "Ubah nama", Modifier.padding(start = 6.dp).size(14.dp), tint = InkMuted)
                }
            }
            RoundAction(Icons.Outlined.Settings, "Pengaturan", action = settings)
        }
    }
    if (rename) {
        var value by remember { mutableStateOf(name) }
        EditorialDialog({ rename = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SheetTitle("Nama di Chat") { rename = false }
                EditorialTextField(value, { if (it.length <= 20) value = it }, "Nama panggilan", "assistant_name")
                Text("Hanya tampil di Chat pada HP ini.", color = InkMuted)
                EditorialButton("Simpan", {
                    name = value.trim()
                    prefs.edit().putString("name", name).apply()
                    rename = false
                }, Modifier.fillMaxWidth(), enabled = value.isNotBlank())
                EditorialButton("Gunakan nama Catbit", { value = "Catbit" }, Modifier.fillMaxWidth(), style = EditorialButtonStyle.Ghost)
            }
        }
    }
}

@Composable
internal fun ChatComposer(text: String, change: (String) -> Unit, enabled: Boolean,
    attach: (() -> Unit)?, submit: () -> Unit, asking: Boolean) {
    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth().heightIn(min = 58.dp)
        .clip(RoundedCornerShape(29.dp)).background(InputFill).padding(5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton({ attach?.invoke() }, enabled = attach != null, modifier = Modifier.testTag("chat_receipt_button")) {
            Icon(Icons.Outlined.PhotoCamera, "Foto struk, perlu internet", tint = if (attach == null) InkMuted else Ink)
        }
        BasicTextField(text, change, Modifier.weight(1f).padding(horizontal = 6.dp).testTag("chat_input"),
            maxLines = 4, textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (enabled) submit() }), cursorBrush = SolidColor(Ink),
            decorationBox = { field ->
                if (text.isEmpty()) Text(if (asking) "Contoh, 15 ribu" else "Ketik transaksi…", color = InkMuted, style = MaterialTheme.typography.bodyMedium)
                field()
            })
        IconButton(submit, Modifier.clip(CircleShape).background(ActionFill).testTag("chat_send_button"),
            enabled = enabled && text.isNotBlank()) {
            Icon(Icons.AutoMirrored.Outlined.Send, "Kirim", tint = ActionText)
        }
    }
}

@Composable
internal fun Proposal(pending: ExtractionResult, status: ChatViewModel.ReviewState,
    edit: () -> Unit, cancel: (Boolean) -> Unit, save: () -> Unit) {
    val income = pending.type == "income" || pending.type.equals("pemasukan", true)
    var discard by remember(status.position) { mutableStateOf(false) }
    BezelCard(Modifier.animateContentSize().testTag("chat_proposal").semantics { liveRegion = LiveRegionMode.Polite }, 16.dp) {
        if (status.total <= 1) Text("Cek dulu", style = MaterialTheme.typography.labelLarge, color = Ink)
        if (status.total > 1) Text("${status.position} dari ${status.total}  ·  ${status.saved} tercatat",
            color = InkMuted, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            CategoryArt(pending.category.orEmpty(), pending.description.orEmpty(), type = if (income) "income" else "expense")
            Column(Modifier.padding(start = 12.dp)) {
                Text(pending.description.orEmpty(), color = Ink, style = MaterialTheme.typography.titleMedium)
                Text(pending.category.orEmpty() + " · " + FormatUtils.formatDate(pending.date ?: System.currentTimeMillis()),
                    color = InkMuted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text((if (income) "+" else "−") + rupiah(pending.amount ?: 0L), color = if (income) ForestGreen else Ink,
            style = MaterialTheme.typography.headlineMedium)
        if (status.checkDate) Text("Cek tanggal sebelum mencatat.", color = BurntOrange)
        status.failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status.total > 1) EditorialButton("Lewati", { cancel(false) }, enabled = !status.writing, style = EditorialButtonStyle.Ghost)
            else if (!status.writing) RoundAction(Icons.Outlined.Close, "Batal", fill = InputFill) { cancel(false) }
            EditorialButton("Ubah", edit, style = EditorialButtonStyle.Ghost, enabled = !status.writing)
            EditorialButton(when { status.writing -> "Menyimpan…"; status.failure != null -> "Coba lagi"; else -> "Catat" },
                save, Modifier.weight(1f), enabled = !status.writing, testTag = "confirm_yes_button")
        }
        if (status.total > status.position) {
            val count = status.total - status.position + 1
            if (!discard) EditorialButton("Pilihan lainnya", { discard = true }, enabled = !status.writing, style = EditorialButtonStyle.Ghost)
            else {
                Text("Buang $count transaksi yang belum dicatat? Catatan yang sudah disimpan tetap ada.")
                Row {
                    EditorialButton("Kembali", { discard = false }, style = EditorialButtonStyle.Ghost)
                    EditorialButton("Buang sisanya", { cancel(true) }, enabled = !status.writing, style = EditorialButtonStyle.Danger)
                }
            }
        }
    }
}

@Composable
internal fun PrivacyPanel(model: ChatViewModel, uid: String, version: Int, checking: Boolean,
    refresh: () -> Unit, grant: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var syncing by remember { mutableStateOf(false) }
    val pending = remember(version) { model.withdrawalPending(uid) }
    val revoke = remember(version) { model.canWithdraw(uid) }
    EditorialDialog(close) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SheetTitle("Privasi Chat", close)
            Text("Catbit membaca pesan di HP. Untuk bantuan lewat internet, kamu memilih pesan atau foto struk yang dikirim beserta nama kategori.")
            Text(when {
                pending -> "Pengiriman dari HP ini sudah dihentikan. Buka Chat saat online untuk menyelesaikan pencabutan."
                revoke -> "Izin aktif. Mencabut izin menghentikan pengiriman berikutnya. Data yang sudah diteruskan mungkin tetap diproses."
                checking -> "Memeriksa izin…"
                else -> "Kamu bisa tetap mengetik tanpa mengizinkan pengiriman."
            }, color = InkMuted)
            EditorialButton(when { syncing -> "Memeriksa…"; pending -> "Selesaikan pencabutan"; revoke -> "Cabut izin"; else -> "Tinjau izin" },
                {
                    if (!revoke) grant() else {
                        syncing = true
                        val blocked = model.blockCloud(uid)
                        refresh()
                        scope.launch {
                            try {
                                if (blocked) model.syncWithdrawal(uid)
                                else android.widget.Toast.makeText(context, "Izin belum bisa dicabut. Coba lagi.", android.widget.Toast.LENGTH_LONG).show()
                            } finally { syncing = false; refresh() }
                        }
                    }
                }, Modifier.fillMaxWidth().testTag("ai_cloud_consent_button"), enabled = !checking && !syncing)
            if (com.example.util.ReleasePrivacy.hasPrivacyPolicy) TextButton({ com.example.util.ReleasePrivacy.openPrivacyPolicy(context) }) {
                Text("Kebijakan privasi")
            }
        }
    }
}
