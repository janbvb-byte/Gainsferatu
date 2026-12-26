package de.gainsferatu.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

data class Point(val at: Long, val value: Double, val deload: Boolean = false)

private fun niceStep(range: Double): Double {
    val raw = (range / 2).coerceAtLeast(0.1)
    val base = 10.0.pow(floor(log10(raw)))
    return listOf(1.0, 2.0, 5.0, 10.0).map { it * base }.first { it >= raw }
}

/** Verlaufslinie mit wenigen Hilfslinien. Deload-Einheiten sind blau markiert. */
@Composable
fun LineChart(points: List<Point>, unit: String, height: Dp = 180.dp, label: Boolean = true) {
    if (points.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val low = points.minOf { it.value }
    val high = points.maxOf { it.value }
    val step = niceStep((high - low).coerceAtLeast(high * 0.04).coerceAtLeast(1.0))
    val bottom = floor(low / step) * step
    val top = ceil(high / step) * step
    val lines = generateSequence(bottom) { it + step }.takeWhile { it <= top + step / 100 }.toList()
    val from = points.first().at
    val to = points.last().at
    val description = "Verlauf von ${oneDigit(points.first().value)} auf ${oneDigit(points.last().value)} $unit"
    Column {
        Canvas(Modifier.fillMaxWidth().height(height).semantics { contentDescription = description }) {
            val left = 58.dp.toPx()
            val right = size.width - 8.dp.toPx()
            val y0 = 26.dp.toPx()
            val y1 = size.height - 12.dp.toPx()
            val span = (top - bottom).takeIf { it > 0 } ?: 1.0
            fun x(at: Long) = if (to == from) right else left + (right - left) * ((at - from).toFloat() / (to - from))
            fun y(v: Double) = (y1 - (v - bottom) / span * (y1 - y0)).toFloat()
            lines.forEach { v ->
                drawLine(C.Bedien, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
                val line = measurer.measure("${oneDigit(v)} $unit", TextStyle(C.Leise, 13.sp, fontFamily = Barlow))
                drawText(line, topLeft = Offset(0f, y(v) - line.size.height / 2))
            }
            val path = Path()
            points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.at), y(p.value)) else path.lineTo(x(p.at), y(p.value)) }
            drawPath(path, C.Lachs, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            points.filter { it.deload }.forEach { p ->
                drawCircle(C.Karte, 6.dp.toPx(), Offset(x(p.at), y(p.value)))
                drawCircle(C.Blau, 4.dp.toPx(), Offset(x(p.at), y(p.value)))
            }
            val last = points.last()
            val end = Offset(x(last.at), y(last.value))
            drawCircle(C.Karte, 6.dp.toPx(), end)
            drawCircle(if (last.deload) C.Blau else C.Lachs, 4.dp.toPx(), end)
            if (!label) return@Canvas
            val text = measurer.measure(
                "${oneDigit(last.value)} $unit",
                TextStyle(C.Text, 14.sp, FontWeight.SemiBold, fontFamily = Barlow),
            )
            drawText(text, topLeft = Offset(size.width - text.size.width, (end.y - text.size.height - 6.dp.toPx()).coerceAtLeast(0f)))
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            if (to != from) T(dayText(from), Modifier.padding(start = 58.dp), 13.sp, C.Leise)
            Spacer(Modifier.weight(1f))
            T(dayText(to), size = 13.sp, color = C.Leise)
        }
    }
}
