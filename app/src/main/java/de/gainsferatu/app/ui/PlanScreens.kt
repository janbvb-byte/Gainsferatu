package de.gainsferatu.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.repRange
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.PlanDay
import de.gainsferatu.app.data.PlanItem
import de.gainsferatu.app.data.newId
import de.gainsferatu.app.domain.Rules
import java.time.LocalDate

internal fun count(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

@Composable
fun PlansScreen(vm: AppViewModel) {
    val standard = vm.data.standardPlan
    Page(
        "Pläne",
        onBack = { vm.back() },
        gap = 16.dp,
        bottom = {
            SmallButton("Plan importieren", Modifier.fillMaxWidth(), Icons.IMPORT) { vm.openImport() }
            BigButton("Plan erstellen") {
                vm.draft = Plan(name = "Neuer Plan", days = listOf(PlanDay(name = "Tag 1")))
                vm.open(Screen.PlanEdit)
            }
        },
    ) {
        vm.data.plans.forEach { plan -> PlanRow(vm, plan, plan.id == standard?.id) }
        T("Der Plan mit dem Punkt ist dein Standard. Mit dem Pfeil änderst du ihn.", size = 15.sp, color = C.Leise)
        Tip("Du hast einen Plan in Alpha Progression? Teil ihn dort, wähl Gainsferatu, und ich lese ihn ein.")
    }
}

/** Antippen macht den Plan zum Standard, der Pfeil öffnet ihn zum Ändern. */
@Composable
private fun PlanRow(vm: AppViewModel, plan: Plan, on: Boolean) = Row(
    Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(RoundedCornerShape(20.dp)).background(if (on) C.Knopf else C.Karte)
        .clickable(role = Role.RadioButton, onClickLabel = "Als Standard wählen") { vm.makeStandard(plan.id) }
        .semantics { selected = on }.padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 16.dp),
    Arrangement.spacedBy(16.dp),
    Alignment.CenterVertically,
) {
    Box(Modifier.size(24.dp).border(2.dp, if (on) C.Text else C.Leise, CircleShape), Alignment.Center) {
        if (on) Box(Modifier.size(12.dp).background(C.Text, CircleShape))
    }
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
        T(plan.name, size = 18.sp, weight = FontWeight.SemiBold)
        val week = Rules.weekIndex(plan, LocalDate.now())
        T(
            if (on && plan.cycleStart != null) "Standard, Woche ${week + 1} von ${plan.loadWeeks + 1}"
            else (if (on) "Standard, " else "") + "${count(plan.days.size, "Tag", "Tage")}, ${plan.loadWeeks + 1} Wochen",
            size = 15.sp, color = C.Leise,
        )
    }
    IconButton(Icons.NEXT, "${plan.name} bearbeiten", color = Color.Transparent, tint = C.Leise) {
        vm.draft = plan
        vm.open(Screen.PlanEdit)
    }
}

/** Zurück aus dem Editor. Bei ungespeicherten Änderungen wird nachgefragt. */
fun leavePlanEditor(vm: AppViewModel) {
    val draft = vm.draft
    val saved = vm.data.plans.firstOrNull { it.id == draft?.id }
    if (draft == null || draft == saved) {
        vm.back()
        return
    }
    vm.sheet = {
        Heading("Änderungen speichern?")
        BigButton("Speichern") {
            vm.savePlan(draft)
            vm.sheet = null
            vm.back()
        }
        SmallButton("Verwerfen", Modifier.fillMaxWidth()) {
            vm.sheet = null
            vm.back()
        }
    }
}

@Composable
fun PlanEditScreen(vm: AppViewModel) {
    val plan = vm.draft ?: return
    val exists = vm.data.plans.any { it.id == plan.id }
    Page(
        "Plan bearbeiten",
        onBack = { leavePlanEditor(vm) },
        action = if (exists) {
            {
                IconButton(Icons.TRASH, "Plan löschen") {
                    vm.deletePlan(plan.id)
                    vm.back()
                }
            }
        } else {
            null
        },
        bottom = {
            BigButton("Plan speichern") {
                vm.savePlan(plan)
                vm.back()
            }
        },
    ) {
        Field("Name", plan.name) { vm.draft = plan.copy(name = it) }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Heading("Trainingsort")
            val place = vm.data.planPlace(plan)
            PlaceCard(place.name, place.gearText) { vm.sheet = { PlanPlaceSheet(vm, null) } }
        }
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Heading("Zyklus")
                Moons(plan.loadWeeks, null)
                CountRow(
                    "Belastungswochen", "${plan.loadWeeks}",
                    onMinus = { vm.draft = plan.copy(loadWeeks = (plan.loadWeeks - 1).coerceAtLeast(1)) },
                    onPlus = { vm.draft = plan.copy(loadWeeks = (plan.loadWeeks + 1).coerceAtMost(12)) },
                )
                val s = vm.data.settings
                T("Danach 1 Deload-Woche: ${s.deloadSetsPct} % weniger Sätze, ${s.deloadKgPct} % weniger Gewicht.", size = 15.sp, color = C.Blau)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Heading("Trainingstage")
            if (plan.days.isNotEmpty()) {
                Card(vertical = 8.dp) {
                    plan.days.forEach { day -> DayRow(day, vm.data.places.firstOrNull { it.id == day.placeId && it.id != plan.placeId }?.name) { vm.open(Screen.DayEdit(day.id)) } }
                }
            }
            SmallButton("Tag hinzufügen", Modifier.fillMaxWidth(), Icons.PLUS) {
                val day = PlanDay(name = "Tag ${plan.days.size + 1}")
                vm.draft = plan.copy(days = plan.days + day)
                vm.open(Screen.DayEdit(day.id))
            }
        }
    }
}

@Composable
private fun DayRow(day: PlanDay, place: String?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(onClick = onClick),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
        T(day.name, size = 17.sp, weight = FontWeight.SemiBold)
        T("${count(day.items.size, "Übung", "Übungen")}, ${count(day.items.sumOf { it.sets }, "Satz", "Sätze")}" + if (place != null) ", $place" else "", size = 14.sp, color = C.Leise)
    }
    LineIcon(Icons.NEXT, 20.dp, C.Leise)
}

/** Karte mit Stecknadel, öffnet die Wahl des Ortes. */
@Composable
private fun PlaceCard(name: String, text: String, onClick: () -> Unit) = Card(onClick = onClick, vertical = 16.dp) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        LineIcon(Icons.PIN, 22.dp, C.Leise)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            T(name, size = 17.sp, weight = FontWeight.SemiBold)
            T(text, size = 14.sp, color = C.Leise)
        }
        LineIcon(Icons.NEXT, 20.dp, C.Leise)
    }
}

private fun <T> List<T>.moved(from: Int, by: Int): List<T> {
    val to = from + by
    if (to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

@Composable
fun DayEditScreen(vm: AppViewModel, dayId: String) {
    val plan = vm.draft ?: return
    val index = plan.days.indexOfFirst { it.id == dayId }
    val day = plan.days.getOrNull(index) ?: return
    var expanded by remember { mutableStateOf<String?>(null) }
    fun change(new: PlanDay) {
        vm.draft = plan.copy(days = plan.days.map { if (it.id == dayId) new else it })
    }

    fun change(item: PlanItem) = change(day.copy(items = day.items.map { if (it.id == item.id) item else it }))

    Page(
        "Trainingstag",
        onBack = { vm.back() },
        gap = 16.dp,
        action = {
            IconButton(Icons.TRASH, "Trainingstag entfernen") {
                vm.back()
                vm.draft = plan.copy(days = plan.days.filter { it.id != dayId })
            }
        },
        bottom = { BigButton("Übung hinzufügen") { vm.open(Screen.Library(LibraryMode.TRAININGSTAG, dayId)) } },
    ) {
        Field("Name", day.name) { change(day.copy(name = it)) }
        PlaceCard(vm.data.planPlace(plan, day).name, if (day.placeId == null) "Trainingsort wie der Plan" else "Trainingsort nur für diesen Tag") {
            vm.sheet = { PlanPlaceSheet(vm, day) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (index > 0) {
                SmallButton("Früher", Modifier.weight(1f), Icons.UP, height = 48.dp, padding = 8.dp, size = 15.sp) { vm.draft = plan.copy(days = plan.days.moved(index, -1)) }
            }
            if (index < plan.days.lastIndex) {
                SmallButton("Später", Modifier.weight(1f), Icons.DOWN, height = 48.dp, padding = 8.dp, size = 15.sp) { vm.draft = plan.copy(days = plan.days.moved(index, 1)) }
            }
            SmallButton("Kopieren", Modifier.weight(1f), height = 48.dp, padding = 8.dp, size = 15.sp) {
                val copy = day.copy(id = newId(), name = "${day.name} Kopie", items = day.items.map { it.copy(id = newId()) })
                vm.draft = plan.copy(days = plan.days.take(index + 1) + copy + plan.days.drop(index + 1))
                vm.replace(Screen.DayEdit(copy.id))
            }
        }
        if (day.items.isEmpty()) Tip("Noch leer. Füg unten deine erste Übung hinzu.")
        day.items.forEachIndexed { i, item ->
            val exercise = vm.data.exercise(item.exerciseId)
            val open = expanded == item.id
            val rest = Rules.rest(item, exercise, vm.data.settings)
            Card(onClick = { expanded = if (open) null else item.id }) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    ExercisePicture(exercise, 60.dp)
                    Column(Modifier.weight(1f)) {
                        T(exercise.name, weight = FontWeight.Medium)
                        T(
                            "${item.sets} × ${repRange(item.repMin, item.repMax)} ${exercise.repUnit}, ${clock(rest.toLong())} Pause" +
                                if (item.superset && i < day.items.lastIndex) ", Supersatz" else "",
                            size = 14.sp, color = C.Leise,
                        )
                    }
                    LineIcon(if (open) Icons.UP else Icons.DOWN, 20.dp, C.Leise)
                }
                if (open) {
                    Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
                        val step = if (exercise.timed) 5 else 1
                        CountRow("Sätze", "${item.sets}", { change(item.copy(sets = (item.sets - 1).coerceAtLeast(1))) }, { change(item.copy(sets = (item.sets + 1).coerceAtMost(15))) })
                        CountRow(
                            "${exercise.repUnit} von", "${item.repMin}",
                            { change(item.copy(repMin = (item.repMin - step).coerceAtLeast(1))) },
                            { change(item.copy(repMin = item.repMin + step, repMax = maxOf(item.repMax, item.repMin + step))) },
                        )
                        CountRow(
                            "${exercise.repUnit} bis", "${item.repMax}",
                            { (item.repMax - step).coerceAtLeast(1).let { change(item.copy(repMax = it, repMin = minOf(item.repMin, it))) } },
                            { change(item.copy(repMax = item.repMax + step)) },
                        )
                        CountRow("Pause", clock(rest.toLong()), { change(item.copy(restSec = (rest - 15).coerceAtLeast(0), ownRest = true)) }, { change(item.copy(restSec = (rest + 15).coerceAtMost(900), ownRest = true)) })
                        if (item.ownRest) SmallButton("Pause aus den Einstellungen nehmen", Modifier.fillMaxWidth(), size = 15.sp) { change(item.copy(ownRest = false)) }
                        if (i < day.items.lastIndex) {
                            SmallButton(
                                if (item.superset) "Supersatz auflösen" else "Supersatz mit nächster Übung",
                                Modifier.fillMaxWidth(),
                            ) { change(item.copy(superset = !item.superset)) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            IconButton(Icons.UP, "Nach oben", color = C.Bedien) { change(day.copy(items = day.items.moved(i, -1))) }
                            IconButton(Icons.DOWN, "Nach unten", color = C.Bedien) { change(day.copy(items = day.items.moved(i, 1))) }
                            SmallButton("Entfernen", Modifier.weight(1f), Icons.TRASH, height = 48.dp) { change(day.copy(items = day.items - item)) }
                        }
                    }
                }
            }
        }
    }
}

/** Fügt eine Übung in den bearbeiteten Trainingstag ein. */
fun addToDay(vm: AppViewModel, dayId: String, exerciseId: String) {
    val plan = vm.draft ?: return
    val exercise = vm.data.exercise(exerciseId)
    val item = when {
        exercise.timed -> PlanItem(exerciseId = exerciseId, repMin = 30, repMax = 60, ownRest = false)
        exercise.main -> PlanItem(exerciseId = exerciseId, repMin = 6, repMax = 10, ownRest = false)
        else -> PlanItem(exerciseId = exerciseId, repMin = 8, repMax = 12, ownRest = false)
    }
    vm.draft = plan.copy(days = plan.days.map { if (it.id == dayId) it.copy(items = it.items + item) else it })
}
