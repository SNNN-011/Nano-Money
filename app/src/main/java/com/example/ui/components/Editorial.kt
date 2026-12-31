package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import com.example.ui.theme.*
import com.example.ui.config.FormatUtils
import com.example.ui.theme.BezelHighlight
import com.example.ui.theme.BurntOrange
import com.example.ui.theme.CardCore
import com.example.ui.theme.CardVeil
import com.example.ui.theme.CornerRadius
import com.example.ui.theme.Cream
import com.example.ui.theme.CreamRaised
import com.example.ui.theme.EditorialTypography
import com.example.ui.theme.EyebrowTextStyle
import com.example.ui.theme.Hairline
import com.example.ui.theme.HairlineStrong
import com.example.ui.theme.Ink
import com.example.ui.theme.InkMuted
import com.example.ui.theme.LocalEditorialPalette
import com.example.ui.theme.SerifFamily
import com.example.ui.theme.Spacing
import com.example.ui.theme.StampTextStyle
import com.example.ui.theme.TagTextStyle

// Compat names keep feature code on the same tokens during migration.
@Composable
fun BezelCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = Spacing.card,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardCore).padding(contentPadding),
        content = content
    )
}

enum class EditorialButtonStyle { Filled, Ghost, Danger }

/**
 * Tombol pil (`.btn`). Varian [EditorialButtonStyle.Filled] memakai latar tinta
 * dengan chip panah krem di ujung kanan, persis tombol utama referensi.
 */
@Composable
fun EditorialButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: EditorialButtonStyle = EditorialButtonStyle.Filled,
    trailingArrow: Boolean = false,
    enabled: Boolean = true,
    accent: Color = Ink,
    testTag: String = "",
    /**
     * Lebar penuh dengan label di kiri dan chip panah di kanan, seperti
     * `.hero-actions .btn { width: 100%; justify-content: space-between }`
     * di referensi. Tanpa ini, tombol selebar layar menyisakan ruang kosong
     * besar di kanan label.
     */
    expanded: Boolean = false,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    val background = when (style) {
        EditorialButtonStyle.Filled -> if (accent == Ink) ActionFill else accent
        EditorialButtonStyle.Ghost -> InputFill
        EditorialButtonStyle.Danger -> DangerFill
    }
    val labelColor = when (style) {
        EditorialButtonStyle.Filled -> if (accent == Ink) ActionText else Cream
        EditorialButtonStyle.Ghost -> accent
        EditorialButtonStyle.Danger -> DangerInk
    }
    val icon = leadingIcon ?: Icons.Outlined.DeleteOutline.takeIf { style == EditorialButtonStyle.Danger }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) .965f else 1f, label = "Tekan")
    Row(
        modifier.then(if (expanded) Modifier.fillMaxWidth() else Modifier)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .alpha(if (enabled) 1f else .52f)
            .heightIn(min = 50.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(17.dp))
            .background(background)
            .clickable(interactionSource = interaction, indication = androidx.compose.foundation.LocalIndication.current,
                enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        val color = labelColor
        if (!enabled && text.endsWith("…")) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(17.dp), color = color, strokeWidth = 2.dp)
            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
        } else if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp), tint = color)
            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = color,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (trailingArrow) Icon(Icons.Outlined.ChevronRight, null, Modifier.padding(start = 8.dp).size(17.dp), tint = color)
    }
}

/**
 * Tautan pil seperti menu di referensi. Dipakai untuk pilihan filter yang
 * saling meniadakan; yang terpilih terisi tinta, yang lain hanya berbingkai.
 */
@Composable
fun EditorialPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Gaya teks label; default sama dengan pil nav di referensi. */
    textStyle: TextStyle? = null,
    /**
     * Jarak teks ke tepi pil. Dikecilkan kalau pil dibagi rata selebar baris,
     * supaya label terpanjang tidak turun baris di layar sempit.
     */
    contentPadding: Dp = 14.dp,
    testTag: String = ""
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(CornerRadius.pill))
            .heightIn(min = 48.dp).background(if (selected) Mango else InputFill)
            .then(
                if (selected) Modifier
                else Modifier.border(1.dp, Hairline, RoundedCornerShape(CornerRadius.pill))
            )
            .clickable { onClick() }
            .padding(horizontal = contentPadding, vertical = 8.dp)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = textStyle ?: MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Cocoa else InkMuted
        )
    }
}

/** Label mono kecil di atas sebuah blok. */
@Composable
fun Eyebrow(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = InkMuted
) {
    Text(text = text, modifier = modifier, style = EyebrowTextStyle, color = color)
}

/** Chip label berbingkai tipis. */
@Composable
fun Tag(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = InkMuted,
    borderColor: Color = HairlineStrong
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, borderColor, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp)
    ) {
        Text(text = text, style = TagTextStyle, color = color)
    }
}

/** Stempel kecil berbingkai di kaki kartu (`.slip-stamp`). */
@Composable
fun Stamp(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = InkMuted
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, color, RoundedCornerShape(4.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(text = text, style = StampTextStyle, color = color)
    }
}

/** Garis rambut pemisah (`1px solid --line`). */
@Composable
fun HairlineDivider(modifier: Modifier = Modifier, color: Color = Hairline) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color)
    )
}

/** Garis rambut putus-putus, seperti pemisah baris di `.slip-log`. */
@Composable
fun DashedDivider(modifier: Modifier = Modifier, color: Color = Hairline) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .drawBehind {
                drawLine(
                    color = color,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
                )
            }
    )
}

/** Bar progres tipis dengan jalur bergaris rambut. */
@Composable
fun EditorialProgress(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    track: Color = Hairline,
    testTag: String = ""
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(track)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(height)
                .clip(RoundedCornerShape(height / 2))
                .background(color)
                .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
        )
    }
}

/**
 * Dialog dengan isi bertipografi editorial.
 *
 * `MaterialTheme` yang dipasang di luar `Dialog` tidak menyeberang ke isi
 * dialog (dialog dikomposisi di jendela sendiri), jadi skala tipenya
 * dipasang di dalam lambda `Dialog` lewat komponen ini.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorialDialog(
    onDismissRequest: () -> Unit,
    dismissible: Boolean = true,
    scrimOpacity: Float = .36f,
    onSheetBack: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val canHide by androidx.compose.runtime.rememberUpdatedState(dismissible)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { canHide || it != androidx.compose.material3.SheetValue.Hidden })
    ModalBottomSheet(
        onDismissRequest = { if (canHide) onDismissRequest() },
        sheetState = state,
        containerColor = Cream, contentColor = Ink,
        scrimColor = Scrim.copy(alpha = scrimOpacity),
        properties = androidx.compose.material3.ModalBottomSheetProperties(
            shouldDismissOnBackPress = onSheetBack == null
        ),
        shape = RoundedCornerShape(topStart = 29.dp, topEnd = 29.dp)
    ) {
        // Prefer the dialog dispatcher while this window has input focus.
        val view = androidx.compose.ui.platform.LocalView.current
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        val owner = window?.callback as? androidx.activity.OnBackPressedDispatcherOwner
        val sheetContent: @Composable () -> Unit = {
            if (onSheetBack != null) androidx.activity.compose.BackHandler(onBack = onSheetBack)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.fillMaxWidth()) { content() }
            }
        }
        if (owner != null) {
            CompositionLocalProvider(androidx.activity.compose.LocalOnBackPressedDispatcherOwner provides owner,
                content = sheetContent)
        } else sheetContent()
    }
}

@Composable
fun EditorialDialogCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        shape = RoundedCornerShape(0.dp),
        colors = CardDefaults.cardColors(containerColor = Cream),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontFamily = SerifFamily,
                fontWeight = FontWeight.Medium,
                color = Ink
            )
            content()
        }
    }
}

// ── Isian ─────────────────────────────────────────────────────────────────────
// Dipakai bersama tab Chat (lembar konfirmasi AI) dan dialog-dialog editorial,
// supaya dua isian sejenis tidak pernah kelihatan beda bentuk.

// Tinggi baku kontrol editorial. Tanpa ini kotak isian Material tampil ~52 dp,
// jadi lebih jangkung dari pil jenis (34 dp) dan tombol (44 dp) di sebelahnya.
private val FieldHeight = 52.dp

/** Isian berlabel: label mono kecil di atas kolom isian. */
@Composable
fun LabeledField(
    label: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Eyebrow(text = label)
        content()
    }
}

/** Isian teks editorial: latar krem, bingkai rambut, fokus jingga. */
@Composable
fun EditorialTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    testTag: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    leadingIcon: ImageVector? = null,
    onClear: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(CornerRadius.md)
    var focused by remember { mutableStateOf(false) }

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink),
        cursorBrush = SolidColor(BurntOrange),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier
            .fillMaxWidth()
            // Kotaknya digambar sendiri, bukan OutlinedTextField: isian Material
            // punya tinggi bawaan 56 dp dan memotong baris teks kalau dipaksa
            // 44 dp. Bentuknya disamakan dengan TapField supaya isian teks dan
            // isian ketuk di form yang sama selalu tampil sama.
            .heightIn(min = FieldHeight)
            .clip(shape)
            // Latar isian memakai --bg-2 (CreamRaised), bukan latar halaman,
            // supaya kotaknya tetap terbaca saat form tidak dibungkus kartu.
            .background(InputFill)
            .border(1.dp, if (focused) BurntOrange else Color.Transparent, shape)
            .onFocusChanged { focused = it.isFocused }
            .padding(horizontal = Spacing.md, vertical = Spacing.sm)
            .testTag(testTag),
        decorationBox = { innerTextField ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (leadingIcon != null) {
                    Icon(leadingIcon, null, Modifier.size(20.dp), tint = InkMuted)
                    Spacer(Modifier.size(8.dp))
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(placeholder, color = InkMuted,
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    innerTextField()
                }
                if (value.isNotEmpty() && onClear != null) {
                    androidx.compose.material3.IconButton(onClear, Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.Close, "Hapus pencarian", Modifier.size(20.dp), tint = Ink)
                    }
                }
            }
        }
    )
}

/**
 * Isian nominal dalam kotak editorial yang sama dengan [EditorialTextField].
 *
 * [value] adalah digit mentah tanpa pemisah; tampilan dan kursor diurus di sini
 * memakai formatter yang sama dengan form transaksi, jadi menyunting di tengah
 * tidak melempar kursor ke ujung.
 */
@Composable
fun EditorialNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    testTag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prefix: String? = null,
    amountStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    onInvalid: () -> Unit = {}
) {
    val shape = RoundedCornerShape(CornerRadius.md)
    var focused by remember { mutableStateOf(false) }

    val initialText = FormatUtils.formatInputNumber(value)
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(initialText, TextRange(initialText.length)))
    }
    // Nilai bisa berubah dari luar (reset form / data AI), jadi sinkronkan hanya
    // bila berbeda; jangan sentuh kursor saat user sedang mengetik.
    LaunchedEffect(value) {
        val expected = FormatUtils.formatInputNumber(value)
        if (fieldValue.text != expected) {
            fieldValue = TextFieldValue(expected, TextRange(expected.length))
        }
    }

    BasicTextField(
        value = fieldValue,
        onValueChange = { raw ->
            val next = FormatUtils.formatAmountInput(raw, previous = fieldValue)
            if (next == null) {
                onValueChange("")
                onInvalid()
            } else {
                fieldValue = next
                onValueChange(FormatUtils.amountDigits(next.text))
            }
        },
        enabled = enabled,
        textStyle = amountStyle.copy(color = Ink),
        cursorBrush = SolidColor(BurntOrange),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = FieldHeight)
            .clip(shape)
            .background(InputFill)
            .border(1.dp, if (focused) BurntOrange else Color.Transparent, shape)
            .onFocusChanged { focused = it.isFocused }
            .padding(horizontal = Spacing.md, vertical = Spacing.sm)
            .testTag(testTag),
        decorationBox = { innerTextField ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (prefix != null) {
                    Text(prefix, Modifier.padding(end = 6.dp), color = InkMuted, style = amountStyle)
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (fieldValue.text.isEmpty()) {
                        Text(placeholder, color = InkMuted, style = amountStyle, maxLines = 1)
                    }
                    innerTextField()
                }
            }
        }
    )
}

/** Isian yang cuma bisa diketuk: buka daftar pilihan atau pemilih tanggal. */
@Composable
fun TapField(
    text: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    symbol: Int? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = FieldHeight)
            // Isian ketuk dulu 56 dp, jadi tampil lebih jangkung daripada
            // isian teks di form yang sama; sekarang dua-duanya 44 dp.
            .clip(RoundedCornerShape(CornerRadius.md))
            .background(InputFill)
            .border(1.dp, HairlineStrong, RoundedCornerShape(CornerRadius.md))
            .clickable(onClickLabel = text, onClick = onClick)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (symbol != null) SymbolArt(symbol, Modifier.padding(end=5.dp).size(22.dp),false)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = Ink,
            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = if (symbol != null) Icons.Outlined.ChevronRight else Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            tint = InkMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

/** Warna baku kolom isian editorial, dipakai semua isian. */
@Composable
fun editorialFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Ink,
    unfocusedTextColor = Ink,
    disabledTextColor = InkMuted,
    focusedPlaceholderColor = InkMuted,
    unfocusedPlaceholderColor = InkMuted,
    disabledPlaceholderColor = InkMuted,
    focusedBorderColor = BurntOrange,
    unfocusedBorderColor = HairlineStrong,
    disabledBorderColor = Hairline,
    focusedContainerColor = Cream,
    unfocusedContainerColor = Cream,
    disabledContainerColor = Cream,
    cursorColor = BurntOrange
)

/**
 * Baris sakelar: judul dan keterangan di kiri, [Switch] di kanan.
 *
 * Tab Simpan punya tiga sakelar (PIN, sinkronisasi Firestore, cadangan
 * otomatis). Ketiganya memakai baris ini supaya tidak ada satu pun yang
 * tampil beda dari yang lain.
 */
@Composable
fun EditorialToggleRow(
    title: String,
    subtitle: String = "",
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = ""
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Ink
            )
            // Keterangan opsional: tab Simpan hanya menampilkan status singkat,
            // penjelasan panjang ada di dialog (i) tiap bagian.
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Cream,
                checkedTrackColor = Ink,
                uncheckedThumbColor = CreamRaised,
                uncheckedTrackColor = HairlineStrong,
                uncheckedBorderColor = HairlineStrong
            ),
            modifier = if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier
        )
    }
}
