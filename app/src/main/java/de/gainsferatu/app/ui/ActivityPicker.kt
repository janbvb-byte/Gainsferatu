package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.Activity
import de.gainsferatu.app.data.ActivityGroup
import de.gainsferatu.app.data.Intensity
import de.gainsferatu.app.data.Template
import java.text.Collator
import java.util.Locale

internal fun activityIcon(a: Activity): String = when (a.id) {
    Activities.STRENGTH -> Icons.DUMBBELL
    "zirkel" -> Icons.TIMER
    Activities.RUN, "trailrunning" -> Icons.RUNNER
    "wandern", "skitour", "schneeschuh" -> Icons.HIKE
    "spazieren", "nordic" -> Icons.WALK
    "rad", "mtb", "heimtrainer" -> Icons.BIKE
    "yoga", "pilates", "dehnen", "turnen" -> Icons.YOGA
    "tennis", "padel", "tischtennis", "badminton", "squash" -> Icons.RACKET
    "rudergeraet", "rudern", "kajak", "sup" -> Icons.ROW
    else -> when {
        a.template == Template.INTERVALLE -> Icons.BOLT
        a.template == Template.KLETTERN -> Icons.CLIMB
        a.group == ActivityGroup.BALL -> Icons.BALL
        a.group == ActivityGroup.WASSER -> Icons.SWIM
        a.group == ActivityGroup.WINTER -> Icons.SNOW
        a.group == ActivityGroup.KAMPF -> Icons.BOX
        a.id.startsWith("eigene-") -> Icons.STAR
        a.group == ActivityGroup.EIGENE -> Icons.PULSE
        else -> Icons.TIMER
    }
}

/** Auswahl aller Trainingsarten: zuletzt genutzte als Kacheln, darunter alle von A bis Z. */
@Composable
fun ActivityPicker(vm: AppViewModel, onPick: (String) -> Unit) = Box(
    Modifier.fillMaxSize().background(Color(0xB3000000))
        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Schließen") { vm.picker = null }
        .safeDrawingPadding().imePadding().padding(start = 12.dp, end = 12.dp, top = 40.dp, bottom = 88.dp),
    Alignment.BottomCenter,
) {
    var creating by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(C.Knopf)
            .clickable(remember { MutableInteractionSource() }, null) {}
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
        Arrangement.spacedBy(16.dp),
    ) {
        fun pick(id: String) {
            vm.picker = null
            onPick(id)
        }
        CompositionLocalProvider(LocalButtonColor provides C.Bedien) {
            if (creating) NewActivity(vm, ::pick) { creating = false } else AllActivities(vm, ::pick) { creating = true }
        }
    }
}

@Composable
private fun AllActivities(vm: AppViewModel, onPick: (String) -> Unit, onCreate: () -> Unit) {
    val data = vm.data
    var search by remember { mutableStateOf("") }
    var group by remember { mutableStateOf<ActivityGroup?>(null) }
    val current = data.settings.activity
    val all = remember(data.customActivities) {
        val german = Collator.getInstance(Locale.GERMAN)
        (Activities.all + data.customActivities.map(Activities::of)).sortedWith { a, b -> german.compare(a.name, b.name) }
    }
    val word = search.trim()
    val shown = all.filter { a ->
        if (word.isEmpty()) group == null || a.group == group else (a.aliases + a.name).any { it.contains(word, ignoreCase = true) }
    }
    CompositionLocalProvider(LocalButtonColor provides C.Karte) {
        Field("Trainingsart suchen", search, placeholder = "Suchen", icon = Icons.SEARCH) { search = it }
    }
    if (word.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T("Zuletzt", size = 14.sp, color = C.Leise)
            remember(data) { vm.recentActivities(6) }.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    row.forEach { a ->
                        val on = a.id == current
                        Column(
                            Modifier.weight(1f).heightIn(min = 84.dp).clip(RoundedCornerShape(16.dp)).background(if (on) C.Text else C.Bedien)
                                .clickable(role = Role.Button) { onPick(a.id) }.semantics { selected = on }.padding(horizontal = 6.dp, vertical = 12.dp),
                            Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                            Alignment.CenterHorizontally,
                        ) {
                            val color = if (on) C.Nacht else C.Text
                            LineIcon(activityIcon(a), color = color)
                            T(a.name, size = 14.sp, color = color, weight = FontWeight.SemiBold, align = TextAlign.Center, maxLines = 2)
                        }
                    }
                    repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
        ChipRow {
            Chip("Alle", group == null) { group = null }
            ActivityGroup.entries.filter { g -> all.any { it.group == g } }.forEach { g -> Chip(g.label, group == g) { group = g } }
        }
    }
    Column {
        shown.forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { onPick(a.id) },
                    Arrangement.spacedBy(14.dp),
                    Alignment.CenterVertically,
                ) {
                    LineIcon(activityIcon(a), color = C.Leise)
                    T(a.name, Modifier.weight(1f), weight = FontWeight.Medium)
                }
                if (a.group == ActivityGroup.EIGENE) {
                    IconButton(Icons.TRASH, "${a.name} löschen", color = Color.Transparent, tint = C.Leise) { vm.deleteActivity(a.id) }
                }
            }
        }
        if (shown.isEmpty()) T("Nichts gefunden. Leg die Art einfach selbst an.", Modifier.padding(bottom = 8.dp), 15.sp, C.Leise)
    }
    SmallButton("Eigene Art", Modifier.fillMaxWidth(), Icons.PLUS, onClick = onCreate)
}

@Composable
private fun NewActivity(vm: AppViewModel, onPick: (String) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var level by remember { mutableIntStateOf(1) }
    Heading("Eigene Trainingsart")
    Field("Name", name) { name = it }
    T("Wie anstrengend ist es meistens?", size = 15.sp, color = C.Leise)
    Segmented(Intensity.entries.map { it.label }, level) { level = it }
    T("Danach schätzt Gainsferatu die Kalorien.", size = 14.sp, color = C.Leise)
    BigButton(if (name.isBlank()) "Name fehlt noch" else "Anlegen", enabled = name.isNotBlank()) { onPick(vm.addActivity(name, Intensity.entries[level])) }
    SmallButton("Abbrechen", Modifier.fillMaxWidth(), onClick = onCancel)
}
