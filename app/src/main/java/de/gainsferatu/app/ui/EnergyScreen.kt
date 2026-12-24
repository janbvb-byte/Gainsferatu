package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.domain.EnergyBar
import de.gainsferatu.app.domain.EnergyStats
import de.gainsferatu.app.domain.SportStats
import java.time.LocalDate

private class Span(val label: String, val days: Int)

private val spans = listOf(Span("7 Tage", 7), Span("30 Tage", 30), Span("Jahr", 365))

/** Verbrauch über 7 Tage, 30 Tage oder ein Jahr. Antippen zeigt einen Tag oder Monat. */
@Composable
fun EnergyScreen(vm: AppViewModel) {
    val data = vm.data
    val now = remember { System.currentTimeMillis() }
    var index by rememberSaveable { mutableIntStateOf(1) }
    var picked by remember(index) { mutableStateOf<Int?>(null) }
    val span = spans[index]
    val bars = remember(data, index) { if (span.days > 31) EnergyStats.months(data, now) else EnergyStats.days(data, span.days, now) }
    val average = remember(data, index) { EnergyStats.average(data, span.days, now) }
    val bar = picked?.let(bars::get)
    val shown = if (bar != null) bar.energy else average
    Page("Verbrauch", onBack = { vm.back() }, gap = 16.dp) {
        Segmented(spans.map { it.label }, index) { index = it }
        Card(gap = 16.dp, bottom = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                T(if (bar == null) "Durchschnitt pro Tag" else barName(bar), size = 15.sp, color = C.Leise)
                when {
                    shown == null -> T("Noch keine Werte", size = 20.sp, weight = FontWeight.SemiBold)
                    shown.total == null -> Amount(thousands(shown.training), "kcal im Training", 52.sp, unitSize = 20.sp)
                    else -> Amount(thousands(shown.sum), "kcal", 52.sp, unitSize = 20.sp)
                }
            }
            if (bars.any { it.energy != null }) {
                EnergyBars(bars, 150.dp, barShare = if (bars.size > 12) 0.75f else 0.55f, line = true, picked = picked, onPick = { picked = if (picked == it) null else it }) { i, b ->
                    val today = i == bars.lastIndex && !b.month
                    when {
                        b.month -> monthName(b.from).take(1) to false
                        bars.size <= 7 -> weekday(b.from) to today
                        (bars.lastIndex - i) % 7 == 0 -> "${b.from.dayOfMonth}" to today
                        else -> "" to false
                    }
                }
            }
            if (shown != null) {
                Column {
                    parts(shown).forEach { (color, label, value) ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                            Swatch(color)
                            T(label, Modifier.weight(1f))
                            Num(thousands(value), size = 22.sp, weight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        val sports = remember(data, index) { SportStats.kcalBySport(SportStats.recent(data, span.days, now)) }
        if (sports.isNotEmpty()) {
            Card(gap = 16.dp) {
                Heading("Training nach Art, ${span.label}")
                sports.forEach { (sport, kcal) ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        LineIcon(sportIcon(sport), 20.dp, C.Leise)
                        T(sport.label, Modifier.weight(1.1f), 15.sp, maxLines = 2)
                        Box(Modifier.weight(1.4f)) {
                            Box(Modifier.fillMaxWidth(kcal.toFloat() / sports.first().second).height(8.dp).background(C.Rot, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
                        }
                        Num(thousands(kcal), Modifier.width(56.dp), 20.sp, weight = FontWeight.SemiBold, align = TextAlign.End)
                    }
                }
            }
        }
        T("Schätzung von Uhr und App. Training zählt nur einmal. Heute zählt nicht in den Durchschnitt.", size = 14.sp, color = C.Leise)
    }
}

private fun barName(b: EnergyBar): String = when {
    b.month -> "${monthName(b.from)}, pro Tag"
    b.from == LocalDate.now() -> "Heute, bisher"
    else -> "${weekday(b.from)}, ${b.from.dayOfMonth}. ${monthName(b.from)}"
}

/** Gestapelte Balken aus Grundumsatz, Alltag und Training. */
@Composable
internal fun EnergyBars(
    bars: List<EnergyBar>,
    height: Dp,
    barShare: Float,
    line: Boolean,
    picked: Int? = null,
    onPick: ((Int) -> Unit)? = null,
    label: (Int, EnergyBar) -> Pair<String, Boolean>,
) {
    val highest = bars.maxOf { it.energy?.sum ?: 0 }.coerceAtLeast(1)
    val mark = listOf(2000, 1000, 500).firstOrNull { it <= highest }
    val gap = if (bars.size > 12) 1.dp else 2.dp
    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.weight(1f)) {
            if (line && mark != null) Box(Modifier.fillMaxWidth().padding(top = height * (1 - mark.toFloat() / highest)).height(1.dp).background(C.Bedien))
            Row(Modifier.fillMaxWidth()) {
                bars.forEachIndexed { i, bar ->
                    val (text, bold) = label(i, bar)
                    val name = barName(bar) + ": " + (bar.energy?.let { "${thousands(it.sum)} kcal" } ?: "keine Werte")
                    Column(
                        Modifier.weight(1f)
                            .then(if (onPick != null) Modifier.clickable(remember { MutableInteractionSource() }, null) { onPick(i) } else Modifier)
                            .semantics { contentDescription = name },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(Modifier.fillMaxWidth(barShare).height(height).alpha(if (picked == null || picked == i) 1f else 0.4f), Arrangement.spacedBy(gap, Alignment.Bottom)) {
                            val pieces = bar.energy?.let(::parts).orEmpty()
                            pieces.forEachIndexed { n, (color, _, value) ->
                                val shape = if (n == 0) RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp) else RoundedCornerShape(0.dp)
                                val room = height - gap * (pieces.size - 1)
                                Box(Modifier.fillMaxWidth().height(room * (value.toFloat() / highest)).background(color, shape))
                            }
                        }
                        // Die Beschriftung darf breiter sein als ihr Balken.
                        T(text, Modifier.padding(top = 8.dp).wrapContentWidth(unbounded = true), 13.sp, if (bold || picked == i) C.Text else C.Leise, if (bold) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                    }
                }
            }
        }
        if (line) {
            Box(Modifier.widthIn(min = 40.dp).padding(start = 4.dp)) {
                if (mark != null) T(thousands(mark), Modifier.align(Alignment.TopEnd).offset(y = (height * (1 - mark.toFloat() / highest) - 8.dp).coerceAtLeast(0.dp)), 13.sp, C.Leise, align = TextAlign.End, maxLines = 1)
            }
        }
    }
}
