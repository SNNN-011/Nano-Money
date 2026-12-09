package com.example.ui.analysis

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AnalysisRepository
import com.example.data.AppDatabase
import com.example.data.CategoryAggregation
import com.example.data.FinancialRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

internal data class CalendarTrendBucket(val income: Long, val expense: Long)

internal data class CalendarAnalysis(
    val period: AnalysisViewModel.PeriodFilter,
    val month: YearMonth? = null,
    val trends: List<CalendarTrendBucket> = emptyList(),
    val categories: List<CategoryAggregation> = emptyList(),
    val transactionCount: Int = 0
) {
    val expenseTotal: Long get() = categories.sumOf { it.totalAmount }
}

class AnalysisViewModel(
    application: Application,
    private val repository: AnalysisRepository
) : AndroidViewModel(application) {

    enum class PeriodFilter(val displayName: String) {
        THIS_MONTH("Bulan ini"),
        ALL_TIME("Semua bulan")
    }

    private val selectedPeriod = MutableStateFlow(PeriodFilter.THIS_MONTH)
    private val calendarMonth = MutableStateFlow(YearMonth.now())

    // Satu snapshot transaksi untuk grafik dan ringkasan, termasuk sewaktu periode diganti.
    internal val calendarAnalysis = combine(repository.getAllRecords(), selectedPeriod, calendarMonth) { records, period, visibleMonth ->
        val zone = ZoneId.systemDefault()
        val month = visibleMonth.takeIf { period == PeriodFilter.THIS_MONTH }
        val scopedRecords = month?.let {
            val start = it.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = it.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            records.filter { record -> record.date >= start && record.date < end }
        }
        buildCalendarAnalysis(scopedRecords ?: records, period, month, zone)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarAnalysis(PeriodFilter.THIS_MONTH, calendarMonth.value))

    fun setCalendarMonth(month: YearMonth) {
        calendarMonth.value = month
    }

    fun setPeriod(period: PeriodFilter) {
        selectedPeriod.value = period
    }

    companion object {
        fun provideFactory(application: Application): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(AnalysisViewModel::class.java)) {
                    val db = AppDatabase.getDatabase(application)
                    val repo = AnalysisRepository(db.analysisDao())
                    return AnalysisViewModel(application, repo) as T
                } else {
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
    }
}

internal fun buildCalendarAnalysis(
    records: List<FinancialRecord>,
    period: AnalysisViewModel.PeriodFilter,
    month: YearMonth?,
    zone: ZoneId
): CalendarAnalysis {
    val buckets = records.groupBy {
        val date = Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate()
        if (period == AnalysisViewModel.PeriodFilter.ALL_TIME) date.withDayOfMonth(1) else date
    }.toSortedMap()
    val trends = buckets.values.map { bucket ->
        CalendarTrendBucket(
            income = bucket.asSequence().filter { it.type == "income" }.sumOf { it.amount },
            expense = bucket.asSequence().filter { it.type == "expense" }.sumOf { it.amount }
        )
    }
    val categories = records.filter { it.type == "expense" }.groupBy { it.category }
        .map { (category, expenses) ->
            val total = expenses.sumOf { it.amount }
            CategoryAggregation(category, total, expenses.size, total.toDouble() / expenses.size)
        }
        .sortedWith(compareByDescending<CategoryAggregation> { it.totalAmount }.thenBy { it.category })
    return CalendarAnalysis(period, month, trends, categories, records.size)
}
