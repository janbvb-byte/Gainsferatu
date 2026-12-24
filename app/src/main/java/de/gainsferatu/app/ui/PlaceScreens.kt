package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.ActiveItem
import de.gainsferatu.app.data.Gear
import de.gainsferatu.app.data.Place
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.PlanDay
import de.gainsferatu.app.data.Today
import de.gainsferatu.app.data.newId
import de.gainsferatu.app.domain.Alternatives

/** Name für einen Ort, der nur heute gilt und nicht gespeichert wird. */
private const val UNNAMED = "Woanders"

/** "Heute zuhause." */
fun placeTitle(place: Place): String = when (place.name) {
    "Zuhause" -> "Heute zuhause."
    "Hotel" -> "Heute im Hotel."
    "Studio" -> "Heute im Studio."
    UNNAMED -> "Heute woanders."
    else -> "Heute: ${place.name}."
}

@Composable
private fun PlaceRow(name: String, text: String, on: Boolean, onEdit: (() -> Unit)? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 68.dp).clip(RoundedCornerShape(16.dp)).background(if (on) C.Bedien else C.Karte)
        .clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on }.padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
        T(name, size = 17.sp, weight = FontWeight.SemiBold)
        T(text, size = 14.sp, color = C.Leise)
    }
    if (on) LineIcon(Icons.CHECK, 20.dp, modifier = Modifier.padding(end = if (onEdit == null) 8.dp else 0.dp))
    if (onEdit != null) IconButton(Icons.EDIT, "$name bearbeiten", onClick = onEdit)
}

/** "Wo trainierst du heute?" Öffnet sich nur auf Druck, nie von selbst. */
@Composable
fun TodayPlaceSheet(vm: AppViewModel, plan: Plan, day: PlanDay) {
    val home = vm.data.planPlace(plan, day)
    val away = vm.todayAway(plan, day)?.place
    fun choose(place: Place) {
        vm.trainAt(plan, day, place)
        vm.sheet = null
    }
    Heading("Wo trainierst du heute?")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PlaceRow(home.name, "Wie im Plan", away == null) { choose(home) }
        val others = vm.data.places.filter { it.id != home.id }
        (others + listOfNotNull(away?.takeIf { a -> others.none { it.id == a.id } })).forEach { place ->
            PlaceRow(place.name, place.gearText, place.id == away?.id) { choose(place) }
        }
    }
    SmallButton("Anderer Ort", Modifier.fillMaxWidth(), Icons.PLUS, color = Color.Transparent) {
        vm.open(Screen.PlaceEdit(PlaceUse.HEUTE, dayId = day.id))
    }
}

/** Trainingsort eines Plans oder eines einzelnen Tages wählen. */
@Composable
fun PlanPlaceSheet(vm: AppViewModel, day: PlanDay?) {
    val plan = vm.draft ?: return
    fun choose(id: String?) {
        vm.draft = plan.withPlace(day?.id, id)
        vm.sheet = null
    }
    Heading(if (day == null) "Wo findet der Plan statt?" else "Wo findet ${day.name} statt?")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (day != null) PlaceRow("Wie der Plan", vm.data.planPlace(plan).name, day.placeId == null) { choose(null) }
        val current = if (day == null) vm.data.planPlace(plan).id else day.placeId
        vm.data.places.forEach { place ->
            PlaceRow(place.name, place.gearText, place.id == current, onEdit = {
                vm.open(Screen.PlaceEdit(PlaceUse.BEARBEITEN, placeId = place.id))
            }) { choose(place.id) }
        }
    }
    SmallButton("Anderer Ort", Modifier.fillMaxWidth(), Icons.PLUS, color = Color.Transparent) {
        vm.open(Screen.PlaceEdit(PlaceUse.PLAN, dayId = day?.id))
    }
}

private fun Plan.withPlace(dayId: String?, placeId: String?): Plan =
    if (dayId == null) copy(placeId = placeId ?: Place.STUDIO) else copy(days = days.map { if (it.id == dayId) it.copy(placeId = placeId) else it })

@Composable
fun PlaceEditScreen(vm: AppViewModel, screen: Screen.PlaceEdit) {
    val old = remember { vm.data.places.firstOrNull { it.id == screen.placeId } }
    var gear by remember { mutableStateOf(old?.gear.orEmpty()) }
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    val today = screen.use == PlaceUse.HEUTE
    var keep by remember { mutableStateOf(!today) }
    Page(
        if (old == null) "Neuer Ort" else "Ort bearbeiten",
        onBack = { vm.back() },
        action = if (old == null || old.id == Place.STUDIO) {
            null
        } else {
            {
                IconButton(Icons.TRASH, "Ort löschen") {
                    vm.draft = vm.draft?.let { d ->
                        d.copy(
                            placeId = if (d.placeId == old.id) Place.STUDIO else d.placeId,
                            days = d.days.map { if (it.placeId == old.id) it.copy(placeId = null) else it },
                        )
                    }
                    vm.deletePlace(old.id)
                    vm.back()
                }
            }
        },
        bottom = {
            BigButton(if (today) "Für heute übernehmen" else "Ort speichern", enabled = !keep || name.isNotBlank()) {
                val place = Place(old?.id ?: newId(), if (keep) name.trim() else UNNAMED, gear)
                if (keep) vm.savePlace(place)
                when (screen.use) {
                    PlaceUse.HEUTE -> {
                        val plan = vm.data.plans.firstOrNull { p -> p.days.any { it.id == screen.dayId } }
                        val day = plan?.days?.firstOrNull { it.id == screen.dayId }
                        if (plan != null && day != null) vm.trainAt(plan, day, place)
                    }
                    PlaceUse.PLAN -> vm.draft = vm.draft?.withPlace(screen.dayId, place.id)
                    PlaceUse.BEARBEITEN -> Unit
                }
                vm.back()
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Heading("Was ist da?")
            // Bei großer Schrift passt "Klimmzugstange" nicht in die halbe Breite.
            Gear.entries.chunked(if (LocalDensity.current.fontScale > 1.1f) 1 else 2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { g -> GearToggle(g.label, g in gear, Modifier.weight(1f)) { gear = if (it) gear + g else gear - g } }
                }
            }
            T("Körpergewicht geht immer.", size = 15.sp, color = C.Leise)
        }
        Card(gap = 14.dp) {
            if (today) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(keep, role = Role.Switch) { keep = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    T("Ort merken", Modifier.weight(1f))
                    Box(
                        Modifier.size(52.dp, 32.dp).clip(CircleShape).background(if (keep) C.Text else C.Bedien).padding(4.dp),
                        Alignment.CenterStart,
                    ) { Box(Modifier.offset(x = if (keep) 20.dp else 0.dp).size(24.dp).background(if (keep) C.Nacht else C.Leise, CircleShape)) }
                }
            }
            if (keep) Field("Name", name, placeholder = "Zum Beispiel: Bei Oma") { name = it }
        }
    }
}

@Composable
private fun GearToggle(text: String, on: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit) = Row(
    modifier.heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp)).background(if (on) C.Text else C.Knopf)
        .toggleable(on, role = Role.Checkbox, onValueChange = onChange).padding(horizontal = 14.dp),
    Arrangement.spacedBy(6.dp),
    Alignment.CenterVertically,
) {
    val color = if (on) C.Nacht else C.Text
    T(text, Modifier.weight(1f), color = color, weight = FontWeight.Medium, maxLines = 2)
    if (on) LineIcon(Icons.CHECK, 18.dp, color)
}

/** Anderen Ersatz für heute wählen. */
@Composable
fun SwapSheet(vm: AppViewModel, plan: Plan, day: PlanDay, item: ActiveItem, items: List<ActiveItem>) {
    val away = vm.todayAway(plan, day) ?: return
    val planned = day.items.firstOrNull { it.id == item.planItemId } ?: return
    val exercise = vm.data.exercise(planned.exerciseId)
    val taken = items.filter { !it.impossible }.map { it.exerciseId }.toSet() - item.exerciseId
    val options = Alternatives.find(vm.data, exercise, away.place.gear, taken).take(6)
    fun choose(id: String) {
        vm.swapToday(planned.id, id)
        vm.sheet = null
    }
    Heading("Statt ${exercise.name}")
    if (options.isEmpty()) T("Hier geht gerade nichts Vergleichbares.", color = C.Leise)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { e ->
            val on = !item.impossible && e.id == item.exerciseId
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp)).background(if (on) C.Bedien else C.Knopf)
                    .clickable(role = Role.RadioButton) { choose(e.id) }.semantics { selected = on }.padding(8.dp),
                Arrangement.spacedBy(14.dp),
                Alignment.CenterVertically,
            ) {
                ExercisePicture(e, 52.dp)
                Column(Modifier.weight(1f)) {
                    T(e.name, weight = FontWeight.Medium)
                    T(e.equipment.label, size = 14.sp, color = C.Leise)
                }
                if (on) LineIcon(Icons.CHECK, 20.dp)
            }
        }
    }
    if (!item.impossible) SmallButton("Heute auslassen", Modifier.fillMaxWidth(), Icons.SKIP_ALL) { choose(Today.SKIP) }
}
