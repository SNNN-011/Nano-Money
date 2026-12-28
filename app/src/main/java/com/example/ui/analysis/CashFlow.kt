package com.example.ui.analysis

import com.example.data.AnalysisRepository
import com.example.data.FinancialRecord
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

internal enum class Interval { MONTH, WEEK, ALL }

internal data class FlowGroup(val label: String, val caption: String, val records: List<FinancialRecord>) {
    val income = records.sumOf { if (it.type == "income") it.amount else 0L }
    val expense = records.sumOf { if (it.type == "expense") it.amount else 0L }
}

internal data class CashFlow(val totals: FlowGroup, val groups: List<FlowGroup>, val expenses: List<FlowGroup>) {
    val peak = groups.maxOfOrNull { maxOf(it.income, it.expense) }?.coerceAtLeast(1) ?: 1L
}

internal val indonesia = Locale.forLanguageTag("id-ID")
internal val monthFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", indonesia)
private val shortMonth = DateTimeFormatter.ofPattern("MMM yy", indonesia)
private val fullDate = DateTimeFormatter.ofPattern("d MMMM yyyy", indonesia)

// Compute totals, chart and drill-down from one Room emission, outside composition.
internal fun cashFlow(rows: List<FinancialRecord>, interval: Interval, month: YearMonth,
    end: LocalDate, zone: ZoneId): CashFlow {
    fun date(row: FinancialRecord) = Instant.ofEpochMilli(row.date).atZone(zone).toLocalDate()
    val groups = when (interval) {
        Interval.ALL -> rows.groupBy { YearMonth.from(date(it)) }.toSortedMap().map { (m, data) ->
            FlowGroup(m.format(shortMonth), m.format(monthFormat), data)
        }
        Interval.WEEK -> {
            val byDay = rows.groupBy { date(it) }
            (6L downTo 0L).map {
                val d = end.minusDays(it)
                FlowGroup(d.dayOfMonth.toString(), d.format(fullDate), byDay[d].orEmpty())
            }
        }
        Interval.MONTH -> {
            val byWeek = rows.groupBy { (date(it).dayOfMonth - 1) / 7 }
            (1..month.lengthOfMonth() step 7).map {
                val label = "$it–${minOf(it + 6, month.lengthOfMonth())}"
                FlowGroup(label, "$label ${month.format(monthFormat)}", byWeek[(it - 1) / 7].orEmpty())
            }
        }
    }
    val categories = rows.asSequence().filter { it.type == "expense" }.groupBy { it.category }
        .map { FlowGroup(it.key, it.key, it.value) }.sortedByDescending { it.expense }
    return CashFlow(FlowGroup("", "", rows), groups, categories)
}

internal fun AnalysisRepository.observeCashFlow(interval: Interval, month: YearMonth, end: LocalDate, names: Map<String,String> = emptyMap()): Flow<CashFlow> {
    val zone = ZoneId.systemDefault()
    fun LocalDate.start() = atStartOfDay(zone).toInstant().toEpochMilli()
    val source = when (interval) {
        Interval.ALL -> getAllRecords()
        Interval.MONTH -> getRecordsInRange(month.atDay(1).start(), month.plusMonths(1).atDay(1).start() - 1)
        Interval.WEEK -> getRecordsInRange(end.minusDays(6).start(), end.plusDays(1).start() - 1)
    }
    return source.map { records ->
        val resolved = records.map { row ->
            val label = names[row.categoryId]
            if (label == null || label == row.category) row else row.copy(category = label)
        }
        cashFlow(resolved, interval, month, end, zone)
    }.flowOn(Dispatchers.Default)
}
