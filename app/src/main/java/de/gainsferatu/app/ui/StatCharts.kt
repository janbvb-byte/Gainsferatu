package de.gainsferatu.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.data.StatSpan
import de.gainsferatu.app.domain.Slot
import de.gainsferatu.app.domain.SlotValue
import de.gainsferatu.app.domain.WeekAdvice
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Breite der Zahlen rechts neben dem Verlauf. Sie wächst mit der Schrift. */
@Composable
private fun axisWidth(texts: List<String>): Dp {
    val measurer = rememberTextMeasurer()
    val style = axisStyle()
    return with(LocalDensity.current) { texts.maxOf { measurer.measure(it, style).size.width }.toDp() } + 14.dp
}

private fun axisStyle() = TextStyle(C.Leise, 13.sp, fontFamily = Barlow)

/** Runde Hilfslinien, die [low] bis [high] umschließen. */
internal fun ticks(low: Double, high: Double): List<Double> {
    val raw = ((high - low) / 3).coerceAtLeast(high * 0.004).coerceAtLeast(0.1)
    val base = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 5.0, 10.0).map { it * base }.first { it >= raw * 0.999 }
    val from = floor(low / step + 1e-9)
    val to = ceil(high / step - 1e-9).coerceAtLeast(from + 1)
    return generateSequence(from) { it + 1 }.takeWhile { it <= to }.map { it * step }.toList()
}

/** Nächster runder Wert für das obere Ende von Balken. */
internal fun roof(high: Double): Double {
    val base = 10.0.pow(floor(log10(high.coerceAtLeast(1.0))))
    return listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 8.0, 10.0).map { it * base }.first { it >= high - 1e-9 }
}

private fun slotName(slot: Slot) = if (slot.month) monthName(slot.from) else "Woche ab ${slot.from.dayOfMonth}. ${monthName(slot.from)}"

/** Tippen oder waagerecht ziehen wählt einen Punkt. Senkrecht scrollt weiter die Seite. */
private fun Modifier.pick(count: Int, right: Dp, onPick: (Int) -> Unit) = pointerInput(count, right) {
    fun index(x: Float) = (x / (size.width - right.toPx()) * count).toInt().coerceIn(0, count - 1)
    awaitEachGesture {
        val down = awaitFirstDown()
        var moved = false
        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
            change.consume()
            moved = true
        }
        if (drag != null) {
            onPick(index(drag.position.x))
            horizontalDrag(drag.id) {
                onPick(index(it.position.x))
                it.consume()
            }
        } else if (!moved && currentEvent.changes.all { !it.pressed && !it.isConsumed }) {
            onPick(index(down.position.x))
        }
    }
}

/** Kurve oder Balken über Wochen oder Monate, je nach [bars]. Berühren zeigt Datum und Wert. */
@Composable
internal fun StatChart(values: List<SlotValue>, span: StatSpan, bars: Boolean, goal: Boolean, name: String, text: (Double) -> String, height: Dp = 132.dp) {
    val known = values.filter { it.value != null }
    if (known.isEmpty() || (!bars && known.size < 2)) return
    var picked by remember(values) { mutableStateOf<Int?>(null) }
    val low = known.minOf { it.value!! }
    val high = known.maxOf { it.value!! }
    val lines = when {
        !bars -> ticks(low, high)
        goal -> generateSequence(0.0) { it + 10 }.takeWhile { it < maxOf(high, 20.0) + 10 }.toList()
        else -> listOf(0.0, roof(high))
    }
    val labels = lines.map(text)
    val right = axisWidth(labels)
    val measurer = rememberTextMeasurer()
    val style = axisStyle()
    val description = "$name, Verlauf von ${text(known.first().value!!)} auf ${text(known.last().value!!)}"
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(height).semantics { contentDescription = description }
                .pick(values.size, right) { i -> picked = i.takeIf { values[it].value != null } ?: known.minBy { k -> abs(values.indexOf(k) - i) }.let(values::indexOf) },
        ) {
            val width = size.width - right.toPx()
            val y0 = 8.dp.toPx()
            val y1 = size.height - 8.dp.toPx()
            val bottom = lines.first()
            val top = lines.last()
            fun y(v: Double) = (y1 - (v - bottom) / (top - bottom) * (y1 - y0)).toFloat()
            val each = width / values.size
            fun x(i: Int) = each * (i + 0.5f)
            if (goal) {
                val from = y(WeekAdvice.MANY_SETS.toDouble())
                drawRect(C.Knopf, Offset(0f, from), Size(width, y(WeekAdvice.FEW_SETS.toDouble()) - from))
            }
            lines.forEachIndexed { i, v ->
                if (!goal) drawLine(C.Bedien, Offset(0f, y(v)), Offset(width, y(v)), 1.dp.toPx())
                val label = measurer.measure(labels[i], style)
                drawText(label, topLeft = Offset(size.width - label.size.width, y(v) - label.size.height / 2))
            }
            if (bars) {
                val gap = minOf(2.dp.toPx(), each * 0.15f)
                val round = CornerRadius(minOf(3.dp.toPx(), each / 3))
                values.forEachIndexed { i, s ->
                    val v = s.value ?: return@forEachIndexed
                    val path = Path().apply { addRoundRect(RoundRect(Rect(each * i + gap / 2, y(v), each * (i + 1) - gap / 2, y1), topLeft = round, topRight = round)) }
                    drawPath(path, if (s.slot.deload) C.Blau else C.Lachs, if (picked == null || picked == i) 1f else 0.4f)
                }
            } else {
                val spots = values.mapIndexedNotNull { i, s -> s.value?.let { Triple(i, Offset(x(i), y(it)), s.slot.deload) } }
                val path = Path()
                spots.forEachIndexed { n, (_, o, _) -> if (n == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
                picked?.let { drawLine(C.Leise, Offset(x(it), y0), Offset(x(it), y1), 1.dp.toPx()) }
                drawPath(path, C.Lachs, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                fun dot(o: Offset, deload: Boolean, r: Dp) {
                    drawCircle(C.Karte, r.toPx() + 2.dp.toPx(), o)
                    drawCircle(if (deload) C.Blau else C.Lachs, r.toPx(), o)
                }
                spots.filter { it.third }.forEach { dot(it.second, true, 3.dp) }
                spots.last().let { dot(it.second, it.third, 4.dp) }
                spots.firstOrNull { it.first == picked }?.let { dot(it.second, it.third, 5.dp) }
            }
        }
        val at = picked
        val deloads = values.any { it.slot.deload && it.value != null }
        if (values.first().slot.month) {
            Row(Modifier.fillMaxWidth().padding(end = right)) {
                values.forEachIndexed { i, s ->
                    T(monthName(s.slot.from).take(1), Modifier.weight(1f), 13.sp, if (i == at) C.Text else C.Leise, align = TextAlign.Center, maxLines = 1)
                }
            }
        }
        when {
            at != null -> T(slotName(values[at].slot) + ": " + text(values[at].value!!) + if (values[at].slot.deload) ", Deload" else "", size = 13.sp)
            !values.first().slot.month -> Row(Modifier.fillMaxWidth().padding(end = right), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                T(span.since, size = 13.sp, color = C.Leise)
                if (deloads && !largeText()) DeloadKey()
                T(if (bars) "diese Woche" else "heute", size = 13.sp, color = C.Leise)
            }
        }
        if (deloads && largeText()) DeloadKey()
    }
}

@Composable
private fun DeloadKey() = Row(Modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    Box(Modifier.size(7.dp).background(C.Blau, CircleShape))
    T("Deload", size = 13.sp, color = C.Leise)
}

/** Waagerechter Anteil. [target] hebt den Rest bis zum Ziel leicht hervor. */
@Composable
internal fun ShareBar(share: Float, modifier: Modifier = Modifier, color: Color = C.Lachs, height: Dp = 6.dp, target: Float = 1f) =
    Canvas(modifier.fillMaxWidth().height(height)) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(C.Knopf, size = size, cornerRadius = round)
        if (target > 0) drawRoundRect(C.Bedien, size = Size(size.width * target.coerceAtMost(1f), size.height), cornerRadius = round)
        if (share > 0) drawRoundRect(color, size = Size((size.width * share.coerceAtMost(1f)).coerceAtLeast(size.height), size.height), cornerRadius = round)
    }
