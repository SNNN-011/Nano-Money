package com.example.ui.calendar

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.analysis.DailyAggregation
import com.example.ui.theme.BurntOrange
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.Ink

/**
 * Dua garis yang saling menindih di belakang grid kalender.
 *
 * Pengeluaran jingga, pemasukan hijau. Sengaja redup (alpha rendah) dan tanpa
 * label: fungsinya memberi bentuk di belakang tanggal, bukan elemen bacaan
 * utama. Angka dan tanggal tetap di atasnya.
 */
@Composable
fun CalendarTrendBackdrop(
    expenseTrends: List<DailyAggregation>,
    incomeTrends: List<DailyAggregation>,
    modifier: Modifier = Modifier
) {
    if (expenseTrends.isEmpty() && incomeTrends.isEmpty()) return

    // Palet dibaca di sini (composable), bukan di dalam Canvas yang bukan scope
    // composable, supaya garis ikut berganti warna saat tema berubah.
    val incomeColor = ForestGreen
    val expenseColor = BurntOrange
    val pointColor = Ink

    // Satu keranjang tanggal gabungan untuk kedua garis, dihitung sekali per
    // data berubah. Tiap seri hanya berisi hari yang punya nominalnya sendiri,
    // jadi kalau posisi x diambil dari indeks per seri, kedua garis bergeser
    // saat jumlah titiknya berbeda.
    val bucketDates = remember(expenseTrends, incomeTrends) {
        (expenseTrends + incomeTrends)
            .groupBy { it.dateString }
            .mapValues { (_, items) -> items.minOf { it.dateMs } }
            .entries
            .sortedBy { it.value }
            .map { it.key }
    }
    val bucketIndex = remember(bucketDates) {
        bucketDates.withIndex().associate { (index, date) -> date to index }
    }

    Canvas(modifier = modifier) {
        // Inset dalam dp, bukan piksel mentah: 6 px di layar padat hampir
        // tidak terlihat dan garis menempel ke tepi.
        val leftInset = 6.dp.toPx()
        val bottomInset = 4.dp.toPx()
        val usableWidth = (size.width - leftInset * 2).coerceAtLeast(1f)
        val usableHeight = (size.height - bottomInset * 2).coerceAtLeast(1f)

        // Skala dipakai bersama dua garis supaya perbandingannya jujur: kalau
        // masing-masing dinormalkan sendiri, pendapatan selalu terlihat lebih tinggi
        // dari pengeluaran padahal tidak.
        val maxAmount = maxOf(
            expenseTrends.maxOfOrNull { it.totalAmount } ?: 0L,
            incomeTrends.maxOfOrNull { it.totalAmount } ?: 0L
        ).toFloat().coerceAtLeast(1f)

        val bucketCount = bucketDates.size.coerceAtLeast(1)

        val pointsFor: (List<DailyAggregation>) -> List<Offset> = { trends ->
            trends.map { agg ->
                val index = bucketIndex[agg.dateString] ?: 0
                val x = if (bucketCount == 1) {
                    leftInset + usableWidth / 2f
                } else {
                    leftInset + usableWidth * index / (bucketCount - 1).toFloat()
                }
                val y = size.height - bottomInset -
                    (agg.totalAmount.toFloat() / maxAmount) * usableHeight
                Offset(x, y)
            }
        }

        drawSeries(pointsFor(incomeTrends), incomeColor, 0.22f, 0.08f)
        // Pengeluaran digambar belakangan supaya tidak tertutup garis pemasukan.
        drawSeries(pointsFor(expenseTrends), expenseColor, 0.28f, 0.10f)

        // Poin penanda hanya bila jumlahnya masih terbaca; mode "Semua Bulan"
        // bisa punya banyak titik dan akan berubah jadi kotak padat.
        if (bucketCount in 2..40) {
            pointsFor(expenseTrends).forEach { point ->
                drawCircle(color = pointColor.copy(alpha = 0.22f), radius = 2.dp.toPx(), center = point)
            }
            pointsFor(incomeTrends).forEach { point ->
                drawCircle(color = pointColor.copy(alpha = 0.16f), radius = 2.dp.toPx(), center = point)
            }
        }
    }
}

/** Menggambar satu garis beserta areanya, dengan warna dan tingkat transparansi sendiri. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSeries(
    points: List<Offset>,
    color: Color,
    lineAlpha: Float,
    fillAlpha: Float
) {
    if (points.isEmpty()) return

    if (points.size > 1) {
        val path = Path()
        path.moveTo(points.first().x, points.first().y)
        for (i in 0 until points.size - 1) {
            val p0 = points[i]
            val p1 = points[i + 1]
            val cx = (p0.x + p1.x) / 2
            path.cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
        }

        val fillPath = Path()
        fillPath.addPath(path)
        fillPath.lineTo(points.last().x, size.height)
        fillPath.lineTo(points.first().x, size.height)
        fillPath.close()

        drawPath(path = fillPath, color = color.copy(alpha = fillAlpha))
        drawPath(
            path = path,
            color = color.copy(alpha = lineAlpha),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    } else {
        drawCircle(color = color.copy(alpha = lineAlpha), radius = 3.dp.toPx(), center = points.first())
    }
}
