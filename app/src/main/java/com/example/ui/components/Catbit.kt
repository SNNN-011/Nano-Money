package com.example.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Surface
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

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import com.example.R
import com.example.ui.config.FormatUtils

fun rupiah(amount: Long) = FormatUtils.formatRupiah(amount).replace("Rp ", "Rp").replace("-","−")

@Composable
fun Pillow(width: Dp = 90.dp, color: Color = Ink) {
    Icon(painterResource(R.drawable.pillow_v4), "Catbit", Modifier.width(width).aspectRatio(10f / 3), tint = color)
}

@Composable
fun RoundAction(icon: ImageVector, label: String, modifier: Modifier = Modifier,
    fill: Color = CreamRaised, tint: Color = Ink, action: () -> Unit) {
    IconButton(action, modifier.size(48.dp), colors = IconButtonDefaults.iconButtonColors(containerColor = fill, contentColor = tint)) {
        Icon(icon, label, Modifier.size(22.dp))
    }
}

@Composable
fun PageTitle(title: String, settings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, color = Ink)
        RoundAction(Icons.Outlined.Settings, "Pengaturan", action = settings)
    }
}

@Composable
fun SheetTitle(text: String, close: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = Ink)
        RoundAction(Icons.Outlined.Close, "Tutup", fill = CreamRaised, action = close)
    }
}

@Composable
fun Segments(labels: List<String>, index: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(InputFill).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, label ->
            val active = i == index
            Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(17.dp))
                .background(if (active) Mango else Color.Transparent)
                .semantics { selected = active }.clickable(role = Role.RadioButton) { onPick(i) }
                .padding(horizontal = 4.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
                Text(label, color = if (active) Cocoa else Ink, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
fun ActionRow(title: String, detail: String?, icon: ImageVector, modifier: Modifier = Modifier,
    onClick: () -> Unit) =
    ActionRow(title, detail, icon, modifier, false, false, onClick)

@Composable
fun ActionRow(title: String, detail: String?, icon: ImageVector, modifier: Modifier = Modifier, categoryArt: Boolean, destructive: Boolean = false, onClick: () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 62.dp).clip(RoundedCornerShape(18.dp))
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if(categoryArt) SymbolArt(LocalCategoryIcons.current["expense" to title] ?: defaultSymbol(title))
        else ActionRowIcon(icon, destructive)
        Column(Modifier.weight(1f)) {
            Text(title, color = if (destructive) DangerInk else Ink, style = MaterialTheme.typography.labelLarge)
            if (!detail.isNullOrBlank()) Text(detail, color = InkMuted, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = InkMuted)
    }
}

@Composable
internal fun ActionRowIcon(icon: ImageVector, destructive: Boolean = false) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(40.dp)
            .background(if (destructive) DangerFill else InputFill, RoundedCornerShape(14.dp)).padding(9.dp),
        tint = if (destructive) DangerInk else Ink
    )
}

@Composable
internal fun CatbitChoice(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    detail: String? = null,
    multiSelect: Boolean = false
) {
    val shape = RoundedCornerShape(15.dp)
    val click = if (multiSelect) Modifier.toggleable(selected, role = Role.Checkbox) { onClick() }
        else Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
    Surface(
        modifier.clip(shape).then(click), shape = shape,
        color = if (selected) Mango.copy(alpha = .16f) else CreamRaised,
        border = BorderStroke(1.dp, if (selected) BurntOrange else Hairline)
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = if (icon == null) Arrangement.Center else Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) ActionRowIcon(icon)
            Column(horizontalAlignment = if (icon == null) Alignment.CenterHorizontally else Alignment.Start) {
                Text(text, color = Ink, style = MaterialTheme.typography.labelMedium,
                    textAlign = if (icon == null) TextAlign.Center else TextAlign.Start)
                if (detail != null) Text(detail, color = InkMuted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun DangerIcon(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    RoundAction(Icons.Outlined.DeleteOutline, label, modifier, DangerFill, DangerInk, onClick)
}

@Composable
fun motionEnabled(): Boolean {
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(android.animation.ValueAnimator.areAnimatorsEnabled()) }
    DisposableEffect(owner, context) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME)
                allowed = android.animation.ValueAnimator.areAnimatorsEnabled()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return allowed
}
