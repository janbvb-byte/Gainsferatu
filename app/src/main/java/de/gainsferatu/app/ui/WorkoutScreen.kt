package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.repRange
import de.gainsferatu.app.data.ActiveItem
import de.gainsferatu.app.data.ActiveSession
import de.gainsferatu.app.data.ActiveSet
import de.gainsferatu.app.data.Band
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.SayKind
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
    val say = visibleSay(s)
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
                    // Tausch und Supersatz stehen vor dem ersten Satz, ein Zusatzsatz unter dem letzten.
                    val before = say?.kind == SayKind.ALTERNATIVE || say?.kind == SayKind.SUPERSATZ
                    if (say != null && before) CoachBubble(vm, say, false)
                    Sets(vm, s, item, exercise, quiet = say != null)
                    if (say != null && say.kind.proposal && !before) CoachBubble(vm, say, false)
                }
            }
        }
        if (item != null) {
            if (say != null && !say.kind.proposal) Box(Modifier.padding(top = 12.dp)) { CoachBubble(vm, say, s.restEndsAt != null) }
            Actions(vm, s, item)
        }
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
                    Box(Modifier.alpha(if (on) 1f else 0.75f)) { ExercisePicture(exercise, 50.dp, inset = 2.dp) }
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
private fun ExerciseHead(vm: AppViewModel, s: ActiveSession, item: ActiveItem, exercise: Exercise) = Column(
    Modifier.fillMaxWidth(),
    Arrangement.spacedBy(6.dp),
) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(
            exercise.name,
            Modifier.weight(1f).clickable(onClickLabel = "Anleitung öffnen") { vm.open(Screen.ExerciseInfo(exercise.id)) },
            // Lange Namen wie Negativbankdrücken trennt Android an der Silbe.
            style = TextStyle(
                C.Text, 24.sp, FontWeight.SemiBold, fontFamily = Barlow, lineHeight = 28.sp,
                localeList = LocaleList("de"), hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph,
            ),
        )
        val history = { vm.open(Screen.ExerciseInfo(exercise.id, history = true)) }
        // Bei großer Schrift bliebe dem Namen neben dem Text zu wenig Platz.
        if (LocalDensity.current.fontScale > 1.1f) {
            IconButton(Icons.HISTORY, "Verlauf", onClick = history)
        } else {
            SmallButton("Verlauf", icon = Icons.HISTORY, height = 48.dp, padding = 14.dp, size = 15.sp, radius = 24.dp, onClick = history)
        }
        IconButton(Icons.MORE, "Mehr zu dieser Übung") { vm.sheet = { ExerciseMenu(vm) } }
    }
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
        MenuRow(Icons.HISTORY, "Verlauf ansehen") { close { vm.open(Screen.ExerciseInfo(exercise.id, history = true)) } }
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
            normal && item.untouched && !exercise.timed && item.sets.none { it.band != null } ->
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
private fun Sets(vm: AppViewModel, s: ActiveSession, item: ActiveItem, exercise: Exercise, quiet: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val open = item.openIndex
    val failed = item.sets.any { it.state == SetState.FEHLVERSUCH }
    if (failed && !item.done) {
        Tip {
            T("Fehlversuch. Für heute ist Schluss mit Max.", size = 15.sp, color = C.Nacht)
            SmallButton("Versuche beenden", Modifier.padding(top = 10.dp), color = C.Nacht, height = 48.dp, size = 15.sp) { vm.skipItem() }
        }
    }
    val last = remember(vm.data, item.exerciseId) { Rules.normalPast(vm.data, item.exerciseId).firstOrNull()?.log?.workSets }
    val columns = SetColumns(exercise, item.sets.any { it.kg > 0 }, item.sets.any { it.band != null })
    Column {
        if (open != 0) SetHeader(columns, Modifier.padding(horizontal = 20.dp), check = true)
        item.sets.forEachIndexed { i, set -> if (open < 0 || i < open) SetRow(i, item, set, columns) { vm.reopenSet(i) } }
    }
    if (open >= 0) {
        val view = remember { BringIntoViewRequester() }
        // Beim ersten Satz bleibt die Übungsleiste oben sichtbar.
        LaunchedEffect(open) { if (open > 0) view.bringIntoView() }
        val set = item.sets[open]
        val before = if (set.kind == SetKind.ARBEIT && !s.deload) last?.getOrNull(item.setNumber(open) - 1) else null
        Box(Modifier.bringIntoViewRequester(view)) {
            CurrentSet(vm, s.current, open, item, set, exercise, before?.let(Rules::oneRepMax), quiet)
        }
        Column { item.sets.forEachIndexed { i, next -> if (i > open) SetRow(i, item, next, columns) { vm.reopenSet(i) } } }
    }
}

/** Welche Spalten eine Satztabelle hat. Ohne Gewicht und bei Zeitübungen gibt es kein 1RM. */
class SetColumns(exercise: Exercise, val weight: Boolean, private val band: Boolean = false) {
    val max = weight && !exercise.timed
    val labels = listOfNotNull(if (band) "Band" else null, if (weight) "kg" else null, exercise.repUnit, if (max) "1RM" else null, "RPE")
    private val plus = exercise.bodyweight

    fun cells(kg: Double, reps: String, max: Double?, rpe: String, warmup: Boolean, strength: Band? = null) = listOfNotNull(
        if (band) strength?.label ?: "–" else null,
        if (!weight) null else if (kg <= 0) "–" else if (plus) "+${kgText(kg)}" else kgText(kg),
        reps,
        if (!this.max) null else if (warmup) "" else max?.let(::oneDigit) ?: "–",
        rpe,
    )
}

@Composable
private fun SetHeader(columns: SetColumns, modifier: Modifier = Modifier, check: Boolean = false) = Row(modifier.fillMaxWidth().padding(bottom = 4.dp)) {
    T("Satz", Modifier.width(36.dp), 13.sp, C.Leise, maxLines = 1)
    columns.labels.forEach { T(it, Modifier.weight(1f), 13.sp, C.Leise, align = TextAlign.Center, maxLines = 1) }
    if (check) Spacer(Modifier.width(20.dp))
}

@Composable
private fun RowScope.SetCells(label: String, cells: List<String>, color: Color) {
    Num(label, Modifier.width(36.dp), 20.sp, C.Leise)
    cells.forEach { Num(it, Modifier.weight(1f), 20.sp, color, align = TextAlign.Center) }
}

@Composable
private fun SetRow(index: Int, item: ActiveItem, set: ActiveSet, columns: SetColumns, onClick: () -> Unit) {
    val open = set.state == SetState.OFFEN
    val name = item.setLabel(index)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .then(if (open) Modifier.semantics(mergeDescendants = true) {} else Modifier.clickable(onClickLabel = "$name ändern", onClick = onClick))
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val number = item.setNumber(index)
        val label = when (set.kind) {
            SetKind.ARBEIT -> "$number"
            SetKind.AUFWAERMEN -> "A$number"
            SetKind.VERSUCH -> "V$number"
            SetKind.ZUSATZ -> "+"
        }
        if (set.state == SetState.AUSGELASSEN) {
            Num(label, Modifier.width(36.dp), 20.sp, C.Leise)
            T("ausgelassen", Modifier.weight(1f), 15.sp, C.Leise)
        } else {
            val failed = set.state == SetState.FEHLVERSUCH
            val cells = columns.cells(
                set.kg, if (failed) "Fehlv." else "${set.reps}", if (failed) null else Rules.oneRepMax(set.kg, set.reps),
                if (set.state == SetState.FERTIG && set.kind == SetKind.ARBEIT) "${set.rpe}" else "", set.kind == SetKind.AUFWAERMEN, set.band,
            )
            SetCells(label, cells, if (set.state == SetState.FERTIG) C.Text else C.Leise)
        }
        Box(Modifier.width(20.dp), Alignment.CenterEnd) { if (set.state == SetState.FERTIG) LineIcon(Icons.CHECK, 18.dp) }
    }
}

@Composable
private fun CurrentSet(vm: AppViewModel, itemIndex: Int, index: Int, item: ActiveItem, set: ActiveSet, exercise: Exercise, before: Double?, quiet: Boolean) {
    val step = vm.data.settings.incUpper.coerceAtLeast(0.25)
    fun edit(change: (ActiveSet) -> ActiveSet) =
        vm.editSet(itemIndex, index) { change(it).copy(source = if (it.kind == SetKind.ARBEIT) "Angepasst" else it.source) }
    Card(
        if (set.kind == SetKind.VERSUCH) Modifier.border(2.dp, C.Bernstein, RoundedCornerShape(20.dp)) else Modifier,
        color = C.Knopf,
        gap = 16.dp,
        bottom = if (set.kind == SetKind.ARBEIT) 14.dp else 20.dp,
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            T(item.setLabel(index), Modifier.weight(1f).alignByBaseline(), 16.sp, weight = FontWeight.SemiBold)
            if (!exercise.timed && set.kind != SetKind.AUFWAERMEN && set.kg > 0) {
                val max = Rules.oneRepMax(set.kg, set.reps)
                Num("1RM", Modifier.alignByBaseline(), 16.sp, C.Leise)
                Num(max?.let(::oneDigit) ?: "–", Modifier.alignByBaseline(), 26.sp, weight = FontWeight.SemiBold)
                val change = if (max != null && before != null) signed(max - before) else ""
                if (change.isNotEmpty()) Num(change, Modifier.alignByBaseline().semantics { contentDescription = "$change kg zum letzten Mal" }, 18.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            val weight = if (exercise.bodyweight) "Zusatzgewicht" else "Gewicht"
            val band = set.band
            if (band != null) {
                fun change(by: Int) = edit { it.copy(band = Band.entries[(band.ordinal + by).coerceIn(Band.entries.indices)]) }
                Stepper(
                    band.label, "", "Bandstärke", Modifier.weight(1f), 34.sp,
                    onMinus = { change(-1) },
                    onPlus = { change(1) },
                    onType = { edit { it.copy(band = Band.entries[(band.ordinal + 1) % Band.entries.size]) } },
                )
            } else Stepper(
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
        // Es redet immer nur einer: Neben Lob oder Vorschlag wartet der Gewichtstipp.
        if (!quiet && kg != null && reps != null && (kg != set.kg || reps != set.reps || set.tipBand != set.band)) {
            Tip(grafWidth = 46.dp, horizontal = 0.dp, vertical = 0.dp) {
                val max = if (exercise.timed) null else Rules.oneRepMax(kg, reps)
                val stronger = if (max != null && before != null) Rules.strongerFrom(kg, reps, item.repMax, before) else null
                val head = @Composable {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                        Num("Heute " + setText(exercise, kg, reps, set.tipBand).replace(' ', '\u00A0'), Modifier.weight(1f).alignByBaseline(), 19.sp, C.Nacht, FontWeight.SemiBold, maxLines = 2)
                        if (max != null) {
                            Num("1RM", Modifier.alignByBaseline(), 14.sp, C.Nacht)
                            Num(oneDigit(max), Modifier.alignByBaseline(), 19.sp, C.Nacht, FontWeight.SemiBold)
                        }
                    }
                }
                val reason = @Composable { modifier: Modifier -> T(stronger?.let { "Ab $it Wdh. stärker" } ?: set.tipReason, modifier, 14.sp, C.Nacht) }
                val take = @Composable { modifier: Modifier ->
                    SmallButton("Übernehmen", modifier, color = C.Nacht, height = 48.dp, padding = 8.dp, size = 13.sp, radius = 13.dp) {
                        vm.editSet(itemIndex, index) { it.copy(kg = kg, reps = reps, band = it.tipBand, source = "Vorschlag übernommen", tipKg = null, tipReps = null) }
                    }
                }
                // Bei großer Schrift passt der Knopf nicht neben den Text.
                if (LocalDensity.current.fontScale > 1.1f) {
                    Column(Modifier.padding(6.dp), Arrangement.spacedBy(6.dp)) {
                        Column(Modifier.padding(horizontal = 8.dp)) {
                            head()
                            reason(Modifier)
                        }
                        take(Modifier.fillMaxWidth())
                    }
                } else {
                    Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 6.dp), Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.padding(end = 8.dp)) { head() }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            reason(Modifier.weight(1f))
                            take(Modifier)
                        }
                    }
                }
            }
        }
        if (set.hint.isNotEmpty()) T(set.hint, Modifier.fillMaxWidth(), 16.sp, C.Lachs, FontWeight.Medium, align = TextAlign.Center)
        if (set.kind == SetKind.VERSUCH && exercise.spotter) Tip("Hol dir jemanden zum Sichern.")
        if (set.kind == SetKind.ARBEIT) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Was ist RPE?") { vm.sheet = { RpeSheet() } }.padding(end = 6.dp),
                    Arrangement.spacedBy(5.dp),
                    Alignment.CenterVertically,
                ) {
                    T("RPE", size = 15.sp, color = C.Leise)
                    LineIcon(Icons.INFO, 16.dp, C.Leise)
                }
                (6..10).forEach { n ->
                    val on = n == set.rpe
                    Box(
                        Modifier.weight(1f).height(48.dp).clickable(role = Role.RadioButton) { vm.editSet(itemIndex, index) { it.copy(rpe = n) } }.semantics { selected = on },
                        Alignment.Center,
                    ) {
                        if (on) Box(Modifier.aspectRatio(1f).background(C.Text, CircleShape))
                        Num("$n", size = 20.sp, color = if (on) C.Nacht else C.Text, weight = FontWeight.SemiBold)
                    }
                }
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
fun PastCard(past: Past, exercise: Exercise) = Card(gap = 8.dp) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        T(dayText(past.session.startedAt), weight = FontWeight.SemiBold)
        when {
            past.log.maxAttempt -> T("Max-Versuch", size = 14.sp, color = C.Bernstein, weight = FontWeight.Medium)
            past.session.deload -> T("Deload", size = 14.sp, color = C.Blau, weight = FontWeight.Medium)
        }
    }
    SetTable(past.log, exercise)
}

/** Tabelle der Sätze. Aufwärmsätze tragen ein A statt einer Nummer. */
@Composable
fun SetTable(log: LoggedExercise, exercise: Exercise) = Column {
    val columns = SetColumns(exercise, log.sets.any { it.kg > 0 }, log.sets.any { it.band != null })
    if (log.sets.isNotEmpty()) SetHeader(columns)
    var number = 0
    log.sets.forEach { set ->
        val warmup = set.kind == SetKind.AUFWAERMEN
        val extra = set.kind == SetKind.ZUSATZ
        if (!warmup && !extra) number++
        Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            val rpe = if (set.kind == SetKind.ARBEIT) "${set.rpe}" else ""
            SetCells(
                if (warmup) "A" else if (extra) "+" else "$number",
                columns.cells(set.kg, if (set.failed) "Fehlv." else "${set.reps}", Rules.oneRepMax(set), rpe, warmup, set.band),
                if (set.failed || warmup) C.Leise else C.Text,
            )
        }
    }
    if (log.note.isNotEmpty()) T("Notiz: ${log.note}", Modifier.padding(top = 8.dp), 15.sp, C.Leise)
}
