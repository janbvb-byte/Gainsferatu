package de.gainsferatu.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.BuildConfig
import de.gainsferatu.app.RestAlarm
import de.gainsferatu.app.Sound
import de.gainsferatu.app.Sounds
import de.gainsferatu.app.data.Backup
import de.gainsferatu.app.data.RepMax
import de.gainsferatu.app.data.SessionKind

@Composable
fun OptionsScreen(vm: AppViewModel, onExport: () -> Unit, onSaveFile: () -> Unit, onConnect: () -> Unit, onManageHealth: () -> Unit, onImport: () -> Unit) {
    val s = vm.data.settings
    val context = LocalContext.current
    Page("Einstellungen", onBack = { vm.back() }) {
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Heading("Sichern und Handy wechseln")
                T(
                    "Eine Datei enthält alles: Pläne, Verlauf, eigene Übungen, Körperdaten und Einstellungen. Schick sie an dein neues Handy und importiere sie dort.",
                    size = 15.sp, color = C.Leise,
                )
                BigButton("Alles exportieren", onClick = onExport)
                SmallButton("Als Datei auf dem Handy speichern", Modifier.fillMaxWidth(), onClick = onSaveFile)
                SmallButton("Sicherung importieren", Modifier.fillMaxWidth(), Icons.IMPORT, onClick = onImport)
            }
        }
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Heading("Trainingsplan importieren")
                T("Aus Alpha Progression, einer CSV-Datei oder als Text. Deine anderen Pläne und dein Verlauf bleiben.", size = 15.sp, color = C.Leise)
                SmallButton("Plan importieren", Modifier.fillMaxWidth(), Icons.IMPORT) { vm.openImport() }
            }
        }
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Heading("Bisherige Trainings übernehmen")
                T("Sätze, Gewichte und Wiederholungen aus Alpha Progression. Du wählst den Zeitraum.", size = 15.sp, color = C.Leise)
                SmallButton("Trainings übernehmen", Modifier.fillMaxWidth(), Icons.IMPORT) { vm.openHistory() }
            }
        }
        Card(onClick = { vm.open(Screen.Coach) }) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    Heading("Gainsferatu")
                    T("Redet mit: ${s.coach.label}", size = 15.sp, color = C.Leise)
                }
                LineIcon(Icons.NEXT, 20.dp, C.Leise)
            }
        }
        HealthCard(vm, onConnect, onManageHealth)
        Card(gap = 12.dp) {
            Heading("Steigerung")
            CountRow("Oberkörper, kg", kgText(s.incUpper), { vm.settings { it.copy(incUpper = (it.incUpper - 0.5).coerceAtLeast(0.5)) } }, { vm.settings { it.copy(incUpper = (it.incUpper + 0.5).coerceAtMost(10.0)) } })
            CountRow("Unterkörper, kg", kgText(s.incLower), { vm.settings { it.copy(incLower = (it.incLower - 0.5).coerceAtLeast(0.5)) } }, { vm.settings { it.copy(incLower = (it.incLower + 0.5).coerceAtMost(20.0)) } })
            CountRow("Senken nach zweimal verfehlt, %", "${s.failDropPct}", { vm.settings { it.copy(failDropPct = (it.failDropPct - 1).coerceAtLeast(1)) } }, { vm.settings { it.copy(failDropPct = (it.failDropPct + 1).coerceAtMost(30)) } })
            CountRow("Gewichte runden auf, kg", kgText(s.roundTo), { vm.settings { it.copy(roundTo = (it.roundTo - 0.5).coerceAtLeast(0.5)) } }, { vm.settings { it.copy(roundTo = (it.roundTo + 0.5).coerceAtMost(10.0)) } })
        }
        Card(gap = 12.dp) {
            Heading("Deload")
            CountRow("Weniger Sätze, %", "${s.deloadSetsPct}", { vm.settings { it.copy(deloadSetsPct = (it.deloadSetsPct - 5).coerceAtLeast(0)) } }, { vm.settings { it.copy(deloadSetsPct = (it.deloadSetsPct + 5).coerceAtMost(80)) } })
            CountRow("Weniger Gewicht, %", "${s.deloadKgPct}", { vm.settings { it.copy(deloadKgPct = (it.deloadKgPct - 5).coerceAtLeast(0)) } }, { vm.settings { it.copy(deloadKgPct = (it.deloadKgPct + 5).coerceAtMost(60)) } })
        }
        Card(gap = 12.dp) {
            Heading("Pause")
            fun step(value: Int, by: Int) = (value + by).coerceIn(15, 600)
            CountRow("Grundübung", clock(s.restMain.toLong()), { vm.settings { it.copy(restMain = step(it.restMain, -15)) } }, { vm.settings { it.copy(restMain = step(it.restMain, 15)) } })
            CountRow("Isolationsübung", clock(s.restIsolation.toLong()), { vm.settings { it.copy(restIsolation = step(it.restIsolation, -15)) } }, { vm.settings { it.copy(restIsolation = step(it.restIsolation, 15)) } })
            T("Im Plan kannst du für einzelne Übungen etwas anderes einstellen.", size = 15.sp, color = C.Leise)
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Heading("Kraft vergleichen als")
            Segmented(RepMax.entries.map { it.label }, s.repMax.ordinal) { i -> vm.settings { it.copy(repMax = RepMax.entries[i]) } }
            T("Geschätztes Gewicht für 1, 5 oder 10 Wiederholungen. Je mehr Wiederholungen der Satz hatte, desto gröber die Schätzung.", size = 15.sp, color = C.Leise)
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Heading("Töne")
            Segmented(listOf("An", "Stumm"), if (vm.muted) 1 else 0) { vm.mute(it == 1) }
            T("Stumm vibriert das Handy am Pausenende nur.", size = 15.sp, color = C.Leise)
            if (!RestAlarm.canNotify(context)) {
                Tip("Benachrichtigungen sind aus. Bei gesperrtem Bildschirm fehlt dir dann die Restzeit. Erlaube sie in den Android-Einstellungen.")
            }
            SmallButton("Klingelton anhören", Modifier.fillMaxWidth(), Icons.PLAY) { Sounds.play(context, Sound.PAUSE_ENDE, force = true) }
            SmallButton("Erfolgston anhören", Modifier.fillMaxWidth(), Icons.PLAY) { Sounds.play(context, Sound.ERFOLG, force = true) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Heading("E-Mail-Knopf am Rand")
            Segmented(listOf("An", "Aus"), if (s.mailButton) 0 else 1) { i -> vm.settings { it.copy(mailButton = i == 0) } }
        }
        SmallButton("Bildquellen", Modifier.fillMaxWidth()) { vm.open(Screen.ImageSources) }
        T("Gainsferatu ${BuildConfig.VERSION_NAME}. Deine Daten bleiben auf deinem Gerät, bis du sie selbst teilst. Ins Internet geht die App nur, wenn du einen Plan per Link importierst.", size = 14.sp, color = C.Leise)
    }
}

/** Zeigt vor dem Import, was in der Datei steckt. */
@Composable
fun ImportSheet(vm: AppViewModel, backup: Backup) {
    val d = backup.data
    Heading("Diese Sicherung übernehmen?")
    T(
        (if (backup.exportedAt > 0) "Vom ${longDate(de.gainsferatu.app.domain.Rules.date(backup.exportedAt))}: " else "") +
            "${count(d.plans.size, "Plan", "Pläne")}, ${count(d.sessions.count { !it.skipped }, "Einheit", "Einheiten")}, davon ${d.sessions.count { it.kind == SessionKind.KRAFT && !it.skipped }} mit Gewichten, " +
            "${count(d.customExercises.size, "eigene Übung", "eigene Übungen")} und ${count(d.measurements.size, "Messung", "Messungen")}.",
    )
    T("Alles, was jetzt auf diesem Handy in der App steht, wird ersetzt.", color = C.Leise)
    BigButton("Ersetzen und übernehmen") {
        vm.sheet = null
        vm.import(backup)
    }
    SmallButton("Abbrechen", Modifier.fillMaxWidth()) { vm.sheet = null }
}
