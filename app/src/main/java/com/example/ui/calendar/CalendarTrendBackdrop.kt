package com.example.ui.calendar

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.example.ui.analysis.CalendarTrendBucket
import com.example.ui.theme.BurntOrange
import com.example.ui.theme.Cream

@Composable
private fun calendarIncomeColor(): Color =
    if (Cream.luminance() > 0.5f) Color(0xFF9D4764) else Color(0xFFE591A5)

@Composable
internal fun CalendarTrendBackdrop(
    trends: List<CalendarTrendBucket>,
    modifier: Modifier = Modifier
) {
    if (trends.isEmpty()) return
    val incomeColor = calendarIncomeColor()
    val expenseColor = BurntOrange

    Canvas(modifier) {
        val inset = 10.dp.toPx()
        val width = (size.width - inset * 2).coerceAtLeast(1f)
        val span = (size.height - inset * 2).coerceAtLeast(1f)
        val maxAmount = trends.maxOf { maxOf(it.income, it.expense) }.coerceAtLeast(1L)
        val step = width / (trends.size - 1).coerceAtLeast(1)

        fun at(index: Int, amount: Long): Offset {
            val x = if (trends.size == 1) size.width / 2 else inset + index * step
            val heightRatio = (amount.toDouble() / maxAmount).coerceIn(0.0, 1.0).toFloat()
            return Offset(x, size.height - inset - heightRatio * span)
        }

        if (trends.any { it.income > 0 }) {
            drawSeries(trends.mapIndexed { index, bucket -> at(index, bucket.income) }, incomeColor, dashed = true)
        }
        if (trends.any { it.expense > 0 }) {
            drawSeries(trends.mapIndexed { index, bucket -> at(index, bucket.expense) }, expenseColor, dashed = false)
        }
    }
}

@Composable
internal fun CalendarLegendStroke(income: Boolean, modifier: Modifier = Modifier) {
    val color = if (income) calendarIncomeColor() else BurntOrange
    Canvas(modifier) {
        drawLine(
            color = color.copy(alpha = 0.75f),
            start = Offset(0f, center.y),
            end = Offset(size.width, center.y),
            strokeWidth = 2.dp.toPx(),
            pathEffect = if (income) dashedStroke() else null
        )
    }
}

private fun DrawScope.dashedStroke() =
    PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))

private fun DrawScope.drawSeries(points: List<Offset>, color: Color, dashed: Boolean) {
    val line = color.copy(alpha = if (dashed) 0.43f else 0.48f)
    if (points.size == 1) {
        drawCircle(line, radius = 3.dp.toPx(), center = points.first())
        return
    }

    val path = Path()
    path.moveTo(points.first().x, points.first().y)
    points.zipWithNext().forEach { (from, to) ->
        val midX = (from.x + to.x) / 2
        path.cubicTo(midX, from.y, midX, to.y, to.x, to.y)
    }
    val area = Path().apply {
        addPath(path)
        lineTo(points.last().x, size.height)
        lineTo(points.first().x, size.height)
        close()
    }
    drawPath(area, color.copy(alpha = if (dashed) 0.06f else 0.10f))
    drawPath(
        path,
        line,
        style = Stroke(
            width = 2.dp.toPx(),
            cap = StrokeCap.Round,
            pathEffect = if (dashed) dashedStroke() else null
        )
    )
}
