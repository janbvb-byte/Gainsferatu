package de.gainsferatu.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.domain.StepBar
import de.gainsferatu.app.domain.StepStats
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

private val weekdays = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")

/** Schritte über 7 Tage, 30 Tage oder ein Jahr. Antippen zeigt einen Tag oder Monat. */
@Composable
fun StepsScreen(vm: AppViewModel) {
    val data = vm.data
    val now = remember { System.currentTimeMillis() }
    var index by rememberSaveable { mutableIntStateOf(1) }
    var picked by remember(index) { mutableStateOf<Int?>(null) }
    val span = historySpans[index]
    val bars = remember(data, index) { if (span.days > 31) StepStats.months(data, now) else StepStats.days(data, span.days, now) }
    val days = remember(data, index) { StepStats.full(data, span.days, now) }
    val average = days.takeIf { it.isNotEmpty() }?.map { it.second }?.average()?.roundToInt()
    val bar = picked?.let(bars::get)
    val shown = if (bar != null) bar.steps else average
    Page("Schritte", onBack = { vm.back() }, gap = 16.dp) {
        Segmented(historySpans.map { it.label }, index) { index = it }
        Card(gap = 16.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                T(if (bar == null) "Durchschnitt pro Tag" else barName(bar), size = 15.sp, color = C.Leise)
                if (shown == null) T("Noch keine Werte", size = 20.sp, weight = FontWeight.SemiBold) else Amount(thousands(shown), "Schritte", 52.sp, unitSize = 20.sp)
            }
            if (bars.any { it.steps != null }) {
                val drawn = bars.mapIndexed { i, b ->
                    Bar(
                        if (b.month) monthName(b.from).take(1) else dayLabel(b.from, i, bars.size),
                        barName(b) + ": " + (b.steps?.let { "${thousands(it)} Schritte" } ?: "keine Werte"),
                        listOfNotNull(b.steps?.let { C.Lachs to it }),
                        i == bars.lastIndex && !b.month,
                    )
                }
                Bars(drawn, 150.dp, if (bars.size > 12) 0.75f else 0.55f, line = true, picked = picked, onPick = { picked = if (picked == it) null else it })
            }
        }
        if (average != null) {
            Card(vertical = 12.dp) {
                val best = days.maxBy { it.second }
                FactRow("Gesamt", thousands(days.sumOf { it.second }))
                FactRow("Bester Tag, ${dayMonth(best.first)}", thousands(best.second))
                // Ein Vergleich mit einem halb leeren Zeitraum würde täuschen.
                val before = StepStats.full(data, span.days, now, shift = 1)
                if (before.size >= span.days / 2) {
                    val change = average - before.map { it.second }.average().roundToInt()
                    FactRow("Gegenüber ${if (span.days > 31) "dem Jahr" else "den ${span.days} Tagen"} davor", (if (change < 0) "−" else "+") + thousands(abs(change)))
                }
            }
            if (days.size >= 14) {
                val byWeekday = StepStats.byWeekday(days)
                Card(gap = 16.dp) {
                    Heading("Schnitt je Wochentag")
                    Bars(
                        byWeekday.mapIndexed { i, v -> Bar(weekdays[i], "${weekdays[i]}: ${v?.let(::thousands) ?: "keine"} Schritte im Schnitt", listOfNotNull(v?.let { C.Lachs to it })) },
                        90.dp, 0.55f, line = true,
                    )
                }
            }
        }
        T("Heute zählt nicht in den Durchschnitt.", size = 14.sp, color = C.Leise)
    }
}

private fun dayMonth(day: LocalDate) = "${weekday(day)} ${day.dayOfMonth}.${day.monthValue}."

private fun barName(b: StepBar): String = when {
    b.month -> "${monthName(b.from)}, pro Tag"
    b.from == LocalDate.now() -> "Heute, bisher"
    else -> "${weekday(b.from)}, ${b.from.dayOfMonth}. ${monthName(b.from)}"
}

@Composable
private fun FactRow(label: String, value: String) = Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    T(label, Modifier.weight(1f))
    Num(value, size = 22.sp, weight = FontWeight.SemiBold)
}
