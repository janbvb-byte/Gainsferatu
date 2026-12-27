package de.gainsferatu.app.ui

import android.content.ClipboardManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.ImportDraft
import de.gainsferatu.app.ImportLine
import de.gainsferatu.app.data.repRange

/** Plan aus Alpha Progression, CSV oder Text einlesen, prüfen und speichern. */
@Composable
fun PlanImportScreen(vm: AppViewModel, start: String, onPickFile: () -> Unit) {
    val draft = vm.importDraft
    if (draft == null) Enter(vm, start, onPickFile) else Preview(vm, draft)
}

@Composable
private fun Enter(vm: AppViewModel, start: String, onPickFile: () -> Unit) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf(start) }
    Page(
        "Plan importieren",
        onBack = { vm.back() },
        bottom = {
            BigButton(if (vm.importing) "Wird gelesen …" else "Plan lesen", enabled = text.isNotBlank() && !vm.importing) { vm.readPlan(text) }
        },
    ) {
        Tip(vm.importError ?: "Füg den Link aus Alpha Progression ein oder schreib deinen Plan einfach hin.")
        Field("Link oder Plan als Text", text, placeholder = "https://alphaprogression.com/…", lines = 7) { text = it }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SmallButton("Einfügen", Modifier.weight(1f)) {
                val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.let { text = it.toString() }
            }
            SmallButton("Datei wählen", Modifier.weight(1f), Icons.IMPORT, onClick = onPickFile)
        }
        Heading("So geht es")
        T("Alpha Progression: Öffne dort den Plan, tippe auf Teilen und wähl Gainsferatu. Oder kopier den Link hierher.", size = 15.sp, color = C.Leise)
        T("Text: Schreib den Tag in eine Zeile und darunter die Übungen, zum Beispiel:\nPush\nBankdrücken 4 x 6-8, Pause 2:30\nDips 3 x 10", size = 15.sp, color = C.Leise)
        T("CSV: Die erste Zeile heißt Tag;Übung;Sätze;Wiederholungen;Pause.", size = 15.sp, color = C.Leise)
    }
}

@Composable
private fun Preview(vm: AppViewModel, draft: ImportDraft) {
    val lines = draft.days.flatMap { it.lines }.filter { it.include }
    val unsure = lines.count { !it.match.certain }
    Page(
        "Plan prüfen",
        onBack = { if (vm.planFromHistory) vm.back() else vm.importDraft = null },
        bottom = { BigButton("Plan speichern", enabled = lines.isNotEmpty()) { vm.saveImport() } },
    ) {
        Field("Name", draft.name) { vm.importDraft = draft.copy(name = it) }
        Tip(
            when (unsure) {
                0 -> "Alle ${lines.size} Übungen erkannt. Schau kurz drüber."
                1 -> "Bei einer Übung bin ich unsicher. Tipp sie an und wähl die richtige."
                else -> "Bei $unsure Übungen bin ich unsicher. Tipp sie an und wähl die richtigen."
            },
        )
        draft.notes.forEach { T(it, size = 15.sp, color = C.Bernstein) }
        Segmented(listOf("Als Standard", "Nur speichern"), if (draft.standard) 0 else 1) { vm.importDraft = draft.copy(standard = it == 0) }
        draft.days.forEachIndexed { i, day ->
            Card(vertical = 16.dp) {
                Heading(day.name, Modifier.padding(bottom = 4.dp))
                day.lines.forEachIndexed { j, line -> Line(vm, line) { vm.sheet = { LineSheet(vm, i, j) } } }
            }
        }
    }
}

@Composable
private fun Line(vm: AppViewModel, line: ImportLine, onClick: () -> Unit) {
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
                !line.match.certain -> "Unsicher, im Plan: ${line.raw.name}"
                line.match.isNew -> "Neu angelegt, im Plan: ${line.raw.name}"
                line.raw.name.equals(exercise.name, true) -> null
                else -> "Im Plan: ${line.raw.name}"
            }
            if (status != null) T(status, size = 14.sp, color = if (line.include && !line.match.certain) C.Bernstein else C.Leise, maxLines = 2)
        }
        if (line.raw.superset) T("Supersatz", size = 13.sp, color = C.Lachs)
        Num("${line.raw.sets} × ${repRange(line.raw.repMin, line.raw.repMax)}" + if (exercise.timed) " s" else "", color = color)
    }
}

@Composable
private fun LineSheet(vm: AppViewModel, day: Int, index: Int) {
    val line = vm.importDraft?.days?.getOrNull(day)?.lines?.getOrNull(index) ?: return
    Heading(line.raw.name)
    T("Zugeordnet: ${line.match.exercise.name}, ${line.match.exercise.equipment.label}", color = C.Leise)
    if (!line.match.certain) {
        SmallButton("Passt so", Modifier.fillMaxWidth(), Icons.CHECK, C.Text, C.Nacht) {
            vm.editImport(day, index) { it.copy(match = it.match.copy(certain = true)) }
            vm.sheet = null
        }
    }
    SmallButton("Andere Übung wählen", Modifier.fillMaxWidth()) { vm.chooseImport(day, index) }
    SmallButton(if (line.include) "Nicht übernehmen" else "Doch übernehmen", Modifier.fillMaxWidth()) {
        vm.editImport(day, index) { it.copy(include = !it.include) }
        vm.sheet = null
    }
}
