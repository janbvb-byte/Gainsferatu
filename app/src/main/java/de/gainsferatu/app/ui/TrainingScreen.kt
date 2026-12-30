package de.gainsferatu.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.Today
import de.gainsferatu.app.data.repRange
import de.gainsferatu.app.domain.Coach
import de.gainsferatu.app.domain.NextTime
import de.gainsferatu.app.data.ActiveItem
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.PlanDay
import de.gainsferatu.app.domain.Rules
import java.time.LocalDate
import kotlin.math.abs

/** Startseite: oben der Plan, darunter seine Trainings. Gestartet wird erst auf der Seite des Trainings. */
@Composable
fun TrainingScreen(vm: AppViewModel) = if (vm.data.settings.activity != Activities.STRENGTH) ActivityScreen(vm) else Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
    val plan = vm.data.standardPlan
    Row(Modifier.padding(top = 20.dp, bottom = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Plan wechseln") { vm.planMenu = true },
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            BasicText(
                plan?.name ?: "Training",
                Modifier.weight(1f, fill = false).semantics { heading() },
                TextStyle(C.Text, fontWeight = FontWeight.SemiBold, fontFamily = Grenze),
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(20.sp, 32.sp, 1.sp),
            )
            LineIcon(Icons.DOWN, 20.dp)
        }
        IconButton(Icons.PLUS, "Training nachtragen") { vm.open(Screen.Entry(Activities.STRENGTH)) }
        IconButton(Icons.BOOK, "Übungsbibliothek") { vm.open(Screen.Library(LibraryMode.STOEBERN)) }
        IconButton(Icons.SETTINGS, "Einstellungen") { vm.open(Screen.Options) }
    }
    if (plan == null || plan.days.isEmpty()) NoPlan(vm, plan) else Workouts(vm, plan)
}

@Composable
private fun ColumnScope.NoPlan(vm: AppViewModel, plan: Plan?) {
    Column(Modifier.weight(1f), Arrangement.Center) {
        Tip(if (plan == null) "Ohne Plan kein Fleisch auf den Knochen. Leg einen an." else "Dieser Plan hat noch keinen Trainingstag.")
    }
    Column(Modifier.padding(top = 12.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
        OtherRow(vm)
        BigButton(if (plan == null) "Plan erstellen" else "Plan bearbeiten") { if (plan == null) newPlan(vm) else editPlan(vm, plan) }
    }
}

private fun newPlan(vm: AppViewModel) {
    vm.draft = Plan(name = "Neuer Plan", days = listOf(PlanDay(name = "Tag 1")))
    vm.open(Screen.PlanEdit)
}

private fun editPlan(vm: AppViewModel, plan: Plan) {
    vm.draft = plan
    vm.open(Screen.PlanEdit)
}

@Composable
private fun OtherRow(vm: AppViewModel) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(20.dp)).background(C.Karte)
        .clickable(role = Role.Button) { vm.chooseActivity() }.padding(horizontal = 16.dp),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    LineIcon(Icons.HIKE, 22.dp, C.Leise)
    T("Andere Trainingsart", Modifier.weight(1f), 17.sp, weight = FontWeight.Medium)
    LineIcon(Icons.NEXT, 20.dp, C.Leise)
}

/** Grobe Dauer: 40 Sekunden je Satz plus Pausen plus Wechsel zwischen den Übungen. */
private fun minutes(items: List<ActiveItem>): Int {
    val seconds = items.filter { !it.impossible }.sumOf { i -> i.sets.size * (40 + i.restSec) + 90 }
    return ((seconds / 60 + 4) / 5 * 5).coerceAtLeast(5)
}

private fun extent(items: List<ActiveItem>) = "${count(items.size, "Übung", "Übungen")}, ${minutes(items)} min"

@Composable
private fun ColumnScope.Workouts(vm: AppViewModel, plan: Plan) {
    val data = vm.data
    val today = LocalDate.now()
    val week = Rules.weekIndex(plan, today)
    val hint = remember(data, plan) { Rules.deloadHint(data, plan, System.currentTimeMillis()) }
    val running = vm.running.session
    ScrollArea(20.dp) {
        Moons(plan.loadWeeks, week) { w -> vm.sheet = { WeekSheet(vm, plan, w) } }
        if (running == null) PlanTip(vm, plan, week, hint?.reasons)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            plan.days.forEachIndexed { i, day ->
                val items = remember(data, plan, day, week) { vm.buildItems(day, week == plan.loadWeeks, vm.todayAway(plan, day)) }
                val last = remember(data.sessions, day.id) { data.sessions.filter { it.dayId == day.id && !it.skipped }.maxOfOrNull { it.startedAt } }
                val live = running?.dayId == day.id
                WorkoutCard(
                    vm, day, items,
                    next = i == plan.nextDay,
                    note = if (live) "Läuft" else if (i == plan.nextDay) "Als Nächstes" else last?.let { ago(Rules.date(it)) }.orEmpty(),
                    bright = live || i == plan.nextDay,
                )
            }
            OtherRow(vm)
        }
    }
}

@Composable
private fun WorkoutCard(vm: AppViewModel, day: PlanDay, items: List<ActiveItem>, next: Boolean, note: String, bright: Boolean) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (next) C.Knopf else C.Karte)
        .clickable(role = Role.Button) { vm.open(Screen.Day(day.id)) }.padding(horizontal = 16.dp, vertical = 14.dp),
    Arrangement.spacedBy(9.dp),
) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        T(day.name, Modifier.weight(1f).alignByBaseline(), 19.sp, weight = FontWeight.SemiBold, maxLines = 2)
        if (note.isNotEmpty()) T(note, Modifier.alignByBaseline(), 13.sp, if (bright) C.Lachs else C.Leise, if (bright) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
    if (items.isEmpty()) {
        T("Noch keine Übungen", size = 14.sp, color = C.Leise)
        return@Column
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        items.take(4).forEach { ExercisePicture(vm.data.exercise(it.exerciseId), 50.dp, inset = 3.dp, background = if (next) C.Bedien else C.Knopf) }
        Spacer(Modifier.weight(1f))
        LineIcon(Icons.NEXT, 20.dp, C.Leise)
    }
    T(extent(items), size = 14.sp, color = C.Leise)
}

/** Klappt unter dem Plannamen auf und ersetzt eine eigene Seite für Pläne. */
@Composable
fun PlanMenu(vm: AppViewModel) = Box(
    Modifier.fillMaxSize().background(Color(0xB3000000))
        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Schließen") { vm.planMenu = false }
        .safeDrawingPadding().padding(start = 16.dp, end = 16.dp, top = 76.dp, bottom = 16.dp),
) {
    val standard = vm.data.standardPlan
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(C.Knopf)
            .clickable(remember { MutableInteractionSource() }, null) {}
            .verticalScroll(rememberScrollState()).padding(8.dp),
        Arrangement.spacedBy(4.dp),
    ) {
        vm.data.plans.forEach { plan ->
            val on = plan.id == standard?.id
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(16.dp)).background(if (on) C.Bedien else Color.Transparent)
                    .clickable(role = Role.RadioButton) {
                        vm.makeStandard(plan.id)
                        vm.planMenu = false
                    }.semantics { selected = on }.padding(horizontal = 16.dp, vertical = 8.dp),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    T(plan.name, size = 17.sp, weight = FontWeight.SemiBold, maxLines = 2)
                    val week = Rules.weekIndex(plan, LocalDate.now())
                    val state = if (plan.cycleStart == null) "" else if (!on) ", pausiert" else if (week == plan.loadWeeks) ", Deload" else ", Woche ${week + 1}"
                    T(count(plan.days.size, "Training", "Trainings") + state, size = 14.sp, color = C.Leise)
                }
                if (on) LineIcon(Icons.CHECK, 20.dp)
            }
        }
        if (vm.data.plans.isNotEmpty()) Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { Divider() }
        Column(Modifier.padding(horizontal = 12.dp)) {
            if (standard != null) MenuRow(Icons.NOTE, "Plan bearbeiten") { editPlan(vm, standard) }
            MenuRow(Icons.PLUS, "Neuer Plan") { newPlan(vm) }
            MenuRow(Icons.IMPORT, "Plan importieren") { vm.openImport() }
        }
    }
}

/** Ein Training mit seinen Übungen. Erst hier geht es los. */
@Composable
fun DayScreen(vm: AppViewModel, dayId: String, askNotifications: () -> Unit, onStarted: () -> Unit) {
    val data = vm.data
    val plan = data.plans.firstOrNull { p -> p.days.any { it.id == dayId } }
    val day = plan?.days?.first { it.id == dayId }
    if (plan == null || day == null) {
        LaunchedEffect(Unit) { vm.tab(Screen.Training) }
        return
    }
    val deloadWeek = Rules.weekIndex(plan, LocalDate.now()) == plan.loadWeeks
    var deload by remember(day.id, deloadWeek) { mutableStateOf(deloadWeek) }
    val away = vm.todayAway(plan, day)
    val items = remember(data, day, deload, away) { vm.buildItems(day, deload, away) }
    val running = vm.running.session
    fun edit() {
        vm.draft = plan
        vm.open(Screen.PlanEdit)
        vm.open(Screen.DayEdit(day.id))
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.padding(top = 20.dp, bottom = 20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            IconButton(Icons.BACK, "Zurück") { vm.back() }
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                BasicText(
                    day.name,
                    Modifier.semantics { heading() },
                    TextStyle(C.Text, fontWeight = FontWeight.SemiBold, fontFamily = Grenze),
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(20.sp, 32.sp, 1.sp),
                )
                if (items.isNotEmpty()) T(extent(items), size = 14.sp, color = C.Leise)
            }
            IconButton(Icons.MENU, "Mehr zu diesem Training") {
                vm.sheet = {
                    Heading(day.name)
                    Column {
                        MenuRow(Icons.NOTE, "Training bearbeiten") { edit() }
                        if (running == null) MenuRow(Icons.SKIP, "Einheit auslassen") { vm.skipDay(plan, day) }
                    }
                }
            }
        }
        ScrollArea(20.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Segmented(listOf("Normal", "Deload"), if (deload) 1 else 0, Modifier.weight(1f), activeColor = if (deload) C.Blau else C.Bedien) { deload = it == 1 }
                // Die laufende Einheit behält ihren Ort.
                if (running == null) {
                    PlaceButton(away?.place?.name ?: data.planPlace(plan, day).name, away != null) { vm.sheet = { TodayPlaceSheet(vm, plan, day) } }
                }
            }
            if (running == null) DayTip(vm, day, deload, away, items)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.Karte).padding(vertical = 8.dp)) {
                items.forEach { item -> ExerciseRow(vm, item, deload, if (away == null) null else { { vm.sheet = { SwapSheet(vm, plan, day, item, items) } } }) }
                if (items.isEmpty()) T("In diesem Training sind noch keine Übungen.", Modifier.padding(20.dp, 12.dp), color = C.Leise)
            }
        }
        Box(Modifier.padding(top = 12.dp, bottom = 24.dp)) {
            when {
                running != null -> BigButton("Weiter trainieren") { vm.openWorkout() }
                vm.running.any -> BigButton("Zum laufenden Training", color = C.Text, textColor = C.Nacht) { vm.openRunning() }
                items.isEmpty() -> BigButton("Übungen hinzufügen") { edit() }
                else -> BigButton(
                    if (deload) "Deload starten" else "Training starten",
                    color = if (deload) C.Blau else C.Rot,
                    textColor = if (deload) C.Nacht else Color.White,
                ) {
                    askNotifications()
                    vm.sheet = {
                        RecoverySheet { rating ->
                            vm.start(plan, day, deload, rating)
                            onStarted()
                        }
                    }
                }
            }
        }
    }
}

/** Unauffällig, solange alles wie im Plan ist. Hell nur, wenn heute ein anderer Ort gilt. */
@Composable
private fun PlaceButton(name: String, away: Boolean, onClick: () -> Unit) = Row(
    Modifier.widthIn(max = 130.dp).heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp))
        .background(if (away) C.Text else C.Karte)
        .clickable(role = Role.Button, onClickLabel = "Ort für heute ändern", onClick = onClick)
        .padding(start = 12.dp, end = 16.dp),
    Arrangement.spacedBy(6.dp),
    Alignment.CenterVertically,
) {
    val color = if (away) C.Nacht else C.Text
    LineIcon(Icons.PIN, 18.dp, color)
    T(name, Modifier.weight(1f, fill = false), 15.sp, color, if (away) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
}

@Composable
private fun ExerciseRow(vm: AppViewModel, item: ActiveItem, deload: Boolean, onSwap: (() -> Unit)?) {
    val exercise = vm.data.exercise(item.exerciseId)
    val first = item.sets.first()
    val known = first.source != AppViewModel.FIRST_TIME
    val kg = weightText(exercise, first.tipKg ?: first.kg)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable { vm.open(Screen.ExerciseInfo(exercise.id)) }.padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        ExercisePicture(exercise, 60.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            ExerciseName(exercise.name, 17.sp, FontWeight.Medium)
            if (item.insteadOf != null) T("statt ${vm.data.exercise(item.insteadOf).name}", size = 14.sp, color = C.Lachs, maxLines = 2)
            val weight = if (item.insteadOf == null || exercise.bodyweight) "" else if (known) ", $kg" else ", neu"
            T(
                if (item.impossible) "geht hier nicht" else "${item.sets.size} × ${repRange(item.repMin, item.repMax)}" + (if (exercise.timed) " s" else "") + weight,
                size = 14.sp, color = if (item.impossible) C.Lachs else C.Leise,
            )
        }
        if (onSwap != null && (item.insteadOf != null || item.impossible)) {
            IconButton(Icons.SWAP, "Anderen Ersatz für ${vm.data.exercise(item.insteadOf ?: item.exerciseId).name} wählen", onClick = onSwap)
            return@Row
        }
        Num(
            if (known) kg else "neu",
            size = 22.sp, weight = FontWeight.SemiBold,
            color = if (!known) C.Leise else if (deload) C.Blau else C.Text,
        )
    }
}

/** Was den ganzen Plan betrifft, steht auf der Startseite. */
@Composable
private fun PlanTip(vm: AppViewModel, plan: Plan, week: Int, early: List<String>?) {
    val settings = vm.data.settings
    when {
        early != null -> Tip {
            T("Zeit für einen Deload.", size = 15.sp, color = C.Nacht, weight = FontWeight.SemiBold)
            early.forEach { T(it, size = 15.sp, color = C.Nacht) }
            Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
                SmallButton("Deload-Woche", Modifier.weight(1f), color = C.Nacht, size = 14.sp, height = 48.dp, padding = 6.dp) { vm.acceptDeload(plan) }
                SmallButton("Später", color = Color(0xFFE4E0D8), textColor = C.Nacht, size = 14.sp, height = 48.dp, padding = 12.dp) { vm.postponeDeload(plan) }
            }
        }
        week == plan.loadWeeks && plan.cycleStart != null -> Tip {
            T(
                Coach.daily(settings.coach, "Deload-Woche: ${settings.deloadSetsPct} % weniger Sätze, ${settings.deloadKgPct} % leichter.", Coach.Joke.DELOAD, LocalDate.now()),
                size = 15.sp, color = C.Nacht,
            )
            SmallButton("Um eine Woche verschieben", Modifier.padding(top = 10.dp), color = C.Nacht, size = 14.sp, height = 48.dp) {
                vm.postponeDeload(plan)
            }
        }
        week == plan.loadWeeks - 1 && plan.cycleStart != null -> Tip("Nächste Woche ist Deload dran. Diese Woche zählt.")
        vm.data.sessions.none { it.exercises.isNotEmpty() } -> Tip("Beim ersten Mal wählst du die Gewichte. Danach sag ich dir, was dran ist.")
        vm.data.bodyKg == null -> Tip("Trag unter Körper dein Gewicht ein, dann schätze ich auch die Kalorien.")
    }
}

/** Was nur dieses Training heute betrifft. */
@Composable
private fun DayTip(vm: AppViewModel, day: PlanDay, deload: Boolean, away: Today?, items: List<ActiveItem>) {
    val settings = vm.data.settings
    when {
        away != null -> Tip {
            T(placeTitle(away.place), size = 16.sp, color = C.Nacht, weight = FontWeight.SemiBold)
            T(Coach.placeText(settings.coach, away.place, items, LocalDate.now()), Modifier.padding(top = 2.dp), 15.sp, C.Nacht)
        }
        deload -> Tip("Deload: ${settings.deloadSetsPct} % weniger Sätze, ${settings.deloadKgPct} % leichter.")
        settings.askAfter -> {
            val tips = remember(vm.data, day.id) { NextTime.tips(vm.data, day.id) }
            if (tips.isNotEmpty()) Tip { TipLines(tips) }
        }
    }
}

@Composable
private fun WeekSheet(vm: AppViewModel, plan: Plan, week: Int) {
    val name = if (week == plan.loadWeeks) "die Deload-Woche" else "Woche ${week + 1}"
    Heading("Ist gerade $name?")
    T("Der Zyklus läuft ab dieser Woche von dort weiter.", color = C.Leise)
    SmallButton("Ja, auf $name setzen", Modifier.fillMaxWidth(), color = C.Text, textColor = C.Nacht) {
        vm.setWeek(plan, week)
        vm.sheet = null
    }
    SmallButton("Abbrechen", Modifier.fillMaxWidth()) { vm.sheet = null }
}

@Composable
private fun RecoverySheet(onStart: (Int?) -> Unit) {
    Heading("Wie gut bist du erholt?")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (1..5).forEach { n -> SmallButton("$n", Modifier.weight(1f), size = 20.sp, height = 60.dp, padding = 0.dp) { onStart(n) } }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        T("kaputt", size = 14.sp, color = C.Leise)
        T("topfit", size = 14.sp, color = C.Leise)
    }
    SmallButton("Ohne Angabe starten", Modifier.fillMaxWidth()) { onStart(null) }
}

/** Zyklus als Mondphasen: Vollmond ist die letzte harte Woche, danach folgt der Deload. */
@Composable
fun Moons(loadWeeks: Int, current: Int?, onClick: ((Int) -> Unit)? = null) = Row(Modifier.fillMaxWidth()) {
    (0..loadWeeks).forEach { week ->
        val deload = week == loadWeeks
        val on = week == current
        val color = when {
            deload -> C.Blau
            on -> C.Lachs
            current == null -> C.Text
            else -> C.Leise
        }
        Column(
            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                .then(if (onClick != null) Modifier.clickable(onClickLabel = "Woche setzen") { onClick(week) } else Modifier)
                .padding(vertical = 4.dp),
            Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
        ) {
            Moon(if (deload) 0.12f else (week + 1f) / loadWeeks, color)
            if (current != null) {
                T(
                    when {
                        deload -> "Deload"
                        else -> "W${week + 1}"
                    },
                    size = 13.sp,
                    color = if (deload) C.Blau else if (on) C.Text else C.Leise,
                    weight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    align = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun Moon(phase: Float, color: Color, size: Dp = 30.dp) = Canvas(Modifier.size(size)) {
    val r = this.size.width * 13 / 30
    val c = center
    drawCircle(C.Knopf, r, c)
    drawCircle(color, r, c, style = Stroke(1.5.dp.toPx()))
    // Die Lichtgrenze ist eine Ellipse, deren Breite vom Anteil der beleuchteten Fläche abhängt.
    val inner = r * abs(1 - 2 * phase)
    val path = Path().apply {
        arcTo(Rect(c, r), -90f, 180f, true)
        if (inner < 0.5f) {
            close()
        } else {
            arcTo(Rect(Offset(c.x - inner, c.y - r), Offset(c.x + inner, c.y + r)), 90f, if (phase > 0.5f) 180f else -180f, false)
            close()
        }
    }
    drawPath(path, color)
}
