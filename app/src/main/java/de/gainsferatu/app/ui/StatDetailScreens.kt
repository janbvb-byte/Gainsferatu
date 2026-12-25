package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.CardKind
import de.gainsferatu.app.data.Metric
import de.gainsferatu.app.data.Muscle
import de.gainsferatu.app.data.label
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.StatCard
import de.gainsferatu.app.data.StatSpan
import de.gainsferatu.app.domain.AdviceKind
import de.gainsferatu.app.domain.CycleStats
import de.gainsferatu.app.domain.CycleView
import de.gainsferatu.app.domain.ExerciseBest
import de.gainsferatu.app.domain.Past
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.TrainingStats
import de.gainsferatu.app.domain.WeekAdvice
import java.time.LocalDate
import kotlin.math.roundToInt

// ---- Auswahl ----

/** Feld, das eine Auswahl öffnet. */
@Composable
internal fun Choice(value: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(C.Karte)
        .clickable(onClickLabel = "Ändern", role = Role.DropdownList, onClick = onClick).padding(horizontal = 20.dp),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    T(value, Modifier.weight(1f), weight = FontWeight.SemiBold, maxLines = 2)
    LineIcon(Icons.DOWN, 18.dp)
}

@Composable
internal fun ChoiceRow(text: String, on: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on },
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    T(text, Modifier.weight(1f), weight = if (on) FontWeight.SemiBold else FontWeight.Normal)
    if (on) LineIcon(Icons.CHECK, 20.dp, C.Lachs)
}

@Composable
internal fun ExerciseSheet(vm: AppViewModel, ids: List<String>, chosen: String?, onChoose: (String) -> Unit) {
    Heading("Welche Übung?")
    ids.forEach { id ->
        ChoiceRow(vm.data.exercise(id).name, id == chosen) {
            onChoose(id)
            vm.sheet = null
        }
    }
}

// ---- Übung ----

@Composable
fun StatExerciseScreen(vm: AppViewModel, screen: Screen.StatExercise) {
    val data = vm.data
    val today = LocalDate.now()
    val exercise = data.exercise(screen.id)
    val span = data.settings.statSpan
    val metrics = remember(data, screen.id) { TrainingStats.exerciseMetrics(data, screen.id) }
    var wanted by rememberSaveable(screen.id) { mutableStateOf(screen.metric) }
    val metric = wanted?.takeIf { it in metrics } ?: metrics.first()
    val c = remember(data, screen.id, metric, today) { content(data, StatCard("", CardKind.UEBUNG, metric, screen.id), span, today) }
    Page(
        exercise.name,
        onBack = { vm.back() },
        action = {
            IconButton(Icons.SWAP, "Andere Übung") {
                vm.sheet = { ExerciseSheet(vm, remember(data) { TrainingStats.frequent(data, null) }, screen.id) { vm.replace(Screen.StatExercise(it, metric)) } }
            }
        },
        gap = 16.dp,
    ) {
        ChipRow { metrics.forEach { m -> Chip(if (m == Metric.WIEDERHOLUNGEN && exercise.timed) "Sekunden" else m.label(data.settings), m == metric) { wanted = m } } }
        SpanPicker(vm)
        Card(gap = 16.dp) {
            StatNumber(c, 52.sp)
            StatChart(c.values, span, c.bars, c.goal, c.metric, c.text, 164.dp)
        }
        val bests = remember(data, screen.id) { TrainingStats.repBests(data, screen.id) }
        if (Metric.EINS_RM in metrics && bests.isNotEmpty()) {
            var all by rememberSaveable { mutableStateOf(false) }
            val rm = data.settings.repMax
            Card(bottom = 12.dp) {
                Heading("Bestwerte", Modifier.padding(bottom = 8.dp))
                BestColumns("Wdh.", "Gewicht", rm.label, "Wann", head = true)
                bests.take(if (all) bests.size else SHOWN).forEach { b ->
                    BestColumns("${b.reps}", "${kgText(b.set.kg)} kg", Rules.oneRepMax(b.set)?.let { oneDigit(rm.of(it)) } ?: "–", nearDay(Rules.date(b.at), today))
                }
            }
            if (bests.size > SHOWN && !all) SmallButton("Alle zeigen", Modifier.fillMaxWidth()) { all = true }
        }
        val past = remember(data, screen.id) { Rules.past(data, screen.id) }
        if (past.isEmpty()) return@Page
        var shown by rememberSaveable { mutableIntStateOf(10) }
        Heading("Einheiten", Modifier.padding(top = 8.dp))
        past.take(shown).forEach { SessionSets(vm, it, today) }
        if (past.size > shown) SmallButton("Mehr zeigen", Modifier.fillMaxWidth()) { shown += 30 }
    }
}

private const val SHOWN = 8

@Composable
private fun BestColumns(reps: String, kg: String, max: String, at: String, head: Boolean = false) =
    Row(Modifier.fillMaxWidth().heightIn(min = if (head) 24.dp else 40.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (head) {
            T(reps, Modifier.weight(0.7f), 13.sp, C.Leise, maxLines = 1)
            T(kg, Modifier.weight(1.2f), 13.sp, C.Leise, maxLines = 1)
            T(max, Modifier.weight(0.9f), 13.sp, C.Leise, align = TextAlign.End, maxLines = 1)
            T(at, Modifier.weight(1.2f), 13.sp, C.Leise, align = TextAlign.End, maxLines = 1)
        } else {
            Num(reps, Modifier.weight(0.7f), 19.sp, C.Leise, FontWeight.SemiBold)
            Num(kg, Modifier.weight(1.2f), 20.sp, weight = FontWeight.SemiBold)
            Num(max, Modifier.weight(0.9f), 20.sp, weight = FontWeight.SemiBold, align = TextAlign.End)
            T(at, Modifier.weight(1.2f), 14.sp, C.Leise, align = TextAlign.End, maxLines = 1)
        }
    }

/** Eine Einheit knapp: Datum, 1RM und die gewerteten Sätze. Antippen öffnet die ganze Einheit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionSets(vm: AppViewModel, past: Past, today: LocalDate) = Card(gap = 12.dp, onClick = { vm.open(Screen.SessionInfo(past.session.id)) }) {
    val exercise = vm.data.exercise(past.log.exerciseId)
    val day = Rules.date(past.session.startedAt)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        T(if (today.toEpochDay() - day.toEpochDay() in 0..1) nearDay(day, today) else dayText(past.session.startedAt), Modifier.weight(1f), weight = FontWeight.SemiBold)
        if (past.session.deload) T("Deload", size = 14.sp, color = C.Blau, weight = FontWeight.Medium)
        Rules.bestMax(past.log)?.takeIf { !exercise.timed }?.let {
            val rm = vm.data.settings.repMax
            T(rm.label, size = 14.sp, color = C.Leise)
            Num(oneDigit(rm.of(it)), size = 20.sp, weight = FontWeight.SemiBold)
        }
    }
    val sets = past.log.sets.filter(TrainingStats::counts)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        sets.forEach { s ->
            Num(if (s.kg > 0 && !exercise.timed && !exercise.bodyweight) "${kgText(s.kg)} × ${s.reps}" else setText(exercise, s.kg, s.reps, s.band), size = 19.sp)
        }
    }
}

// ---- Muskeln ----

/** Stufe eines Muskels: 0 nichts, 1 wenig, 2 im Ziel, 3 viel. Ohne festes Ziel zählt der Anteil am stärksten. */
private fun level(value: Double, metric: Metric, top: Double): Int = when {
    metric == Metric.SAETZE -> value.roundToInt().let { if (it == 0) 0 else if (it < WeekAdvice.FEW_SETS) 1 else if (it <= WeekAdvice.MANY_SETS) 2 else 3 }
    value <= 0 -> 0
    value < top / 3 -> 1
    value < top * 2 / 3 -> 2
    else -> 3
}

private val levelColors = listOf(C.Muskel, C.Dunkel, C.Rot, C.Lachs)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MuscleMaps(values: Map<Muscle, Double>, metric: Metric) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
    val top = values.values.max()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally)) {
        listOf(false, true).forEach { back ->
            MuscleMap(back, Modifier.weight(1f, fill = false).widthIn(max = 102.dp).aspectRatio(72f / 208f)) { levelColors[level(values[it] ?: 0.0, metric, top)] }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (if (metric == Metric.SAETZE) listOf("unter 10", "10 bis 20", "über 20") else listOf("wenig", "mittel", "viel")).forEachIndexed { i, label ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Swatch(levelColors[i + 1])
                T(label, size = 14.sp, color = C.Leise)
            }
        }
    }
}

@Composable
fun StatMusclesScreen(vm: AppViewModel) {
    val data = vm.data
    val today = LocalDate.now()
    var index by rememberSaveable { mutableIntStateOf(if (data.settings.statSpan == StatSpan.JAHR) 2 else 1) }
    val values = remember(data, index, today) {
        when (index) {
            0 -> TrainingStats.muscleWeek(data, Metric.SAETZE, today)
            1 -> TrainingStats.muscleMeans(data, Metric.SAETZE, StatSpan.MONATE, today)
            else -> TrainingStats.muscleMeans(data, Metric.SAETZE, StatSpan.JAHR, today)
        }
    }
    Page("Muskeln", onBack = { vm.back() }, gap = 16.dp) {
        Segmented(listOf("Woche", "3 Monate", "Jahr"), index) { index = it }
        Card { MuscleMaps(values, Metric.SAETZE) }
        Card(bottom = 12.dp) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Heading(if (index == 0) "Sätze diese Woche" else "Sätze je Woche", Modifier.weight(1f))
                T("Ziel 10 bis 20", size = 14.sp, color = C.Leise)
            }
            val top = values.values.max().coerceAtLeast(24.0)
            values.entries.sortedByDescending { it.value }.forEach { (muscle, sets) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = "Öffnen") { vm.open(Screen.StatMuscle(muscle)) },
                    Arrangement.spacedBy(12.dp),
                    Alignment.CenterVertically,
                ) {
                    T(muscle.label, Modifier.weight(1.5f), 15.sp, maxLines = 2)
                    ShareBar((sets / top).toFloat(), Modifier.weight(1f), levelColors[level(sets, Metric.SAETZE, top)], 9.dp, (WeekAdvice.MANY_SETS / top).toFloat())
                    Num("${sets.roundToInt()}", Modifier.widthIn(min = 26.dp), 20.sp, weight = FontWeight.SemiBold, align = TextAlign.End)
                }
            }
        }
        T("Hilft ein Muskel nur mit, zählt der Satz halb. Deload-Wochen und die laufende Woche fehlen im Durchschnitt.", size = 14.sp, color = C.Leise)
    }
}

@Composable
fun StatMuscleScreen(vm: AppViewModel, muscle: Muscle) {
    val data = vm.data
    val today = LocalDate.now()
    val span = data.settings.statSpan
    val sets = remember(data, muscle, today) { TrainingStats.muscleMeans(data, Metric.SAETZE, span, today)[muscle] ?: 0.0 }
    Page(muscle.label, onBack = { vm.back() }, gap = 16.dp) {
        SpanPicker(vm)
        Card(gap = 16.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Sätze je Woche", size = 15.sp, color = C.Leise)
                    Num("${sets.roundToInt()}", size = 52.sp, weight = FontWeight.SemiBold)
                }
                MuscleThumb(muscle, 88.dp)
            }
            val values = remember(data, muscle, today) { TrainingStats.muscle(data, muscle, Metric.SAETZE, span, today) }
            StatChart(values, span, bars = true, goal = true, "Sätze ${muscle.label}", { "${it.roundToInt()}" })
        }
        val often = remember(data, muscle, today) { TrainingStats.muscleMeans(data, Metric.TRAININGS, span, today)[muscle] ?: 0.0 }
        val power = remember(data, muscle, today) { TrainingStats.muscle(data, muscle, Metric.KRAFT, span, today).lastOrNull { it.value != null && !it.slot.deload }?.value }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Fact(Icons.SYNC, "Trainiert", "${oneDigit(often)}×", "", "je Woche", Modifier.weight(1f))
            Fact(Icons.CHART, "Kraft", power?.let { signed(it).ifEmpty { "±0" } } ?: "–", if (power != null) "%" else "", "${data.settings.repMax.label} in ${if (span == StatSpan.JAHR) "einem Jahr" else if (span == StatSpan.WOCHEN) "4 Wochen" else "3 Monaten"}", Modifier.weight(1f))
        }
        val shares = remember(data, muscle, today) { TrainingStats.muscleShares(data, muscle, span, today) }
        if (shares.isNotEmpty()) {
            Card(gap = 8.dp, bottom = 12.dp) {
                Heading("Übungen")
                shares.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClickLabel = "Öffnen") { vm.open(Screen.StatExercise(s.exercise.id)) }.padding(vertical = 6.dp),
                        Arrangement.spacedBy(14.dp),
                        Alignment.CenterVertically,
                    ) {
                        ExercisePicture(s.exercise, 48.dp)
                        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                T(s.exercise.name, Modifier.weight(1f), weight = FontWeight.Medium, maxLines = 2)
                                Num(setsText(s.counted), size = 20.sp, weight = FontWeight.SemiBold)
                            }
                            ShareBar((s.counted / shares.first().counted).toFloat())
                            T(if (s.half) "${setsText(s.sets)} ${if (setsText(s.sets) == "1") "Satz" else "Sätze"}, zählt halb" else "zählt ganz", size = 14.sp, color = C.Leise)
                        }
                    }
                }
            }
        }
    }
}

/** Ganze Sätze, unter einem Satz mit einer Nachkommastelle. */
private fun setsText(sets: Double) = if (sets < 1) oneDigit(sets) else "${sets.roundToInt()}"

@Composable
private fun Fact(icon: String, label: String, value: String, unit: String, note: String, modifier: Modifier) = Card(modifier, gap = 6.dp, vertical = 16.dp, side = 16.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        LineIcon(icon, 16.dp, C.Leise)
        T(label, size = 14.sp, color = C.Leise, maxLines = 1)
    }
    Amount(value, unit, 32.sp)
    T(note, size = 14.sp, color = C.Leise)
}

// ---- Zyklen ----

@Composable
fun CyclesScreen(vm: AppViewModel) {
    val today = LocalDate.now()
    val all = remember(vm.data, today) { CycleStats.all(vm.data, today) }
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    val index = (chosen ?: all.lastIndex).coerceAtMost(all.lastIndex)
    Page("Zyklen", onBack = { vm.back() }, gap = 16.dp) {
        val cycle = all.getOrNull(index)
        if (cycle == null) {
            Tip("Der erste Zyklus beginnt mit deinem nächsten Training nach Plan.")
            return@Page
        }
        Card(gap = 12.dp, vertical = 16.dp, bottom = 12.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(Icons.BACK, "Zyklus davor", tint = if (index > 0) C.Text else C.Bedien) { if (index > 0) chosen = index - 1 }
                T("Zyklus ${cycle.number}", Modifier.weight(1f).semantics { heading() }, 18.sp, weight = FontWeight.SemiBold, align = TextAlign.Center)
                IconButton(Icons.NEXT, "Zyklus danach", tint = if (index < all.lastIndex) C.Text else C.Bedien) { if (index < all.lastIndex) chosen = index + 1 }
            }
            CycleTable(cycle)
        }
        cycle.goal?.let { g ->
            Card(gap = 16.dp) {
                Column {
                    Heading("Plan geschafft")
                    g.since?.let { T("Seit ${it.dayOfMonth}. ${monthName(it)}", size = 14.sp, color = C.Leise) }
                }
                GoalRow("Trainings", g.trainings, g.trainingsGoal, "von ${g.trainingsGoal}")
                GoalRow("Sätze", g.sets, g.setsGoal, "von ${g.setsGoal}")
                if (g.rated > 0) GoalRow("Im Zielbereich", g.inRange, g.rated, "von ${g.rated} Sätzen")
            }
        }
        if (cycle.maxima.isNotEmpty()) {
            val large = largeText()
            Card(bottom = 12.dp) {
                Heading("${vm.data.settings.repMax.label} gegen Zyklus ${cycle.number - 1}", Modifier.padding(bottom = 8.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                    if (!large) Spacer(Modifier.weight(2.5f))
                    listOf("Zyklus ${cycle.number - 1}", "Zyklus ${cycle.number}").forEach { T(it, Modifier.weight(0.95f), 12.sp, C.Leise, align = TextAlign.End, maxLines = 1) }
                    Spacer(Modifier.weight(0.8f))
                }
                cycle.maxima.forEach { m ->
                    if (large) T(m.exercise.name, Modifier.padding(top = 8.dp), 15.sp)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = "Öffnen") { vm.open(Screen.StatExercise(m.exercise.id)) },
                        Arrangement.spacedBy(6.dp),
                        Alignment.CenterVertically,
                    ) {
                        if (!large) T(m.exercise.name, Modifier.weight(2.5f), 14.sp, maxLines = 2)
                        Num(oneDigit(vm.data.settings.repMax.of(m.before)), Modifier.weight(0.95f), 19.sp, C.Leise, align = TextAlign.End)
                        Num(oneDigit(vm.data.settings.repMax.of(m.now)), Modifier.weight(0.95f), 19.sp, weight = FontWeight.SemiBold, align = TextAlign.End)
                        Num(signed(m.now - m.before).ifEmpty { "0" }, Modifier.weight(0.8f), 19.sp, C.Leise, align = TextAlign.End)
                    }
                }
            }
        }
    }
}

@Composable
private fun CycleTable(cycle: CycleView) = Column {
    val large = largeText()

    @Composable
    fun line(first: @Composable () -> Unit, cells: List<String>, head: Boolean) = Row(
        Modifier.fillMaxWidth().heightIn(min = if (head) 28.dp else 48.dp).semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(if (large) 2.4f else 1.8f)) { first() }
        cells.forEach {
            if (head) T(it, Modifier.weight(1f), 13.sp, C.Leise, align = TextAlign.End, maxLines = 1) else Num(it, Modifier.weight(1f), 20.sp, weight = FontWeight.SemiBold, align = TextAlign.End)
        }
    }
    line({}, listOf("Sätze", if (large) "t" else "Tonnen", "RPE"), head = true)
    cycle.weeks.forEach { w ->
        line({
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                CycleMoon(if (w.deload) cycle.loadWeeks else (w.number - 1).coerceAtMost(cycle.loadWeeks - 1), cycle.loadWeeks, w.current, 22.dp)
                T(if (w.deload) "Deload" else "W${w.number}", size = 15.sp, color = if (w.deload) C.Blau else C.Text, maxLines = 1)
            }
        }, listOf(w.sets?.toString() ?: "–", w.tons?.let(::oneDigit) ?: "–", w.rpe?.let(::oneDigit) ?: "–"), head = false)
    }
}

@Composable
private fun GoalRow(label: String, done: Int, goal: Int, note: String) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        T(label, Modifier.weight(1f), 15.sp)
        Num("$done", size = 20.sp, weight = FontWeight.SemiBold)
        T(note, size = 14.sp, color = C.Leise)
    }
    ShareBar(done.toFloat() / goal.coerceAtLeast(1), color = C.Text, height = 8.dp)
}

// ---- Bestwerte ----

@Composable
internal fun BestRow(vm: AppViewModel, b: ExerciseBest, onClick: (() -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).then(if (onClick != null) Modifier.clickable(onClickLabel = "Öffnen", onClick = onClick) else Modifier).padding(vertical = 8.dp),
    Arrangement.spacedBy(10.dp),
    Alignment.CenterVertically,
) {
    ExercisePicture(b.exercise, 48.dp)
    Column(Modifier.weight(1f)) {
        T(b.exercise.name, size = 15.sp, weight = FontWeight.Medium, maxLines = 2)
        T("${nearDay(Rules.date(b.at))}, ${vm.data.settings.repMax.label}\u00A0${oneDigit(vm.data.settings.repMax.of(b.max))}", size = 14.sp, color = C.Leise)
        if (largeText()) Num(setText(b.exercise, b.set.kg, b.set.reps), size = 21.sp, weight = FontWeight.SemiBold)
    }
    if (!largeText()) Num(setText(b.exercise, b.set.kg, b.set.reps), size = 21.sp, weight = FontWeight.SemiBold)
}

@Composable
fun BestsScreen(vm: AppViewModel) {
    val bests = remember(vm.data) { TrainingStats.bests(vm.data) }
    Page("Bestwerte", onBack = { vm.back() }) {
        if (bests.isEmpty()) {
            Tip("Für einen Bestwert brauche ich einen Satz mit Gewicht und höchstens 10 Wiederholungen.")
        } else {
            Card(vertical = 12.dp) { bests.forEach { b -> BestRow(vm, b) { vm.open(Screen.StatExercise(b.exercise.id)) } } }
        }
    }
}

// ---- Nächste Woche ----

@Composable
fun NextWeekScreen(vm: AppViewModel) = Page("Nächste Woche", onBack = { vm.back() }) {
    vm.data.standardPlan?.let { NextWeek(vm, it) }
}

/** Empfehlungen für die nächste Woche. Angehakte Zeilen wandern mit einem Druck in den Plan. */
@Composable
private fun NextWeek(vm: AppViewModel, plan: Plan) {
    val data = vm.data
    val advice = remember(data, plan) { WeekAdvice.forNextWeek(data, plan, System.currentTimeMillis()) }
    if (advice.isEmpty()) {
        Tip("Nach ein paar Einheiten sage ich dir hier, was als Nächstes dran ist.")
        return
    }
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

