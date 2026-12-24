package de.gainsferatu.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.health.HealthState
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

private class Metric(val label: String, val unit: String, val value: (Measurement) -> Double?)

private val metrics = listOf(
    Metric("Gewicht", "kg") { it.kg },
    Metric("Muskeln", "kg") { it.muscleKg },
    Metric("Fett", "%") { it.fatPct },
)

@Composable
fun BodyScreen(vm: AppViewModel, onConnect: () -> Unit) {
    val all = remember(vm.data.measurements) { vm.data.measurements.sortedByDescending { it.at } }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Title("Körper", Modifier.weight(1f))
            IconButton(Icons.PLUS, "Messung eintragen", color = C.Rot, tint = Color.White) { vm.sheet = { MeasureSheet(vm, null) } }
        }
        if (all.isEmpty()) {
            Tip("Trag dein Gewicht ein. Dann schätze ich auch, was dein Training verbrennt.")
        } else {
            MetricCard(all, metrics[selected])
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                metrics.forEachIndexed { i, m -> if (i != selected) SmallMetric(all, m, Modifier.weight(1f)) { selected = i } }
            }
        }
        Today(vm)
        Connection(vm, onConnect)
        if (all.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            return@Column
        }
        Card {
            Heading("Messungen", Modifier.padding(bottom = 8.dp))
            all.take(60).forEach { m ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClickLabel = "Messung ändern") { vm.sheet = { MeasureSheet(vm, m) } },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        T(dayText(m.at), size = 15.sp)
                        T(m.source.label, size = 13.sp, color = C.Leise)
                    }
                    Num(
                        listOfNotNull(
                            m.kg?.let { "${oneDigit(it)} kg" },
                            m.muscleKg?.let { "${oneDigit(it)} kg Muskeln" },
                            m.fatPct?.let { "${oneDigit(it)} % Fett" },
                        ).joinToString(", "),
                        size = 18.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Der gewählte Wert groß mit Verlauf. */
@Composable
private fun MetricCard(all: List<Measurement>, metric: Metric) = Card(gap = 8.dp) {
    val newest = all.firstOrNull { metric.value(it) != null }
    T(metric.label + (newest?.let { ", ${dayText(it.at)}, ${it.source.label}" } ?: ""), size = 15.sp, color = C.Leise)
    Num(newest?.let { "${oneDigit(metric.value(it) ?: 0.0)} ${metric.unit}" } ?: "–", size = 52.sp, weight = FontWeight.SemiBold)
    val points = all.mapNotNull { m -> metric.value(m)?.let { Point(m.at, it) } }.reversed()
    if (points.size > 1) LineChart(points, metric.unit, 150.dp, label = false) else T("Ab zwei Messungen siehst du hier den Verlauf.", size = 15.sp, color = C.Leise)
}

@Composable
private fun SmallMetric(all: List<Measurement>, metric: Metric, modifier: Modifier, onClick: () -> Unit) {
    val values = all.mapNotNull(metric.value)
    Card(modifier, gap = 8.dp, onClick = onClick) {
        T(metric.label, size = 15.sp, color = C.Leise)
        Num(values.firstOrNull()?.let { "${oneDigit(it)} ${metric.unit}" } ?: "–", size = 32.sp, weight = FontWeight.SemiBold)
        val change = if (values.size > 1) values[0] - values[1] else null
        val sign = change?.let { if (it >= 0.05) "+" else if (it <= -0.05) "−" else "±" }
        T(if (change == null) "noch kein Vergleich" else "$sign${oneDigit(abs(change))} ${if (metric.unit == "%") "Punkte" else metric.unit}", size = 14.sp, color = C.Leise, maxLines = 1)
    }
}

/** Schritte und Verbrauch von heute, darunter der Verlauf der letzten Wochen. */
@Composable
private fun Today(vm: AppViewModel) {
    val data = vm.data
    val today = LocalDate.now()
    val training = data.sessions.filter { !it.skipped && Rules.date(it.startedAt) == today }.mapNotNull { it.kcal }.sum()
    val stat = data.days.firstOrNull { it.day == today.toEpochDay() }
    if (stat == null && training == 0 && data.days.isEmpty()) return
    var steps by rememberSaveable { mutableStateOf(false) }
    Card(gap = 8.dp) {
        T("Heute verbraucht", size = 15.sp, color = C.Leise)
        val total = stat?.kcal
        Num(if (total != null) "${thousands(total)} kcal" else "${thousands(training)} kcal im Training", size = 38.sp, weight = FontWeight.SemiBold)
        if (total != null) {
            Fact("Grundumsatz und Alltag", thousands((total - training).coerceAtLeast(0)))
            Fact("Training", thousands(training))
        }
        stat?.steps?.let { Fact("Schritte", thousands(it)) }
        val points = data.days.takeLast(30).mapNotNull { d ->
            val at = LocalDate.ofEpochDay(d.day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            (if (steps) d.steps else d.kcal)?.let { Point(at, it.toDouble()) }
        }
        if (data.days.size > 1) {
            Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(4.dp)) {
                QuietChip("Verbrauch", !steps) { steps = false }
                QuietChip("Schritte", steps) { steps = true }
            }
            if (points.size > 1) LineChart(points, if (steps) "" else "kcal", label = false) else T("Dazu liegen noch keine Werte vor.", size = 15.sp, color = C.Leise)
        }
        T("Kalorien sind Schätzungen. Der Gesamtwert kommt aus Health Connect.", size = 14.sp, color = C.Leise)
    }
}

@Composable
private fun Fact(label: String, value: String) = Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
    T(label, Modifier.weight(1f))
    Num(value, size = 20.sp, weight = FontWeight.SemiBold)
}

/** Verbindung zu Health Connect: einrichten oder neu abgleichen. */
@Composable
private fun Connection(vm: AppViewModel, onConnect: () -> Unit) = Card {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (vm.health) {
            HealthState.VERBUNDEN -> {
                Heading("Mit Health Connect verbunden")
                T("Fehlt ein Training? Öffne auf dem Handy Samsung Health, dort Einstellungen und Health Connect, und erlaube das Teilen. Danach hier auf Abgleichen drücken.", size = 14.sp, color = C.Leise)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallButton(if (vm.syncing) "Läuft …" else "Abgleichen", Modifier.weight(1f)) { vm.syncHealth(force = true) }
                    SmallButton("Zugriff", Modifier.weight(1f), onClick = onConnect)
                }
            }
            HealthState.FEHLT -> T("Health Connect gibt es auf diesem Gerät nicht. Trag deine Werte von Hand ein.", size = 15.sp, color = C.Leise)
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    LineIcon(Icons.WATCH)
                    Heading("Uhr verbinden")
                }
                T("Trainings, Schritte, Verbrauch, Puls, Gewicht und Körperfett kommen dann von selbst, über Samsung Health und Health Connect.", size = 15.sp, color = C.Leise)
                SmallButton(if (vm.health == HealthState.UPDATE) "Health Connect aktualisieren" else "Mit Health Connect verbinden", Modifier.fillMaxWidth(), color = C.Text, textColor = C.Nacht, onClick = onConnect)
            }
        }
    }
}

@Composable
private fun MeasureSheet(vm: AppViewModel, old: Measurement?) {
    fun start(v: Double?) = v?.let(::kgText).orEmpty()
    var kg by remember { mutableStateOf(start(old?.kg)) }
    var muscle by remember { mutableStateOf(start(old?.muscleKg)) }
    var fat by remember { mutableStateOf(start(old?.fatPct)) }
    val values = listOf(kg to 500.0, muscle to 200.0, fat to 100.0).map { (text, max) -> text to parseNumber(text)?.takeIf { it > 0 && it <= max } }
    val valid = values.all { (text, v) -> text.isBlank() || v != null } && values.any { it.second != null }
    Heading(if (old == null) "Messung von heute" else "Messung vom ${dayText(old.at)}")
    Field("Gewicht in kg", kg, keyboard = KeyboardType.Decimal) { kg = it }
    Field("Muskelmasse in kg, wenn bekannt", muscle, keyboard = KeyboardType.Decimal) { muscle = it }
    Field("Körperfett in %, wenn bekannt", fat, keyboard = KeyboardType.Decimal) { fat = it }
    BigButton("Messung speichern", enabled = valid) {
        val base = old ?: Measurement(at = System.currentTimeMillis())
        vm.saveMeasurement(base.copy(kg = values[0].second, muscleKg = values[1].second, fatPct = values[2].second, source = Source.MANUELL))
        vm.sheet = null
    }
    if (old != null) {
        SmallButton("Löschen", Modifier.fillMaxWidth(), color = Color.Transparent, textColor = C.Lachs) {
            vm.deleteMeasurement(old)
            vm.sheet = null
        }
    }
}
