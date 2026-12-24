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
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.PlanDay
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.domain.AdviceKind
import de.gainsferatu.app.domain.Coach
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.WeekAdvice
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun StatisticsScreen(vm: AppViewModel) {
    val data = vm.data
    // Meisttrainierte Übungen zuerst.
    val trained = remember(data) {
        data.sessions.flatMap { s -> s.exercises.filter { it.sets.isNotEmpty() }.map { it.exerciseId } }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }
    }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val exerciseId = chosen?.takeIf { it in trained } ?: trained.firstOrNull { data.exercise(it).main } ?: trained.firstOrNull()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), Arrangement.spacedBy(24.dp)) {
        Title("Statistik", Modifier.padding(top = 20.dp))
        if (data.sessions.isEmpty()) {
            Tip("Nach deinem ersten Training zeige ich dir hier, wie du wächst.")
            return@Column
        }
        if (exerciseId != null) ExerciseTrend(vm, exerciseId, trained) { chosen = it }
        MaxList(vm, trained)
        data.standardPlan?.let { NextWeek(vm, it) }
        Week(vm)
        val sessions = remember(data.sessions) { data.sessions.sortedByDescending { it.startedAt } }
        var shown by rememberSaveable { mutableIntStateOf(20) }
        Card {
            Heading("Alle Einheiten", Modifier.padding(bottom = 8.dp))
            sessions.take(shown).forEach { s -> SessionRow(s) { vm.open(Screen.SessionInfo(s.id)) } }
        }
        if (sessions.size > shown) SmallButton("Mehr zeigen", Modifier.fillMaxWidth()) { shown += 40 }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ExerciseTrend(vm: AppViewModel, id: String, trained: List<String>, onChoose: (String) -> Unit) {
    val data = vm.data
    val exercise = data.exercise(id)
    val past = remember(data, id) { Rules.past(data, id) }
    val reps = exercise.timed || past.all { p -> p.log.sets.all { it.kg <= 0 } }
    val now = System.currentTimeMillis()
    val points = past.filter { now - it.session.startedAt < 183L * Rules.DAY_MS }.mapNotNull { chartPoint(it, true, reps) }.sortedBy { it.at }
    val unit = if (reps) exercise.repUnit else "kg"
    Card(gap = 8.dp, vertical = 12.dp) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = "Andere Übung wählen") {
                    vm.sheet = {
                        Heading("Welche Übung?")
                        trained.forEach { t ->
                            SmallButton(data.exercise(t).name, Modifier.fillMaxWidth(), color = if (t == id) C.Text else C.Bedien, textColor = if (t == id) C.Nacht else C.Text) {
                                onChoose(t)
                                vm.sheet = null
                            }
                        }
                    }
                },
                Arrangement.spacedBy(8.dp),
                Alignment.CenterVertically,
            ) {
                T(exercise.name, Modifier.weight(1f, fill = false), 16.sp, C.Leise, maxLines = 1)
                LineIcon(Icons.DOWN, 18.dp, C.Leise)
            }
        if (points.isNotEmpty()) Num("${oneDigit(points.last().value)} $unit", size = 52.sp, weight = FontWeight.SemiBold)
        if (points.isEmpty()) {
            T("Für ein geschätztes 1RM brauche ich einen Satz mit höchstens 10 Wiederholungen.", size = 15.sp, color = C.Leise)
        } else {
            val normal = points.filter { !it.deload }
            val change = if (normal.size > 1) normal.last().value - normal.first().value else 0.0
            val name = if (reps) "Bester Satz" else "1RM, geschätzt"
            T(
                name + when {
                    change >= 0.05 -> ", ${oneDigit(change)} $unit mehr seit ${dayText(normal.first().at)}"
                    change <= -0.05 -> ", ${oneDigit(-change)} $unit weniger seit ${dayText(normal.first().at)}"
                    else -> ""
                },
                size = 15.sp, color = C.Leise,
            )
            Box(Modifier.padding(top = 12.dp, bottom = 8.dp).clickable(onClickLabel = "Verlauf öffnen") { vm.open(Screen.ExerciseInfo(id, history = true)) }) {
                LineChart(points, unit, 150.dp, label = false)
            }
        }
    }
}

/** 1RM aller Übungen mit Gewicht, meisttrainierte zuerst. */
@Composable
private fun MaxList(vm: AppViewModel, trained: List<String>) {
    val data = vm.data
    val rows = remember(data) {
        val now = System.currentTimeMillis()
        trained.filter { !data.exercise(it).timed }.mapNotNull { id -> Rules.maxTrend(Rules.past(data, id), now)?.let { id to it } }
    }
    if (rows.isEmpty()) return
    var all by rememberSaveable { mutableStateOf(false) }
    Card(gap = 8.dp, bottom = 8.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Heading("1RM je Übung")
            T("Bester Satz zuletzt, verglichen mit vor 4 Wochen", size = 15.sp, color = C.Leise)
        }
        Column {
            rows.take(if (all) rows.size else SHOWN_MAX).forEach { (id, trend) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClickLabel = "Verlauf öffnen") { vm.open(Screen.ExerciseInfo(id, history = true)) }.padding(vertical = 6.dp),
                    Arrangement.spacedBy(12.dp),
                    Alignment.CenterVertically,
                ) {
                    T(data.exercise(id).name, Modifier.weight(1f), weight = FontWeight.Medium)
                    Sparkline(trend.curve)
                    Column(Modifier.widthIn(min = 72.dp), horizontalAlignment = Alignment.End) {
                        Num("${oneDigit(trend.latest)} kg", size = 22.sp, weight = FontWeight.SemiBold)
                        val change = trend.change?.let(::signed).orEmpty()
                        if (change.isNotEmpty()) T("$change kg", size = 13.sp, color = C.Leise)
                    }
                }
            }
        }
        if (rows.size > SHOWN_MAX) SmallButton(if (all) "Weniger zeigen" else "Alle ${rows.size} zeigen", Modifier.fillMaxWidth().padding(bottom = 12.dp)) { all = !all }
    }
}

private const val SHOWN_MAX = 6

@Composable
private fun Sparkline(values: List<Double>) = Canvas(Modifier.size(58.dp, 28.dp)) {
    if (values.size < 2) return@Canvas
    val edge = 2.dp.toPx()
    val low = values.min()
    val span = (values.max() - low).takeIf { it > 0.01 }
    val points = values.mapIndexed { i, v ->
        val share = if (span == null) 0.5 else (v - low) / span
        Offset(edge + (size.width - 2 * edge) * i / (values.size - 1), (size.height - edge - (size.height - 2 * edge) * share).toFloat())
    }
    points.zipWithNext { a, b -> drawLine(C.Lachs, a, b, 2.dp.toPx(), StrokeCap.Round) }
}

/** Empfehlungen für die nächste Woche. Angehakte Zeilen wandern mit einem Druck in den Plan. */
@Composable
private fun NextWeek(vm: AppViewModel, plan: Plan) {
    val data = vm.data
    val advice = remember(data, plan) { WeekAdvice.forNextWeek(data, plan, System.currentTimeMillis()) }
    if (advice.isEmpty()) return
    var dropped by remember(plan.id) { mutableStateOf(emptySet<String>()) }
    val open = advice.filter { it.applicable && !it.applied }
    val chosen = open.filter { it.title !in dropped }
    val deload = advice.firstOrNull { it.kind == AdviceKind.DELOAD }
    Tip {
        T(if (deload != null) (if (deload.applicable) "${deload.title}?" else "Nächste Woche ist Deload dran.") else "Das steht nächste Woche an.", size = 15.sp, color = C.Nacht, weight = FontWeight.SemiBold)
        T(deload?.reason ?: "Tipp weg, was du nicht willst.", size = 15.sp, color = C.Nacht)
    }
    Card(vertical = 12.dp) {
        advice.filter { it.kind != AdviceKind.DELOAD || it.applicable }.forEach { a ->
            val on = a in chosen
            Row(
                Modifier.fillMaxWidth().heightIn(min = 68.dp)
                    .then(if (a in open) Modifier.clickable(onClickLabel = if (on) "Abwählen" else "Auswählen") { dropped = if (on) dropped + a.title else dropped - a.title } else Modifier)
                    .padding(vertical = 10.dp),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically,
            ) {
                Box(Modifier.size(22.dp)) { if (on || a.applied) LineIcon(Icons.CHECK, 22.dp, if (a.applied) C.Leise else C.Lachs) }
                Column(Modifier.weight(1f)) {
                    T(a.title, weight = FontWeight.Medium, maxLines = 2)
                    T(if (a.applied) "Übernommen. ${a.reason}" else a.reason, size = 14.sp, color = C.Leise)
                }
                Column(horizontalAlignment = Alignment.End) {
                    T(a.kind.label, size = 13.sp, color = adviceColor(a.kind), weight = FontWeight.SemiBold)
                    Num(a.change, size = 19.sp)
                }
            }
        }
    }
    if (chosen.isNotEmpty()) SmallButton("Empfehlungen in den Plan übernehmen", Modifier.fillMaxWidth()) { vm.applyAdvice(plan, chosen) }
}

private fun adviceColor(kind: AdviceKind) = when (kind) {
    AdviceKind.DELOAD -> C.Blau
    AdviceKind.REDUZIEREN -> C.Bernstein
    AdviceKind.STEIGERN -> C.Lachs
    AdviceKind.HALTEN -> C.Leise
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Week(vm: AppViewModel) = Card(gap = 16.dp) {
    val data = vm.data
    var back by rememberSaveable { mutableIntStateOf(0) }
    var volume by rememberSaveable { mutableStateOf(false) }
    val monday = Rules.monday(LocalDate.now()).minusWeeks(back.toLong())
    val sessions = remember(data, monday) { Rules.weekSessions(data, monday) }
    val stats = remember(sessions) { Rules.groupStats(data, sessions) }
    val done = sessions.filter { !it.skipped }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Heading(
            when (back) {
                0 -> "Diese Woche"
                1 -> "Letzte Woche"
                else -> "Vor $back Wochen"
            },
            Modifier.weight(1f),
        )
        IconButton(Icons.BACK, "Woche davor") { back++ }
        Spacer(Modifier.width(8.dp))
        IconButton(Icons.NEXT, "Woche danach", tint = if (back == 0) C.Bedien else C.Text) { if (back > 0) back-- }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Stat("${done.size}", if (done.size == 1) "Einheit" else "Einheiten")
        Stat(clockHours(done.sumOf { it.durationSec }), "Stunden")
        val kcal = done.mapNotNull { it.kcal }
        Stat(if (kcal.isEmpty() && done.isNotEmpty()) "–" else thousands(kcal.sum()), "kcal, geschätzt")
        val skipped = sessions.count { it.skipped }
        if (skipped > 0) Stat("$skipped", "ausgelassen")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T("Je Muskel", weight = FontWeight.SemiBold)
            if (!volume) T("Strich = Ziel ab ${WeekAdvice.FEW_SETS} Sätzen", size = 14.sp, color = C.Leise)
        }
        QuietChip("Sätze", !volume) { volume = false }
        QuietChip("Volumen", volume) { volume = true }
    }
    Column {
        val top = stats.maxOf { if (volume) it.volume else it.sets.toDouble() }.coerceAtLeast(if (volume) 1.0 else WeekAdvice.MANY_SETS.toDouble())
        stats.sortedByDescending { if (volume) it.volume else it.sets.toDouble() }.forEach { s ->
            val value = if (volume) s.volume else s.sets.toDouble()
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                T(s.group.label, Modifier.width(76.dp), 15.sp)
                Canvas(Modifier.weight(1f).height(20.dp)) {
                    val bar = 10.dp.toPx()
                    val y = (size.height - bar) / 2
                    val round = CornerRadius(bar / 2)
                    drawRoundRect(C.Knopf, Offset(0f, y), Size(size.width, bar), round)
                    drawRoundRect(C.Lachs, Offset(0f, y), Size(size.width * (value / top).toFloat(), bar), round)
                    if (!volume) {
                        val goal = size.width * (WeekAdvice.FEW_SETS / top).toFloat()
                        drawLine(C.Text, Offset(goal, 0f), Offset(goal, size.height), 2.dp.toPx())
                    }
                }
                Num(if (volume) "${thousands(value)} kg" else "${s.sets}", Modifier.width(if (volume) 76.dp else 28.dp), 19.sp, weight = FontWeight.SemiBold, align = TextAlign.End)
            }
        }
    }
}

private fun clockHours(seconds: Long) = "%d:%02d".format(seconds / 3600, seconds / 60 % 60)

private fun details(s: Session): String = listOfNotNull(
    dayText(s.startedAt),
    if (s.skipped) "ausgelassen" else "${(s.durationSec + 30) / 60} min",
    if (s.deload) "Deload" else null,
    s.distanceKm?.let { "${kgText(it)} km" },
    s.kcal?.let { if (s.source == Source.MANUELL) "ca. $it kcal" else "$it kcal" },
    if (s.source == Source.MANUELL) null else s.source.label,
).joinToString(", ")

@Composable
private fun SessionRow(s: Session, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(onClick = onClick),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        T(s.title, size = 17.sp, color = if (s.skipped) C.Leise else C.Text, weight = FontWeight.SemiBold)
        T(details(s), size = 14.sp, color = C.Leise)
    }
    LineIcon(Icons.NEXT, 20.dp, C.Leise)
}

/** Kennzahlen einer Einheit, je zwei nebeneinander. */
@Composable
private fun SessionFacts(s: Session) = Card(gap = 20.dp) {
    val sets = s.exercises.sumOf { e -> e.sets.count { it.kind != SetKind.AUFWAERMEN } }
    val facts = listOfNotNull(
        clock(s.durationSec) to "Dauer",
        if (s.kind == SessionKind.KRAFT) "$sets" to (if (sets == 1) "Satz" else "Sätze") else null,
        if (s.kind == SessionKind.KRAFT) "${thousands(s.volume)} kg" to "Bewegt" else null,
        s.distanceKm?.let { "${kgText(it)} km" to "Strecke" },
        s.distanceKm?.takeIf { it > 0 }?.let { clock((s.durationSec / it).toLong()) to "min je km" },
        s.rounds?.let { "$it" to (if (it == 1) "Runde" else "Runden") },
        s.kcal?.let { "${thousands(it)} kcal" to (if (s.source == Source.MANUELL) "Verbraucht, geschätzt" else "Verbraucht, ${s.source.label}") },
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

@Composable
fun SessionInfoScreen(vm: AppViewModel, id: String) {
    val s = vm.data.sessions.firstOrNull { it.id == id } ?: return
    Page(
        s.title,
        onBack = { vm.back() },
        action = {
            IconButton(Icons.TRASH, "Einheit löschen") {
                vm.back()
                vm.deleteSession(id)
            }
        },
    ) {
        T(details(s), color = C.Leise)
        if (s.skipped) return@Page
        SessionFacts(s)
        s.exercises.forEach { log ->
            val exercise = vm.data.exercise(log.exerciseId)
            Card(onClick = { vm.open(Screen.ExerciseInfo(exercise.id, history = true)) }) {
                T(exercise.name, Modifier.padding(bottom = 8.dp), 17.sp, weight = FontWeight.SemiBold)
                SetTable(log, exercise)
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
            SessionFacts(s)
            if (s.kcal == null) T("Für die Kalorien fehlt dein Körpergewicht. Trag es im Bereich Körper ein.", size = 15.sp, color = C.Leise)
            if (screen.records.isNotEmpty()) {
                Tip {
                    T("Neuer Bestwert!", size = 15.sp, color = C.Nacht, weight = FontWeight.SemiBold)
                    screen.records.forEach { T("${it.exercise}: ${it.text}", size = 15.sp, color = C.Nacht) }
                }
            } else {
                Tip(Coach.summary(vm.data, s))
            }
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
                            T("1RM", Modifier.width(56.dp), 13.sp, C.Leise, align = TextAlign.End)
                        }
                    }
                    done.forEach { log ->
                        val exercise = vm.data.exercise(log.exerciseId)
                        val best = log.sets.filter { !it.failed && it.kind != SetKind.AUFWAERMEN }
                            .maxWithOrNull(compareBy({ if (it.kind == SetKind.ZUSATZ) 0 else 1 }, { it.band?.ordinal ?: 0 }, { if (exercise.timed) 0.0 else Rules.oneRepMax(it) ?: 0.0 }, { it.kg }, { it.reps }))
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
                                Num(max?.let(::oneDigit) ?: "–", Modifier.width(56.dp), 20.sp, weight = FontWeight.SemiBold, align = TextAlign.End)
                            }
                        }
                    }
                }
            }
        }
        BigButton("Fertig", Modifier.padding(top = 12.dp, bottom = 24.dp)) { vm.tab(Screen.Training) }
    }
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
