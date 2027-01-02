package de.gainsferatu.app.ui

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.Message
import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Intensity
import de.gainsferatu.app.domain.HealthMerge
import de.gainsferatu.app.domain.TrackCode
import de.gainsferatu.app.data.Effort
import de.gainsferatu.app.data.Energy
import de.gainsferatu.app.data.Feedback
import de.gainsferatu.app.data.RestFeel
import de.gainsferatu.app.data.PlanDay
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.domain.AdviceKind
import de.gainsferatu.app.domain.Coach
import de.gainsferatu.app.domain.NextTime
import de.gainsferatu.app.domain.TrainingStats
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.WeekAdvice
import java.time.LocalDate
import kotlin.math.abs

private fun details(s: Session): String = listOfNotNull(
    dayText(s.startedAt),
    if (s.skipped) "ausgelassen" else "${(s.durationSec + 30) / 60} min",
    if (s.deload) "Deload" else null,
    s.distanceKm?.let { "${kgText(it)} km" },
    s.kcal?.let { if (s.source == Source.MANUELL && !s.ownKcal) "ca. $it kcal" else "$it kcal" },
    if (s.byHand) "nachgetragen" else null,
    if (s.source == Source.MANUELL) null else s.source.label,
).joinToString(", ")

/** Kennzahlen einer Einheit, je zwei nebeneinander. */
@Composable
private fun SessionFacts(vm: AppViewModel, s: Session) = Card(gap = 20.dp) {
    val sets = s.exercises.sumOf { e -> e.sets.count { it.kind != SetKind.AUFWAERMEN } }
    val a = Activities.of(s)
    val facts = listOfNotNull(
        clock(s.durationSec) to "Dauer",
        if (s.kind == SessionKind.KRAFT) "$sets" to (if (sets == 1) "Satz" else "Sätze") else null,
        if (s.kind == SessionKind.KRAFT) "${thousands(TrainingStats.moved(vm.data, s))} kg" to "Bewegt" else null,
        if (s.warmupSec >= 60) clock(s.warmupSec.toLong()) to "Aufgewärmt" + s.warmupKind?.let { ", ${it.label}" }.orEmpty() else null,
        s.distanceKm?.let { "${kgText(it)} km" to "Strecke" },
        s.distanceKm?.takeIf { it > 0 && s.durationSec > 0 }?.let { if (a.pace) clock((s.durationSec / it).toLong()) to "min je km" else "${oneDigit(it / s.durationSec * 3600)} km/h" to "Tempo" },
        s.ascentM?.let { "${thousands(it)} m" to "Anstieg" },
        s.descentM?.let { "${thousands(it)} m" to "Abstieg" },
        s.maxAltM?.let { "${thousands(it)} m" to "Höchster Punkt" },
        s.laps?.let { "$it" to (if (it == 1) "Bahn" else "Bahnen") + s.laneM?.let { m -> " zu $m m" }.orEmpty() },
        if (s.climbs.isNotEmpty()) "${s.climbs.count { it.done }}" to "Geschafft" else null,
        if (s.climbs.isNotEmpty()) "${s.climbs.sumOf { it.tries }}" to "Versuche" else null,
        Activities.hardest(a.id, s.climbs)?.let { it to "Schwerster Grad" },
        s.packKg?.let { "${kgText(it)} kg" to "Rucksack" },
        s.rounds?.let { "$it" to (if (it == 1) "Runde" else "Runden") },
        if (s.moves.isNotEmpty() && s.rounds == null) "${s.moves.size}" to (if (s.moves.size == 1) "Übung geschafft" else "Übungen geschafft") else null,
        s.kcal?.let { "${thousands(it)} kcal" to (if (s.ownKcal) "Verbraucht" else if (s.source == Source.MANUELL) "Verbraucht, geschätzt" else "Verbraucht, ${s.source.label}") },
        s.avgPulse?.let { "$it" to "Puls im Schnitt" },
        s.maxPulse?.let { "$it" to "Höchster Puls" },
    )
    facts.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            pair.forEach { (value, label) -> Stat(value, label, Modifier.weight(1f), 34.sp) }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** Sätze ändert man nicht hier, und Werte der Uhr kämen beim nächsten Abgleich zurück. */
private fun changeable(s: Session) = !s.skipped && s.kind != SessionKind.KRAFT && !s.id.startsWith(HealthMerge.PREFIX)

/** Weg und Höhenprofil, falls aufgezeichnet. */
@Composable
private fun TrackCard(s: Session) {
    val points = remember(s.track) { s.track?.let(TrackCode::decode).orEmpty() }
    if (points.size < 2) return
    Card(gap = 16.dp) {
        TrackLine(points)
        AltitudeProfile(points)
    }
}

@Composable
private fun SessionExtras(vm: AppViewModel, s: Session) {
    if (s.moves.isNotEmpty()) {
        Card(vertical = 12.dp) {
            s.moves.groupingBy { it }.eachCount().forEach { (id, times) ->
                val exercise = vm.data.exercise(id)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClickLabel = "Anleitung öffnen") { vm.open(Screen.ExerciseInfo(id)) },
                    Arrangement.spacedBy(14.dp),
                    Alignment.CenterVertically,
                ) {
                    ExercisePicture(exercise, 52.dp)
                    T(exercise.name, Modifier.weight(1f), weight = FontWeight.Medium)
                    Num("$times×", size = 20.sp, color = C.Leise)
                }
            }
        }
    }
    if (s.climbs.isNotEmpty()) ClimbList(s.climbs)
    if (s.note.isNotBlank()) {
        Card(gap = 6.dp) {
            Heading("Notiz")
            T(s.note)
        }
    }
}

@Composable
fun SessionInfoScreen(vm: AppViewModel, id: String) {
    val s = vm.data.sessions.firstOrNull { it.id == id } ?: return
    Page(
        s.title,
        onBack = { vm.back() },
        action = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (changeable(s)) IconButton(Icons.EDIT, "Einheit ändern") { vm.open(Screen.Entry(Activities.of(s).id, s.id)) }
                IconButton(Icons.TRASH, "Einheit löschen") {
                    vm.back()
                    vm.deleteSession(id)
                }
            }
        },
    ) {
        T(details(s), color = C.Leise)
        if (s.skipped) return@Page
        TrackCard(s)
        SessionFacts(vm, s)
        SessionExtras(vm, s)
        s.exercises.forEach { log ->
            val exercise = vm.data.exercise(log.exerciseId)
            Card(onClick = { vm.open(Screen.ExerciseInfo(exercise.id, history = true)) }) {
                T(exercise.name, Modifier.padding(bottom = 8.dp), 17.sp, weight = FontWeight.SemiBold)
                SetTable(log, exercise, vm.data.settings.repMax)
            }
        }
    }
}

@Composable
fun SummaryScreen(vm: AppViewModel, screen: Screen.Summary) {
    val s = vm.data.sessions.firstOrNull { it.id == screen.sessionId } ?: return
    var answered by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        ScrollArea {
            Column(Modifier.padding(top = 36.dp), Arrangement.spacedBy(8.dp)) {
                Title("Geschafft!")
                T("${s.title}, ${dayText(s.startedAt)}", size = 15.sp, color = C.Leise)
            }
            TrackCard(s)
            SessionFacts(vm, s)
            SessionExtras(vm, s)
            val a = Activities.of(s)
            if (s.activity != null && s.kind != SessionKind.HIIT && a.met.distinct().size > 1) {
                Card(gap = 12.dp) {
                    CardHead("Wie war’s?", "optional", next = false)
                    Segmented(Intensity.entries.map { it.label }, (s.intensity ?: Intensity.MITTEL).ordinal, background = C.Nacht) { vm.setIntensity(s.id, Intensity.entries[it]) }
                }
            }
            if (changeable(s)) SmallButton("Angaben ergänzen", Modifier.fillMaxWidth(), Icons.EDIT) { vm.open(Screen.Entry(a.id, s.id)) }
            if (s.kcal == null) T("Für die Kalorien fehlt dein Körpergewicht. Trag es im Bereich Körper ein.", size = 15.sp, color = C.Leise)
            if (screen.records.isNotEmpty()) {
                Tip {
                    T("Neuer Bestwert!", size = 15.sp, color = C.Nacht, weight = FontWeight.SemiBold)
                    screen.records.forEach { T("${it.exercise}: ${it.text}", size = 15.sp, color = C.Nacht) }
                }
            } else {
                Tip(Coach.summary(vm.data, s))
            }
            if (vm.data.settings.askAfter && s.exercises.any { it.sets.isNotEmpty() }) Questions(vm, s)
            val day = screen.changedDay
            if (day != null && !answered) {
                val old = remember(day) { vm.data.plans.flatMap { it.days }.firstOrNull { it.id == day.id } }
                Card(gap = 16.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Heading("Im Training geändert")
                        old?.let { changes(vm.data, it, day) }.orEmpty().forEach { T(it, size = 15.sp, color = C.Leise) }
                        T("Ab jetzt immer so?", size = 15.sp, color = C.Leise)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SmallButton("Nur heute", Modifier.weight(1f)) { answered = true }
                        SmallButton("In den Plan", Modifier.weight(1f), color = C.Bedien) {
                            vm.applyDay(day)
                            answered = true
                            vm.message = Message("${day.name} ist im Plan geändert")
                        }
                    }
                }
            }
            val done = s.exercises.filter { it.sets.isNotEmpty() }
            if (done.isNotEmpty()) {
                Card(vertical = 8.dp) {
                    val anyMax = done.any { !vm.data.exercise(it.exerciseId).timed && Rules.bestMax(it) != null }
                    if (anyMax) {
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
                            T("Bester Satz", Modifier.weight(1f), 13.sp, C.Leise)
                            T(vm.data.settings.repMax.label, Modifier.width(56.dp), 13.sp, C.Leise, align = TextAlign.End)
                        }
                    }
                    done.forEach { log ->
                        val exercise = vm.data.exercise(log.exerciseId)
                        val best = log.sets.filter { !it.failed && it.kind != SetKind.AUFWAERMEN }
                            .maxWithOrNull(compareBy({ if (it.kind.extra) 0 else 1 }, { it.band?.ordinal ?: 0 }, { if (exercise.timed) 0.0 else Rules.oneRepMax(it) ?: 0.0 }, { it.kg }, { it.reps }))
                        val record = screen.records.any { it.exercise == exercise.name }
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = "Verlauf öffnen") { vm.open(Screen.ExerciseInfo(exercise.id, history = true)) },
                            Arrangement.spacedBy(12.dp),
                            Alignment.CenterVertically,
                        ) {
                            T(exercise.name, Modifier.weight(1f), weight = FontWeight.Medium)
                            Num(best?.let { setText(exercise, it.kg, it.reps, it.band) } ?: "–", size = 20.sp, color = if (record) C.Text else C.Leise)
                            if (anyMax) {
                                val max = best?.takeIf { !exercise.timed }?.let(Rules::oneRepMax)
                                Num(max?.let { oneDigit(vm.data.settings.repMax.of(it)) } ?: "–", Modifier.width(56.dp), 20.sp, weight = FontWeight.SemiBold, align = TextAlign.End)
                            }
                        }
                    }
                }
            }
        }
        BigButton("Fertig", Modifier.padding(top = 12.dp, bottom = 24.dp)) { vm.closeSummary() }
    }
}

/** Fragen nach dem Training. Jede Antwort gilt sofort, keine ist Pflicht. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Questions(vm: AppViewModel, s: Session) = Card(gap = 18.dp) {
    val f = s.feedback ?: Feedback()
    fun answer(change: (Feedback) -> Feedback) = vm.answerQuestion(s.id, change)
    Heading("Kurz gefragt")
    Question("Wie war das Training?", Effort.entries.map { it.label }, f.effort?.ordinal) { i -> answer { it.copy(effort = Effort.entries[i]) } }
    Question("Wie viel Energie hattest du?", Energy.entries.map { it.label }, f.energy?.ordinal) { i -> answer { it.copy(energy = Energy.entries[i]) } }
    Question("Und die Pausen?", RestFeel.entries.map { it.label }, f.rest?.ordinal) { i -> answer { it.copy(rest = RestFeel.entries[i]) } }
    // Ja ist erst mit einer Übung eine Antwort.
    var hurt by remember(s.id) { mutableStateOf(!f.pain.isNullOrEmpty()) }
    Question("Hat etwas wehgetan?", listOf("Nein", "Ja"), if (hurt) 1 else if (f.pain != null) 0 else null) { i ->
        hurt = i == 1
        answer { it.copy(pain = if (hurt) null else emptyList()) }
    }
    if (hurt) {
        T("Bei welcher Übung?", size = 15.sp, color = C.Leise)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            s.exercises.filter { it.sets.isNotEmpty() }.map { it.exerciseId }.distinct().forEach { id ->
                val on = id in f.pain.orEmpty()
                Chip(vm.data.exercise(id).name, on) { answer { it.copy(pain = (if (on) it.pain.orEmpty() - id else it.pain.orEmpty() + id).ifEmpty { null }) } }
            }
        }
    }
    val tips = NextTime.tips(vm.data, f)
    if (tips.isNotEmpty()) {
        T("Das sage ich dir beim nächsten Mal:", size = 15.sp, color = C.Leise)
        Tip { TipLines(tips) }
    }
}

@Composable
internal fun TipLines(tips: List<String>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    tips.forEach { T(it, size = 15.sp, color = C.Nacht) }
}

@Composable
private fun Question(text: String, options: List<String>, chosen: Int?, onSelect: (Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    T(text)
    Segmented(options, chosen ?: -1, background = C.Nacht, onSelect = onSelect)
}

/** Sagt in kurzen Sätzen, was heute anders war als im Plan. */
internal fun changes(data: AppData, old: PlanDay, new: PlanDay): List<String> {
    val gone = old.items.filter { o -> new.items.none { it.id == o.id } }.map { "${data.exercise(it.exerciseId).name} fiel aus." }
    return new.items.mapNotNull { n ->
        val name = data.exercise(n.exerciseId).name
        val o = old.items.firstOrNull { it.id == n.id } ?: return@mapNotNull "$name kam dazu."
        val diff = n.sets - o.sets
        val sets = when {
            diff == 0 -> null
            abs(diff) == 1 -> "einen Satz ${if (diff > 0) "mehr" else "weniger"}"
            else -> "${abs(diff)} Sätze ${if (diff > 0) "mehr" else "weniger"}"
        }
        when {
            n.exerciseId != o.exerciseId -> "$name statt ${data.exercise(o.exerciseId).name}" + (sets?.let { ", $it." } ?: ".")
            sets != null -> "$name hatte $sets."
            else -> null
        }
    } + gone
}
