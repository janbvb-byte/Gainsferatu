package de.gainsferatu.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.BuildConfig
import de.gainsferatu.app.FloatingTimer
import de.gainsferatu.app.RestAlarm
import de.gainsferatu.app.Sound
import de.gainsferatu.app.Sounds
import de.gainsferatu.app.data.Backup
import de.gainsferatu.app.data.RepMax
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.openPage

@Composable
fun OptionsScreen(vm: AppViewModel, onExport: () -> Unit, onSaveFile: () -> Unit, onConnect: () -> Unit, onManageHealth: () -> Unit, onImport: () -> Unit, onAllowFloat: () -> Unit) {
    val s = vm.data.settings
    Page("Einstellungen", onBack = { vm.back() }) {
        // Zuerst, was man mitten im Training braucht.
        Card(gap = 12.dp) {
            Heading("Pausen")
            CountRow("Grundübung", clock(s.restMain.toLong()), { vm.setRests(s.restMain - 15, s.restIsolation) }, { vm.setRests(s.restMain + 15, s.restIsolation) }, "z. B. Kreuzheben")
            CountRow("Isolationsübung", clock(s.restIsolation.toLong()), { vm.setRests(s.restMain, s.restIsolation - 15) }, { vm.setRests(s.restMain, s.restIsolation + 15) }, "z. B. Seitheben")
            T("Im Plan kannst du für einzelne Übungen etwas anderes einstellen.", size = 15.sp, color = C.Leise)
        }
        Card(gap = 12.dp) {
            Heading("Maximalkraft anzeigen als")
            Segmented(RepMax.entries.map { it.label }, s.repMax.ordinal, background = C.Nacht) { i -> vm.settings { it.copy(repMax = RepMax.entries[i]) } }
            T("Geschätztes Gewicht für 1, 5 oder 10 Wiederholungen. Je mehr Wiederholungen der Satz hatte, desto gröber die Schätzung.", size = 15.sp, color = C.Leise)
        }
        UpdateCard(vm)
        SoundCard(vm)
        FloatCard(onAllowFloat)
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
                T("Sätze, Gewichte und Wiederholungen aus Alpha Progression oder Hevy. Du wählst den Zeitraum. Aus Hevy entsteht auf Wunsch auch ein Plan.", size = 15.sp, color = C.Leise)
                SmallButton("Trainings übernehmen", Modifier.fillMaxWidth(), Icons.IMPORT) { vm.openHistory() }
            }
        }
        Card {
            SwitchRow("Fragen nach dem Training", "Daraus werden Tipps fürs nächste Mal", s.askAfter, { on -> vm.settings { it.copy(askAfter = on) } })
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
        Card(onClick = { vm.open(Screen.Scale) }) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    Heading("Waage")
                    T(if (vm.scale.paired) "Beurer BF 720 ist eingerichtet" else "Beurer BF 720 über Bluetooth verbinden", size = 15.sp, color = C.Leise)
                }
                LineIcon(Icons.NEXT, 20.dp, C.Leise)
            }
        }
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
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Heading("E-Mail-Knopf am Rand")
            Segmented(listOf("An", "Aus"), if (s.mailButton) 0 else 1) { i -> vm.settings { it.copy(mailButton = i == 0) } }
            if (s.mailButton) {
                T(if (s.mailTo.isEmpty()) "Noch keine Adresse hinterlegt." else "Schreibt an ${s.mailTo}", size = 15.sp, color = C.Leise)
                SmallButton(if (s.mailTo.isEmpty()) "Adresse eintragen" else "Adresse ändern", Modifier.fillMaxWidth()) { vm.sheet = { MailToSheet(vm) } }
            }
        }
        SmallButton("Bildquellen", Modifier.fillMaxWidth()) { vm.open(Screen.ImageSources) }
        T("Gainsferatu ${BuildConfig.VERSION_NAME}. Deine Daten bleiben auf deinem Gerät, bis du sie selbst teilst. Ins Internet geht die App nur, um nach Updates zu sehen und wenn du einen Plan per Link importierst.", size = 14.sp, color = C.Leise)
    }
}

@Composable
private fun SoundCard(vm: AppViewModel) = Card(gap = 12.dp) {
    val context = LocalContext.current
    Heading("Töne")
    Sound.entries.forEach { sound ->
        var on by remember { mutableStateOf(Sounds.enabled(context, sound)) }
        SwitchRow(sound.label, on = on, onChange = {
            on = it
            Sounds.enable(context, sound, it)
        }) {
            IconButton(Icons.PLAY, "${sound.label} anhören", color = Color.Transparent, tint = C.Leise) { Sounds.play(context, sound, force = true) }
        }
    }
    if (vm.muted) {
        T("Gerade ist alles stumm geschaltet.", size = 15.sp, color = C.Lachs)
        SmallButton("Ton wieder an", Modifier.fillMaxWidth(), Icons.SOUND) { vm.mute(false) }
    }
    T("Ohne Ton vibriert das Handy am Pausenende nur.", size = 15.sp, color = C.Leise)
    if (!RestAlarm.canNotify(context)) {
        Tip("Benachrichtigungen sind aus. Bei gesperrtem Bildschirm fehlt dir dann die Restzeit. Erlaube sie in den Android-Einstellungen.")
    }
}

@Composable
private fun FloatCard(onAllow: () -> Unit) = Card(gap = 12.dp) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(FloatingTimer.wanted(context)) }
    // Die Erlaubnis kann sich ändern, während Android seine eigene Seite zeigt.
    var allowed by remember { mutableStateOf(FloatingTimer.allowed(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = FloatingTimer.allowed(context)
        onPauseOrDispose {}
    }
    SwitchRow("Schwebender Timer", "Über Apps und Homescreen", on, {
        on = it
        FloatingTimer.want(context, it)
        if (it && !allowed) onAllow()
    })
    if (on && !allowed) {
        T("Android muss das erst erlauben.", size = 15.sp, color = C.Lachs)
        SmallButton("Erlauben", Modifier.fillMaxWidth(), onClick = onAllow)
    }
}

/** Kommt einmal, beim ersten Training ohne Erlaubnis. */
@Composable
fun FloatSheet(vm: AppViewModel, onAllow: () -> Unit) {
    Heading("Pause auch über anderen Apps sehen?")
    T("Wechselst du in der Pause zur Musik oder auf den Homescreen, schwebt dort die Restzeit. Antippen bringt dich zurück.", color = C.Leise)
    T("Schalte dafür auf der nächsten Seite Gainsferatu ein.", color = C.Leise)
    BigButton("Einschalten", onClick = onAllow)
    SmallButton("Nicht jetzt", Modifier.fillMaxWidth()) { vm.sheet = null }
}

/** Android 15 sperrt die Erlaubnis für Apps, die nicht aus einem Store kommen, bis man sie in der App-Info freigibt. */
@Composable
fun FloatBlockedSheet(vm: AppViewModel, activity: ComponentActivity) {
    Heading("Timer noch nicht erlaubt")
    T("Ließ sich der Schalter nicht umlegen? Android sperrt ihn für Apps, die nicht aus dem Play Store kommen. So gibst du ihn frei:", color = C.Leise)
    listOf(
        "Öffne unten die App-Info.",
        "Tipp oben rechts auf die drei Punkte und dann auf „Eingeschränkte Einstellungen zulassen“.",
        "Komm hierher zurück und schalte den Timer in den Einstellungen ein.",
    ).forEachIndexed { i, text ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Num("${i + 1}", size = 19.sp, color = C.Lachs, weight = FontWeight.SemiBold)
            T(text, Modifier.weight(1f))
        }
    }
    BigButton("App-Info öffnen") { openPage(activity) { activity.startActivity(FloatingTimer.appInfoPage(activity)) } }
    SmallButton("Ohne schwebenden Timer weiter", Modifier.fillMaxWidth()) {
        FloatingTimer.want(activity, false)
        vm.sheet = null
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
