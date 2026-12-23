package de.gainsferatu.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.repRange
import de.gainsferatu.app.data.ActiveItem
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.PlanDay
import de.gainsferatu.app.domain.Rules
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun TrainingScreen(vm: AppViewModel, askNotifications: () -> Unit) {
    val data = vm.data
    val plan = data.standardPlan
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(C.Karte)
                    .clickable(onClickLabel = "Pläne öffnen") { vm.open(Screen.Plans) }.padding(horizontal = 14.dp),
                Arrangement.spacedBy(8.dp),
                Alignment.CenterVertically,
            ) {
                T(plan?.name ?: "Plan wählen", Modifier.weight(1f, fill = false), weight = FontWeight.Medium, maxLines = 1)
                LineIcon(Icons.DOWN, 18.dp)
            }
            IconButton(Icons.BOOK, "Übungsbibliothek") { vm.open(Screen.Library(LibraryMode.STOEBERN)) }
            IconButton(Icons.SETTINGS, "Einstellungen") { vm.open(Screen.Options) }
        }
        val day = plan?.days?.getOrNull(plan.nextDay) ?: plan?.days?.firstOrNull()
        if (plan == null || day == null) {
            NoPlan(vm, plan, Modifier.weight(1f))
        } else {
            NextWorkout(vm, plan, day, Modifier.weight(1f), askNotifications)
        }
    }
}

@Composable
private fun NoPlan(vm: AppViewModel, plan: Plan?, modifier: Modifier) = Column(modifier, Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1f), Arrangement.Center) {
        Tip(if (plan == null) "Ohne Plan kein Fleisch auf den Knochen. Leg einen an." else "Dieser Plan hat noch keinen Trainingstag.")
    }
    BigButton(if (plan == null) "Plan erstellen" else "Plan bearbeiten") {
        vm.draft = plan ?: Plan(name = "Mein Plan")
        vm.open(Screen.PlanEdit)
    }
    SmallButton("HIIT oder Lauf", Modifier.fillMaxWidth().padding(bottom = 12.dp)) { vm.open(Screen.Cardio) }
}

/** Grobe Dauer: 40 Sekunden je Satz plus Pausen plus Wechsel zwischen den Übungen. */
private fun minutes(items: List<ActiveItem>): Int {
    val seconds = items.sumOf { i -> i.sets.size * (40 + i.restSec) + 90 }
    return ((seconds / 60 + 4) / 5 * 5).coerceAtLeast(5)
}

@Composable
private fun NextWorkout(vm: AppViewModel, plan: Plan, day: PlanDay, modifier: Modifier, askNotifications: () -> Unit) {
    val data = vm.data
    val today = LocalDate.now()
    val week = Rules.weekIndex(plan, today)
    val deloadWeek = week == plan.loadWeeks
    var deload by remember(plan.id, day.id, deloadWeek) { mutableStateOf(deloadWeek) }
    val items = remember(data, day, deload) { vm.buildItems(day, deload) }
    val hint = remember(data, plan) { Rules.deloadHint(data, plan, System.currentTimeMillis()) }
    val running = vm.running.session

    Column(modifier, Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = "Anderen Trainingstag wählen") { vm.sheet = { DaySheet(vm, plan) } },
                verticalAlignment = Alignment.Bottom,
            ) {
                Title(day.name, Modifier.weight(1f))
                if (items.isNotEmpty()) Num("ca. ${minutes(items)} min", Modifier.padding(bottom = 6.dp), 20.sp, C.Leise)
            }
            Moons(plan.loadWeeks, week) { w -> vm.sheet = { WeekSheet(vm, plan, w) } }
            Segmented(listOf("Normal", "Deload"), if (deload) 1 else 0, activeColor = if (deload) C.Blau else C.Text) { deload = it == 1 }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEach { item ->
                    val exercise = data.exercise(item.exerciseId)
                    val first = item.sets.first()
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { vm.open(Screen.ExerciseInfo(exercise.id)) },
                        Arrangement.spacedBy(12.dp),
                        Alignment.CenterVertically,
                    ) {
                        ExerciseThumb(exercise)
                        T(exercise.name, Modifier.weight(1f), weight = FontWeight.Medium, maxLines = 2)
                        Column(horizontalAlignment = Alignment.End) {
                            Num("${item.sets.size} × ${repRange(item.repMin, item.repMax)}" + if (exercise.timed) " s" else "")
                            val known = first.source != AppViewModel.FIRST_TIME
                            val kg = first.tipKg ?: first.kg
                            Num(
                                if (known) weightText(exercise, kg) else "neu",
                                color = if (deload) C.Blau else C.Leise,
                            )
                        }
                    }
                }
                if (items.isEmpty()) T("In diesem Tag sind noch keine Übungen.", color = C.Leise)
            }
        }
        if (running == null) TrainingTip(vm, plan, week, deload, hint?.reasons)
        when {
            running != null -> BigButton("${running.title} fortsetzen") { vm.open(Screen.Workout) }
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
        Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
            if (running == null) SmallButton("Einheit auslassen", Modifier.weight(1f)) { vm.skipDay(plan, day) }
            SmallButton("HIIT oder Lauf", Modifier.weight(1f)) { vm.open(Screen.Cardio) }
        }
    }
}

@Composable
private fun TrainingTip(vm: AppViewModel, plan: Plan, week: Int, deload: Boolean, early: List<String>?) {
    val settings = vm.data.settings
    when {
        early != null && !deload -> Tip {
            T("Zeit für einen Deload.", size = 15.sp, color = C.Nacht, weight = FontWeight.SemiBold)
            early.forEach { T(it, size = 15.sp, color = C.Nacht) }
            Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                SmallButton("Deload-Woche", Modifier.weight(1f), color = C.Nacht, size = 14.sp, height = 44.dp, padding = 6.dp) { vm.acceptDeload(plan) }
                SmallButton("Später", color = Color(0xFFE4E0D8), textColor = C.Nacht, size = 14.sp, height = 44.dp) { vm.postponeDeload(plan) }
            }
        }
        week == plan.loadWeeks && plan.cycleStart != null -> Tip {
            T(
                "Deload-Woche: ${settings.deloadSetsPct} % weniger Sätze, ${settings.deloadKgPct} % leichter.",
                size = 15.sp, color = C.Nacht,
            )
            SmallButton("Um eine Woche verschieben", Modifier.padding(top = 8.dp), color = C.Nacht, size = 14.sp, height = 44.dp) {
                vm.postponeDeload(plan)
            }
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
            color = if (i == plan.nextDay) C.Text else C.Knopf,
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
            Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                .then(if (onClick != null) Modifier.clickable(onClickLabel = "Woche setzen") { onClick(week) } else Modifier)
                .padding(vertical = 4.dp),
            Arrangement.spacedBy(4.dp),
            Alignment.CenterHorizontally,
        ) {
            Moon(if (deload) 0.12f else (week + 1f) / loadWeeks, color)
            if (current != null) {
                T(
                    when {
                        deload -> "Deload"
                        on && loadWeeks <= 5 -> "Woche ${week + 1}"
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
private fun Moon(phase: Float, color: Color) = Canvas(Modifier.size(30.dp)) {
    val r = size.width * 13 / 30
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
