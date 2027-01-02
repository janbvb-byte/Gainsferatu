package de.gainsferatu.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.Activity
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.StatSpan
import de.gainsferatu.app.data.Template
import de.gainsferatu.app.domain.ActivityMetric
import de.gainsferatu.app.domain.ActivityStats
import de.gainsferatu.app.domain.ActivitySum
import java.time.LocalDate
import kotlin.math.roundToInt

private enum class Order(val label: String) { ZEIT("Zeit"), EINHEITEN("Einheiten"), KALORIEN("Kalorien") }

private fun perSlot(span: StatSpan) = if (span == StatSpan.JAHR) "Monat" else "Woche"

/** Alle Trainings zusammen und darunter jede Art für sich. */
@Composable
internal fun ActivityOverview(vm: AppViewModel) {
    val data = vm.data
    val today = LocalDate.now()
    val span = data.settings.statSpan
    val sessions = remember(data, today) { ActivityStats.sessions(data, span, today) }
    var order by rememberSaveable { mutableStateOf(Order.ZEIT) }
    if (sessions.isEmpty()) {
        Card { NoData() }
        return
    }
    val sum = remember(sessions) { ActivityStats.sum(sessions) }
    Card(gap = 16.dp, onClick = { vm.open(Screen.Sport) }) {
        CardHead("Alle Trainings")
        Values(listOf(Triple("Einheiten", "${sum.count}", ""), timeValue(sum.seconds), Triple("Kalorien", thousands(sum.kcal), "")), 3)
        val course = remember(sessions, span) { ActivityStats.course(sessions, ActivityMetric.ZEIT, span, today) }
        StatChart(course, span, bars = true, goal = false, name = "Stunden je ${perSlot(span)}", text = ::oneDigit, height = 116.dp)
        T("Stunden je ${perSlot(span)}", size = 14.sp, color = C.Leise)
    }
    Card(gap = 8.dp, vertical = 12.dp) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Heading("Nach Art", Modifier.weight(1f))
            QuietChip("Nach ${order.label}", true) {
                vm.sheet = {
                    Heading("Wonach ordnen?")
                    Column {
                        Order.entries.forEach { o ->
                            ChoiceRow(o.label, o == order) {
                                order = o
                                vm.sheet = null
                            }
                        }
                    }
                }
            }
        }
        val shares = remember(sessions, order) {
            ActivityStats.shares(sessions).let { list ->
                when (order) {
                    Order.ZEIT -> list
                    Order.EINHEITEN -> list.sortedByDescending { it.sum.count }
                    Order.KALORIEN -> list.sortedByDescending { it.sum.kcal }
                }
            }
        }
        fun size(s: ActivitySum): Double = when (order) {
            Order.ZEIT -> s.seconds.toDouble()
            Order.EINHEITEN -> s.count.toDouble()
            Order.KALORIEN -> s.kcal.toDouble()
        }
        val most = shares.maxOf { size(it.sum) }.coerceAtLeast(1.0)
        shares.forEach { (a, s) ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { vm.open(Screen.StatActivity(a.id)) }.padding(vertical = 8.dp),
                Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    LineIcon(activityIcon(a), 20.dp, C.Leise)
                    T("${a.name} ${s.count}×", Modifier.weight(1f), maxLines = 2, weight = FontWeight.Medium)
                    timeValue(s.seconds).let { (_, v, u) -> Amount(v, u, 20.sp) }
                    if (s.kcal > 0) Amount(thousands(s.kcal), "kcal", 20.sp)
                }
                ShareBar((size(s) / most).toFloat(), Modifier.fillMaxWidth())
            }
        }
    }
}

private fun metricText(m: ActivityMetric, a: Activity, v: Double): Pair<String, String> = when (m) {
    ActivityMetric.STRECKE -> (if (v >= 100) thousands(v.roundToInt()) else oneDigit(v)) to "km"
    ActivityMetric.ANSTIEG -> thousands(v.roundToInt()) to "m"
    ActivityMetric.ZEIT -> if (v < 1) "${(v * 60).roundToInt()}" to "min" else clockHours((v * 3600).toLong() + 30) to "h"
    ActivityMetric.KALORIEN -> thousands(v.roundToInt()) to "kcal"
    ActivityMetric.TEMPO -> if (a.pace) clock((3600 / v).toLong()) to "/km" else oneDigit(v) to "km/h"
    else -> thousands(v.roundToInt()) to ""
}

private class Best(val label: String, val value: String, val unit: String, val session: Session)

/** Bestwerte über den ganzen Verlauf, nur aus vorhandenen Angaben. */
private fun bests(a: Activity, all: List<Session>): List<Best> {
    fun <T : Comparable<T>> top(label: String, value: (Session) -> T?, text: (T) -> Pair<String, String>): Best? {
        val s = all.filter { value(it) != null }.maxByOrNull { value(it)!! } ?: return null
        return text(value(s)!!).let { (v, u) -> Best(label, v, u, s) }
    }
    val hardest = if (a.template != Template.KLETTERN) {
        null
    } else {
        Activities.hardest(a.id, all.flatMap { it.climbs })?.let { g -> Best("Schwerster Grad", g, "", all.last { s -> s.climbs.any { it.done && it.grade == g } }) }
    }
    return listOfNotNull(
        hardest,
        top("Meiste geschafft", { s -> s.climbs.count { it.done }.takeIf { it > 0 } }) { "$it" to "" },
        top("Längste Strecke", { it.distanceKm?.takeIf { km -> km > 0 } }) { oneDigit(it) to "km" },
        // Kurze Stücke wären immer am schnellsten.
        top("Schnellstes Tempo", { s -> s.distanceKm?.takeIf { it >= 1 && s.durationSec > 0 }?.let { it / s.durationSec * 3600 } }) { v ->
            if (a.pace) clock((3600 / v).toLong()) to "/km" else oneDigit(v) to "km/h"
        },
        top("Größter Anstieg", { it.ascentM?.takeIf { m -> m > 0 } }) { thousands(it) to "m" },
        top("Höchster Punkt", { it.maxAltM }) { thousands(it) to "m" },
        top("Längste Zeit", { it.durationSec.takeIf { s -> s > 0 } }) { timeValue(it).let { (_, v, u) -> v to u } },
        top("Meiste Kalorien", { it.kcal?.takeIf { k -> k > 0 } }) { thousands(it) to "kcal" },
    )
}

/** Eine Trainingsart im Detail: Verlauf je Kennzahl, Rekorde und alle Einheiten. */
@Composable
fun StatActivityScreen(vm: AppViewModel, id: String) {
    val data = vm.data
    val today = LocalDate.now()
    val span = data.settings.statSpan
    val all = remember(data.sessions, id) { data.sessions.filter { !it.skipped && Activities.of(it).id == id }.sortedByDescending { it.startedAt } }
    val a = all.firstOrNull()?.let(Activities::of) ?: data.activity(id)
    val known = id in Activities.byId || data.customActivities.any { it.id == id }
    var shown by rememberSaveable { mutableIntStateOf(20) }
    Page(
        a.name,
        onBack = { vm.back() },
        action = if (known) ({ IconButton(Icons.PLUS, "${a.name} nachtragen") { vm.open(Screen.Entry(id)) } }) else null,
        gap = 16.dp,
    ) {
        if (all.isEmpty()) {
            Tip("Noch nichts da. Fang an oder trag etwas nach.")
            return@Page
        }
        SpanPicker(vm)
        val metrics = remember(all) { ActivityStats.metrics(a, all) }
        var chosen by rememberSaveable { mutableStateOf(metrics.first()) }
        val metric = if (chosen in metrics) chosen else metrics.first()
        ChipRow { metrics.forEach { m -> Chip(m.label, m == metric) { chosen = m } } }
        val now = remember(all, span, today) { ActivityStats.sessions(data, span, today, id) }
        Card(gap = 16.dp) {
            val value = ActivityStats.value(now, metric)
            if (value == null) {
                NoData()
            } else {
                metricText(metric, a, value).let { (v, u) -> Amount(v, u, 52.sp) }
                val course = remember(now, metric, span) { ActivityStats.course(now, metric, span, today) }
                StatChart(
                    course, span, bars = metric != ActivityMetric.TEMPO, goal = false, name = "${metric.label} je ${perSlot(span)}",
                    text = { v -> if (metric == ActivityMetric.ZEIT) oneDigit(v) else metricText(metric, a, v).first },
                )
                T(if (metric == ActivityMetric.ZEIT) "Stunden je ${perSlot(span)}" else "${metric.label} je ${perSlot(span)}", size = 14.sp, color = C.Leise)
                val s = ActivityStats.sum(now)
                Values(
                    listOfNotNull(
                        Triple("Einheiten", "${s.count}", ""),
                        if (s.ascent > 0 && metric != ActivityMetric.ANSTIEG) Triple("Anstieg", thousands(s.ascent), "m") else if (s.kcal > 0) Triple("Kalorien", thousands(s.kcal), "kcal") else null,
                        timeValue(s.seconds),
                    ),
                    3,
                )
            }
        }
        // Im Kraftbereich gibt es eigene Bestwerte je Übung.
        if (a.template != Template.KRAFT) {
            Card(vertical = 16.dp, gap = 4.dp) {
                Heading("Rekorde")
                remember(all) { bests(a, all) }.forEach { b ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { vm.open(Screen.SessionInfo(b.session.id)) },
                        Arrangement.spacedBy(12.dp),
                        Alignment.CenterVertically,
                    ) {
                        T(b.label, Modifier.weight(1f))
                        Amount(b.value, b.unit, 24.sp)
                    }
                }
            }
        }
        Card(bottom = 8.dp) {
            Heading("Alle Einheiten", Modifier.padding(bottom = 8.dp))
            all.take(shown).forEach { s -> SessionRow(s) { vm.open(Screen.SessionInfo(s.id)) } }
        }
        if (all.size > shown) SmallButton("Mehr zeigen", Modifier.fillMaxWidth()) { shown += 40 }
    }
}
