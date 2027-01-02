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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.IntSize
import de.gainsferatu.app.TimerCapsule
import de.gainsferatu.app.data.Say
import de.gainsferatu.app.restLeft
import kotlin.math.roundToInt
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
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
import de.gainsferatu.app.data.Band
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.RepMax
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.SayKind
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.SetState
import de.gainsferatu.app.domain.Past
import de.gainsferatu.app.domain.Rules

/** Restzeit aufgerundet, damit 0:00 erst beim Klingeln erscheint. */
fun restSeconds(endsAt: Long, now: Long): Long = (endsAt - now).let { if (it > 0) (it + 999) / 1000 else it / 1000 }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkoutScreen(vm: AppViewModel) {
    val s = vm.running.session ?: return
    if (s.warmup != null) return WarmupScreen(vm, s)
    val item = s.items.getOrNull(s.current)
    val say = visibleSay(s)
    // Vorschläge mit Bildern sind hoch. Auf kleinen Handys stehen sie in der Seite, damit der Satz sichtbar bleibt.
    val pictures = say?.kind == SayKind.ALTERNATIVE || say?.kind == SayKind.SUPERSATZ || say?.kind == SayKind.ZUSATZUEBUNG
    val roomy = LocalConfiguration.current.screenHeightDp >= 740 && LocalDensity.current.fontScale <= 1.1f
    val inline = pictures && !roomy
    val typing = WindowInsets.isImeVisible
    var controls by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        WorkoutTopBar(vm, s)
        key(item?.id) {
            ScrollArea(18.dp) {
                ExerciseStrip(vm, s)
                if (item == null) {
                    T("Füg oben mit dem Plus eine Übung hinzu.", color = C.Leise)
                } else {
                    val exercise = vm.data.exercise(item.exerciseId)
                    ExerciseHead(vm, s, item, exercise)
                    if (say != null && inline) CoachBubble(vm, say, false)
                    Sets(vm, s, item, exercise, say, controls)
                }
            }
        }
        if (item != null) {
            // Beim Tippen gehört der Platz über der Tastatur den Zahlen.
            if (say != null && !inline && !controls && !typing) Box(Modifier.padding(top = 12.dp)) { CoachBubble(vm, say, s.restEndsAt != null) }
            Actions(vm, s, item, controls) { controls = it }
        }
    }
}

@Composable
internal fun WorkoutTopBar(vm: AppViewModel, s: ActiveSession) = Row(
    Modifier.padding(top = 16.dp, bottom = 16.dp),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically,
) {
    Box(
        // Der Pfeil sitzt optisch am Seitenrand, die Tippfläche ragt darüber hinaus.
        Modifier.offset(x = (-14).dp).size(48.dp).clip(CircleShape).clickable(role = Role.Button) { vm.back() }.semantics { contentDescription = "Training minimieren" },
        Alignment.Center,
    ) { LineIcon(Icons.DOWN) }
    Column(Modifier.weight(1f).offset(x = (-14).dp), Arrangement.spacedBy(1.dp)) {
        BasicText(
            s.title,
            Modifier.semantics { heading() },
            TextStyle(C.Text, fontWeight = FontWeight.SemiBold, fontFamily = Grenze),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(18.sp, 28.sp, 1.sp),
        )
        val paused = s.pausedAt != null
        Num(clock(s.elapsedMs(rememberNow()) / 1000) + if (paused) ", angehalten" else "", size = 18.sp, color = if (paused) C.Bernstein else C.Leise)
    }
    IconButton(
        if (vm.muted) Icons.MUTED else Icons.SOUND,
        if (vm.muted) "Töne einschalten" else "Töne stumm schalten",
        tint = if (vm.muted) C.Leise else C.Text,
    ) { vm.mute(!vm.muted) }
    IconButton(Icons.MENU, "Menü") { vm.sheet = { WorkoutMenu(vm) } }
}

@Composable
private fun WorkoutMenu(vm: AppViewModel) {
    val paused = vm.running.session?.pausedAt != null
    Column {
        MenuRow(Icons.SETTINGS, "Einstellungen") { vm.open(Screen.Options) }
        MenuRow(if (paused) Icons.PLAY else Icons.PAUSE, if (paused) "Zeit weiterlaufen lassen" else "Zeit anhalten") {
            vm.togglePause()
            vm.sheet = null
        }
        Box(Modifier.padding(vertical = 8.dp)) { Divider() }
        MenuRow(Icons.STOP, "Training beenden", C.Lachs) { vm.askToEnd { EndSheet(vm) } }
    }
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

private val STRIP_GAP = 10.dp

/** Strich unter den Bildern eines Supersatzes. Er überbrückt die Lücke zum Partner, so gehören sie sichtbar zusammen. */
private fun Modifier.supersetLine(index: Int, group: IntRange) = drawBehind {
    if (group.first == group.last) return@drawBehind
    val y = size.height - 2.dp.toPx()
    val from = if (index == group.first) 6.dp.toPx() else -STRIP_GAP.toPx() / 2
    val to = size.width + if (index == group.last) -6.dp.toPx() else STRIP_GAP.toPx() / 2
    drawLine(C.Lachs, Offset(from, y), Offset(to, y), 3.dp.toPx(), StrokeCap.Round)
}.padding(bottom = 9.dp)

@Composable
private fun ExerciseStrip(vm: AppViewModel, s: ActiveSession) {
    val list = rememberLazyListState((s.current - 2).coerceAtLeast(0))
    LaunchedEffect(s.current, s.items.size) { list.animateScrollToItem((s.current - 2).coerceAtLeast(0)) }
    val joined = s.items.indices.any { s.supersetOf(it).count() > 1 }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        LazyRow(Modifier.weight(1f), list, horizontalArrangement = Arrangement.spacedBy(STRIP_GAP)) {
            itemsIndexed(s.items, key = { _, it -> it.id }) { i, item ->
                val exercise = vm.data.exercise(item.exerciseId)
                val on = i == s.current
                val state = if (item.skipped) ", ausgelassen" else if (item.done) ", fertig" else ""
                val group = s.supersetOf(i)
                Box(
                    (if (joined) Modifier.supersetLine(i, group) else Modifier).size(58.dp).clip(RoundedCornerShape(15.dp))
                        .then(if (on) Modifier.border(2.dp, C.Text, RoundedCornerShape(15.dp)) else Modifier)
                        .clickable(role = Role.Tab) { vm.select(i) }
                        .semantics {
                            contentDescription = exercise.name + state
                            if (group.first != group.last) stateDescription = "Supersatz"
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
            Modifier.padding(top = 5.dp).size(48.dp).clip(RoundedCornerShape(12.dp)).background(C.Karte)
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
        ExerciseName(exercise.name, 23.sp, FontWeight.SemiBold, Modifier.weight(1f).clickable(onClickLabel = "Anleitung öffnen") { vm.open(Screen.ExerciseInfo(exercise.id)) })
        IconButton(Icons.HISTORY, "Verlauf") { vm.open(Screen.ExerciseInfo(exercise.id, history = true)) }
        IconButton(Icons.MORE, "Mehr zu dieser Übung") { vm.sheet = { ExerciseMenu(vm) } }
    }
    val goal = item.maxGoal
    T(
        "Übung ${s.current + 1} von ${s.items.size}, " +
            if (goal != null) "Max-Versuch auf $goal Wdh." else "${repRange(item.repMin, item.repMax)} ${exercise.repUnit}",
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
            !normal || exercise.timed || item.replaced -> Unit
            item.sets.any { it.kind == SetKind.DROP && it.state == SetState.OFFEN } -> MenuRow(Icons.DROP, "Dropset entfernen") { close(vm::removeDropset) }
            item.sets.none { it.kind == SetKind.DROP } && item.sets.any { it.kind == SetKind.ARBEIT && it.kg > 0 } -> {
                val left = item.sets.count { it.kind == SetKind.ARBEIT && it.state == SetState.OFFEN }
                // Bei nur einem offenen Satz wäre beides dasselbe.
                if (left > 1) MenuRow(Icons.DROP, "Zu Dropset wechseln") { close(vm::switchToDropset) }
                MenuRow(Icons.DROP, "Dropset nach den Sätzen anfügen") { close(vm::addDropset) }
            }
        }
        when {
            !normal && item.untouched -> MenuRow(Icons.TROPHY, "Doch normal trainieren") { close { vm.undoMax(s.current) } }
            normal && item.untouched && !exercise.timed && exercise.equipment != Equipment.BAND ->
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
private fun Sets(vm: AppViewModel, s: ActiveSession, item: ActiveItem, exercise: Exercise, say: Say?, controls: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val open = item.openIndex
    val failed = item.sets.any { it.state == SetState.FEHLVERSUCH }
    if (failed && !item.done) {
        Tip {
            T("Fehlversuch. Für heute ist Schluss mit Max.", size = 15.sp, color = C.Nacht)
            SmallButton("Versuche beenden", Modifier.padding(top = 10.dp), color = C.Nacht, height = 48.dp, size = 15.sp) { vm.skipItem() }
        }
    }
    val last = remember(vm.data, item.exerciseId) { Rules.normalPast(vm.data, item.exerciseId).firstOrNull()?.log?.workSets }
    val columns = SetColumns(exercise, item.sets.any { it.kg > 0 }, vm.data.settings.repMax, item.sets.any { it.band != null })
    Column {
        if (open != 0) SetHeader(columns, Modifier.padding(horizontal = 20.dp), check = true)
        item.sets.forEachIndexed { i, set -> if (open < 0 || i < open) SetRow(i, item, set, columns) { vm.reopenSet(i) } }
    }
    if (open >= 0) {
        val view = remember { BringIntoViewRequester() }
        var size by remember { mutableStateOf(IntSize.Zero) }
        val shade = with(LocalDensity.current) { 28.dp.toPx() }
        // Die Karte bleibt ganz sichtbar, auch wenn unten eine Blase oder die Pausenknöpfe dazukommen. Beim ersten Satz bleibt sonst die Übungsleiste oben stehen.
        LaunchedEffect(open, say?.title, controls, size) {
            if (open == 0 && say == null && !controls) return@LaunchedEffect
            // Erst nach dem Umbruch steht fest, wie viel Platz über der Blase bleibt.
            repeat(2) { withFrameNanos {} }
            view.bringIntoView(Rect(0f, 0f, size.width.toFloat(), size.height + shade))
        }
        val set = item.sets[open]
        val before = if (set.kind == SetKind.ARBEIT && !s.deload) last?.getOrNull(item.setNumber(open) - 1) else null
        Box(Modifier.bringIntoViewRequester(view).onSizeChanged { size = it }) {
            CurrentSet(vm, s.current, open, item, set, exercise, before?.let(Rules::oneRepMax), quiet = say != null)
        }
        Column { item.sets.forEachIndexed { i, next -> if (i > open) SetRow(i, item, next, columns) { vm.reopenSet(i) } } }
    }
}

/** Welche Spalten eine Satztabelle hat. Ohne Gewicht und bei Zeitübungen gibt es kein 1RM. */
class SetColumns(exercise: Exercise, val weight: Boolean, private val rm: RepMax, private val band: Boolean = false) {
    val max = weight && !exercise.timed
    val labels = listOfNotNull(if (band) "Band" else null, if (weight) "kg" else null, exercise.repUnit, if (max) rm.label else null, "RPE")
    private val plus = exercise.bodyweight

    fun cells(kg: Double, reps: String, max: Double?, rpe: String, warmup: Boolean, strength: Band? = null) = listOfNotNull(
        if (band) strength?.label ?: "–" else null,
        if (!weight) null else if (kg <= 0) "–" else if (plus) "+${kgText(kg)}" else kgText(kg),
        reps,
        if (!this.max) null else if (warmup) "" else max?.let { oneDigit(rm.of(it)) } ?: "–",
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
            SetKind.DROP -> "D$number"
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrentSet(vm: AppViewModel, itemIndex: Int, index: Int, item: ActiveItem, set: ActiveSet, exercise: Exercise, before: Double?, quiet: Boolean) {
    val step = vm.data.settings.incUpper.coerceAtLeast(0.25)
    val rm = vm.data.settings.repMax
    fun edit(change: (ActiveSet) -> ActiveSet) =
        vm.editSet(itemIndex, index) { change(it).copy(source = if (it.kind == SetKind.ARBEIT || it.kind == SetKind.DROP) AppViewModel.CHANGED else it.source) }
    Card(
        if (set.kind == SetKind.VERSUCH) Modifier.border(2.dp, C.Bernstein, RoundedCornerShape(20.dp)) else Modifier,
        color = C.Knopf,
        gap = 10.dp,
        vertical = 16.dp,
        bottom = if (set.kind == SetKind.ARBEIT) 10.dp else 16.dp,
        side = 12.dp,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.spacedBy(6.dp)) {
            T(item.setLabel(index), Modifier.weight(1f).alignByBaseline(), 17.sp, weight = FontWeight.SemiBold)
            if (!exercise.timed && set.kind != SetKind.AUFWAERMEN && set.kg > 0) {
                val max = Rules.oneRepMax(set.kg, set.reps)
                Num(rm.label, Modifier.alignByBaseline(), 16.sp, C.Leise)
                Num(max?.let { oneDigit(rm.of(it)) } ?: "–", Modifier.alignByBaseline(), 26.sp, weight = FontWeight.SemiBold)
                val change = if (max != null && before != null) signed(rm.of(max - before)) else ""
                if (change.isNotEmpty()) Num(change, Modifier.alignByBaseline().semantics { contentDescription = "$change kg zum letzten Mal" }, 18.sp)
            }
        }
        // Ein anderer Satz beginnt frisch, auch wenn gerade noch getippt wurde.
        key(item.id, index) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumberWheel(
                    set.kg, step, 0.0, exercise.kgEntry, if (exercise.bodyweight) "Zusatzgewicht" else "Gewicht", Modifier.weight(1f),
                    onStep = { n -> edit { it.copy(kg = (it.kg + n * step).coerceIn(0.0, 999.0)) } },
                    onType = { v -> edit { it.copy(kg = v) } },
                )
                val repStep = if (exercise.timed) 5 else 1
                NumberWheel(
                    set.reps.toDouble(), repStep.toDouble(), 1.0, exercise.repEntry, if (exercise.timed) "Sekunden" else "Wiederholungen", Modifier.weight(1f),
                    onStep = { n -> edit { it.copy(reps = (it.reps + n * repStep).coerceIn(1, 999)) } },
                    onType = { v -> edit { it.copy(reps = v.roundToInt()) } },
                )
            }
        }
        val kg = set.tipKg
        val reps = set.tipReps
        // Es redet immer nur einer: Neben Lob oder Vorschlag wartet der Gewichtstipp.
        if (!quiet && kg != null && reps != null && (kg != set.kg || reps != set.reps)) {
            Tip(Modifier.padding(vertical = 4.dp), grafWidth = 46.dp, horizontal = 0.dp, vertical = 0.dp) {
                val max = if (exercise.timed) null else Rules.oneRepMax(kg, reps)
                val stronger = if (max != null && before != null) Rules.strongerFrom(kg, reps, item.repMax, before) else null
                val words = @Composable { modifier: Modifier ->
                    Column(modifier) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Num(setText(exercise, kg, reps).replace(' ', '\u00A0'), size = 20.sp, color = C.Nacht, weight = FontWeight.SemiBold)
                            if (max != null) Num("${rm.label}\u00A0${oneDigit(rm.of(max))}", Modifier.align(Alignment.CenterVertically), 15.sp, C.Nacht)
                        }
                        T(stronger?.let { "Ab $it Wdh. stärker" } ?: set.tipReason, size = 13.sp, color = C.Nacht)
                    }
                }
                val take = @Composable { modifier: Modifier ->
                    SmallButton("Übernehmen", modifier, color = C.Nacht, height = 48.dp, padding = 9.dp, size = 13.sp, radius = 13.dp) {
                        vm.editSet(itemIndex, index) { it.copy(kg = kg, reps = reps, source = "Vorschlag übernommen", tipKg = null, tipReps = null) }
                    }
                }
                // Bei großer Schrift passt der Knopf nicht neben den Text.
                if (LocalDensity.current.fontScale > 1.1f) {
                    Column(Modifier.padding(6.dp), Arrangement.spacedBy(6.dp)) {
                        words(Modifier.padding(horizontal = 8.dp))
                        take(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(Modifier.padding(start = 12.dp, end = 5.dp, top = 5.dp, bottom = 5.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                        words(Modifier.weight(1f))
                        take(Modifier)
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

/** Der Hauptknopf ist immer da. Die Restzeit hat links daneben ihren eigenen Platz. */
@Composable
private fun Actions(vm: AppViewModel, s: ActiveSession, item: ActiveItem, controls: Boolean, onControls: (Boolean) -> Unit) = Column(
    Modifier.padding(top = 12.dp, bottom = 24.dp),
    Arrangement.spacedBy(12.dp),
) {
    val ends = s.restEndsAt
    val resting = ends != null && restSeconds(ends, rememberNow()) > 0
    LaunchedEffect(resting) { if (!resting) onControls(false) }
    if (resting && controls) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton("−15", Modifier.weight(1f), height = 48.dp, padding = 4.dp, radius = 14.dp) { vm.changeRest(-15) }
            SmallButton("+15", Modifier.weight(1f), height = 48.dp, padding = 4.dp, radius = 14.dp) { vm.changeRest(15) }
            SmallButton("Pause beenden", Modifier.weight(1.6f), height = 48.dp, padding = 4.dp, radius = 14.dp) { vm.continueAfterRest() }
        }
    }
    val open = item.openIndex
    val attempt = open >= 0 && item.sets[open].kind == SetKind.VERSUCH
    val chip = @Composable { modifier: Modifier ->
        if (ends != null && resting) RestChip(s.restStartedAt ?: ends, ends, controls, modifier) { onControls(!controls) }
    }
    // Neben zwei Knöpfen bliebe der Zeit zu wenig Platz.
    if (attempt) chip(Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!attempt) chip(Modifier.width(112.dp))
        when {
            attempt -> {
                BigButton("Geschafft", Modifier.weight(1f), C.Bernstein, C.Nacht) { vm.finishSet(SetState.FERTIG) }
                BigButton("Nicht geschafft", Modifier.weight(1f), C.Knopf, C.Text) { vm.finishSet(SetState.FEHLVERSUCH) }
            }
            open >= 0 -> BigButton("${item.setLabel(open)} ${if (item.sets[open].before != null) "sichern" else "fertig"}", Modifier.weight(1f)) { vm.finishSet(SetState.FERTIG) }
            s.items.all { it.done } -> BigButton("Training abschließen", Modifier.weight(1f)) { vm.finishSession() }
            else -> BigButton("Nächste Übung", Modifier.weight(1f)) { vm.nextItem()?.let(vm::select) }
        }
    }
}

/** Nur die Zeit. Antippen klappt darüber die Knöpfe auf. */
@Composable
private fun RestChip(startedAt: Long, endsAt: Long, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val now = rememberNow()
    val capsule = remember { TimerCapsule() }
    val time = clock(restSeconds(endsAt, now))
    Box(
        modifier.height(60.dp).clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = if (open) "Knöpfe ausblenden" else "Pause ändern", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "Restzeit $time" }
            .drawBehind { drawIntoCanvas { capsule.draw(it.nativeCanvas, size.width, size.height, 3.dp.toPx(), restLeft(startedAt, endsAt, now)) } },
        Alignment.Center,
    ) {
        // Die Restzeit schrumpft lieber, als abgeschnitten zu werden.
        BasicText(
            time,
            Modifier.padding(horizontal = 14.dp),
            TextStyle(C.Text, fontWeight = FontWeight.SemiBold, fontFamily = BarlowCondensed),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(16.sp, 28.sp, 1.sp),
        )
    }
}

/** Eine frühere Einheit einer Übung als Tabelle. */
@Composable
fun PastCard(past: Past, exercise: Exercise, rm: RepMax) = Card(gap = 8.dp) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        T(dayText(past.session.startedAt), weight = FontWeight.SemiBold)
        when {
            past.log.maxAttempt -> T("Max-Versuch", size = 14.sp, color = C.Bernstein, weight = FontWeight.Medium)
            past.session.deload -> T("Deload", size = 14.sp, color = C.Blau, weight = FontWeight.Medium)
        }
    }
    SetTable(past.log, exercise, rm)
}

/** Tabelle der Sätze. Aufwärmsätze tragen ein A statt einer Nummer, Drops ein D. */
@Composable
fun SetTable(log: LoggedExercise, exercise: Exercise, rm: RepMax) = Column {
    val columns = SetColumns(exercise, log.sets.any { it.kg > 0 }, rm, log.sets.any { it.band != null })
    if (log.sets.isNotEmpty()) SetHeader(columns)
    var number = 0
    log.sets.forEach { set ->
        val warmup = set.kind == SetKind.AUFWAERMEN
        val extra = set.kind.extra
        if (!warmup && !extra) number++
        Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            val rpe = if (set.kind == SetKind.ARBEIT) "${set.rpe}" else ""
            SetCells(
                if (warmup) "A" else if (set.kind == SetKind.DROP) "D" else if (extra) "+" else "$number",
                columns.cells(set.kg, if (set.failed) "Fehlv." else "${set.reps}", Rules.oneRepMax(set), rpe, warmup, set.band),
                if (set.failed || warmup) C.Leise else C.Text,
            )
        }
    }
    if (log.note.isNotEmpty()) T("Notiz: ${log.note}", Modifier.padding(top = 8.dp), 15.sp, C.Leise)
}
