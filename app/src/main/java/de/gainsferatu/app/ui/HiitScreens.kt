package de.gainsferatu.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.Activity
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.HiitMoves
import de.gainsferatu.app.data.HiitRun
import de.gainsferatu.app.data.HiitWorkout
import de.gainsferatu.app.data.HiitWorkouts
import de.gainsferatu.app.data.HiitZone
import de.gainsferatu.app.data.Intensity
import de.gainsferatu.app.data.Settings
import de.gainsferatu.app.domain.ActivityKcal
import de.gainsferatu.app.domain.HiitMix
import kotlin.math.roundToInt

private val tempos = listOf(30 to 30, 35 to 25, 40 to 20, 45 to 15)

private fun kcal(data: AppData, w: HiitWorkout): Int? = ActivityKcal.of(data.activity(Activities.HIIT), data.bodyKg, w.seconds, w.level)

private fun size(w: HiitWorkout) = if (w.rounds == 1) "${w.exercises.size}" else "${w.exercises.size} × ${w.rounds}"

private fun numbers(data: AppData, w: HiitWorkout) = listOfNotNull(
    Triple("Zeit", clock(w.seconds), "min"),
    Triple("Übungen", size(w), ""),
    kcal(data, w)?.let { Triple("Kalorien", thousands(it), "kcal") },
)

/** "Beine, mittel, Sprung" */
private fun traits(e: Exercise): String {
    val move = HiitMoves.byId[e.id] ?: return listOfNotNull(e.primary.firstOrNull()?.group?.label, e.equipment.label).joinToString(", ")
    val zone = when (move.zone) {
        HiitZone.BEINE -> "Beine"
        HiitZone.OBEN -> "Oberkörper"
        HiitZone.BAUCH -> "Bauch"
        HiitZone.AUSDAUER -> "Ausdauer"
    }
    return "$zone, ${move.levelName}, ${if (move.jump) "Sprung" else "leise"}"
}

private fun summary(w: HiitWorkout): String = listOfNotNull(
    "${clock(w.seconds)} min",
    HiitMix.name(w.level),
    "leise".takeIf { w.quiet || w.jumps == 0 },
).joinToString(", ")

private class WorkoutFilter(val label: String, val test: (HiitWorkout) -> Boolean)

private fun mostly(w: HiitWorkout, zone: HiitZone) = w.exercises.count { HiitMoves.byId[it]?.zone == zone } * 2 > w.exercises.size

// ---- Startseite ----

@Composable
internal fun ColumnScope.HiitHome(vm: AppViewModel, a: Activity) {
    val data = vm.data
    val first = data.hiitLast ?: HiitWorkouts.all.first { it.id == "erste_nacht" }
    val own = data.hiitWorkouts
    val filters = listOfNotNull(
        WorkoutFilter("Alle") { true },
        if (own.isEmpty()) null else WorkoutFilter("Eigene") { w -> own.any { it.id == w.id } },
        WorkoutFilter("Leise") { it.quiet || it.jumps == 0 },
        WorkoutFilter("Bis 10 min") { it.seconds <= 600 },
        WorkoutFilter("Bauch") { mostly(it, HiitZone.BAUCH) },
        WorkoutFilter("Beine") { mostly(it, HiitZone.BEINE) },
    )
    var chosen by rememberSaveable { mutableStateOf("Alle") }
    val filter = filters.firstOrNull { it.label == chosen } ?: filters.first()
    ScrollArea(16.dp) {
        Card(color = C.Knopf, gap = 16.dp, onClick = { vm.openHiit(first) }) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    T(if (data.hiitLast != null) "Zuletzt" else "Zum Einstieg", size = 14.sp, color = C.Leise)
                    T(first.name, size = 22.sp, weight = FontWeight.SemiBold)
                }
                LineIcon(Icons.NEXT, 20.dp, C.Leise)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                first.moves.take(6).forEach { ExercisePicture(data.exercise(it), 44.dp, 2.dp, C.Bedien) }
            }
            Values(numbers(data, first), 3)
        }
        Card(gap = 14.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Heading("Random")
                T("Ich misch dir passende Übungen.", size = 14.sp, color = C.Leise)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                listOf("Leicht", "Mittel", "Schwer").forEachIndexed { i, label ->
                    SmallButton(label, Modifier.weight(1f), padding = 6.dp) { vm.mixHiit(Intensity.entries[i]) }
                }
            }
        }
        ChipRow { filters.forEach { f -> Chip(f.label, f === filter) { chosen = f.label } } }
        val shown = (own + HiitWorkouts.all).filter(filter.test)
        Card(vertical = 8.dp) {
            if (shown.isEmpty()) T("Kein passendes Workout.", Modifier.padding(vertical = 16.dp), color = C.Leise)
            shown.forEach { w ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 76.dp).clickable(role = Role.Button) { vm.openHiit(w) },
                    Arrangement.spacedBy(14.dp),
                    Alignment.CenterVertically,
                ) {
                    ExercisePicture(data.exercise(w.moves.firstOrNull { it in HiitMoves.byId } ?: w.moves.first()), 56.dp)
                    NameAndTraits(w.name, summary(w))
                    LineIcon(Icons.NEXT, 20.dp, C.Leise)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            SmallButton("Eigenes", Modifier.weight(1f), Icons.PLUS) { vm.editHiit(null) }
            SmallButton("Freie Intervalle", Modifier.weight(1f), padding = 8.dp) { vm.open(Screen.HiitFree) }
        }
        History(vm, a)
    }
    StartButton(vm, a, first.name) { vm.startHiit(first) }
}

@Composable
private fun RowScope.NameAndTraits(name: String, traits: String) = Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
    T(name, weight = FontWeight.SemiBold)
    T(traits, size = 14.sp, color = C.Leise)
}

@Composable
fun HiitFreeScreen(vm: AppViewModel) {
    val a = vm.data.activity(Activities.HIIT)
    Page("Freie Intervalle", onBack = { vm.back() }, gap = 16.dp, bottom = { BigButton("Starten") { vm.startHiit(a.id) } }) { HiitSetup(vm, a) }
}

// ---- Workout ansehen ----

@Composable
fun HiitPlanScreen(vm: AppViewModel) {
    val w = vm.hiitPlan ?: return
    val own = vm.data.hiitWorkouts.any { it.id == w.id }
    Page(
        w.name,
        onBack = { vm.back() },
        gap = 16.dp,
        action = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(Icons.EDIT, if (own) "Workout bearbeiten" else "Als eigenes Workout bearbeiten") { vm.editHiit(w) }
                if (own) IconButton(Icons.TRASH, "Workout löschen") { vm.deleteHiit(w.id) }
            }
        },
        bottom = {
            if (w.random) SmallButton("Neu mischen", Modifier.fillMaxWidth(), Icons.SYNC) { vm.mixHiit(w.level) }
            BigButton("Starten") { vm.startHiit(w) }
        },
    ) {
        Values(numbers(vm.data, w), 3, big = true)
        Card(gap = 12.dp) {
            T("Arbeit / Pause in Sekunden", size = 14.sp, color = C.Leise)
            val options = (tempos + (w.workSec to w.restSec)).distinct()
            Segmented(options.map { "${it.first}/${it.second}" }, options.indexOf(w.workSec to w.restSec), background = C.Nacht) { i ->
                vm.hiitPlan = w.copy(workSec = options[i].first, restSec = options[i].second)
            }
            CountRow("Runden", "${w.rounds}", { vm.hiitPlan = w.copy(rounds = (w.rounds - 1).coerceAtLeast(1)) }, { vm.hiitPlan = w.copy(rounds = (w.rounds + 1).coerceAtMost(10)) })
            if (w.jumps > 0) {
                SwitchRow("Ohne Sprünge", if (w.jumps == 1) "tauscht 1 Übung" else "tauscht ${w.jumps} Übungen", w.quiet, { vm.hiitPlan = w.copy(quiet = it) })
            }
        }
        Card(vertical = 12.dp) {
            w.moves.forEach { id ->
                val e = vm.data.exercise(id)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(onClickLabel = "Anleitung öffnen") { vm.open(Screen.ExerciseInfo(id)) },
                    Arrangement.spacedBy(14.dp),
                    Alignment.CenterVertically,
                ) {
                    ExercisePicture(e, 56.dp)
                    NameAndTraits(e.name, traits(e))
                    LineIcon(Icons.NEXT, 20.dp, C.Leise)
                }
            }
        }
    }
}

// ---- Eigenes Workout ----

@Composable
fun HiitEditScreen(vm: AppViewModel) {
    val w = vm.hiitEdit ?: return
    fun change(new: HiitWorkout) {
        vm.hiitEdit = new
    }
    Page(
        "Eigenes HIIT",
        onBack = { vm.back() },
        gap = 16.dp,
        bottom = { BigButton("Speichern", enabled = w.exercises.isNotEmpty()) { vm.saveHiit() } },
    ) {
        Field("Name", w.name, placeholder = "Eigenes HIIT") { change(w.copy(name = it)) }
        Card(gap = 12.dp) {
            CountRow("Arbeit", clock(w.workSec.toLong()), { change(w.copy(workSec = (w.workSec - 5).coerceAtLeast(5))) }, { change(w.copy(workSec = (w.workSec + 5).coerceAtMost(600))) })
            CountRow("Pause", clock(w.restSec.toLong()), { change(w.copy(restSec = (w.restSec - 5).coerceAtLeast(0))) }, { change(w.copy(restSec = (w.restSec + 5).coerceAtMost(600))) })
            CountRow("Runden", "${w.rounds}", { change(w.copy(rounds = (w.rounds - 1).coerceAtLeast(1))) }, { change(w.copy(rounds = (w.rounds + 1).coerceAtMost(10))) })
        }
        Segmented(listOf("Leicht", "Mittel", "Schwer"), w.level.ordinal) { change(w.copy(level = Intensity.entries[it])) }
        CardHead("Übungen", if (w.exercises.isEmpty()) "" else "${clock(w.seconds)} min", next = false)
        if (w.exercises.isEmpty()) Tip("Noch leer. Such dir Übungen aus oder lass den Zufall ran.")
        MoveList(vm, w, ::change)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            SmallButton("Übungen", Modifier.weight(1f), Icons.PLUS) { vm.open(Screen.HiitPick(free = false)) }
            SmallButton("Zufall", Modifier.weight(1f), Icons.SYNC) {
                val next = HiitMix.create(w.level, w.exercises.toSet()).exercises
                (next.firstOrNull { it !in w.exercises } ?: next.firstOrNull())?.let { change(w.copy(exercises = w.exercises + it)) }
            }
        }
    }
}

/** Übungen zum Verschieben am Griff und Entfernen. Dieselbe Übung darf mehrmals vorkommen. */
@Composable
private fun MoveList(vm: AppViewModel, w: HiitWorkout, change: (HiitWorkout) -> Unit) {
    var nextKey by remember { mutableIntStateOf(0) }
    var order by remember(w.exercises) { mutableStateOf(w.exercises.map { nextKey++ to it }) }
    var dragged by remember { mutableStateOf<Int?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val gap = 8.dp
    val row = 76.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val step = with(LocalDensity.current) { (row + gap).toPx() }

    fun moved(key: Int, by: Int): List<Pair<Int, String>> {
        val from = order.indexOfFirst { it.first == key }
        return order.toMutableList().apply { add((from + by).coerceIn(order.indices), removeAt(from)) }
    }

    fun store(list: List<Pair<Int, String>>) = change(w.copy(exercises = list.map { it.second }))
    val drag by rememberUpdatedState { key: Int, by: Float ->
        offset += by
        val rows = (offset / step).roundToInt()
        val before = order.indexOfFirst { it.first == key }
        if (rows != 0) {
            order = moved(key, rows)
            offset -= (order.indexOfFirst { it.first == key } - before) * step
        }
    }
    val drop by rememberUpdatedState {
        dragged = null
        offset = 0f
        store(order)
    }
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        order.forEachIndexed { i, (key, id) ->
            key(key) {
                val e = vm.data.exercise(id)
                Row(
                    Modifier.zIndex(if (dragged == key) 1f else 0f).graphicsLayer { translationY = if (dragged == key) offset else 0f }
                        .fillMaxWidth().height(row).clip(RoundedCornerShape(16.dp)).background(if (dragged == key) C.Bedien else C.Karte)
                        .semantics {
                            customActions = listOfNotNull(
                                if (i > 0) CustomAccessibilityAction("Hoch") { store(moved(key, -1)); true } else null,
                                if (i < order.lastIndex) CustomAccessibilityAction("Runter") { store(moved(key, 1)); true } else null,
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(52.dp, row).semantics { contentDescription = "${e.name} verschieben" }.pointerInput(key) {
                            detectVerticalDragGestures(
                                onDragStart = { dragged = key; offset = 0f },
                                onDragEnd = { drop() },
                                onDragCancel = { drop() },
                            ) { event, by ->
                                event.consume()
                                drag(key, by)
                            }
                        },
                        Alignment.Center,
                    ) { LineIcon(Icons.DRAG, 20.dp, C.Leise) }
                    ExercisePicture(e, 52.dp)
                    T(e.name, Modifier.weight(1f).padding(start = 12.dp), weight = FontWeight.Medium, maxLines = 2)
                    IconButton(Icons.CLOSE, "${e.name} entfernen", Modifier.padding(horizontal = 8.dp), color = Color.Transparent, tint = C.Leise) {
                        store(order.filter { it.first != key })
                    }
                }
            }
        }
    }
}

// ---- Übungen auswählen ----

private class MoveFilter(val label: String, val test: (Exercise) -> Boolean)

private fun hiitFilter(label: String, test: (de.gainsferatu.app.data.HiitMove) -> Boolean) = MoveFilter(label) { e -> HiitMoves.byId[e.id]?.let(test) == true }

private val moveFilters = listOf(
    hiitFilter("Alle") { true },
    hiitFilter("Leise") { !it.jump },
    hiitFilter("Mit Sprung") { it.jump },
    hiitFilter("Leicht") { it.level == 1 },
    hiitFilter("Mittel") { it.level == 2 },
    hiitFilter("Schwer") { it.level == 3 },
    hiitFilter("Beine") { it.zone == HiitZone.BEINE },
    hiitFilter("Oberkörper") { it.zone == HiitZone.OBEN },
    hiitFilter("Bauch") { it.zone == HiitZone.BAUCH },
    hiitFilter("Ausdauer") { it.zone == HiitZone.AUSDAUER },
    MoveFilter("Ganzer Katalog") { true },
)

@Composable
fun HiitPickScreen(vm: AppViewModel, free: Boolean) {
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf(emptyList<String>()) }
    val all = remember(vm.data.customExercises) { vm.data.allExercises() }
    val words = search.trim().split(' ').filter { it.isNotEmpty() }
    // Wer sucht, findet auch Übungen mit Gerät und eigene.
    val found = all.filter { e ->
        val text = (listOf(e.name, e.equipment.label) + (e.primary + e.secondary).flatMap { listOf(it.label, it.group.label) }).joinToString(" ")
        (moveFilters[filter].test(e) || (filter == 0 && words.isNotEmpty())) && words.all { text.contains(it, true) }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.padding(top = 16.dp, bottom = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            IconButton(Icons.BACK, "Zurück") { vm.back() }
            Title("Übungen", Modifier.weight(1f), 34.sp)
        }
        Field("Suche", search, placeholder = "Übung oder Muskel suchen", icon = Icons.SEARCH) { search = it }
        ChipRow { moveFilters.forEachIndexed { i, f -> Chip(f.label, i == filter) { filter = i } } }
        LazyColumn(Modifier.weight(1f).padding(top = 4.dp), contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(found, key = { it.id }) { e ->
                val on = e.id in picked
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 84.dp).clip(RoundedCornerShape(20.dp)).background(if (on) C.Knopf else C.Karte)
                        .clickable(role = Role.Checkbox) { picked = if (on) picked - e.id else picked + e.id }
                        .semantics { selected = on }.padding(horizontal = 12.dp, vertical = 10.dp),
                    Arrangement.spacedBy(14.dp),
                    Alignment.CenterVertically,
                ) {
                    Box(Modifier.clickable(onClickLabel = "Anleitung öffnen") { vm.sheet = { MoveSheet(e) } }) { ExercisePicture(e, 60.dp, background = if (on) C.Bedien else C.Knopf) }
                    NameAndTraits(e.name, traits(e))
                    Box(
                        Modifier.size(32.dp).then(if (on) Modifier.background(C.Text, CircleShape) else Modifier.border(2.dp, C.Leise, CircleShape)),
                        Alignment.Center,
                    ) { if (on) LineIcon(Icons.CHECK, 20.dp, C.Nacht) }
                }
            }
        }
        BigButton(
            when (picked.size) {
                0 -> "Übungen antippen"
                1 -> "1 Übung hinzufügen"
                else -> "${picked.size} Übungen hinzufügen"
            },
            Modifier.padding(bottom = 24.dp),
            enabled = picked.isNotEmpty(),
        ) {
            if (free) vm.settings { s: Settings -> s.copy(hiitExercises = s.hiitExercises + picked) } else vm.hiitEdit = vm.hiitEdit?.let { it.copy(exercises = it.exercises + picked) }
            vm.back()
        }
    }
}

/** Anleitung als Einblendung, damit die Auswahl stehen bleibt. */
@Composable
private fun MoveSheet(e: Exercise) {
    Heading(e.name)
    ExercisePositions(e)
    e.steps.forEachIndexed { i, step -> T("${i + 1}. $step") }
    e.mistakes.forEach { T(it, size = 15.sp, color = C.Leise) }
}

// ---- Laufend ----

@Composable
internal fun HiitRunning(vm: AppViewModel, run: HiitRun) {
    val tick = rememberNow(100)
    // Nach dem Überspringen zählt sofort die neue Stelle, sonst blitzt noch kurz die alte Phase auf.
    val now = remember(tick, run) { System.currentTimeMillis() }
    val phase = HiitPhase.at(run, now)
    val paused = run.pausedAt != null
    HiitTones(vm, run, phase)
    val work = phase.kind == HiitPhase.Kind.ARBEIT
    val lead = phase.kind == HiitPhase.Kind.VORLAUF
    // In der Pause zeigt der Bildschirm schon die nächste Übung.
    val shown = if (work || lead || phase.kind == HiitPhase.Kind.FERTIG) phase.round else phase.round + 1
    val id = run.exerciseAt(shown)
    val perRound = if (run.perRound > 0) run.perRound else 1
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), Arrangement.spacedBy(12.dp)) {
        Title(run.name ?: vm.data.activity(run.activity).name, Modifier.padding(top = 20.dp, bottom = 4.dp), 34.sp)
        Progress(run, phase)
        Column(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(if (work) C.Rot else C.Karte).padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth()) {
                T(
                    when {
                        paused -> "Angehalten"
                        lead -> "Gleich geht es los"
                        work -> if (run.perRound > 0) "Übung ${shown % perRound + 1} von $perRound" else "Arbeit"
                        else -> "Pause"
                    },
                    Modifier.weight(1f), weight = FontWeight.SemiBold,
                )
                T("Runde ${shown / perRound + 1} von ${run.rounds / perRound}", weight = FontWeight.SemiBold, color = if (work) C.Text else C.Leise)
            }
            Num(clock(phase.secondsLeft.toLong()), size = 104.sp, weight = FontWeight.SemiBold)
            if (id != null) {
                val e = vm.data.exercise(id)
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { MovingPicture(e, now, moving = !paused) }
                if (!work) T(if (lead) "Los geht es mit" else "Gleich kommt", size = 15.sp, color = C.Leise)
                T(e.name, size = 26.sp, weight = FontWeight.SemiBold, align = TextAlign.Center, maxLines = 2)
                (HiitMoves.byId[id]?.cue ?: e.steps.firstOrNull())?.let { T(it, Modifier.padding(top = 2.dp), align = TextAlign.Center, maxLines = 2) }
            }
        }
        if (work) {
            NextMove(vm, run, phase)
        } else {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                val loud = run.perRound > 0 && HiitMoves.byId[id]?.jump == true
                if (loud) SmallButton("Leise Variante", Modifier.weight(1f), padding = 8.dp) { vm.quietHiit() }
                if (!lead) SmallButton("+ 15 s Pause", Modifier.weight(1f), padding = 8.dp) { vm.longerHiitRest() }
            }
        }
        Row(Modifier.padding(bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
            SmallButton("Beenden", Modifier.width(104.dp), height = 60.dp, padding = 8.dp) { vm.sheet = { StopHiit(vm) } }
            BigButton(if (paused) "Weiter" else "Anhalten", Modifier.weight(1f), C.Text, C.Nacht) { vm.toggleHiit() }
            Box(
                Modifier.size(60.dp).clip(RoundedCornerShape(16.dp)).background(C.Knopf).clickable(role = Role.Button) { vm.skipHiit() }
                    .semantics { contentDescription = if (work) "Übung überspringen" else "Pause überspringen" },
                Alignment.Center,
            ) { LineIcon(Icons.SKIP) }
        }
    }
}

@Composable
private fun HiitTones(vm: AppViewModel, run: HiitRun, phase: HiitPhase) {
    val tone = remember {
        try {
            ToneGenerator(AudioManager.STREAM_ALARM, 90)
        } catch (_: RuntimeException) {
            null // Manche Geräte geben keinen Tongenerator frei, dann läuft das Training stumm weiter.
        }
    }
    DisposableEffect(Unit) { onDispose { tone?.release() } }
    LaunchedEffect(phase.kind, phase.round) {
        when (phase.kind) {
            HiitPhase.Kind.ARBEIT -> tone?.startTone(ToneGenerator.TONE_CDMA_HIGH_L, 500)
            HiitPhase.Kind.PAUSE -> tone?.startTone(ToneGenerator.TONE_CDMA_LOW_L, 500)
            HiitPhase.Kind.FERTIG -> vm.finishHiit(save = true)
            HiitPhase.Kind.VORLAUF -> Unit
        }
    }
    LaunchedEffect(phase.secondsLeft) {
        if (phase.secondsLeft in 1..3 && run.pausedAt == null) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
    }
}

/** Ein Strich je Intervall, nach jeder Runde eine Lücke. */
@Composable
private fun Progress(run: HiitRun, phase: HiitPhase) {
    val perRound = if (run.perRound > 0) run.perRound else run.rounds
    Row(
        Modifier.fillMaxWidth().height(6.dp).clearAndSetSemantics { contentDescription = "Intervall ${phase.round + 1} von ${run.rounds}" },
        Arrangement.spacedBy(8.dp),
    ) {
        (0 until run.rounds).chunked(perRound).forEach { part ->
            Row(Modifier.weight(part.size.toFloat()), Arrangement.spacedBy(2.dp)) {
                part.forEach { i ->
                    val color = when {
                        i in run.skipped -> C.Muskel
                        i < phase.round || (i == phase.round && phase.kind == HiitPhase.Kind.PAUSE) -> C.Text
                        i == phase.round && phase.kind == HiitPhase.Kind.ARBEIT -> C.Lachs
                        else -> C.Bedien
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().background(color, CircleShape))
                }
            }
        }
    }
}

/** Wechselt zwischen Start und Ende der Bewegung. Sind Animationen am Gerät aus, steht das Bild still. */
@Composable
private fun MovingPicture(e: Exercise, now: Long, moving: Boolean) {
    val context: Context = LocalContext.current
    val images = remember(e.id) { listOfNotNull(ExerciseImages.load(context, e.id, 1), ExerciseImages.load(context, e.id, 2)) }
    if (images.isEmpty()) {
        ExerciseThumb(e, 120.dp)
        return
    }
    val animate = remember { ValueAnimator.areAnimatorsEnabled() }
    Image(images[if (moving && animate) (now / 700 % images.size).toInt() else images.lastIndex], null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
}

@Composable
private fun NextMove(vm: AppViewModel, run: HiitRun, phase: HiitPhase) {
    val last = phase.round == run.rounds - 1
    val e = if (last) null else run.exerciseAt(phase.round + 1)?.let(vm.data::exercise)
    Card(vertical = 10.dp, side = 14.dp) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            if (e != null) ExercisePicture(e, 52.dp)
            NameAndTraits(
                if (last) "Letzte Übung" else e?.name ?: "Nächste Runde",
                if (last) "Danach hast du es geschafft" else if (run.restSec == 0) "ohne Pause" else "nach ${run.restSec} s Pause",
            )
        }
    }
}
