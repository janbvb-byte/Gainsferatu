package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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

/** Restzeit aufgerundet, damit 0:00 erst beim Klingeln erscheint. Danach zählt die Pause ins Minus. */
fun restSeconds(endsAt: Long, now: Long): Long = (endsAt - now).let { if (it > 0) (it + 999) / 1000 else it / 1000 }

@Composable
fun WorkoutScreen(vm: AppViewModel) {
    val s = vm.running.session ?: return
    val item = s.items.getOrNull(s.current)
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar(vm, s)
        key(item?.id) {
            ScrollArea(20.dp) {
                ExerciseStrip(vm, s)
                if (item == null) {
                    T("Füg oben mit dem Plus eine Übung hinzu.", color = C.Leise)
                } else {
                    val exercise = vm.data.exercise(item.exerciseId)
                    ExerciseHead(vm, s, item, exercise)
                    Sets(vm, s, item, exercise)
                    val last = remember(vm.data, item.exerciseId) { Rules.normalPast(vm.data, item.exerciseId).firstOrNull() }
                    if (last != null) {
                        PastCard(last, exercise, "Letztes Mal, ") { vm.open(Screen.ExerciseInfo(exercise.id, history = true)) }
                    }
                }
            }
        }
        if (item != null) Actions(vm, s, item)
    }
}

@Composable
private fun TopBar(vm: AppViewModel, s: ActiveSession) = Row(
    Modifier.padding(top = 16.dp, bottom = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(
        // Der Pfeil sitzt optisch am Seitenrand, die Tippfläche ragt darüber hinaus.
        Modifier.offset(x = (-14).dp).size(48.dp).clip(CircleShape).clickable(role = Role.Button) { vm.back() }.semantics { contentDescription = "Training minimieren" },
        Alignment.Center,
    ) { LineIcon(Icons.DOWN) }
    Row(Modifier.weight(1f).offset(x = (-10).dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        // Lange Namen und lange Zeiten teilen sich eine Zeile, deshalb passt sich die Schrift an.
        BasicText(
            s.title,
            Modifier.weight(1f, fill = false).semantics { heading() },
            TextStyle(C.Text, fontWeight = FontWeight.SemiBold, fontFamily = Grenze),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(18.sp, 34.sp, 1.sp),
        )
        val paused = s.pausedAt != null
        Row(
            Modifier.heightIn(min = 48.dp).clickable(onClickLabel = if (paused) "Weiterlaufen lassen" else "Zeit anhalten") { vm.togglePause() },
            Arrangement.spacedBy(4.dp),
            Alignment.CenterVertically,
        ) {
            Num(clock(s.elapsedMs(rememberNow()) / 1000), size = 22.sp, color = if (paused) C.Bernstein else C.Leise)
            LineIcon(if (paused) Icons.PLAY else Icons.PAUSE, 16.dp, if (paused) C.Bernstein else C.Leise)
        }
    }
    SmallButton("Beenden", height = 48.dp, size = 15.sp, padding = 18.dp, radius = 24.dp) { vm.sheet = { EndSheet(vm) } }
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
    val list = rememberLazyListState((s.current - 2).coerceAtLeast(0))
    LaunchedEffect(s.current, s.items.size) { list.animateScrollToItem((s.current - 2).coerceAtLeast(0)) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), list, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(s.items, key = { _, it -> it.id }) { i, item ->
                val exercise = vm.data.exercise(item.exerciseId)
                val on = i == s.current
                val state = if (item.skipped) ", ausgelassen" else if (item.done) ", fertig" else ""
                Box(
                    Modifier.size(58.dp).clip(RoundedCornerShape(15.dp))
                        .then(if (on) Modifier.border(2.dp, C.Text, RoundedCornerShape(15.dp)) else Modifier)
                        .clickable(role = Role.Tab) { vm.select(i) }
                        .semantics {
                            contentDescription = exercise.name + state
                            selected = on
                        },
                    Alignment.Center,
                ) {
                    Box(Modifier.alpha(if (on) 1f else 0.55f)) { ExerciseThumb(exercise) }
                    if (item.done) {
                        Box(
                            Modifier.align(Alignment.BottomEnd).padding(3.dp).size(18.dp).clip(CircleShape).background(C.Text),
                            Alignment.Center,
                        ) { LineIcon(if (item.skipped) Icons.CLOSE else Icons.CHECK, 12.dp, C.Nacht) }
                    }
                }
            }
        }
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(C.Karte)
                .clickable(role = Role.Button) { vm.open(Screen.Library(LibraryMode.EINHEIT)) }.semantics { contentDescription = "Übung hinzufügen" },
            Alignment.Center,
        ) { LineIcon(Icons.PLUS, 20.dp, C.Leise) }
    }
}

@Composable
private fun ExerciseHead(vm: AppViewModel, s: ActiveSession, item: ActiveItem, exercise: Exercise) = Row(
    Modifier.fillMaxWidth(),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Column(
        Modifier.weight(1f).clickable(onClickLabel = "Anleitung öffnen") { vm.open(Screen.ExerciseInfo(exercise.id)) },
        Arrangement.spacedBy(4.dp),
    ) {
        T(exercise.name, size = 24.sp, weight = FontWeight.SemiBold, maxLines = 2)
        val goal = item.maxGoal
        T(
            "Übung ${s.current + 1} von ${s.items.size}, " +
                if (goal != null) "Max-Versuch auf $goal Wdh." else "${repRange(item.repMin, item.repMax)} ${if (exercise.timed) "Sekunden" else "Wiederholungen"}",
            size = 15.sp,
            color = if (goal != null) C.Bernstein else C.Leise,
        )
        val partners = s.supersetOf(s.current).filter { it != s.current && !s.items[it].replaced }
        if (partners.isNotEmpty()) {
            T("Supersatz mit ${partners.joinToString { vm.data.exercise(s.items[it].exerciseId).name }}", size = 15.sp, color = C.Lachs, maxLines = 2)
        }
        val before = remember(vm.data, item.exerciseId) { Rules.lastNote(vm.data, item.exerciseId) }
        if (item.note.isNotEmpty()) T("Notiz: ${item.note}", size = 15.sp) else if (before.isNotEmpty()) T("Notiz vom letzten Mal: $before", size = 15.sp)
    }
    IconButton(Icons.MORE, "Mehr zu dieser Übung") { vm.sheet = { ExerciseMenu(vm) } }
}

@Composable
private fun ExerciseMenu(vm: AppViewModel) {
    val s = vm.running.session ?: return
    val item = s.items.getOrNull(s.current) ?: return
    val exercise = vm.data.exercise(item.exerciseId)
    val normal = item.maxGoal == null
    fun close(action: () -> Unit) {
        vm.sheet = null
        action()
    }
    Heading(exercise.name)
    Column {
        if (!item.replaced) MenuRow(Icons.PLUS, "Satz hinzufügen") { close(vm::addSet) }
        val warm = item.sets.any { it.kind == SetKind.AUFWAERMEN }
        val fresh = item.sets.none { it.kind == SetKind.ARBEIT && it.state != SetState.OFFEN }
        when {
            !normal || exercise.timed -> Unit
            warm && item.sets.any { it.kind == SetKind.AUFWAERMEN && it.state == SetState.OFFEN } ->
                MenuRow(Icons.DUMBBELL, "Aufwärmsätze entfernen") { close(vm::removeWarmup) }
            !warm && fresh && item.sets.first().kg > 0 -> MenuRow(Icons.DUMBBELL, "Aufwärmsätze hinzufügen") { close(vm::addWarmup) }
        }
        when {
            !normal && item.untouched -> MenuRow(Icons.TROPHY, "Doch normal trainieren") { close { vm.undoMax(s.current) } }
            normal && item.untouched && !exercise.timed ->
                MenuRow(Icons.TROPHY, "Max-Versuch", if (s.deload) C.Leise else C.Bernstein) {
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
        if (!item.done && (normal || item.untouched)) {
            MenuRow(Icons.SWAP, "Übung ersetzen") { vm.open(Screen.Library(LibraryMode.ERSETZEN)) }
        }
        MenuRow(Icons.NOTE, if (item.note.isEmpty()) "Notiz schreiben" else "Notiz ändern") { vm.sheet = { NoteSheet(vm, item) } }
        if (!item.done) {
            Box(Modifier.padding(vertical = 8.dp)) { Divider() }
            MenuRow(Icons.SKIP, "Satz auslassen") { close { vm.finishSet(SetState.AUSGELASSEN) } }
            MenuRow(Icons.SKIP_ALL, "Übung auslassen") { close(vm::skipItem) }
        }
    }
}

@Composable
private fun NoteSheet(vm: AppViewModel, item: ActiveItem) {
    var text by remember { mutableStateOf(item.note) }
    val before = Rules.lastNote(vm.data, item.exerciseId)
    Heading("Notiz zu ${vm.data.exercise(item.exerciseId).name}")
    Field("Erscheint beim nächsten Mal unter dem Namen", text, placeholder = "Zum Beispiel: Sitz auf Stufe 4", lines = 3) { text = it }
    if (before.isNotEmpty() && text.isEmpty()) SmallButton("Vom letzten Mal übernehmen", Modifier.fillMaxWidth()) { text = before }
    BigButton("Notiz speichern") {
        vm.setNote(text)
        vm.sheet = null
    }
}

@Composable
private fun Sets(vm: AppViewModel, s: ActiveSession, item: ActiveItem, exercise: Exercise) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val open = item.openIndex
    val failed = item.sets.any { it.state == SetState.FEHLVERSUCH }
    if (failed && !item.done) {
        Tip {
            T("Fehlversuch. Für heute ist Schluss mit Max.", size = 15.sp, color = C.Nacht)
            SmallButton("Versuche beenden", Modifier.padding(top = 10.dp), color = C.Nacht, height = 48.dp, size = 15.sp) { vm.skipItem() }
        }
    }
    val last = remember(vm.data, item.exerciseId) { Rules.normalPast(vm.data, item.exerciseId).firstOrNull()?.log?.workSets }
    Column { item.sets.forEachIndexed { i, set -> if (open < 0 || i < open) SetRow(i, item, set, exercise) { vm.reopenSet(i) } } }
    if (open >= 0) {
        val view = remember { BringIntoViewRequester() }
        // Beim ersten Satz bleibt die Übungsleiste oben sichtbar.
        LaunchedEffect(open) { if (open > 0) view.bringIntoView() }
        val set = item.sets[open]
        val before = if (set.kind == SetKind.ARBEIT && !s.deload) last?.getOrNull(item.setNumber(open) - 1) else null
        Box(Modifier.bringIntoViewRequester(view)) {
            CurrentSet(vm, s.current, open, item, set, exercise, before?.let { "Letztes Mal ${setText(exercise, it.kg, it.reps)}" } ?: set.source)
        }
        Column { item.sets.forEachIndexed { i, next -> if (i > open) SetRow(i, item, next, exercise) { vm.reopenSet(i) } } }
    }
}

@Composable
private fun SetRow(index: Int, item: ActiveItem, set: ActiveSet, exercise: Exercise, onClick: () -> Unit) {
    val value = setText(exercise, set.kg, set.reps)
    val text = when (set.state) {
        SetState.FERTIG, SetState.OFFEN -> value
        SetState.FEHLVERSUCH -> "$value, nicht geschafft"
        SetState.AUSGELASSEN -> "ausgelassen"
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .then(if (set.state != SetState.OFFEN) Modifier.clickable(onClickLabel = "Satz ändern", onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(item.setLabel(index), Modifier.width(76.dp), 15.sp, C.Leise)
        Num(text, Modifier.weight(1f), 20.sp, if (set.state == SetState.FERTIG) C.Text else C.Leise)
        if (set.state == SetState.FERTIG) {
            if (set.kind == SetKind.ARBEIT) T("RPE ${set.rpe}", size = 15.sp, color = C.Leise)
            LineIcon(Icons.CHECK, 18.dp, modifier = Modifier.padding(start = 12.dp))
        }
    }
}

@Composable
private fun CurrentSet(vm: AppViewModel, itemIndex: Int, index: Int, item: ActiveItem, set: ActiveSet, exercise: Exercise, info: String) {
    val step = vm.data.settings.incUpper.coerceAtLeast(0.25)
    fun edit(change: (ActiveSet) -> ActiveSet) =
        vm.editSet(itemIndex, index) { change(it).copy(source = if (it.kind == SetKind.ARBEIT) "Angepasst" else it.source) }
    Card(
        if (set.kind == SetKind.VERSUCH) Modifier.border(2.dp, C.Bernstein, RoundedCornerShape(20.dp)) else Modifier,
        color = C.Knopf,
        gap = 16.dp,
        bottom = if (set.kind == SetKind.ARBEIT) 8.dp else 20.dp,
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            T(item.setLabel(index), size = 15.sp, weight = FontWeight.SemiBold)
            T(if (set.kind == SetKind.VERSUCH) "" else info, Modifier.weight(1f), 15.sp, C.Leise, align = TextAlign.End)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            val weight = if (exercise.bodyweight) "Zusatzgewicht" else "Gewicht"
            Stepper(
                kgText(set.kg), "kg", weight, Modifier.weight(1f),
                onMinus = { edit { it.copy(kg = (it.kg - step).coerceAtLeast(0.0)) } },
                onPlus = { edit { it.copy(kg = it.kg + step) } },
                onType = {
                    vm.sheet = {
                        NumberSheet(weight, "kg", kgText(set.kg)) { v ->
                            edit { it.copy(kg = v.coerceAtMost(999.0)) }
                            vm.sheet = null
                        }
                    }
                },
            )
            val repStep = if (exercise.timed) 5 else 1
            val reps = if (exercise.timed) "Sekunden" else "Wiederholungen"
            Stepper(
                "${set.reps}", exercise.repUnit, reps, Modifier.weight(1f),
                onMinus = { edit { it.copy(reps = (it.reps - repStep).coerceAtLeast(1)) } },
                onPlus = { edit { it.copy(reps = it.reps + repStep) } },
                onType = {
                    vm.sheet = {
                        NumberSheet(reps, exercise.repUnit, "${set.reps}") { v ->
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
            Tip(grafWidth = 46.dp, horizontal = 0.dp, vertical = 0.dp) {
                val text = @Composable {
                    Num("Heute " + setText(exercise, kg, reps).replace(' ', '\u00A0'), size = 18.sp, color = C.Nacht, weight = FontWeight.SemiBold, maxLines = 2)
                    T(set.tipReason, size = 13.sp, color = C.Nacht)
                }
                val take = @Composable { modifier: Modifier ->
                    SmallButton("Übernehmen", modifier, color = C.Nacht, height = 48.dp, padding = 8.dp, size = 13.sp, radius = 13.dp) {
                        vm.editSet(itemIndex, index) { it.copy(kg = kg, reps = reps, source = "Vorschlag übernommen") }
                    }
                }
                // Bei großer Schrift passt der Knopf nicht neben den Text.
                if (LocalDensity.current.fontScale > 1.1f) {
                    Column(Modifier.padding(6.dp), Arrangement.spacedBy(6.dp)) {
                        Column(Modifier.padding(horizontal = 8.dp)) { text() }
                        take(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { text() }
                        take(Modifier)
                    }
                }
            }
        }
        if (set.kind == SetKind.VERSUCH && exercise.spotter) Tip("Hol dir jemanden zum Sichern.")
        if (set.kind == SetKind.ARBEIT) {
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    T("RPE", Modifier.width(38.dp), 15.sp, C.Leise)
                    (6..10).forEach { n ->
                        val on = n == set.rpe
                        Box(
                            Modifier.weight(1f).height(48.dp).clip(CircleShape)
                                .clickable(role = Role.RadioButton) { vm.editSet(itemIndex, index) { it.copy(rpe = n) } }
                                .semantics { selected = on },
                            Alignment.Center,
                        ) {
                            if (on) Box(Modifier.size(48.dp).background(C.Text, CircleShape))
                            Num("$n", size = 20.sp, color = if (on) C.Nacht else C.Text, weight = FontWeight.SemiBold)
                        }
                    }
                }
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Was ist RPE?") { vm.sheet = { RpeSheet() } },
                    Alignment.Center,
                ) { T("${set.rpe}: ${rpeText[set.rpe].orEmpty()}", size = 14.sp, color = C.Leise, align = TextAlign.Center) }
            }
        }
    }
}

private val rpeText = mapOf(
    10 to "nichts mehr drin",
    9 to "eine wäre noch gegangen",
    8 to "zwei wären noch gegangen",
    7 to "drei wären noch gegangen",
    6 to "leicht, vier oder mehr waren noch drin",
)

@Composable
private fun RpeSheet() {
    Heading("RPE: Wie schwer war der Satz?")
    T("Schätz, wie viele Wiederholungen noch gegangen wären.", color = C.Leise)
    rpeText.forEach { (n, text) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Num("$n", Modifier.width(40.dp), 22.sp, C.Lachs, FontWeight.SemiBold)
            T(text.replaceFirstChar { it.uppercase() })
        }
    }
}

@Composable
private fun Actions(vm: AppViewModel, s: ActiveSession, item: ActiveItem) = Column(Modifier.padding(top = 12.dp, bottom = 24.dp)) {
    val ends = s.restEndsAt
    when {
        ends != null -> RestBar(vm, s.restStartedAt ?: ends, ends)
        !item.done -> {
            if (item.sets[item.openIndex].kind == SetKind.VERSUCH) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BigButton("Geschafft", Modifier.weight(1f), C.Bernstein, C.Nacht) { vm.finishSet(SetState.FERTIG) }
                    BigButton("Nicht geschafft", Modifier.weight(1f), C.Knopf, C.Text) { vm.finishSet(SetState.FEHLVERSUCH) }
                }
            } else {
                BigButton("${item.setLabel(item.openIndex)} fertig") { vm.finishSet(SetState.FERTIG) }
            }
        }
        s.items.all { it.done } -> BigButton("Training abschließen") { vm.finishSession() }
        else -> BigButton("Nächste Übung") { vm.nextItem()?.let(vm::select) }
    }
}

@Composable
private fun RestBar(vm: AppViewModel, startedAt: Long, endsAt: Long) {
    val now = rememberNow()
    val seconds = restSeconds(endsAt, now)
    val left = if (endsAt > startedAt) ((endsAt - now).toFloat() / (endsAt - startedAt)).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.Rot)) {
        Box(Modifier.fillMaxWidth().height(6.dp).background(C.DunkelRot)) { Box(Modifier.fillMaxWidth(left).height(6.dp).background(Color.White)) }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            Arrangement.spacedBy(6.dp),
            Alignment.CenterVertically,
        ) {
            SmallButton("−15", Modifier.width(52.dp), color = C.DunkelRot, textColor = Color.White, padding = 0.dp, size = 15.sp, radius = 26.dp) { vm.changeRest(-15) }
            // Die Restzeit schrumpft lieber, als abgeschnitten zu werden.
            BasicText(
                clock(seconds),
                Modifier.weight(1f).semantics { contentDescription = "Pause ${clock(seconds)}" },
                TextStyle(Color.White, fontWeight = FontWeight.SemiBold, fontFamily = BarlowCondensed, textAlign = TextAlign.Center),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(20.sp, 46.sp, 1.sp),
            )
            SmallButton("+15", Modifier.width(52.dp), color = C.DunkelRot, textColor = Color.White, padding = 0.dp, size = 15.sp, radius = 26.dp) { vm.changeRest(15) }
            SmallButton("Weiter", color = Color.White, textColor = C.Nacht, padding = 14.dp, radius = 26.dp) { vm.continueAfterRest() }
        }
    }
}

/** Eine frühere Einheit einer Übung als Tabelle. */
@Composable
fun PastCard(past: Past, exercise: Exercise, prefix: String = "", onClick: (() -> Unit)? = null) = Card(gap = 8.dp, onClick = onClick) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        T(prefix + dayText(past.session.startedAt), weight = FontWeight.SemiBold)
        when {
            onClick != null -> LineIcon(Icons.NEXT, 20.dp)
            past.log.maxAttempt -> T("Max-Versuch", size = 14.sp, color = C.Bernstein, weight = FontWeight.Medium)
            past.session.deload -> T("Deload", size = 14.sp, color = C.Blau, weight = FontWeight.Medium)
        }
    }
    SetTable(past.log, exercise)
}

/** Tabelle der Sätze. Aufwärmsätze tragen ein A statt einer Nummer. */
@Composable
fun SetTable(log: LoggedExercise, exercise: Exercise) = Column {
    val widths = listOf(1f, 1.1f, 1.1f, 1f, 1.1f)
    if (log.sets.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            listOf("Satz", "kg", exercise.repUnit, "RPE", "Max").forEachIndexed { i, label ->
                T(label, Modifier.weight(widths[i]), 13.sp, C.Leise, align = if (i == 0) TextAlign.Start else TextAlign.End)
            }
        }
    }
    var number = 0
    log.sets.forEach { set ->
        val warmup = set.kind == SetKind.AUFWAERMEN
        if (!warmup) number++
        val max = if (exercise.timed || warmup) null else Rules.oneRepMax(set)
        val color = if (set.failed || warmup) C.Leise else C.Text
        Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(
                if (warmup) "A" else "$number",
                if (set.kg > 0) kgText(set.kg) else "–",
                if (set.failed) "Fehlv." else "${set.reps}",
                if (set.kind == SetKind.ARBEIT) "${set.rpe}" else "–",
                max?.let(::oneDigit) ?: "–",
            ).forEachIndexed { c, text ->
                Num(text, Modifier.weight(widths[c]), 19.sp, color, align = if (c == 0) TextAlign.Start else TextAlign.End)
            }
        }
    }
    if (log.note.isNotEmpty()) T("Notiz: ${log.note}", Modifier.padding(top = 8.dp), 15.sp, C.Leise)
}
