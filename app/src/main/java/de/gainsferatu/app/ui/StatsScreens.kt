package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.domain.AdviceKind
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.WeekAdvice
import java.time.LocalDate

@Composable
fun StatisticsScreen(vm: AppViewModel) {
    val data = vm.data
    // Meisttrainierte Übungen zuerst.
    val trained = remember(data) {
        data.sessions.flatMap { s -> s.exercises.map { it.exerciseId } }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }
    }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val exerciseId = chosen?.takeIf { it in trained } ?: trained.firstOrNull { data.exercise(it).main } ?: trained.firstOrNull()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(14.dp)) {
        Title("Statistik", Modifier.padding(top = 16.dp))
        if (data.sessions.isEmpty()) {
            Tip("Nach deinem ersten Training zeige ich dir hier, wie du wächst.")
            return@Column
        }
        if (exerciseId != null) ExerciseTrend(vm, exerciseId, trained) { chosen = it }
        data.standardPlan?.let { NextWeek(vm, it) }
        Week(vm)
        Heading("Alle Einheiten")
        val sessions = remember(data.sessions) { data.sessions.sortedByDescending { it.startedAt } }
        var shown by rememberSaveable { mutableIntStateOf(20) }
        Column {
            sessions.take(shown).forEach { s ->
                SessionRow(s) { vm.open(Screen.SessionInfo(s.id)) }
                Divider()
            }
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
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 44.dp).clickable(onClickLabel = "Andere Übung wählen") {
                    vm.sheet = {
                        Heading("Welche Übung?")
                        trained.forEach { t ->
                            SmallButton(data.exercise(t).name, Modifier.fillMaxWidth(), color = if (t == id) C.Text else C.Knopf, textColor = if (t == id) C.Nacht else C.Text) {
                                onChoose(t)
                                vm.sheet = null
                            }
                        }
                    }
                },
                Arrangement.spacedBy(8.dp),
                Alignment.CenterVertically,
            ) {
                T(exercise.name, Modifier.weight(1f, fill = false), 17.sp, weight = FontWeight.SemiBold, maxLines = 1)
                LineIcon(Icons.DOWN, 18.dp)
            }
            if (points.isNotEmpty()) Num("${oneDigit(points.last().value)} $unit", size = 40.sp, weight = FontWeight.SemiBold)
        }
        if (points.isEmpty()) {
            T("Für ein geschätztes Maximum brauche ich einen Satz mit höchstens 10 Wiederholungen.", size = 15.sp, color = C.Leise)
        } else {
            val normal = points.filter { !it.deload }
            val change = if (normal.size > 1) normal.last().value - normal.first().value else 0.0
            val name = if (reps) "Bester Satz" else "Geschätztes Maximum"
            T(
                name + when {
                    change >= 0.05 -> ", ${oneDigit(change)} $unit mehr seit ${dayText(normal.first().at)}"
                    change <= -0.05 -> ", ${oneDigit(-change)} $unit weniger seit ${dayText(normal.first().at)}"
                    else -> ""
                },
                size = 15.sp, color = C.Leise,
            )
            Box(Modifier.clickable(onClickLabel = "Verlauf öffnen") { vm.open(Screen.ExerciseInfo(id, history = true)) }) {
                LineChart(points, unit, 150.dp)
            }
        }
    }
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
    Heading("Nächste Woche")
    val deload = advice.firstOrNull { it.kind == AdviceKind.DELOAD }
    Tip(if (deload != null) "${deload.title}. ${deload.reason}" else "Das steht an. Tipp weg, was du nicht willst.")
    Column {
        advice.filter { it.kind != AdviceKind.DELOAD || it.applicable }.forEach { a ->
            val on = a in chosen
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp)
                    .then(if (a in open) Modifier.clickable(onClickLabel = if (on) "Abwählen" else "Auswählen") { dropped = if (on) dropped + a.title else dropped - a.title } else Modifier)
                    .padding(vertical = 6.dp),
                Arrangement.spacedBy(10.dp),
                Alignment.CenterVertically,
            ) {
                Box(Modifier.size(22.dp)) { if (on || a.applied) LineIcon(Icons.CHECK, 22.dp, if (a.applied) C.Leise else C.Lachs) }
                Column(Modifier.weight(1f)) {
                    T(a.title, weight = FontWeight.Medium, maxLines = 2)
                    T(if (a.applied) "Übernommen. ${a.reason}" else a.reason, size = 14.sp, color = C.Leise)
                }
                Column(horizontalAlignment = Alignment.End) {
                    T(a.kind.label, size = 13.sp, color = adviceColor(a.kind), weight = FontWeight.SemiBold)
                    Num(a.change, size = 17.sp)
                }
            }
            Divider()
        }
    }
    if (chosen.isNotEmpty()) BigButton("In den Plan übernehmen") { vm.applyAdvice(plan, chosen) }
}

private fun adviceColor(kind: AdviceKind) = when (kind) {
    AdviceKind.DELOAD -> C.Blau
    AdviceKind.REDUZIEREN -> C.Bernstein
    AdviceKind.STEIGERN -> C.Lachs
    AdviceKind.HALTEN -> C.Leise
}

@Composable
private fun Week(vm: AppViewModel) {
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
        IconButton(Icons.BACK, "Woche davor", size = 44.dp) { back++ }
        Spacer(Modifier.width(8.dp))
        IconButton(Icons.NEXT, "Woche danach", size = 44.dp, tint = if (back == 0) C.Linie else C.Text) { if (back > 0) back-- }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Stat("${done.size}", if (done.size == 1) "Einheit" else "Einheiten")
        Stat(clockHours(done.sumOf { it.durationSec }), "Stunden")
        val kcal = done.mapNotNull { it.kcal }
        Stat(if (kcal.isEmpty() && done.isNotEmpty()) "–" else thousands(kcal.sum()), "kcal, geschätzt")
        val skipped = sessions.count { it.skipped }
        if (skipped > 0) Stat("$skipped", "ausgelassen")
    }
    Segmented(listOf("Sätze", "Volumen"), if (volume) 1 else 0) { volume = it == 1 }
    Column {
        val top = stats.maxOf { if (volume) it.volume else it.sets.toDouble() }.coerceAtLeast(1.0)
        stats.sortedByDescending { if (volume) it.volume else it.sets.toDouble() }.forEach { s ->
            val value = if (volume) s.volume else s.sets.toDouble()
            Row(Modifier.fillMaxWidth().height(26.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                T(s.group.label, Modifier.width(76.dp), 14.sp)
                Box(Modifier.weight(1f)) {
                    if (value > 0) {
                        Box(
                            Modifier.fillMaxWidth((value / top).toFloat()).height(12.dp)
                                .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)).background(C.Lachs),
                        )
                    }
                }
                Num(if (volume) "${thousands(value)} kg" else "${s.sets}", Modifier.width(if (volume) 72.dp else 28.dp), 17.sp, weight = FontWeight.SemiBold, align = TextAlign.End)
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
    Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        T(s.title, size = 17.sp, color = if (s.skipped) C.Leise else C.Text, weight = FontWeight.SemiBold)
        T(details(s), size = 14.sp, color = C.Leise)
    }
    LineIcon(Icons.NEXT, 20.dp, C.Leise)
}

@Composable
private fun ColumnScope.SessionFacts(s: Session) {
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Stat(clock(s.durationSec), "Dauer")
        if (s.kind == SessionKind.KRAFT) Stat("${thousands(s.volume)} kg", "Volumen")
        s.distanceKm?.let {
            Stat("${kgText(it)} km", "Strecke")
            if (it > 0) Stat(clock((s.durationSec / it).toLong()), "min je km")
        }
        s.rounds?.let { Stat("$it", if (it == 1) "Runde" else "Runden") }
        s.kcal?.let { Stat("$it", if (s.source == Source.MANUELL) "kcal, geschätzt" else "kcal, ${s.source.label}") }
    }
    if (s.avgPulse != null) T("Puls im Schnitt ${s.avgPulse}" + (s.maxPulse?.let { ", höchstens $it" } ?: ""), size = 15.sp, color = C.Leise)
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
                T(exercise.name, weight = FontWeight.SemiBold)
                SetTable(log, exercise)
            }
        }
    }
}

@Composable
fun SummaryScreen(vm: AppViewModel, screen: Screen.Summary) {
    val s = vm.data.sessions.firstOrNull { it.id == screen.sessionId } ?: return
    var applied by remember { mutableStateOf(false) }
    Page(
        "Geschafft!",
        onBack = { vm.back() },
        bottom = { BigButton("Fertig") { vm.tab(Screen.Training) } },
    ) {
        T("${s.title}, ${dayText(s.startedAt)}", color = C.Leise)
        SessionFacts(s)
        if (s.kcal == null) T("Für die Kalorien fehlt dein Körpergewicht. Trag es im Bereich Körper ein.", size = 15.sp, color = C.Leise)
        if (screen.records.isNotEmpty()) {
            Tip {
                T("Neuer Bestwert!", size = 17.sp, color = C.Nacht, weight = FontWeight.SemiBold)
                screen.records.forEach { T("${it.exercise}: ${it.text}", size = 15.sp, color = C.Nacht) }
            }
        } else {
            Tip("Gut gemacht. Iss was und schlaf, am besten bei Dunkelheit.")
        }
        val day = screen.changedDay
        if (day != null) {
            Card {
                Heading("Im Training geändert")
                T("So sähe ${day.name} mit deinen Änderungen aus:", Modifier.padding(vertical = 4.dp), 15.sp, C.Leise)
                day.items.forEach { T("${vm.data.exercise(it.exerciseId).name}: ${it.sets} ${if (it.sets == 1) "Satz" else "Sätze"}", size = 15.sp) }
                SmallButton(
                    if (applied) "Übernommen" else "In den Plan übernehmen",
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    if (applied) Icons.CHECK else null,
                ) {
                    if (!applied) vm.applyDay(day)
                    applied = true
                }
            }
        }
        s.exercises.forEach { log ->
            val exercise = vm.data.exercise(log.exerciseId)
            Card {
                T(exercise.name, weight = FontWeight.SemiBold)
                SetTable(log, exercise)
            }
        }
    }
}
