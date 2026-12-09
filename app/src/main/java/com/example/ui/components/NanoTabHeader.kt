package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BurntOrange
import com.example.ui.theme.EditorialTypography
import com.example.ui.theme.Hairline
import com.example.ui.theme.Ink
import com.example.ui.theme.Typography

@Composable
internal fun NanoTabHeader(title: String, action: (@Composable () -> Unit)? = null) {
    val accent = BurntOrange
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    buildAnnotatedString {
                        append("Nano ")
                        withStyle(SpanStyle(color = accent)) { append("Money") }
                    },
                    color = Ink,
                    style = Typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    title,
                    modifier = Modifier.semantics { heading() },
                    style = EditorialTypography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink
                )
            }
            action?.invoke()
        }
        HorizontalDivider(color = Hairline)
    }
}
