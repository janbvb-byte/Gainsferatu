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
import androidx.compose.foundation.layout.width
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
import de.gainsferatu.app.data.Today
import de.gainsferatu.app.data.repRange
import de.gainsferatu.app.domain.Coach
import de.gainsferatu.app.data.ActiveItem
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.PlanDay
import de.gainsferatu.app.domain.Rules
import java.time.LocalDate
import kotlin.math.abs

/** Lange Namen werden kleiner gesetzt, damit sie neben die Knöpfe passen. */
private fun titleSize(text: String) = when {
    text.length <= 8 -> 52.sp
    text.length <= 13 -> 40.sp
    else -> 32.sp
}

@Composable
fun TrainingScreen(vm: AppViewModel, askNotifications: () -> Unit) {
    val plan = vm.data.standardPlan
    val day = plan?.days?.getOrNull(plan.nextDay) ?: plan?.days?.firstOrNull()
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        if (plan == null || day == null) {
            Header(vm, "Training", plan, null)
            NoPlan(vm, plan)
        } else {
            NextWorkout(vm, plan, day, askNotifications)
        }
    }
}

@Composable
private fun Header(vm: AppViewModel, title: String, plan: Plan?, onTitle: (() -> Unit)?, place: @Composable () -> Unit = {}) = Column(Modifier.padding(top = 20.dp, bottom = 16.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Title(
            title,
            Modifier.weight(1f).heightIn(min = 48.dp)
                .then(if (onTitle != null) Modifier.clickable(onClickLabel = "Anderen Trainingstag wählen", onClick = onTitle) else Modifier),
            titleSize(title),
        )
        IconButton(Icons.BOOK, "Übungsbibliothek") { vm.open(Screen.Library(LibraryMode.STOEBERN)) }
        IconButton(Icons.SETTINGS, "Einstellungen") { vm.open(Screen.Options) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = "Pläne öffnen") { vm.open(Screen.Plans) },
            Arrangement.spacedBy(6.dp),
            Alignment.CenterVertically,
        ) {
            T(plan?.name ?: "Plan wählen", Modifier.weight(1f, fill = false), 15.sp, C.Leise, maxLines = 1)
            LineIcon(Icons.DOWN, 16.dp, C.Leise)
        }
        place()
    }
}

/** Unauffällig, solange alles wie im Plan ist. Hell nur, wenn heute ein anderer Ort gilt. */
@Composable
private fun PlaceButton(name: String, away: Boolean, onClick: () -> Unit) = Row(
    Modifier.padding(start = 12.dp).widthIn(max = 170.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
        .background(if (away) C.Text else Color.Transparent)
        .clickable(role = Role.Button, onClickLabel = "Ort für heute ändern", onClick = onClick)
        .padding(horizontal = if (away) 14.dp else 0.dp),
    Arrangement.spacedBy(6.dp),
    Alignment.CenterVertically,
) {
    val color = if (away) C.Nacht else C.Leise
    LineIcon(Icons.PIN, 18.dp, color)
    T(name, Modifier.weight(1f, fill = false), 15.sp, color, if (away) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
}

@Composable
private fun ColumnScope.NoPlan(vm: AppViewModel, plan: Plan?) {
    Column(Modifier.weight(1f), Arrangement.Center) {
        Tip(if (plan == null) "Ohne Plan kein Fleisch auf den Knochen. Leg einen an." else "Dieser Plan hat noch keinen Trainingstag.")
    }
    Footer(vm) {
        BigButton(if (plan == null) "Plan erstellen" else "Plan bearbeiten") {
            vm.draft = plan ?: Plan(name = "Mein Plan")
            vm.open(Screen.PlanEdit)
        }
    }
}

/** Ausdauer steht immer neben dem Hauptknopf. */
@Composable
private fun Footer(vm: AppViewModel, main: @Composable () -> Unit) = Row(
    Modifier.padding(top = 12.dp, bottom = 16.dp),
    Arrangement.spacedBy(12.dp),
) {
    SmallButton("HIIT, Lauf", Modifier.width(102.dp), height = 60.dp, padding = 8.dp) { vm.open(Screen.Cardio) }
    Box(Modifier.weight(1f)) { main() }
}

/** Grobe Dauer: 40 Sekunden je Satz plus Pausen plus Wechsel zwischen den Übungen. */
private fun minutes(items: List<ActiveItem>): Int {
    val seconds = items.filter { !it.impossible }.sumOf { i -> i.sets.size * (40 + i.restSec) + 90 }
    return ((seconds / 60 + 4) / 5 * 5).coerceAtLeast(5)
}

@Composable
private fun ColumnScope.NextWorkout(vm: AppViewModel, plan: Plan, day: PlanDay, askNotifications: () -> Unit) {
    val data = vm.data
    val today = LocalDate.now()
    val week = Rules.weekIndex(plan, today)
    val deloadWeek = week == plan.loadWeeks
    var deload by remember(plan.id, day.id, deloadWeek) { mutableStateOf(deloadWeek) }
    val away = vm.todayAway(plan, day)
    val items = remember(data, day, deload, away) { vm.buildItems(day, deload, away) }
    val hint = remember(data, plan) { Rules.deloadHint(data, plan, System.currentTimeMillis()) }
    val running = vm.running.session

    Header(vm, day.name, plan, { vm.sheet = { DaySheet(vm, plan) } }) {
        // Die laufende Einheit behält ihren Ort.
        if (running == null) {
            PlaceButton(away?.place?.name ?: data.planPlace(plan, day).name, away != null) { vm.sheet = { TodayPlaceSheet(vm, plan, day) } }
        }
    }
    ScrollArea {
        Moons(plan.loadWeeks, week) { w -> vm.sheet = { WeekSheet(vm, plan, w) } }
        Segmented(listOf("Normal", "Deload"), if (deload) 1 else 0, activeColor = if (deload) C.Blau else C.Bedien) { deload = it == 1 }
        if (running == null) TrainingTip(vm, plan, week, deload, hint?.reasons, away, items)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.Karte).padding(vertical = 8.dp)) {
            items.forEach { item -> ExerciseRow(vm, item, deload, if (away == null) null else { { vm.sheet = { SwapSheet(vm, plan, day, item, items) } } }) }
            if (items.isEmpty()) T("In diesem Tag sind noch keine Übungen.", Modifier.padding(20.dp, 12.dp), color = C.Leise)
        }
        if (items.isNotEmpty()) T("Dauert ungefähr ${minutes(items)} Minuten.", Modifier.fillMaxWidth(), 14.sp, C.Leise, align = TextAlign.Center)
        if (running == null) SmallButton("Einheit auslassen", Modifier.fillMaxWidth()) { vm.skipDay(plan, day) }
    }
    Footer(vm) {
        when {
            running != null -> BigButton("Weiter trainieren") { vm.open(Screen.Workout) }
            items.isEmpty() -> BigButton("Übungen hinzufügen") {
                vm.draft = plan
                vm.open(Screen.PlanEdit)
                vm.open(Screen.DayEdit(day.id))
            }
            else -> BigButton(
                if (deload) "Deload starten" else "Training starten",
                color = if (deload) C.Blau else C.Rot,
                textColor = if (deload) C.Nacht else Color.White,
            ) {
                askNotifications()
                vm.sheet = { RecoverySheet { rating -> vm.start(plan, day, deload, rating) } }
            }
        }
    }
}

@Composable
private fun ExerciseRow(vm: AppViewModel, item: ActiveItem, deload: Boolean, onSwap: (() -> Unit)?) {
    val exercise = vm.data.exercise(item.exerciseId)
    val first = item.sets.first()
    val known = first.source != AppViewModel.FIRST_TIME
    val kg = weightText(exercise, first.tipKg ?: first.kg, first.tipBand ?: first.band)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable { vm.open(Screen.ExerciseInfo(exercise.id)) }.padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        ExercisePicture(exercise, 64.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            T(exercise.name, size = 17.sp, weight = FontWeight.Medium, maxLines = 2)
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

@Composable
private fun TrainingTip(vm: AppViewModel, plan: Plan, week: Int, deload: Boolean, early: List<String>?, away: Today?, items: List<ActiveItem>) {
    val settings = vm.data.settings
    when {
        early != null && !deload -> Tip {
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
        away != null -> Tip {
            T(placeTitle(away.place), size = 16.sp, color = C.Nacht, weight = FontWeight.SemiBold)
            T(Coach.placeText(settings.coach, away.place, items, LocalDate.now()), Modifier.padding(top = 2.dp), 15.sp, C.Nacht)
        }
        deload -> Tip("Deload: ${settings.deloadSetsPct} % weniger Sätze, ${settings.deloadKgPct} % leichter.")
        week == plan.loadWeeks - 1 && plan.cycleStart != null -> Tip("Nächste Woche ist Deload dran. Diese Woche zählt.")
        vm.data.sessions.none { it.exercises.isNotEmpty() } -> Tip("Beim ersten Mal wählst du die Gewichte. Danach sag ich dir, was dran ist.")
        vm.data.bodyKg == null -> Tip("Trag unter Körper dein Gewicht ein, dann schätze ich auch die Kalorien.")
    }
}

@Composable
private fun DaySheet(vm: AppViewModel, plan: Plan) {
    Heading("Was trainierst du heute?")
    plan.days.forEachIndexed { i, day ->
        SmallButton(
            day.name,
            Modifier.fillMaxWidth(),
            color = if (i == plan.nextDay) C.Text else C.Bedien,
            textColor = if (i == plan.nextDay) C.Nacht else C.Text,
        ) {
            vm.updatePlan(plan.id) { it.copy(nextDay = i) }
            vm.sheet = null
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
