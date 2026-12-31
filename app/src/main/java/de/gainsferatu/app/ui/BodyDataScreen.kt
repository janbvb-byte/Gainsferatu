package de.gainsferatu.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.DayStat
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.domain.BodyTrend
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.TrendPoint
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Alles, was sich am Körper messen lässt. */
enum class BodyMetric(
    val label: String,
    val unit: String,
    val icon: String,
    val step: Double,
    val max: Double,
    val value: (Measurement) -> Double?,
    val with: (Measurement, Double?) -> Measurement,
) {
    GEWICHT("Gewicht", "kg", Icons.BODY, 0.1, 500.0, { it.kg }, { m, v -> m.copy(kg = v) }),
    MUSKELN("Muskeln", "kg", Icons.BODY, 0.1, 200.0, { it.muscleKg }, { m, v -> m.copy(muscleKg = v) }),
    FETT("Fett", "%", Icons.FLAME, 0.1, 100.0, { it.fatPct }, { m, v -> m.copy(fatPct = v) }),
    WASSER("Wasser", "%", Icons.BODY, 0.1, 100.0, { it.waterPct }, { m, v -> m.copy(waterPct = v) }),
    BAUCH("Bauch", "cm", Icons.TAPE, 0.5, 300.0, { it.belly }, { m, v -> m.copy(belly = v) }),
    BRUST("Brust", "cm", Icons.TAPE, 0.5, 300.0, { it.chest }, { m, v -> m.copy(chest = v) }),
    OBERARM("Oberarm", "cm", Icons.TAPE, 0.5, 100.0, { it.arm }, { m, v -> m.copy(arm = v) }),
    OBERSCHENKEL("Oberschenkel", "cm", Icons.TAPE, 0.5, 200.0, { it.thigh }, { m, v -> m.copy(thigh = v) }),
}

private val spans = listOf("30 Tage" to 30, "90 Tage" to 90, "Jahr" to 365)

@Composable
fun BodyDataScreen(vm: AppViewModel) {
    val data = vm.data
    var index by rememberSaveable { mutableIntStateOf(1) }
    val days = spans[index].second
    val today = LocalDate.now().toEpochDay()
    Page(
        "Körperdaten",
        onBack = { vm.back() },
        action = { IconButton(Icons.PLUS, "Messung eintragen", color = C.Rot, tint = Color.White) { vm.open(Screen.Measure()) } },
        gap = 16.dp,
    ) {
        Segmented(spans.map { it.first }, index) { index = it }
        if (vm.scale.paired) {
            ScaleRow(vm)
        } else {
            SmallButton("Waage verbinden", Modifier.fillMaxWidth()) { vm.open(Screen.Scale) }
        }
        WeightCard(vm, days, today)
        val rows = remember(data.measurements) { BodyMetric.entries.drop(1).map { it to BodyTrend.daily(data.measurements, it.value) }.filter { it.second.isNotEmpty() } }
        if (rows.isNotEmpty()) {
            Card(bottom = 12.dp) {
                ChangeHead("Körper")
                rows.forEach { (m, points) -> ValueRow(m.icon, m.label, "${oneDigit(points.last().value)} ${m.unit}", BodyTrend.change(points, days, today)?.let(::signed)) }
            }
        }
        Recovery(data.days.filter { it.day > today - days })
        val all = remember(data.measurements) { data.measurements.sortedByDescending { it.at } }
        var shown by rememberSaveable { mutableIntStateOf(5) }
        if (all.isNotEmpty()) {
            Card(bottom = 12.dp) {
                Heading("Alle Messungen", Modifier.padding(bottom = 8.dp))
                all.take(shown).forEach { m ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClickLabel = "Messung ändern") { vm.open(Screen.Measure(m.id)) }.padding(vertical = 6.dp),
                        Arrangement.spacedBy(12.dp),
                        Alignment.CenterVertically,
                    ) {
                        Column(Modifier.widthIn(min = 92.dp)) {
                            T(dayText(m.at), size = 15.sp)
                            T(m.source.label, size = 13.sp, color = C.Leise)
                        }
                        Num(
                            BodyMetric.entries.mapNotNull { x -> x.value(m)?.let { "${if (x == BodyMetric.GEWICHT) "" else x.label + " "}${oneDigit(it)} ${x.unit}" } }.joinToString(", "),
                            Modifier.weight(1f), 17.sp, align = TextAlign.End, maxLines = 4,
                        )
                    }
                }
            }
            if (all.size > shown) SmallButton("Mehr zeigen", Modifier.fillMaxWidth()) { shown += 30 }
        } else {
            Tip("Trag dein Gewicht ein. Ab sieben Messungen zeige ich dir den Trend.")
        }
    }
}

@Composable
private fun WeightCard(vm: AppViewModel, days: Int, today: Long) {
    val points = remember(vm.data.measurements) { BodyTrend.daily(vm.data.measurements) { it.kg } }
    if (points.isEmpty()) return
    val trend = remember(points) { BodyTrend.trend(points) }
    Card(gap = 16.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                T(if (trend.isEmpty()) "Gewicht" else "Gewicht im Trend", size = 15.sp, color = C.Leise)
                Amount(oneDigit(trend.ifEmpty { points }.last().value), "kg", 52.sp, unitSize = 20.sp)
            }
            BodyTrend.perWeek(trend)?.let { perWeek ->
                Column(horizontalAlignment = Alignment.End) {
                    Num(signed(perWeek).ifEmpty { "±0" }, size = 26.sp, weight = FontWeight.SemiBold)
                    T("kg pro Woche", size = 14.sp, color = C.Leise)
                }
            }
        }
        val from = today - days
        val dots = points.filter { it.day >= from }
        val line = trend.filter { it.day >= from }
        if (dots.isEmpty()) {
            T("In diesem Zeitraum gibt es keine Messung.", size = 15.sp, color = C.Leise)
            return@Card
        }
        WeightChart(dots, line, from, today)
        Row(Modifier.fillMaxWidth().padding(end = 36.dp)) {
            T(if (days == 365) "vor einem Jahr" else "vor $days Tagen", Modifier.weight(1f), 13.sp, C.Leise)
            T("heute", size = 13.sp, color = C.Leise)
        }
        if (trend.isEmpty()) {
            T("Der Trend kommt ab ${BodyTrend.MIN_VALUES} Messungen.", size = 14.sp, color = C.Leise)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Legend("Trend") { Box(Modifier.size(14.dp, 3.dp).background(C.Lachs, RoundedCornerShape(2.dp))) }
                Legend("Messung") { Box(Modifier.size(6.dp).background(C.Grund, CircleShape)) }
            }
        }
    }
}

@Composable
private fun Legend(text: String, sign: @Composable () -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    sign()
    T(text, size = 13.sp, color = C.Leise)
}

/** Einzelne Messungen als Punkte, der Trend als Linie davor. */
@Composable
private fun WeightChart(dots: List<TrendPoint>, line: List<TrendPoint>, from: Long, to: Long) {
    val measurer = rememberTextMeasurer()
    val values = (dots + line).map { it.value }
    // Drei Hilfslinien mit ganzen Kilogramm, damit kleine Schwankungen nicht dramatisch aussehen.
    val bottom = floor(values.min()).toInt()
    val step = ceil((values.max() - bottom) / 2).coerceAtLeast(1.0).toInt()
    val marks = listOf(bottom, bottom + step, bottom + 2 * step)
    Canvas(Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = "Gewicht von ${oneDigit(dots.first().value)} auf ${oneDigit(dots.last().value)} kg" }) {
        val edge = 8.dp.toPx()
        val right = size.width - 36.dp.toPx()
        fun x(day: Long) = 2.dp.toPx() + (right - 8.dp.toPx()) * (day - from) / (to - from)
        fun y(v: Double) = (size.height - edge - (v - marks.first()) / (marks.last() - marks.first()) * (size.height - 2 * edge)).toFloat()
        marks.forEach { m ->
            drawLine(C.Bedien, Offset(0f, y(m.toDouble())), Offset(right, y(m.toDouble())), 1.dp.toPx())
            val text = measurer.measure("$m", TextStyle(C.Leise, 13.sp, fontFamily = Barlow))
            drawText(text, topLeft = Offset(size.width - text.size.width, y(m.toDouble()) - text.size.height / 2))
        }
        dots.forEach { drawCircle(C.Grund, (if (line.isEmpty()) 3.5.dp else 2.dp).toPx(), Offset(x(it.day), y(it.value))) }
        if (line.isEmpty()) return@Canvas
        val path = Path()
        line.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.day), y(p.value)) else path.lineTo(x(p.day), y(p.value)) }
        drawPath(path, C.Lachs, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val end = Offset(x(line.last().day), y(line.last().value))
        drawCircle(C.Karte, 6.dp.toPx(), end)
        drawCircle(C.Lachs, 4.dp.toPx(), end)
    }
}

@Composable
private fun ChangeHead(title: String) = Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Heading(title, Modifier.weight(1f))
    T("Änderung", size = 14.sp, color = C.Leise)
}

@Composable
private fun ValueRow(icon: String, label: String, value: String, change: String?) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    LineIcon(icon, 20.dp, C.Leise)
    T(label, Modifier.weight(1f))
    Num(value, size = 21.sp, weight = FontWeight.SemiBold)
    Num(change.orEmpty(), Modifier.width(44.dp), 17.sp, C.Leise, align = TextAlign.End)
}

/** Schnitt der Nächte im Zeitraum. Rechts die letzte Woche gegen die erste. */
@Composable
private fun Recovery(days: List<DayStat>) {
    val pulse = days.mapNotNull { it.sleepPulse?.toDouble() }
    val sleep = days.mapNotNull { it.sleepMin?.toDouble() }
    val vo2 = days.mapNotNull { it.vo2max }
    if (pulse.isEmpty() && sleep.isEmpty() && vo2.isEmpty()) return
    Card(bottom = 12.dp) {
        ChangeHead("Erholung")
        if (pulse.isNotEmpty()) ValueRow(Icons.HEART, "Puls im Schlaf", "${pulse.average().roundToInt()}", BodyTrend.weekChange(pulse)?.let(::signed))
        if (vo2.isNotEmpty()) ValueRow(Icons.PULSE, "VO₂max", oneDigit(vo2.last()), if (vo2.size > 1) signed(vo2.last() - vo2.first()) else null)
        if (sleep.isNotEmpty()) ValueRow(Icons.MOON, "Schlaf", "${clockHours(sleep.average().roundToInt() * 60L)} h", BodyTrend.weekChange(sleep)?.roundToInt()?.takeIf { it != 0 }?.let { (if (it < 0) "−" else "+") + clockHours(abs(it) * 60L) })
    }
}

// ---- Messung ----

/** Neue Messung oder eine alte ändern. Bei einer neuen zählen nur Werte, die man anfasst. */
@Composable
fun MeasureScreen(vm: AppViewModel, id: String?) {
    val old = remember(id) { vm.data.measurements.firstOrNull { it.id == id } }
    var entered by remember { mutableStateOf(BodyMetric.entries.mapNotNull { m -> old?.let(m.value)?.let { m to it } }.toMap()) }
    val known = remember {
        BodyMetric.entries.associateWith { m -> vm.data.measurements.filter { m.value(it) != null }.maxByOrNull { it.at } }
    }

    fun set(m: BodyMetric, value: Double) {
        entered = entered + (m to ((value * 10).roundToInt() / 10.0).coerceIn(m.step, m.max))
    }

    @Composable
    fun Line(m: BodyMetric) {
        val last = known[m]
        val value = entered[m] ?: last?.let(m.value)?.takeIf { old == null }
        val type = {
            vm.sheet = {
                NumberSheet(m.label, m.unit, value?.let(::oneDigit).orEmpty()) {
                    if (it > 0) set(m, it)
                    vm.sheet = null
                }
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(m.label, weight = FontWeight.Medium, maxLines = 1)
                val note = when {
                    old != null -> null
                    m in entered -> "neu"
                    last == null -> null
                    last.source == Source.MANUELL -> ago(Rules.date(last.at))
                    last.source == Source.HEALTH -> "aus Health Connect"
                    else -> "von der ${last.source.label}"
                }
                if (note != null) T(note, size = 13.sp, color = C.Leise, maxLines = 1)
            }
            if (value == null) {
                SmallButton("Eintragen", size = 15.sp, height = 48.dp, onClick = type)
                return@Row
            }
            IconButton(Icons.MINUS, "${m.label} verringern", color = C.Bedien) { set(m, value - m.step) }
            Box(
                Modifier.width(88.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "${m.label} eintippen", onClick = type),
                Alignment.Center,
            ) { Amount(oneDigit(value), m.unit, 24.sp, color = if (m in entered) C.Text else C.Leise) }
            IconButton(Icons.PLUS, "${m.label} erhöhen", color = C.Bedien) { set(m, value + m.step) }
        }
    }

    Page(
        "Messung",
        onBack = { vm.back() },
        action = old?.let {
            {
                IconButton(Icons.TRASH, "Messung löschen") {
                    vm.back()
                    vm.deleteMeasurement(it)
                }
            }
        },
        bottom = {
            BigButton("Speichern", enabled = entered.isNotEmpty()) {
                val base = old ?: Measurement(at = System.currentTimeMillis())
                vm.saveMeasurement(BodyMetric.entries.fold(base) { m, x -> x.with(m, entered[x]) }.copy(source = Source.MANUELL))
                vm.back()
            }
        },
        gap = 16.dp,
    ) {
        if (old != null) T("${dayText(old.at)}, ${old.source.label}", size = 15.sp, color = C.Leise)
        Card(gap = 4.dp, vertical = 16.dp) { listOf(BodyMetric.GEWICHT, BodyMetric.FETT, BodyMetric.MUSKELN, BodyMetric.WASSER).forEach { Line(it) } }
        Card(gap = 4.dp, vertical = 16.dp) {
            Heading("Maße", Modifier.padding(top = 4.dp, bottom = 4.dp))
            BodyMetric.entries.drop(4).forEach { Line(it) }
        }
    }
}
