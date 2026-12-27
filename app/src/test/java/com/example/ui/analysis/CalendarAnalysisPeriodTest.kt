package com.example.ui.analysis

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AnalysisRepository
import com.example.data.AppDatabase
import com.example.data.FinancialRecord
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalendarAnalysisPeriodTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun ganti_periode_memperbarui_grafik_dan_ringkasan_tanpa_mengganti_bulan_kalender() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val viewModel = AnalysisViewModel(app, AnalysisRepository(db.analysisDao()))
        val month = YearMonth.of(2026, 12)
        val previous = month.minusMonths(1)
        val zone = ZoneId.systemDefault()
        var requested = AnalysisViewModel.PeriodFilter.THIS_MONTH
        fun record(ym: YearMonth, day: Int, category: String, amount: Long, type: String, deleted: Boolean = false) =
            FinancialRecord(
                description = category,
                amount = amount,
                type = type,
                category = category,
                date = ym.atDay(day).atStartOfDay(zone).toInstant().toEpochMilli(),
                notes = "",
                isDeleted = deleted,
                syncKey = "$ym-$day-$category"
            )

        // Switching periods now subscribes to a different Room query. Deliver
        // the IO result to viewModelScope on Robolectric's paused main looper.
        fun awaitPeriod(period: AnalysisViewModel.PeriodFilter, count: Int) {
            compose.waitUntil(5_000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                val state = viewModel.calendarAnalysis.value
                state.period == period && state.transactionCount == count
            }
            compose.waitForIdle()
        }

        try {
            runBlocking {
                db.financialRecordDao().insertAll(
                    listOf(
                        record(previous, 8, "Motor", 50_000L, "expense"),
                        record(previous, 9, "Bonus", 20_000L, "income"),
                        record(month, 3, "Makan", 18_000L, "expense"),
                        record(month, 4, "Gaji", 100_000L, "income"),
                        record(month, 5, "Sampah", 999_999L, "expense", deleted = true)
                    )
                )
                assertEquals(4, db.analysisDao().getAllRecords().first().size)
            }
            viewModel.setCalendarMonth(month)
            compose.setContent {
                MyApplicationTheme(darkTheme = false) {
                    val analysis by viewModel.calendarAnalysis.collectAsState()
                    Column {
                        PeriodFilterRow(analysis.period) {
                            requested = it
                            viewModel.setPeriod(it)
                        }
                        AnalysisTabContent(analysis)
                    }
                }
            }

            awaitPeriod(AnalysisViewModel.PeriodFilter.THIS_MONTH, 2)
            assertEquals(listOf(CalendarTrendBucket(0L, 18_000L), CalendarTrendBucket(100_000L, 0L)),
                viewModel.calendarAnalysis.value.trends)
            compose.onNodeWithText("Kategori terbesar · Makan").assertIsDisplayed()

            compose.onNodeWithText("Semua bulan").performClick()
            compose.runOnIdle { assertEquals(AnalysisViewModel.PeriodFilter.ALL_TIME, requested) }
            awaitPeriod(AnalysisViewModel.PeriodFilter.ALL_TIME, 4)
            val all = viewModel.calendarAnalysis.value
            assertEquals(listOf(CalendarTrendBucket(20_000L, 50_000L), CalendarTrendBucket(100_000L, 18_000L)), all.trends)
            assertEquals(listOf("Motor", "Makan"), all.categories.map { it.category })
            compose.onNodeWithText("Semua bulan").assertIsSelected()
            compose.onNodeWithText("Kategori terbesar · Motor").assertIsDisplayed()
            compose.onNodeWithText("4 transaksi").assertIsDisplayed()

            compose.onNodeWithText("Bulan ini").performClick()
            awaitPeriod(AnalysisViewModel.PeriodFilter.THIS_MONTH, 2)
            assertEquals(month, viewModel.calendarAnalysis.value.month)
            compose.onNodeWithText("Kategori terbesar · Makan").assertIsDisplayed()
        } finally {
            viewModel.viewModelScope.cancel()
            db.close()
        }
    }
}
