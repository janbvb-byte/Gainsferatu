package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.Load
import de.gainsferatu.app.data.Muscle
import de.gainsferatu.app.data.load
import de.gainsferatu.app.data.MuscleGroup
import de.gainsferatu.app.data.RepMax
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.domain.Alternatives
import de.gainsferatu.app.domain.Coach
import de.gainsferatu.app.domain.Past
import de.gainsferatu.app.domain.Rules

private val gear = listOf(
    "Alle" to Equipment.entries.toSet(),
    "Hanteln" to setOf(Equipment.LANGHANTEL, Equipment.KURZHANTEL, Equipment.KETTLEBELL),
    "Geräte" to setOf(Equipment.GERAET),
    "Kabel" to setOf(Equipment.KABEL),
    "Körpergewicht" to setOf(Equipment.KOERPERGEWICHT),
    "Bänder" to setOf(Equipment.BAND),
)

@Composable
fun LibraryScreen(vm: AppViewModel, screen: Screen.Library) {
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableIntStateOf(if (screen.mode == LibraryMode.HIIT) 4 else 0) }
    val replacing = remember { vm.running.session?.let { it.items.getOrNull(it.current) }?.takeIf { screen.mode == LibraryMode.ERSETZEN }?.let { vm.data.exercise(it.exerciseId) } }
    val fitting = remember(replacing) {
        val s = vm.running.session
        if (replacing == null || s == null) emptyList() else Alternatives.find(vm.data, replacing, Coach.gear(vm.data, s), s.items.map { it.exerciseId }.toSet()).map { it.id }
    }
    var group by remember { mutableStateOf(replacing?.primary?.firstOrNull()?.group) }
    val all = remember(vm.data.customExercises) { vm.data.allExercises() }
    val found = all.filter { e ->
        val words = search.trim().split(' ').filter { it.isNotEmpty() }
        val text = (listOf(e.name, e.equipment.label) + (e.primary + e.secondary).flatMap { listOf(it.label, it.group.label) }).joinToString(" ")
        e.equipment in gear[filter].second && (group == null || e.primary.any { it.group == group }) && words.all { text.contains(it, true) } && e.id != replacing?.id
    }.sortedWith(
        // Beim Ersetzen steht oben, was am besten passt und am heutigen Ort geht.
        compareBy(
            { e -> fitting.indexOf(e.id).let { if (it < 0) fitting.size else it } },
            { if (replacing == null || it.primary.firstOrNull() == replacing.primary.firstOrNull()) 0 else 1 },
        ),
    )
    val hint = when (screen.mode) {
        LibraryMode.EINHEIT -> "Antippen fügt die Übung zum Training hinzu."
        LibraryMode.TRAININGSTAG -> "Antippen fügt die Übung zum Trainingstag hinzu."
        LibraryMode.HIIT -> "Antippen fügt die Übung zu den Intervallen hinzu."
        LibraryMode.ZUORDNEN -> "Antippen ordnet die Übung zu."
        LibraryMode.ERSETZEN -> "Antippen ersetzt ${replacing?.name ?: "die Übung"} für heute."
        LibraryMode.STOEBERN -> null
    }

    fun pick(e: Exercise) {
        when (screen.mode) {
            LibraryMode.STOEBERN -> vm.open(Screen.ExerciseInfo(e.id))
            LibraryMode.EINHEIT -> {
                vm.addExercise(e.id)
                vm.back()
            }
            LibraryMode.ERSETZEN -> {
                vm.replaceExercise(e.id)
                vm.back()
            }
            LibraryMode.TRAININGSTAG -> {
                addToDay(vm, screen.dayId.orEmpty(), e.id)
                vm.back()
            }
            LibraryMode.ZUORDNEN -> {
                vm.assignImport(e)
                vm.back()
            }
            LibraryMode.HIIT -> {
                vm.settings { it.copy(hiitExercises = it.hiitExercises + e.id) }
                vm.back()
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.padding(top = 16.dp, bottom = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            IconButton(Icons.BACK, "Zurück") { vm.back() }
            Title(if (replacing != null) "Ersetzen" else "Übungen", Modifier.weight(1f), 34.sp)
            IconButton(Icons.PLUS, "Eigene Übung anlegen") { vm.open(Screen.ExerciseEdit()) }
        }
        Field("Suche", search, placeholder = "Übung oder Muskel suchen", icon = Icons.SEARCH) { search = it }
        ChipRow { gear.forEachIndexed { i, (name, _) -> Chip(name, i == filter) { filter = i } } }
        ChipRow { MuscleGroup.entries.forEach { g -> Chip(g.label, g == group) { group = if (group == g) null else g } } }
        if (hint != null) T(hint, size = 15.sp, color = C.Leise)
        LazyColumn(Modifier.weight(1f).padding(top = 4.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(found, key = { it.id }) { e ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(RoundedCornerShape(20.dp)).background(C.Karte).clickable { pick(e) }.padding(horizontal = 12.dp, vertical = 12.dp),
                    Arrangement.spacedBy(16.dp),
                    Alignment.CenterVertically,
                ) {
                    Box(Modifier.clickable(onClickLabel = "Anleitung öffnen") { vm.open(Screen.ExerciseInfo(e.id)) }) { ExercisePicture(e) }
                    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                        T(e.name, size = 17.sp, weight = FontWeight.Medium, maxLines = 2)
                        T(listOfNotNull(e.primary.firstOrNull()?.label, e.equipment.label).joinToString(), size = 14.sp, color = C.Leise)
                    }
                }
            }
            if (found.isEmpty()) {
                item { Tip("Dazu kenne ich nichts. Leg die Übung oben mit dem Plus selbst an.") }
            }
        }
    }
}

@Composable
fun ExerciseInfoScreen(vm: AppViewModel, screen: Screen.ExerciseInfo) {
    val exercise = vm.data.exercise(screen.id)
    var tab by remember(screen) { mutableIntStateOf(if (screen.history) 1 else 0) }
    val session = vm.running.session
    val fromLibrary = vm.backStack.getOrNull(vm.backStack.lastIndex - 1) is Screen.Library
    Page(
        exercise.name,
        onBack = { vm.back() },
        action = if (exercise.custom) {
            { SmallButton("Ändern") { vm.open(Screen.ExerciseEdit(exercise.id)) } }
        } else {
            null
        },
        bottom = if (session != null && tab == 0 && fromLibrary) {
            {
                BigButton("Zum Training hinzufügen") {
                    vm.addExercise(exercise.id)
                    while (vm.screen != Screen.Workout && vm.backStack.size > 1) vm.back()
                    if (vm.screen != Screen.Workout) vm.open(Screen.Workout)
                }
            }
        } else {
            null
        },
    ) {
        Segmented(listOf("Anleitung", "Verlauf"), tab) { tab = it }
        if (tab == 0) Guide(exercise) else History(vm, exercise)
    }
}

@Composable
private fun Guide(exercise: Exercise) {
    ExercisePositions(exercise)
    if (exercise.steps.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Heading("So geht es")
            exercise.steps.forEachIndexed { i, step ->
                Row {
                    Num("${i + 1}", Modifier.width(30.dp), 20.sp, C.Lachs, FontWeight.SemiBold)
                    T(step, Modifier.weight(1f))
                }
            }
        }
    }
    Card(gap = 20.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BodyView(exercise, showBack = false, DpSize(56.dp, 162.dp))
                BodyView(exercise, showBack = true, DpSize(56.dp, 162.dp))
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp)) {
                Legend(C.Rot, "Hauptmuskel", exercise.primary)
                if (exercise.secondary.isNotEmpty()) Legend(C.Lachs, "Hilft mit", exercise.secondary)
            }
        }
        T("Gerät: ${exercise.equipment.label}", size = 15.sp, color = C.Leise)
    }
    if (exercise.mistakes.isNotEmpty()) {
        Tip {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                exercise.mistakes.forEach { T(it, size = 15.sp, color = C.Nacht) }
            }
        }
    }
}

@Composable
private fun Legend(color: Color, label: String, muscles: List<Muscle>) = Row(Modifier, Arrangement.spacedBy(12.dp)) {
    Box(Modifier.padding(top = 5.dp).size(10.dp).background(color, CircleShape))
    Column {
        T(label, size = 15.sp, color = C.Leise)
        T(muscles.joinToString { it.label }, size = 15.sp)
    }
}

/** Wert einer Einheit für die Kurve. Ohne Gewicht zählt die beste Wiederholungszahl. */
fun chartPoint(past: Past, max: RepMax?, reps: Boolean): Point? {
    val done = past.log.sets.filter { !it.failed && (it.kind == SetKind.ARBEIT || it.kind == SetKind.VERSUCH) }
    val value = when {
        reps -> done.maxOfOrNull { it.reps }?.toDouble()
        max != null -> Rules.bestMax(past.log)?.let(max::of)
        else -> done.maxOfOrNull { it.kg }
    }
    return value?.let { Point(past.session.startedAt, it, past.session.deload) }
}

@Composable
private fun History(vm: AppViewModel, exercise: Exercise) {
    val past = remember(vm.data, exercise.id) { Rules.past(vm.data, exercise.id) }
    if (past.isEmpty()) {
        Tip("Noch nie trainiert. Das ändern wir.")
        return
    }
    val reps = past.all { p -> p.log.sets.all { it.kg <= 0 } } || exercise.timed
    var weight by remember { mutableStateOf(false) }
    val rm = vm.data.settings.repMax
    var months by remember { mutableIntStateOf(6) }
    val now = System.currentTimeMillis()
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        if (reps) {
            Stat("${past.flatMap { it.log.sets }.filter { !it.failed && it.kind != SetKind.AUFWAERMEN }.maxOfOrNull { it.reps } ?: 0}", "Beste ${exercise.repUnit}")
        } else {
            Stat(Rules.testedMax(past)?.let { "${kgText(it)} kg" } ?: "–", "1RM, getestet")
            Stat(Rules.currentMax(past, now)?.let { "${oneDigit(rm.of(it))} kg" } ?: "–", "${rm.label}, geschätzt")
        }
        Stat("${past.map { it.session.id }.distinct().size}", "Einheiten")
    }
    val points = past.filter { now - it.session.startedAt < months * 30.5 * Rules.DAY_MS }
        .mapNotNull { chartPoint(it, rm.takeIf { !weight }, reps) }.sortedBy { it.at }
    Card(gap = 12.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (!reps) {
                QuietChip(rm.label, !weight) { weight = false }
                QuietChip("Gewicht", weight) { weight = true }
            }
            Spacer(Modifier.weight(1f))
            QuietChip("3 Mon.", months == 3) { months = 3 }
            QuietChip("6 Mon.", months == 6) { months = 6 }
        }
        if (points.isEmpty()) T("Keine Werte in diesem Zeitraum.", color = C.Leise) else LineChart(points, if (reps) exercise.repUnit else "kg")
    }
    past.take(60).forEach { p -> PastCard(p, exercise, rm) }
}

@Composable
fun Stat(value: String, label: String, modifier: Modifier = Modifier, size: TextUnit = 32.sp) = Column(modifier, Arrangement.spacedBy(2.dp)) {
    Num(value, size = size, weight = FontWeight.SemiBold)
    T(label, size = 14.sp, color = C.Leise)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseEditScreen(vm: AppViewModel, id: String?) {
    var e by remember { mutableStateOf(id?.let(vm.data::exercise) ?: Exercise("", "", Equipment.KURZHANTEL, emptyList())) }
    val ready = e.name.isNotBlank() && e.primary.isNotEmpty()
    Page(
        "Eigene Übung",
        onBack = { vm.back() },
        bottom = {
            BigButton(if (ready) "Übung speichern" else if (e.name.isBlank()) "Name fehlt noch" else "Hauptmuskel fehlt noch", enabled = ready) {
                vm.saveExercise(e.copy(name = e.name.trim()))
                vm.back()
            }
        },
    ) {
        Field("Name", e.name) { e = e.copy(name = it) }
        Heading("Gerät")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Equipment.entries.forEach { q -> Chip(q.label, e.equipment == q) { e = e.copy(equipment = q) } }
        }
        Heading("Hauptmuskeln")
        MusclePick(e.primary) { e = e.copy(primary = it, secondary = e.secondary - it.toSet()) }
        Heading("Hilfsmuskeln")
        MusclePick(e.secondary) { e = e.copy(secondary = it - e.primary.toSet()) }
        Heading("Gezählt wird in")
        Segmented(listOf("Wiederholungen", "Sekunden"), if (e.timed) 1 else 0) { e = e.copy(timed = it == 1) }
        if (!e.timed) {
            Heading("Du trägst das Gewicht ein")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Load.entries.forEach { l -> Chip(l.label, e.load == l) { e = e.copy(ownLoad = l) } }
            }
            T("Danach rechnet die App das bewegte Gewicht aus.", size = 15.sp, color = C.Leise)
        }
        Field("Notiz zur Ausführung", e.steps.joinToString(" ")) { text -> e = e.copy(steps = if (text.isEmpty()) emptyList() else listOf(text)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MusclePick(selected: List<Muscle>, onChange: (List<Muscle>) -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Muscle.entries.forEach { m -> Chip(m.label, m in selected) { onChange(if (m in selected) selected - m else selected + m) } }
}
