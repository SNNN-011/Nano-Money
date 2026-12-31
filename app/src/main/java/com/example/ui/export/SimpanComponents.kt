package com.example.ui.export

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ActionRowIcon
import com.example.ui.theme.*
import com.example.ui.theme.Typography

internal enum class SimpanPage(val title: String) {
    OVERVIEW("Pengaturan"),
    PERIOD("Periode laporan"),
    CLOUD("Sinkronisasi"),
    DRIVE("Cadangan"),
    TRASH("Sampah")
}

@Composable
internal fun SimpanHeading(text: String, size: Int = 22) {
    Text(
        text = text,
        modifier = Modifier.semantics { heading() },
        color = Ink,
        fontFamily = SerifFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = size.sp,
        lineHeight = (size + 6).sp
    )
}

@Composable
internal fun SimpanDetailHeader(title: String, parent: String = "Pengaturan", onBack: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onBack, modifier = Modifier.testTag("account_detail_back"), contentPadding = PaddingValues(horizontal = 4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = Ink)
            Spacer(Modifier.width(8.dp))
            Text(parent, color = InkMuted, style = Typography.bodyMedium)
        }
        SimpanHeading(title, size = 30)
        HorizontalDivider(color = Hairline)
    }
}

@Composable
internal fun SimpanPanel(
    modifier: Modifier = Modifier,
    tinted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (tinted) LocalEditorial.cardCore else CreamRaised,
        contentColor = Ink,
        border = if (tinted) null else BorderStroke(1.dp, Hairline)
    ) {
        Column(content = content)
    }
}

@Composable
internal fun SimpanRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    labelAboveTitle: String? = null,
    trailingIcon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    supportingContent: @Composable (() -> Unit)? = null
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        color = androidx.compose.ui.graphics.Color.Transparent,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.heightIn(min = 62.dp).padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ActionRowIcon(icon)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (labelAboveTitle != null) Text(labelAboveTitle, style = Typography.bodySmall, color = InkMuted)
                Text(title, style = MaterialTheme.typography.labelLarge, color = Ink)
                if (subtitle != null) Text(subtitle, style = Typography.bodySmall, color = InkMuted)
                supportingContent?.invoke()
            }
            Icon(trailingIcon, contentDescription = null, tint = InkMuted, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun SimpanStatus(text: String, active: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (active) Box(Modifier.size(8.dp).background(ForestGreen, CircleShape))
        Text(text, color = InkMuted, style = Typography.bodySmall)
    }
}

@Composable
internal fun SimpanAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    primary: Boolean = true
) {
    com.example.ui.components.EditorialButton(
        text, onClick, modifier.fillMaxWidth(),
        style = if (primary) com.example.ui.components.EditorialButtonStyle.Filled
            else com.example.ui.components.EditorialButtonStyle.Ghost,
        enabled = enabled, leadingIcon = icon
    )
}

@Composable
internal fun SimpanSwitch(checked: Boolean, modifier: Modifier = Modifier) {
    Switch(
        checked = checked,
        onCheckedChange = null,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedTrackColor = Ink,
            checkedThumbColor = Cream,
            uncheckedTrackColor = HairlineStrong,
            uncheckedThumbColor = CreamRaised,
            uncheckedBorderColor = HairlineStrong
        )
    )
}

@Composable
internal fun SimpanToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 62.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) ActionRowIcon(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = Ink, style = MaterialTheme.typography.labelLarge)
            if (subtitle != null) Text(subtitle, color = InkMuted, style = Typography.bodySmall)
        }
        SimpanSwitch(checked)
    }
}
