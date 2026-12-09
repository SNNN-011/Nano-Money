package com.example.ui.analysis

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.CategoryAggregation
import com.example.ui.components.HairlineDivider
import com.example.ui.config.FormatUtils
import com.example.ui.theme.*
import com.example.ui.util.CategoryIconMapper
import java.util.Locale

@Composable
internal fun PeriodFilterRow(
    selectedPeriod: AnalysisViewModel.PeriodFilter,
    onPeriodSelect: (AnalysisViewModel.PeriodFilter) -> Unit
) {
    Box(Modifier.fillMaxWidth().testTag("period_filter_row")) {
        Box(Modifier.align(Alignment.BottomCenter)) { HairlineDivider() }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            AnalysisViewModel.PeriodFilter.entries.forEach { period ->
                val selected = selectedPeriod == period
                Box(
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        .selectable(selected, role = Role.Tab) { onPeriodSelect(period) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        period.displayName,
                        modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.md),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        color = if (selected) Ink else InkMuted
                    )
                    if (selected) {
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.55f).height(3.dp).background(Ink))
                    }
                }
            }
        }
    }
}

@Composable
internal fun AnalysisTabContent(analysis: CalendarAnalysis) {
    val topCategory = analysis.categories.firstOrNull()?.category
    val expenseTotal = analysis.expenseTotal
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Text(
                "${analysis.transactionCount} transaksi",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Ink
            )
            Text(
                topCategory?.let { "Kategori terbesar · ${CategoryIconMapper.extractEmojiAndLabel(it).second}" }
                    ?: "Kategori terbesar · —",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End,
                color = Ink
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                "Rincian per kategori",
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                color = Ink
            )
            if (analysis.categories.isEmpty()) {
                Text("Belum ada pengeluaran di periode ini.", style = MaterialTheme.typography.bodyMedium, color = InkMuted)
            } else {
                val fontScale = LocalDensity.current.fontScale
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth >= 300.dp && fontScale <= 1.3f) 2 else 1
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        analysis.categories.chunked(columns).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                row.forEach { category ->
                                    CalendarCategoryCard(
                                        category = category,
                                        highlighted = category.category == topCategory,
                                        total = expenseTotal,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (row.size < columns) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarCategoryCard(
    category: CategoryAggregation,
    highlighted: Boolean,
    total: Long,
    modifier: Modifier
) {
    val percentage = if (total > 0) category.totalAmount.toDouble() * 100 / total else 0.0
    Surface(
        modifier = modifier.heightIn(min = 62.dp),
        shape = RoundedCornerShape(CornerRadius.sm),
        color = CardCore,
        border = BorderStroke(1.dp, if (highlighted) BurntOrange.copy(alpha = 0.55f) else Hairline)
    ) {
        Column(
            Modifier.background(if (highlighted) BurntOrange.copy(alpha = 0.12f) else Color.Transparent)
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    CategoryIconMapper.extractEmojiAndLabel(category.category).second,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                    color = Ink
                )
                Text(
                    String.format(Locale.forLanguageTag("id-ID"), "%.1f%%", percentage),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (highlighted) BurntOrange else InkMuted
                )
            }
            Text(
                FormatUtils.formatRupiah(category.totalAmount),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Ink
            )
        }
    }
}
