package com.example.ui.analysis

import com.example.data.FinancialRecord
import com.example.ui.chat.QuestionTarget
import com.example.ui.chat.questionDestination
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class CashFlowTest {
    private val month = YearMonth.of(2024, 2)
    private val zone = ZoneId.of("Asia/Jakarta")
    private val rows = (1..76).map {
        FinancialRecord(it, "Uji", it.toLong(), if (it % 2 == 0) "income" else "expense",
            "Kategori", month.atDay(if (it == 1) 1 else 29).atStartOfDay(zone).toInstant().toEpochMilli(), "")
    }

    @Test fun sameScaleAndExactMonthBoundaries() {
        val report = cashFlow(rows, Interval.MONTH, month, month.atEndOfMonth(), zone)
        assertEquals(5, report.groups.size)
        assertEquals(76, report.totals.records.size)
        assertEquals(75, report.groups.last().records.size)
        assertEquals(1482L, report.peak)
        assertEquals(1444L, report.expenses.single().expense)
        assertEquals(0L, report.groups[1].expense)
        assertEquals(7, cashFlow(rows.drop(1), Interval.WEEK, month, month.atEndOfMonth(), zone).groups.size)
        assertEquals(76, cashFlow(rows, Interval.ALL, month, month.atEndOfMonth(), zone).groups.single().records.size)
    }

    @Test fun localQuestionsNeverNeedInternet() {
        assertEquals(QuestionTarget.BALANCE, questionDestination("Berapa saldo saya?"))
        assertEquals(QuestionTarget.LAST_MONTH, questionDestination("Pengeluaran bulan lalu berapa?"))
        assertEquals(QuestionTarget.REPORT, questionDestination("Lihat laporan"))
        assertNull(questionDestination("Isi saldo 20 ribu"))
    }

    @Test fun exportIncludesBothMonthsOfNewYearWeek() {
        assertEquals(listOf(YearMonth.of(2026,12),YearMonth.of(2027,1)), weekMonths(LocalDate.of(2027,1,2)))
        assertEquals(listOf(month), weekMonths(month.atEndOfMonth()))
    }

    @Test fun draftUsesLocalDayInsteadOfMillis() {
        val date = LocalDate.of(2026,12,28)
        val local = ZoneId.systemDefault()
        val start = date.atStartOfDay(local).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(local).toInstant().toEpochMilli()
        assertTrue(com.example.ui.common.sameBookDay(start, end-1))
        assertFalse(com.example.ui.common.sameBookDay(start, end))
    }
}
