package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.repRange
import de.gainsferatu.app.data.ActiveItem
import de.gainsferatu.app.data.ActiveSession
import de.gainsferatu.app.data.ActiveSet
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.SetState
import de.gainsferatu.app.domain.Past
import de.gainsferatu.app.domain.Rules

@Composable
fun WorkoutScreen(vm: AppViewModel) {
    val s = vm.running.session ?: return
    val item = s.items.getOrNull(s.current)
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
        TopBar(vm, s)
        ExerciseStrip(vm, s)
        if (item == null) {
            Column(Modifier.weight(1f)) { T("Füg oben mit dem Plus eine Übung hinzu.", color = C.Leise) }
        } else {
            val exercise = vm.data.exercise(item.exerciseId)
            ExerciseHead(vm, s, item, exercise)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Sets(vm, s, item, exercise)
                val last = remember(vm.data, item.exerciseId) { Rules.normalPast(vm.data, item.exerciseId).firstOrNull() }
                if (last != null) {
                    PastCard(last, exercise, "Letztes Mal: ") { vm.open(Screen.ExerciseInfo(exercise.id, history = true)) }
                }
                Spacer(Modifier.height(4.dp))
            }
            Actions(vm, s, item)
        }
    }
}

@Composable
private fun TopBar(vm: AppViewModel, s: ActiveSession) = Row(
    Modifier.padding(top = 12.dp),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Row(Modifier.weight(1f), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Title(s.title, Modifier.weight(1f, fill = false), 32.sp)
        val paused = s.pausedAt != null
        Row(
            Modifier.padding(end = 4.dp).heightIn(min = 44.dp).clickable(onClickLabel = if (paused) "Weiterlaufen lassen" else "Zeit anhalten") { vm.togglePause() },
            Arrangement.spacedBy(6.dp),
            Alignment.CenterVertically,
        ) {
            Num(clock(s.elapsedMs(rememberNow()) / 1000), size = 24.sp, color = if (paused) C.Bernstein else C.Text)
            LineIcon(if (paused) Icons.PLAY else Icons.PAUSE, 18.dp, if (paused) C.Bernstein else C.Leise)
        }
    }
    SmallButton("Beenden", height = 44.dp) { vm.sheet = { EndSheet(vm) } }
}

@Composable
private fun EndSheet(vm: AppViewModel) {
    val open = vm.running.session?.items.orEmpty().sumOf { i -> i.sets.count { it.state == SetState.OFFEN } }
    Heading("Training beenden?")
    if (vm.hasResults()) {
        T(
            if (open == 0) "Alle Sätze sind erledigt." else if (open == 1) "Ein Satz ist noch offen und zählt nicht." else "$open Sätze sind noch offen und zählen nicht.",
            color = C.Leise,
        )
        BigButton("Speichern und beenden") { vm.finishSession() }
    } else {
        T("Du hast noch keinen Satz erledigt. Es wird nichts gespeichert.", color = C.Leise)
    }
    SmallButton("Weiter trainieren", Modifier.fillMaxWidth()) { vm.sheet = null }
    SmallButton("Einheit verwerfen", Modifier.fillMaxWidth(), color = Color.Transparent, textColor = C.Lachs) {
        if (vm.hasResults()) vm.sheet = { DiscardSheet(vm) } else vm.discardSession()
    }
}

@Composable
private fun DiscardSheet(vm: AppViewModel) {
    Heading("Wirklich verwerfen?")
    T("Alle Sätze dieser Einheit gehen verloren.", color = C.Leise)
    BigButton("Ja, verwerfen") { vm.discardSession() }
    SmallButton("Abbrechen", Modifier.fillMaxWidth()) { vm.sheet = null }
}

@Composable
private fun ExerciseStrip(vm: AppViewModel, s: ActiveSession) {
    val list = rememberLazyListState()
    LaunchedEffect(s.current, s.items.size) { list.animateScrollToItem((s.current - 2).coerceAtLeast(0)) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), list, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(s.items, key = { _, it -> it.id }) { i, item ->
                val exercise = vm.data.exercise(item.exerciseId)
                val on = i == s.current
                val state = if (item.skipped) ", ausgelassen" else if (item.done) ", fertig" else ""
                Box(
                    Modifier.size(54.dp).clip(RoundedCornerShape(11.dp))
                        .then(if (on) Modifier.border(2.5.dp, C.Text, RoundedCornerShape(11.dp)) else Modifier)
                        .clickable(role = Role.Tab) { vm.select(i) }
                        .semantics {
                            contentDescription = exercise.name + state
                            selected = on
                        },
                    Alignment.Center,
                ) {
                    Box(Modifier.alpha(if (on) 1f else 0.6f)) { ExerciseThumb(exercise, 48.dp) }
                    if (item.done) {
                        Box(
                            Modifier.align(Alignment.BottomEnd).padding(3.dp).size(18.dp).clip(CircleShape).background(C.Text),
                            Alignment.Center,
                        ) { LineIcon(if (item.skipped) Icons.CLOSE else Icons.CHECK, 12.dp, C.Nacht) }
                    }
                }
            }
        }
        IconButton(Icons.PLUS, "Übung hinzufügen", size = 50.dp) { vm.open(Screen.Library(LibraryMode.EINHEIT)) }
    }
}

@Composable
private fun ExerciseHead(vm: AppViewModel, s: ActiveSession, item: ActiveItem, exercise: Exercise) = Row(
    Modifier.fillMaxWidth(),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).clickable(onClickLabel = "Anleitung öffnen") { vm.open(Screen.ExerciseInfo(exercise.id)) }) {
        T(exercise.name, size = 21.sp, weight = FontWeight.SemiBold, maxLines = 2)
        val goal = item.maxGoal
        T(
            if (goal != null) "Max-Versuch auf $goal Wdh." else "${item.sets.size} Sätze, ${repRange(item.repMin, item.repMax)} ${if (exercise.timed) "Sekunden" else "Wiederholungen"}",
            size = 14.sp,
            color = if (goal != null) C.Bernstein else C.Leise,
        )
        val partners = s.supersetOf(s.current).filter { it != s.current }
        if (partners.isNotEmpty()) {
            T("Supersatz mit ${partners.joinToString { vm.data.exercise(s.items[it].exerciseId).name }}", size = 14.sp, color = C.Lachs, maxLines = 2)
        }
    }
    when {
        item.maxGoal != null && item.untouched ->
            SmallButton("Doch normal", height = 44.dp, padding = 12.dp, color = C.Karte) { vm.undoMax(s.current) }
        item.maxGoal == null && item.untouched && !exercise.timed ->
            SmallButton("Max-Versuch", height = 44.dp, padding = 12.dp, color = C.Karte, textColor = if (s.deload) C.Leise else C.Bernstein) {
                if (s.deload) {
                    vm.sheet = {
                        Heading("Kein Max-Versuch im Deload")
                        Tip("In der Deload-Woche erholst du dich. Den Rekord holen wir uns danach.")
                    }
                } else {
                    vm.open(Screen.MaxAttempt(s.current))
                }
            }
    }
}

@Composable
private fun Sets(vm: AppViewModel, s: ActiveSession, item: ActiveItem, exercise: Exercise) {
    val open = item.openIndex
    val failed = item.sets.any { it.state == SetState.FEHLVERSUCH }
    if (failed && !item.done) {
        Tip {
            T("Fehlversuch. Für heute ist Schluss mit Max.", size = 15.sp, color = C.Nacht)
            SmallButton("Versuche beenden", Modifier.padding(top = 8.dp), color = C.Nacht, height = 44.dp) { vm.skipItem() }
        }
    }
    item.sets.forEachIndexed { i, set ->
        if (i == open) {
            CurrentSet(vm, s.current, i, item, set, exercise)
        } else {
            SetRow(i, item, set, exercise) { if (set.state != SetState.OFFEN) vm.reopenSet(i) }
        }
    }
}

private fun setLabel(item: ActiveItem, index: Int): String {
    val set = item.sets[index]
    return if (set.kind == SetKind.ARBEIT) "Satz ${index + 1}" else set.source.takeIf { it.startsWith("Versuch") }
        ?: item.sets.take(index + 1).let { list ->
            if (set.kind == SetKind.VERSUCH) "Versuch ${list.count { it.kind == SetKind.VERSUCH }}" else "Aufw. ${list.count { it.kind == SetKind.AUFWAERMEN }}"
        }
}

@Composable
private fun SetRow(index: Int, item: ActiveItem, set: ActiveSet, exercise: Exercise, onClick: () -> Unit) {
    val value = setText(exercise, set.kg, set.reps)
    val text = when (set.state) {
        SetState.FERTIG -> value
        SetState.FEHLVERSUCH -> "$value, nicht geschafft"
        SetState.AUSGELASSEN -> "ausgelassen"
        SetState.OFFEN -> if (set.source == AppViewModel.LAST_TIME) "zuletzt $value" else value
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 36.dp)
            .then(if (set.state != SetState.OFFEN) Modifier.clickable(onClickLabel = "Satz ändern", onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Num(setLabel(item, index), Modifier.width(76.dp), color = C.Leise)
        Num(text, Modifier.weight(1f), color = if (set.state == SetState.FERTIG) C.Text else C.Leise)
        if (set.state == SetState.FERTIG && set.kind == SetKind.ARBEIT) Num("RPE ${set.rpe}", color = C.Leise)
    }
}

@Composable
private fun CurrentSet(vm: AppViewModel, itemIndex: Int, index: Int, item: ActiveItem, set: ActiveSet, exercise: Exercise) {
    val step = vm.data.settings.incUpper.coerceAtLeast(0.25)
    fun edit(change: (ActiveSet) -> ActiveSet) =
        vm.editSet(itemIndex, index) { change(it).copy(source = if (it.kind == SetKind.ARBEIT) "Angepasst" else it.source) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Karte)
            .border(1.5.dp, if (set.kind == SetKind.VERSUCH) C.Bernstein else C.Linie, RoundedCornerShape(16.dp)).padding(12.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            T(setLabel(item, index), size = 15.sp, weight = FontWeight.SemiBold)
            if (set.kind == SetKind.ARBEIT) T(set.source, size = 15.sp, color = C.Leise)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stepper(
                kgText(set.kg), "kg", if (exercise.bodyweight) "Zusatzgewicht" else "Gewicht", Modifier.weight(1f),
                onMinus = { edit { it.copy(kg = (it.kg - step).coerceAtLeast(0.0)) } },
                onPlus = { edit { it.copy(kg = it.kg + step) } },
                onType = {
                    vm.sheet = {
                        NumberSheet(if (exercise.bodyweight) "Zusatzgewicht" else "Gewicht", "kg", kgText(set.kg)) { v ->
                            edit { it.copy(kg = v.coerceAtMost(999.0)) }
                            vm.sheet = null
                        }
                    }
                },
            )
            val repStep = if (exercise.timed) 5 else 1
            Stepper(
                "${set.reps}", exercise.repUnit, if (exercise.timed) "Sekunden" else "Wiederholungen", Modifier.weight(1f),
                onMinus = { edit { it.copy(reps = (it.reps - repStep).coerceAtLeast(1)) } },
                onPlus = { edit { it.copy(reps = it.reps + repStep) } },
                onType = {
                    vm.sheet = {
                        NumberSheet(if (exercise.timed) "Sekunden" else "Wiederholungen", exercise.repUnit, "${set.reps}") { v ->
                            edit { it.copy(reps = v.toInt().coerceIn(1, 999)) }
                            vm.sheet = null
                        }
                    }
                },
            )
        }
        val kg = set.tipKg
        val reps = set.tipReps
        if (kg != null && reps != null && (kg != set.kg || reps != set.reps)) {
            Tip(grafWidth = 52.dp, padding = 10.dp) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Num("Heute ${setText(exercise, kg, reps)}", size = 20.sp, color = C.Nacht, weight = FontWeight.SemiBold, maxLines = 2)
                        T(set.tipReason, size = 13.sp, color = C.Nacht)
                    }
                    SmallButton("Übernehmen", color = C.Nacht, height = 44.dp, padding = 8.dp, size = 14.sp) {
                        vm.editSet(itemIndex, index) { it.copy(kg = kg, reps = reps, source = "Vorschlag übernommen") }
                    }
                }
            }
        }
        if (set.kind == SetKind.VERSUCH && exercise.spotter) Tip("Hol dir jemanden zum Sichern.")
        if (set.kind == SetKind.ARBEIT) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                T("RPE", Modifier.width(38.dp).clickable(onClickLabel = "Was ist RPE?") { vm.sheet = { RpeSheet() } }, 15.sp, C.Leise)
                (6..10).forEach { n ->
                    val on = n == set.rpe
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(10.dp)).background(if (on) C.Text else C.Knopf)
                            .clickable(role = Role.RadioButton) { vm.editSet(itemIndex, index) { it.copy(rpe = n) } }
                            .semantics { selected = on },
                        Alignment.Center,
                    ) { Num("$n", size = 20.sp, color = if (on) C.Nacht else C.Text, weight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@Composable
private fun RpeSheet() {
    Heading("RPE: Wie schwer war der Satz?")
    listOf(
        "10" to "Nichts mehr drin.",
        "9" to "Eine Wiederholung wäre noch gegangen.",
        "8" to "Zwei wären noch gegangen.",
        "7" to "Drei wären noch gegangen.",
        "6" to "Leicht, vier oder mehr waren noch drin.",
    ).forEach { (n, text) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Num(n, Modifier.width(40.dp), 22.sp, C.Lachs, FontWeight.SemiBold)
            T(text)
        }
    }
}

@Composable
private fun Actions(vm: AppViewModel, s: ActiveSession, item: ActiveItem) = Column(
    Modifier.padding(bottom = 14.dp),
    Arrangement.spacedBy(10.dp),
) {
    val ends = s.restEndsAt
    val allDone = s.items.all { it.done }
    when {
        ends != null -> RestBar(vm, ends)
        !item.done -> {
            val set = item.sets[item.openIndex]
            if (set.kind == SetKind.VERSUCH) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton("Geschafft", Modifier.weight(1f), C.Bernstein, C.Nacht) { vm.finishSet(SetState.FERTIG) }
                    BigButton("Nicht geschafft", Modifier.weight(1f), C.Knopf, C.Text) { vm.finishSet(SetState.FEHLVERSUCH) }
                }
            } else {
                BigButton("${setLabel(item, item.openIndex)} fertig") { vm.finishSet(SetState.FERTIG) }
            }
        }
        allDone -> BigButton("Training abschließen") { vm.finishSession() }
        else -> BigButton("Nächste Übung") { vm.nextItem()?.let(vm::select) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallButton("Satz dazu", Modifier.weight(1f), size = 13.sp, height = 44.dp, padding = 4.dp) { vm.addSet() }
        SmallButton("Satz auslassen", Modifier.weight(1f), size = 13.sp, height = 44.dp, padding = 4.dp) { vm.finishSet(SetState.AUSGELASSEN) }
        SmallButton("Übung auslassen", Modifier.weight(1f), size = 13.sp, height = 44.dp, padding = 4.dp) { vm.skipItem() }
    }
}

@Composable
private fun RestBar(vm: AppViewModel, endsAt: Long) {
    val left = endsAt - rememberNow()
    // Aufrunden, damit 0:00 erst beim Klingeln erscheint. Danach zählt die Pause ins Minus.
    val seconds = if (left > 0) (left + 999) / 1000 else left / 1000
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp)).background(C.Rot).padding(6.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        SmallButton("−15", Modifier.width(56.dp), color = C.DunkelRot, textColor = Color.White, padding = 0.dp) { vm.changeRest(-15) }
        Num(
            clock(seconds),
            Modifier.weight(1f).semantics { contentDescription = "Pause ${clock(seconds)}" },
            42.sp, Color.White, FontWeight.SemiBold, TextAlign.Center,
        )
        SmallButton("+15", Modifier.width(56.dp), color = C.DunkelRot, textColor = Color.White, padding = 0.dp) { vm.changeRest(15) }
        SmallButton("Weiter", color = Color.White, textColor = C.Nacht) { vm.continueAfterRest() }
    }
}

/** Eine frühere Einheit einer Übung als Tabelle. */
@Composable
fun PastCard(past: Past, exercise: Exercise, prefix: String = "", onClick: (() -> Unit)? = null) = Card(onClick = onClick) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        T(prefix + dayText(past.session.startedAt), size = 15.sp, weight = FontWeight.SemiBold)
        when {
            onClick != null -> LineIcon(Icons.NEXT, 18.dp)
            past.log.maxAttempt -> T("Max-Versuch", size = 14.sp, color = C.Bernstein, weight = FontWeight.Medium)
            past.session.deload -> T("Deload", size = 14.sp, color = C.Blau, weight = FontWeight.Medium)
        }
    }
    SetTable(past.log, exercise)
}

@Composable
fun SetTable(log: LoggedExercise, exercise: Exercise) {
    Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
        listOf("Satz", "kg", exercise.repUnit, "RPE", "Max").forEachIndexed { i, label ->
            T(label, Modifier.weight(1f), 13.sp, C.Leise, align = if (i == 0) TextAlign.Start else TextAlign.End)
        }
    }
    log.sets.forEachIndexed { i, set ->
        val max = if (exercise.timed) null else Rules.oneRepMax(set)
        val color = if (set.failed || set.kind == SetKind.AUFWAERMEN) C.Leise else C.Text
        Row(Modifier.fillMaxWidth()) {
            listOf(
                "${i + 1}",
                if (set.kg > 0) kgText(set.kg) else "–",
                if (set.failed) "Fehlv." else "${set.reps}",
                if (set.kind == SetKind.ARBEIT) "${set.rpe}" else "–",
                max?.let(::oneDigit) ?: "–",
            ).forEachIndexed { c, text ->
                Num(text, Modifier.weight(1f), 18.sp, color, align = if (c == 0) TextAlign.Start else TextAlign.End)
            }
        }
    }
}
