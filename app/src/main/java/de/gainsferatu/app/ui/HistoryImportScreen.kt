package de.gainsferatu.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.HistoryDraft
import de.gainsferatu.app.HistoryLine
import de.gainsferatu.app.domain.HistoryImport
import de.gainsferatu.app.domain.HistorySpan
import de.gainsferatu.app.domain.RawName
import java.time.LocalDate

/** Zeigt vor der Übernahme, welche Trainings kommen und welchen Übungen sie zugeordnet sind. */
@Composable
fun HistoryImportScreen(vm: AppViewModel, onPickFile: () -> Unit) {
    val draft = vm.historyDraft
    if (draft == null) Enter(vm, onPickFile) else Preview(vm, draft)
}

@Composable
private fun Enter(vm: AppViewModel, onPickFile: () -> Unit) = Page(
    "Übernehmen",
    onBack = { vm.back() },
    bottom = { BigButton(if (vm.importing) "Wird gelesen …" else "Datei wählen", enabled = !vm.importing, onClick = onPickFile) },
) {
    Tip(vm.importError ?: "Hol deine bisherigen Trainings aus Alpha Progression oder Hevy. Was schon hier steht, bleibt.")
    Heading("So geht es")
    T("Alpha Progression: Öffne die Einstellungen, tippe auf Trainingsdaten exportieren und wähl Workouts.", size = 15.sp, color = C.Leise)
    T("Hevy: Öffne im Profil die Einstellungen, tippe auf Export & Import Data, dann auf Export Data und Export Workouts.", size = 15.sp, color = C.Leise)
    T("Speicher die Datei und wähl sie hier aus, oder teil sie gleich mit Gainsferatu. Du siehst erst eine Vorschau.", size = 15.sp, color = C.Leise)
}

@Composable
private fun Preview(vm: AppViewModel, draft: HistoryDraft) {
    val today = LocalDate.now()
    val sessions = remember(vm.data.sessions, draft.raw, draft.span) { HistoryImport.fresh(vm.data, draft.raw, draft.span, today) }
    val known = remember(sessions) { HistoryImport.inSpan(draft.raw, draft.span, today).size - sessions.size }
    val raw = remember(sessions) { sessions.flatMap { it.exercises }.groupBy({ it.name }, { it.sets }).mapValues { it.value.flatten() } }
    val lines = draft.lines.filter { it.name in raw }.sortedByDescending { raw.getValue(it.name).size }
    val taken = lines.filter { it.include }.associate { it.name to it.match.exercise }
    val ready = sessions.count { s -> s.exercises.any { e -> taken[e.name]?.let { HistoryImport.usable(it, e.sets).isNotEmpty() } == true } }
    val left = taken.flatMap { (name, exercise) -> raw.getValue(name) - HistoryImport.usable(exercise, raw.getValue(name)).toSet() }
    val assisted = left.count { it.kg < 0 }
    val seconds = left.count { it.seconds && it.kg >= 0 }
    val empty = left.size - assisted - seconds
    val unsure = lines.count { it.include && !it.match.certain }
    Page(
        "Übernehmen",
        onBack = { vm.back() },
        bottom = { BigButton(if (ready == 0) "Nichts zu übernehmen" else "${count(ready, "Einheit", "Einheiten")} übernehmen", enabled = ready > 0) { vm.saveHistory() } },
    ) {
        Segmented(HistorySpan.entries.map { it.label }, draft.span.ordinal) { vm.historyDraft = draft.copy(span = HistorySpan.entries[it]) }
        Tip(
            when {
                sessions.isEmpty() && known > 0 -> "Die Trainings aus diesem Zeitraum hast du schon."
                sessions.isEmpty() -> "In diesem Zeitraum steht kein Training. Wähl einen längeren."
                unsure == 0 -> "Alle ${lines.size} Übungen erkannt. Schau kurz drüber."
                unsure == 1 -> "Bei einer Übung bin ich unsicher. Tipp sie an und wähl die richtige."
                else -> "Bei $unsure Übungen bin ich unsicher. Tipp sie an und wähl die richtigen."
            },
        )
        val days = remember(draft) { if (draft.raw.sessions.any { it.prefix == HistoryImport.HEVY }) vm.historyPlan().size else 0 }
        if (days > 0) {
            Card(vertical = 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Heading("Auch als Plan")
                    T("Ein Tag je Trainingsname, nach dem jeweils letzten Training aus diesem Zeitraum: ${count(days, "Tag", "Tage")}.", size = 15.sp, color = C.Leise)
                    SmallButton("Plan daraus machen", Modifier.fillMaxWidth(), Icons.IMPORT) { vm.planFromHistory() }
                }
            }
        }
        draft.raw.notes.forEach { T(it, size = 15.sp, color = C.Bernstein) }
        if (sessions.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                T("${longDate(sessions.first().start.toLocalDate())} bis ${longDate(sessions.last().start.toLocalDate())}", weight = FontWeight.Medium)
                if (known > 0) T("${count(known, "Einheit ist", "Einheiten sind")} schon in der App.", size = 15.sp, color = C.Leise)
                if (empty > 0) T("${count(empty, "Satz ohne eingetragenes Gewicht fällt", "Sätze ohne eingetragenes Gewicht fallen")} weg.", size = 15.sp, color = C.Leise)
                if (seconds > 0) T("${count(seconds, "Satz nach Zeit fällt", "Sätze nach Zeit fallen")} weg, die Übung zählt hier in Wiederholungen.", size = 15.sp, color = C.Leise)
                if (assisted > 0) T("${count(assisted, "Satz mit Unterstützung fällt", "Sätze mit Unterstützung fallen")} weg, das kennt die App nicht.", size = 15.sp, color = C.Leise)
                if (sessions.any { s -> s.exercises.any { e -> e.sets.any { it.rir == null && !it.warmup } } }) {
                    T("Sätze ohne Angabe zur Anstrengung bekommen RPE ${HistoryImport.DEFAULT_RPE}.", size = 15.sp, color = C.Leise)
                }
            }
            Card(vertical = 16.dp) {
                lines.forEach { line -> Line(line, HistoryImport.usable(line.match.exercise, raw.getValue(line.name)).size) { vm.sheet = { LineSheet(vm, line.name) } } }
            }
        }
    }
}

@Composable
private fun Line(line: HistoryLine, sets: Int, onClick: () -> Unit) {
    val exercise = line.match.exercise
    val color = if (line.include) C.Text else C.Bedien
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(vertical = 6.dp).clickable(onClickLabel = "Zuordnung ändern", onClick = onClick),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        ExercisePicture(exercise, 60.dp)
        Column(Modifier.weight(1f)) {
            T(exercise.name, color = color, weight = FontWeight.Medium, maxLines = 2)
            val status = when {
                !line.include -> "wird nicht übernommen"
                !line.match.certain && line.match.isNew -> "Unbekannt, wird neu angelegt"
                !line.match.certain -> "Unsicher, dort: ${line.name.name}"
                line.match.isNew -> "Neu angelegt, dort: ${line.name.name}"
                line.name.name.equals(exercise.name, true) -> null
                else -> "Dort: ${line.name.name}"
            }
            if (status != null) T(status, size = 14.sp, color = if (line.include && !line.match.certain) C.Bernstein else C.Leise, maxLines = 2)
        }
        T(count(sets, "Satz", "Sätze"), size = 15.sp, color = if (line.include) C.Leise else C.Bedien)
    }
}

@Composable
private fun LineSheet(vm: AppViewModel, name: RawName) {
    val line = vm.historyDraft?.lines?.firstOrNull { it.name == name } ?: return
    Heading(name.name)
    T("Zugeordnet: ${line.match.exercise.name}, ${line.match.exercise.equipment.label}", color = C.Leise)
    if (!line.match.certain) {
        SmallButton("Passt so", Modifier.fillMaxWidth(), Icons.CHECK, C.Text, C.Nacht) {
            vm.editHistory(name) { it.copy(match = it.match.copy(certain = true)) }
            vm.sheet = null
        }
    }
    SmallButton("Andere Übung wählen", Modifier.fillMaxWidth()) { vm.chooseHistory(name) }
    SmallButton(if (line.include) "Nicht übernehmen" else "Doch übernehmen", Modifier.fillMaxWidth()) {
        vm.editHistory(name) { it.copy(include = !it.include) }
        vm.sheet = null
    }
}
