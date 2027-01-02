package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.Message
import de.gainsferatu.app.data.CardKind
import de.gainsferatu.app.data.CoachLevel
import de.gainsferatu.app.data.Metric
import de.gainsferatu.app.data.Muscle
import de.gainsferatu.app.data.label
import de.gainsferatu.app.data.StatCard
import de.gainsferatu.app.data.StatSpan
import de.gainsferatu.app.domain.AdviceKind
import de.gainsferatu.app.domain.Coach
import de.gainsferatu.app.domain.CycleStats
import de.gainsferatu.app.domain.CycleView
import de.gainsferatu.app.domain.TrainingStats
import de.gainsferatu.app.domain.WeekAdvice
import java.time.LocalDate
import kotlin.math.roundToInt

/** Übersicht aus Karten. Der Titel einer Karte öffnet ihre Detailseite, der Knopf daneben ändert die Kennzahl. */
@Composable
fun StatisticsScreen(vm: AppViewModel) {
    val data = vm.data
    val today = LocalDate.now()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Title("Statistik", Modifier.weight(1f))
            if (data.settings.statActivity) {
                IconButton(Icons.PLUS, "Training nachtragen") { vm.open(Screen.Entry(data.settings.activity)) }
            } else if (data.sessions.isNotEmpty()) {
                IconButton(Icons.PLUS, "Karte hinzufügen") { vm.open(Screen.CardNew) }
            }
        }
        if (data.sessions.isEmpty()) {
            Tip("Nach deinem ersten Training zeige ich dir hier, wie du wächst.")
            return@Column
        }
        Segmented(listOf("Kraft", "Aktivität"), if (data.settings.statActivity) 1 else 0, activeColor = C.Text) { i -> vm.settings { it.copy(statActivity = i == 1) } }
        SpanPicker(vm)
        if (data.settings.statActivity) {
            ActivityOverview(vm)
            Spacer(Modifier.height(8.dp))
            return@Column
        }
        val cards = remember(data, today) { TrainingStats.cards(data, today) }
        val cycle = remember(data, today) { CycleStats.all(data, today).lastOrNull() }
        // Der Tipp steht nach dem Zyklus, ohne ihn nach der ersten Karte.
        val tipAfter = cards.firstOrNull { it.kind == CardKind.ZYKLUS && cycle != null } ?: cards.firstOrNull()
        cards.forEach { card ->
            key(card.id) {
                when (card.kind) {
                    CardKind.TRAINING -> TrainingCard(vm, card, today)
                    CardKind.ZYKLUS -> cycle?.let { CycleCard(vm, it) }
                    CardKind.MUSKELN -> MusclesCard(vm, card, today)
                    CardKind.BESTWERTE -> BestsCard(vm)
                    CardKind.WOCHE -> NextWeekCard(vm)
                    else -> ValueCard(vm, card, today)
                }
            }
            if (card == tipAfter) StuckTip(vm, today)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            SmallButton("Karte", Modifier.weight(1f), icon = Icons.PLUS) { vm.open(Screen.CardNew) }
            SmallButton("Ordnen", Modifier.weight(1f), icon = Icons.DRAG) { vm.open(Screen.CardOrder) }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Bei großer Schrift passen manche Zeilen nicht mehr nebeneinander. */
@Composable
internal fun largeText() = LocalDensity.current.fontScale > 1.1f

/** Ein Zeitraum für die ganze Statistik. Er bleibt gemerkt. */
@Composable
internal fun SpanPicker(vm: AppViewModel) = Segmented(StatSpan.entries.map { it.label }, vm.data.settings.statSpan.ordinal) { vm.setSpan(StatSpan.entries[it]) }

/** Kopf einer Karte: Titel zum Öffnen, daneben die Kennzahl zum Ändern. */
@Composable
private fun StatHead(vm: AppViewModel, title: String, card: StatCard, label: String, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth(),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically,
) {
    Box(
        Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = "Öffnen", role = Role.Button, onClick = onOpen).semantics { heading() },
        Alignment.CenterStart,
    ) { T(title, size = 18.sp, weight = FontWeight.SemiBold, maxLines = 2) }
    val metrics = remember(vm.data, card) { TrainingStats.metrics(vm.data, card) }
    if (metrics.isEmpty()) return@Row
    Row(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(C.Knopf)
            .clickable(role = Role.Button) { vm.sheet = { MetricSheet(vm, card, metrics) } }
            .semantics(mergeDescendants = true) { contentDescription = "Kennzahl $label, ändern" }.padding(horizontal = 14.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        T(label, size = 14.sp, weight = FontWeight.Medium, maxLines = 1)
        LineIcon(Icons.SETTINGS, 16.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetricSheet(vm: AppViewModel, card: StatCard, metrics: List<Metric>) {
    Heading("Was soll die Karte zeigen?")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        metrics.forEach { m ->
            Chip(m.label(vm.data.settings), m == card.metric) {
                vm.changeCards { list -> list.map { if (it.id == card.id) it.copy(metric = m) else it } }
                vm.sheet = null
            }
        }
    }
}

// ---- Karten ----

@Composable
private fun TrainingCard(vm: AppViewModel, card: StatCard, today: LocalDate) = Card(gap = 16.dp, vertical = 12.dp, bottom = 20.dp) {
    val data = vm.data
    val span = data.settings.statSpan
    val now = remember(data, today) { TrainingStats.totals(data, span, today) }
    val before = remember(data, today) { TrainingStats.totalsBefore(data, span, today) }
    val c = remember(data, card, today) { content(data, card, span, today) }
    StatHead(vm, c.title, card, card.metric.label) { vm.open(Screen.Sport) }
    if (now.trainings == 0) {
        NoData()
        return@Card
    }
    listOf(Metric.TRAININGS to "Trainings", Metric.SAETZE to "Sätze", Metric.VOLUMEN to "Bewegt", Metric.ZEIT to "Zeit").chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            pair.forEach { (metric, label) ->
                val (value, unit) = totalText(now, metric)
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    T(label, size = 14.sp, color = C.Leise)
                    FlowNumber("$value $unit".trim(), totalChange(now, before, metric))
                }
            }
        }
    }
    StatChart(c.values, span, c.bars, c.goal, "${card.metric.label} je ${if (span == StatSpan.JAHR) "Monat" else "Woche"}", c.text, 116.dp)
    if (before != null) {
        val past = when (span) {
            StatSpan.WOCHEN -> "den 4 Wochen davor"
            StatSpan.MONATE -> "den 3 Monaten davor"
            StatSpan.JAHR -> "dem Jahr davor"
        }
        T("Verglichen mit $past", size = 14.sp, color = C.Leise)
    }
}

/** Zahl mit kleiner Änderung dahinter. Wird es eng, rutscht die Änderung darunter. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowNumber(value: String, change: String) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Num(value, Modifier.alignByBaseline(), 32.sp, weight = FontWeight.SemiBold)
    if (change.isNotEmpty()) Num(change, Modifier.alignByBaseline(), 18.sp, C.Leise)
}

@Composable
internal fun NoData() = T("Keine Daten", size = 15.sp, color = C.Leise)

/** Große Zahl mit Einheit und Änderung. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StatNumber(c: StatContent, size: TextUnit = 44.sp) {
    if (c.headline == null) return NoData()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Amount(c.headline, c.unit, size, Modifier.alignByBaseline(), unitSize = 18.sp)
        if (c.change.isNotEmpty()) Num(c.change, Modifier.alignByBaseline(), 19.sp, C.Leise)
    }
}

@Composable
private fun ValueCard(vm: AppViewModel, card: StatCard, today: LocalDate) = Card(gap = 12.dp, vertical = 12.dp, bottom = 20.dp) {
    val span = vm.data.settings.statSpan
    val c = remember(vm.data, card, today) { content(vm.data, card, span, today) }
    StatHead(vm, c.title, card, c.metric.ifEmpty { card.metric.label(vm.data.settings) }) {
        vm.open(
            when (card.kind) {
                CardKind.UEBUNG -> Screen.StatExercise(card.ref, card.metric)
                CardKind.MUSKEL -> Screen.StatMuscle(muscleOf(card.ref))
                CardKind.KOERPER -> BodyValue.of(card.ref).screen
                else -> Screen.Sport
            },
        )
    }
    StatNumber(c)
    StatChart(c.values, span, c.bars, c.goal, c.full, c.text)
}

@Composable
private fun CycleCard(vm: AppViewModel, cycle: CycleView) = Card(onClick = { vm.open(Screen.Cycles) }) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Heading("Zyklus ${cycle.number}")
            val goal = cycle.goal
            T(if (goal != null) "${goal.percent} % vom Plan" else "Woche ${(cycle.week ?: 0) + 1} von ${cycle.loadWeeks + 1}", size = 14.sp, color = C.Leise)
        }
        if (cycle.loadWeeks <= 5) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0..cycle.loadWeeks).forEach { w -> CycleMoon(w, cycle.loadWeeks, w == cycle.week, 18.dp) }
            }
        }
        LineIcon(Icons.NEXT, 20.dp, C.Leise)
    }
}

@Composable
internal fun CycleMoon(week: Int, loadWeeks: Int, current: Boolean, size: Dp) {
    val deload = week >= loadWeeks
    Moon(if (deload) 0f else (week + 1f) / loadWeeks, if (deload) C.Blau else if (current) C.Lachs else C.Text, size)
}

@Composable
private fun MusclesCard(vm: AppViewModel, card: StatCard, today: LocalDate) = Card(gap = 12.dp, vertical = 12.dp, bottom = 20.dp) {
    val span = vm.data.settings.statSpan
    val values = remember(vm.data, card, today) { TrainingStats.muscleMeans(vm.data, card.metric, span, today) }
    StatHead(vm, "Muskeln", card, if (largeText()) card.metric.label else "${card.metric.label} je Woche") { vm.open(Screen.StatMuscles) }
    if (values.values.all { it == 0.0 }) {
        NoData()
    } else {
        Box(Modifier.fillMaxWidth().clickable(onClickLabel = "Alle Muskeln öffnen") { vm.open(Screen.StatMuscles) }) { MuscleMaps(values, card.metric) }
    }
}

@Composable
private fun StuckTip(vm: AppViewModel, today: LocalDate) {
    val data = vm.data
    val (exercise, weeks, max) = remember(data, today) { TrainingStats.stuck(data, today) } ?: return
    Tip(Modifier.clickable(onClickLabel = "Verlauf öffnen") { vm.open(Screen.StatExercise(exercise.id)) }) {
        T("${exercise.name} steht.", size = 15.sp, color = C.Nacht, weight = FontWeight.SemiBold)
        T("Seit $weeks Wochen ${oneDigit(data.settings.repMax.of(max))} kg ${data.settings.repMax.label}.", size = 15.sp, color = C.Nacht)
        if (data.settings.coach == CoachLevel.VIEL) T(Coach.daily(CoachLevel.VIEL, "", Coach.Joke.ALTERNATIVE, today).trim(), size = 15.sp, color = C.Nacht)
    }
}

@Composable
private fun BestsCard(vm: AppViewModel) {
    val bests = remember(vm.data) { TrainingStats.bests(vm.data) }
    Card(bottom = 12.dp, onClick = { vm.open(Screen.Bests) }) {
        CardHead("Bestwerte")
        if (bests.isEmpty()) Box(Modifier.padding(top = 8.dp, bottom = 8.dp)) { NoData() } else Spacer(Modifier.height(8.dp))
        bests.take(3).forEach { BestRow(vm, it) }
    }
}

@Composable
private fun NextWeekCard(vm: AppViewModel) {
    val plan = vm.data.standardPlan ?: return
    val advice = remember(vm.data) { WeekAdvice.forNextWeek(vm.data, plan, System.currentTimeMillis()) }
    if (advice.isEmpty()) return
    val deload = advice.firstOrNull { it.kind == AdviceKind.DELOAD }
    val rest = advice.filter { it.kind != AdviceKind.DELOAD && it.kind != AdviceKind.HALTEN }
    // Steigerungen bei Hauptübungen sagen am meisten.
    val top = rest.sortedByDescending { a ->
        val id = a.exerciseId
        if (a.kind != AdviceKind.STEIGERN || id == null) 0 else if (vm.data.exercise(id).main) 2 else 1
    }.take(if (deload != null) 1 else 2)
    val lines = top.joinToString(", ") { "${it.title} ${it.change.substringAfter("→ ").replace(' ', '\u00A0')}" }
    val text = listOf(
        if (deload == null) "" else if (deload.applicable) "Deload vorziehen?" else "Deload-Woche.",
        if (lines.isEmpty()) (if (deload == null) "Alles bleibt, wie es ist." else "") else (if (deload != null) "Danach " else "") + lines + ".",
        (rest.size - top.size).let { if (it > 0) "Und $it weitere." else "" },
    ).filter { it.isNotEmpty() }.joinToString(" ")
    Card(gap = 12.dp, onClick = { vm.open(Screen.NextWeek) }) {
        CardHead("Nächste Woche")
        T(text, size = 15.sp, color = C.Leise)
    }
}

// ---- Neue Karte ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardNewScreen(vm: AppViewModel) {
    val data = vm.data
    val today = LocalDate.now()
    val trained = remember(data) { TrainingStats.frequent(data, null) }
    var kind by rememberSaveable { mutableStateOf(CardKind.UEBUNG) }
    var exercise by rememberSaveable { mutableStateOf(trained.firstOrNull()) }
    var muscle by rememberSaveable { mutableStateOf(Muscle.BRUST) }
    var body by rememberSaveable { mutableStateOf(BodyValue.GEWICHT) }
    var wanted by rememberSaveable { mutableStateOf<Metric?>(null) }
    val ref = when (kind) {
        CardKind.UEBUNG -> exercise
        CardKind.MUSKEL -> muscle.name
        CardKind.KOERPER -> body.name
        else -> ""
    }
    val metrics = remember(data, kind, ref) { TrainingStats.metrics(data, StatCard("", kind, ref = ref.orEmpty())) }
    val metric = wanted?.takeIf { it in metrics } ?: metrics.firstOrNull() ?: Metric.SAETZE
    Page("Neue Karte", onBack = { vm.back() }, gap = 20.dp, bottom = {
        BigButton("Karte hinzufügen", enabled = ref != null) {
            vm.changeCards { list ->
                // Eigene Karten bleiben beieinander.
                val at = list.indexOfLast { it.kind.own }.let { if (it < 0) list.size else it + 1 }
                list.take(at) + StatCard(kind = kind, metric = metric, ref = ref.orEmpty()) + list.drop(at)
            }
            vm.back()
            vm.message = Message("Karte steht in der Statistik")
        }
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(CardKind.UEBUNG to Icons.DUMBBELL, CardKind.MUSKEL to Icons.BODY, CardKind.TRAININGSWERT to Icons.CLOCK, CardKind.KOERPER to Icons.SCALE).chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (k, icon) ->
                        val on = k == kind
                        SmallButton(k.label, Modifier.weight(1f), icon, if (on) C.Text else C.Knopf, if (on) C.Nacht else C.Text, height = 60.dp) { kind = k }
                    }
                }
            }
        }
        when (kind) {
            CardKind.UEBUNG -> if (exercise == null) {
                Tip("Trainier erst einmal, dann kannst du hier eine Übung wählen.")
            } else {
                Choice(data.exercise(exercise!!).name) { vm.sheet = { ExerciseSheet(vm, trained, exercise) { exercise = it } } }
            }
            CardKind.MUSKEL -> Choice(muscle.label) {
                vm.sheet = {
                    Heading("Welcher Muskel?")
                    Muscle.entries.forEach { m ->
                        ChoiceRow(m.label, m == muscle) {
                            muscle = m
                            vm.sheet = null
                        }
                    }
                }
            }
            else -> Unit
        }
        if (kind == CardKind.KOERPER || ref != null) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                T("Kennzahl", weight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (kind == CardKind.KOERPER) {
                        BodyValue.entries.forEach { b -> Chip(b.label, b == body) { body = b } }
                    } else {
                        metrics.forEach { m -> Chip(m.label(data.settings), m == metric) { wanted = m } }
                    }
                }
            }
            val c = remember(data, kind, ref, metric, today) { content(data, StatCard("", kind, metric, ref.orEmpty()), data.settings.statSpan, today) }
            Card(gap = 12.dp) {
                T(c.full, weight = FontWeight.SemiBold)
                StatNumber(c, 36.sp)
                StatChart(c.values, data.settings.statSpan, c.bars, c.goal, c.full, c.text, 104.dp)
            }
        }
    }
}

// ---- Ordnen ----

@Composable
fun CardOrderScreen(vm: AppViewModel) {
    val data = vm.data
    val today = LocalDate.now()
    val stored = remember(data, today) { TrainingStats.cards(data, today) }
    var order by remember(stored) { mutableStateOf(stored) }
    var dragged by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val gap = 8.dp
    val row = 64.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val step = with(LocalDensity.current) { (row + gap).toPx() }

    fun moved(id: String, by: Int): List<StatCard> {
        val from = order.indexOfFirst { it.id == id }
        val to = (from + by).coerceIn(order.indices)
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }
    val drag by rememberUpdatedState { id: String, by: Float ->
        offset += by
        val rows = (offset / step).roundToInt()
        val before = order.indexOfFirst { it.id == id }
        if (rows != 0) {
            order = moved(id, rows)
            offset -= (order.indexOfFirst { it.id == id } - before) * step
        }
    }
    val drop by rememberUpdatedState {
        dragged = null
        offset = 0f
        if (order != stored) order.let { list -> vm.changeCards { list } }
    }
    Page("Ordnen", onBack = { vm.back() }) {
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            order.forEachIndexed { i, card ->
                key(card.id) {
                    val name = content(data, card, StatSpan.WOCHEN, today).full
                    Row(
                        Modifier.zIndex(if (dragged == card.id) 1f else 0f).graphicsLayer { translationY = if (dragged == card.id) offset else 0f }
                            .fillMaxWidth().height(row).clip(RoundedCornerShape(16.dp)).background(if (dragged == card.id) C.Bedien else C.Karte)
                            .semantics {
                                customActions = listOfNotNull(
                                    if (i > 0) CustomAccessibilityAction("Hoch") { moved(card.id, -1).let { l -> vm.changeCards { l } }; true } else null,
                                    if (i < order.lastIndex) CustomAccessibilityAction("Runter") { moved(card.id, 1).let { l -> vm.changeCards { l } }; true } else null,
                                )
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(52.dp, row).semantics { contentDescription = "$name verschieben" }.pointerInput(card.id) {
                                detectVerticalDragGestures(
                                    onDragStart = { dragged = card.id; offset = 0f },
                                    onDragEnd = { drop() },
                                    onDragCancel = { drop() },
                                ) { change, by ->
                                    change.consume()
                                    drag(card.id, by)
                                }
                            },
                            Alignment.Center,
                        ) { LineIcon(Icons.DRAG, 20.dp, C.Leise) }
                        T(name, Modifier.weight(1f), weight = FontWeight.Medium, maxLines = 2)
                        IconButton(Icons.CLOSE, "$name entfernen", Modifier.padding(horizontal = 8.dp), color = Color.Transparent, tint = C.Leise) {
                            val before = data.settings.statCards
                            vm.changeCards { list -> list.filter { it.id != card.id } }
                            vm.message = Message("Karte entfernt", "Rückgängig") { vm.settings { it.copy(statCards = before) } }
                        }
                    }
                }
            }
        }
        val gone = CardKind.entries.filter { k -> !k.own && stored.none { it.kind == k } }
        if (gone.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                Heading("Weggelassen", Modifier.padding(bottom = 4.dp))
                gone.forEach { k ->
                    SmallButton(k.label, Modifier.fillMaxWidth(), Icons.PLUS) {
                        vm.changeCards { it + StatCard(k.name, k, if (k == CardKind.TRAINING) Metric.TRAININGS else Metric.SAETZE) }
                    }
                }
            }
        }
    }
}
