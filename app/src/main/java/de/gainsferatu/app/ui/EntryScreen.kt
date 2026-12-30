package de.gainsferatu.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.Message
import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.Intensity
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.data.Template
import de.gainsferatu.app.domain.ActivityKcal
import de.gainsferatu.app.domain.Rules
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

private fun time(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).let { "%d:%02d".format(it.hour, it.minute) }

/** Training von Hand eintragen oder ändern. Pflicht sind nur Art und Dauer. */
@Composable
fun EntryScreen(vm: AppViewModel, screen: Screen.Entry) {
    val old = remember { vm.data.sessions.firstOrNull { it.id == screen.sessionId } }
    var activity by remember { mutableStateOf(old?.let(Activities::of) ?: vm.data.activity(screen.activity)) }
    var s by remember {
        mutableStateOf(
            old ?: Session(title = "", startedAt = System.currentTimeMillis() - 3600_000, durationSec = 3600, intensity = vm.usualIntensity(screen.activity)),
        )
    }
    // Solange niemand die Zeit ändert, endet ein neues Training gerade eben.
    var startSet by remember { mutableStateOf(old != null) }
    val now = remember { System.currentTimeMillis() }
    val intensity = s.intensity ?: Intensity.MITTEL
    val measured = old != null && old.source != Source.MANUELL && !s.ownKcal
    val kcal = if (s.ownKcal || measured) {
        s.kcal
    } else {
        ActivityKcal.of(activity, vm.data.bodyKg, s.durationSec, intensity, s.distanceKm, s.ascentM, s.packKg ?: 0.0, s.downhillSec)
    }

    fun setDuration(seconds: Long) {
        val d = seconds.coerceIn(60, 48 * 3600L)
        s = s.copy(durationSec = d, startedAt = if (startSet) s.startedAt else now - d * 1000)
    }

    fun number(title: String, unit: String, start: String, onSave: (Double) -> Unit) {
        vm.sheet = {
            NumberSheet(title, unit, start) {
                vm.sheet = null
                onSave(it)
            }
        }
    }

    Page(
        if (old == null) "Nachtragen" else "Ändern",
        onBack = { vm.back() },
        bottom = {
            BigButton("Speichern") {
                val saved = vm.saveEntry(s.copy(note = s.note.trim(), intensity = intensity), activity)
                vm.back()
                if (old == null) vm.message = Message("${activity.name} eingetragen", "Ansehen") { vm.open(Screen.SessionInfo(saved.id)) }
            }
        },
        gap = 16.dp,
    ) {
        Card(color = C.Knopf, gap = 16.dp, vertical = 12.dp, bottom = 20.dp) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Trainingsart wechseln") {
                    vm.picker = { id ->
                        activity = vm.data.activity(id)
                        if (old == null) s = s.copy(intensity = vm.usualIntensity(id))
                    }
                },
                Arrangement.spacedBy(14.dp),
                Alignment.CenterVertically,
            ) {
                LineIcon(activityIcon(activity))
                T(activity.name, Modifier.weight(1f), 18.sp, weight = FontWeight.SemiBold)
                LineIcon(Icons.DOWN, 20.dp, C.Leise)
            }
            Divider()
            val minutes = (s.durationSec + 30) / 60
            Stepper(
                if (minutes < 60) "$minutes" else clockHours(minutes * 60), if (minutes < 60) "min" else "h", "Dauer", Modifier.fillMaxWidth(), 56.sp,
                { setDuration((minutes - 1) / 5 * 300) }, { setDuration((minutes / 5 + 1) * 300) },
            ) { number("Dauer in Minuten", "min", "$minutes") { if (it >= 1) setDuration((it * 60).toLong()) } }
        }
        Card(onClick = {
            number("Kalorien", "kcal", kcal?.toString().orEmpty()) { s = if (it > 0) s.copy(kcal = it.roundToInt().coerceAtMost(20_000), ownKcal = true) else s.copy(ownKcal = false) }
        }) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    Heading("Kalorien")
                    T(
                        if (s.ownKcal) "von Hand, 0 rechnet wieder" else if (measured) "gemessen, antippen zum Ändern" else if (kcal == null) "Körpergewicht fehlt, antippen zum Eintragen" else "berechnet, antippen zum Ändern",
                        size = 14.sp, color = C.Leise,
                    )
                }
                if (kcal != null) Amount(thousands(kcal), "kcal", 28.sp)
            }
        }
        if (activity.met.distinct().size > 1 && activity.template != Template.KRAFT) {
            Card(gap = 12.dp) {
                CardHead("Wie war’s?", "optional", next = false)
                Segmented(Intensity.entries.map { it.label }, intensity.ordinal, background = C.Nacht) { s = s.copy(intensity = Intensity.entries[it]) }
            }
        }
        Card(vertical = 12.dp) {
            CardHead("Weitere Angaben", "optional", next = false)
            Line("Wann", "${nearDay(Rules.date(s.startedAt))}, ${time(s.startedAt)}") {
                vm.sheet = {
                    WhenSheet(s.startedAt) {
                        s = s.copy(startedAt = it)
                        startSet = true
                        vm.sheet = null
                    }
                }
            }
            if (activity.far) {
                Line("Strecke", s.distanceKm?.let { "${kgText(it)} km" } ?: "km") {
                    number("Strecke in km", "km", s.distanceKm?.let(::kgText).orEmpty()) { s = s.copy(distanceKm = it.takeIf { v -> v > 0 }?.coerceAtMost(2000.0), laps = null, laneM = null) }
                }
            }
            if (activity.gps) {
                Line("Anstieg", s.ascentM?.let { "${thousands(it)} m" } ?: "m") {
                    number("Anstieg in Metern", "m", s.ascentM?.toString().orEmpty()) { s = s.copy(ascentM = it.roundToInt().takeIf { v -> v > 0 }?.coerceAtMost(20_000)) }
                }
            }
            if (activity.onFoot) {
                Line("Rucksack", s.packKg?.let { "${kgText(it)} kg" } ?: "kg") {
                    number("Rucksack in kg", "kg", s.packKg?.let(::kgText).orEmpty()) { s = s.copy(packKg = it.takeIf { v -> v > 0 }?.coerceAtMost(80.0)) }
                }
            }
            Line("Puls im Schnitt", s.avgPulse?.toString() ?: "Schläge/min") {
                number("Puls im Schnitt", "Schläge/min", s.avgPulse?.toString().orEmpty()) { s = s.copy(avgPulse = it.roundToInt().takeIf { v -> v in 30..250 }) }
            }
            Line("Notiz", s.note) {
                vm.sheet = {
                    NoteSheet(s.note) {
                        s = s.copy(note = it)
                        vm.sheet = null
                    }
                }
            }
        }
    }
}

@Composable
private fun Line(label: String, value: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable(role = Role.Button, onClick = onClick),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    T(label)
    T(value, Modifier.weight(1f), 15.sp, C.Leise, align = TextAlign.End, maxLines = 1)
    LineIcon(Icons.NEXT, 18.dp, C.Leise)
}

@Composable
private fun NoteSheet(start: String, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(start) }
    Field("Notiz", text, lines = 3) { text = it }
    BigButton("Übernehmen") { onSave(text) }
}

private val DATE = Regex("""\s*(\d{1,2})\.\s*(\d{1,2})\.\s*(\d{2}|\d{4})?\s*""")

/** "19.12." oder "19.12.2026". Ohne Jahr der letzte solche Tag. */
internal fun parseDate(text: String, today: LocalDate): LocalDate? {
    val (d, m, y) = DATE.matchEntire(text)?.destructured ?: return null
    fun on(year: Int) = try {
        LocalDate.of(year, m.toInt(), d.toInt())
    } catch (_: java.time.DateTimeException) {
        null
    }
    if (y.isNotEmpty()) return on(y.toInt().let { if (it < 100) 2000 + it else it })?.takeIf { it <= today && it.year >= 1990 }
    return on(today.year)?.takeIf { it <= today } ?: on(today.year - 1)
}

private val TIME = Regex("""\s*(\d{1,2})(?:[:.](\d{2}))?\s*""")

internal fun parseTime(text: String): Int? {
    val (h, m) = TIME.matchEntire(text)?.destructured ?: return null
    val minutes = m.ifEmpty { "0" }.toInt()
    return if (h.toInt() > 23 || minutes > 59) null else h.toInt() * 60 + minutes
}

@Composable
private fun WhenSheet(start: Long, onSave: (Long) -> Unit) {
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    var day by remember { mutableLongStateOf(Rules.date(start).toEpochDay()) }
    var date by remember { mutableStateOf(LocalDate.ofEpochDay(day).let { "${it.dayOfMonth}.${it.monthValue}.${it.year}" }) }
    var clockText by remember { mutableStateOf(time(start)) }
    val parsed = parseDate(date, today)
    val minutes = parseTime(clockText)
    fun show(d: LocalDate) {
        day = d.toEpochDay()
        date = "${d.dayOfMonth}.${d.monthValue}.${d.year}"
    }
    Heading("Wann ging es los?")
    val shown = (parsed ?: LocalDate.ofEpochDay(day))
    CountRow(nearDay(shown), "${shown.dayOfMonth}.${shown.monthValue}.", { show(shown.minusDays(1)) }, { if (shown < today) show(shown.plusDays(1)) })
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Field("Datum", date, Modifier.weight(1f)) { date = it }
        Field("Uhrzeit", clockText, Modifier.weight(1f)) { clockText = it }
    }
    val at = if (parsed == null || minutes == null) null else parsed.atTime(minutes / 60, minutes % 60).atZone(zone).toInstant().toEpochMilli()
    val ok = at != null && at <= System.currentTimeMillis()
    BigButton(if (at == null) "Datum oder Uhrzeit stimmt nicht" else if (!ok) "Das liegt in der Zukunft" else "Übernehmen", enabled = ok) { at?.let(onSave) }
}
