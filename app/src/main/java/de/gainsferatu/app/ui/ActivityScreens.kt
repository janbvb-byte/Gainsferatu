package de.gainsferatu.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.Gps
import de.gainsferatu.app.OnLocation
import de.gainsferatu.app.RestAlarm
import de.gainsferatu.app.Tracker
import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.Activity
import de.gainsferatu.app.data.Climb
import de.gainsferatu.app.data.Intensity
import de.gainsferatu.app.data.LiveActivity
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.Template
import de.gainsferatu.app.domain.ActivityKcal
import de.gainsferatu.app.domain.ActivityStats
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.TrackView
import de.gainsferatu.app.openPage
import java.time.LocalDate
import kotlin.math.roundToInt

private const val NO_WEIGHT = "Für die Kalorien fehlt dein Körpergewicht. Trag es im Bereich Körper ein."

/** Mittleres Tempo: Minuten je Kilometer beim Laufen, sonst km/h. */
internal fun speedText(a: Activity, km: Double, seconds: Long): Pair<String, String> =
    if (a.pace) clock((seconds / km).toLong()) to "/km" else oneDigit(km / seconds * 3600) to "km/h"

/** Was die Einheit außer der Zeit ausmacht, zum Beispiel "12,4 km, 640 m". */
internal fun extent(s: Session): String = listOfNotNull(
    s.distanceKm?.takeIf { it > 0 }?.let { "${oneDigit(it)} km" },
    s.ascentM?.takeIf { it > 0 }?.let { "${thousands(it)} m" },
    s.climbs.count { it.done }.takeIf { it > 0 }?.let { "$it geschafft" },
).joinToString(", ")

/** Startseite einer Trainingsart außer Kraft. */
@Composable
fun ActivityScreen(vm: AppViewModel) = Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
    val a = vm.data.activity(vm.data.settings.activity)
    Row(Modifier.padding(top = 20.dp, bottom = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = "Trainingsart wechseln") { vm.chooseActivity() },
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            BasicText(
                a.name,
                Modifier.weight(1f, fill = false).semantics { heading() },
                TextStyle(C.Text, fontWeight = FontWeight.SemiBold, fontFamily = Grenze),
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(20.sp, 34.sp, 1.sp),
            )
            LineIcon(Icons.DOWN, 20.dp)
        }
        IconButton(Icons.PLUS, "${a.name} nachtragen") { vm.open(Screen.Entry(a.id)) }
        IconButton(Icons.SETTINGS, "Einstellungen") { vm.open(Screen.Options) }
    }
    if (a.id == Activities.HIIT) HiitHome(vm, a) else if (a.template == Template.INTERVALLE) Intervals(vm, a) else Start(vm, a)
}

@Composable
internal fun StartButton(vm: AppViewModel, a: Activity, name: String = a.name, onStart: () -> Unit) = Box(Modifier.padding(top = 12.dp, bottom = 16.dp)) {
    if (vm.running.any) BigButton("Zum laufenden Training", color = C.Text, textColor = C.Nacht) { vm.openRunning() } else BigButton("$name starten", onClick = onStart)
}

@Composable
private fun ColumnScope.Intervals(vm: AppViewModel, a: Activity) {
    ScrollArea(16.dp) {
        HiitSetup(vm, a)
        History(vm, a)
    }
    StartButton(vm, a) { vm.startHiit(a.id) }
}

@Composable
private fun ColumnScope.Start(vm: AppViewModel, a: Activity) {
    val context = LocalContext.current
    var intensity by remember(a.id) { mutableStateOf(vm.usualIntensity(a.id)) }
    var goal by rememberSaveable(a.id) { mutableIntStateOf(0) }
    var goalKm by rememberSaveable(a.id) { mutableStateOf(if (a.id == Activities.RUN || a.onFoot) 5.0 else 20.0) }
    var goalMin by rememberSaveable(a.id) { mutableIntStateOf(60) }
    var allowed by remember { mutableStateOf(Gps.allowed(context)) }
    fun start() = vm.startLive(a.id, intensity, goalKm.takeIf { a.gps && goal == 1 }, goalMin.takeIf { a.gps && goal == 2 })
    // Auch ohne Erlaubnis geht es los, dann läuft nur die Zeit.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = Gps.allowed(context)
        start()
    }
    ScrollArea(16.dp) {
        if (a.gps) {
            GpsLine(allowed) { allowed = Gps.allowed(context) }
            Card(gap = 16.dp) {
                CardHead("Ziel", "optional", next = false)
                Segmented(listOf("Ohne", "Strecke", "Zeit"), goal, background = C.Nacht) { goal = it }
                if (goal == 1) {
                    CountRow("Strecke", oneDigit(goalKm), { goalKm = (goalKm - if (goalKm <= 10) 0.5 else 1.0).coerceAtLeast(0.5) }, { goalKm = (goalKm + if (goalKm < 10) 0.5 else 1.0).coerceAtMost(300.0) }, "in km")
                }
                if (goal == 2) CountRow("Zeit", clockHours(goalMin * 60L), { goalMin = (goalMin - 5).coerceAtLeast(5) }, { goalMin = (goalMin + 5).coerceAtMost(1440) }, "in Stunden")
                if (a.onFoot) {
                    Divider()
                    val pack = vm.data.settings.packKg
                    fun set(kg: Double) = vm.settings { it.copy(packKg = kg.coerceIn(0.0, 60.0)) }
                    CountRow("Rucksack", oneDigit(pack), { set(pack - 1) }, { set(pack + 1) }, "in kg, zählt bei den Kalorien")
                }
            }
        }
        if (a.template == Template.BAHNEN) {
            Card(gap = 16.dp) {
                Heading("Bahnlänge")
                val lanes = listOf(25, 33, 50)
                Segmented(lanes.map { "$it m" }, lanes.indexOf(vm.data.settings.laneM), background = C.Nacht) { i -> vm.settings { it.copy(laneM = lanes[i]) } }
            }
        }
        if (a.id == "klettern") {
            Card(gap = 16.dp) {
                Heading("Schwierigkeit")
                Segmented(listOf("UIAA", "Französisch"), if (vm.data.settings.frenchGrades) 1 else 0, background = C.Nacht) { i -> vm.settings { it.copy(frenchGrades = i == 1) } }
            }
        }
        if (!a.gps && a.met.distinct().size > 1) Card(vertical = 8.dp, side = 8.dp) { IntensityRows(vm, a, intensity) { intensity = it } }
        if (vm.data.bodyKg == null) T(NO_WEIGHT, size = 15.sp, color = C.Leise)
        History(vm, a)
    }
    StartButton(vm, a) {
        val wanted = buildList {
            if (a.gps && !Gps.allowed(context)) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            if (a.gps && Build.VERSION.SDK_INT >= 33 && !RestAlarm.canNotify(context)) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (wanted.isEmpty()) start() else ask.launch(wanted.toTypedArray())
    }
}

/** Zeigt, ob der Weg aufgezeichnet werden kann. */
@Composable
private fun GpsLine(allowed: Boolean, onChanged: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        onChanged()
        // Hat Android die Frage gar nicht mehr gezeigt, geht es nur noch in den Einstellungen des Handys.
        if (!Gps.allowed(context) && activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) == false) {
            openPage(activity) { activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
        }
    }
    var on by remember { mutableStateOf(Gps.on(context)) }
    var accuracy by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(allowed) {
        val listener = OnLocation {
            on = true
            accuracy = it.accuracy
        }
        if (allowed) Gps.listen(context, 1_000, listener)
        onDispose { Gps.stop(context, listener) }
    }
    val acc = accuracy
    val (text, click) = when {
        !allowed -> "Ohne Standort läuft nur die Zeit. Hier erlauben." to { ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
        !on -> "Der Standort ist am Handy ausgeschaltet. Hier einschalten." to {
            if (activity != null) openPage(activity) { activity.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
        }
        acc == null -> "Standort wird gesucht" to null
        else -> "Standort gefunden, auf ${acc.roundToInt()} m genau" to null
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).then(if (click != null) Modifier.clickable(role = Role.Button, onClick = click) else Modifier),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        LineIcon(Icons.GPS, 20.dp, if (click != null) C.Lachs else C.Text)
        T(text, Modifier.weight(1f), 15.sp, if (click != null) C.Text else C.Leise)
        if (click != null) LineIcon(Icons.NEXT, 20.dp, C.Leise)
    }
}

/** Drei Stufen mit den Kalorien je Stunde. */
@Composable
private fun IntensityRows(vm: AppViewModel, a: Activity, chosen: Intensity, onChoose: (Intensity) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Intensity.entries.forEach { level ->
        val on = level == chosen
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(14.dp)).background(if (on) C.Bedien else Color.Transparent)
                .clickable(role = Role.RadioButton) { onChoose(level) }.semantics { selected = on }.padding(horizontal = 14.dp, vertical = 8.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                T(level.label, weight = FontWeight.SemiBold)
                a.levels.getOrNull(level.ordinal)?.let { T(it, size = 14.sp, color = C.Leise) }
            }
            ActivityKcal.of(a, vm.data.bodyKg, 3600, level)?.let { Amount(thousands(it), "kcal/h", 22.sp) }
        }
    }
}

/** Die letzte Einheit, der laufende Monat und der Weg zur Statistik. */
@Composable
internal fun History(vm: AppViewModel, a: Activity) {
    val mine = remember(vm.data.sessions, a.id) { vm.data.sessions.filter { !it.skipped && Activities.of(it).id == a.id }.sortedByDescending { it.startedAt } }
    val last = mine.firstOrNull() ?: return
    Card(gap = 16.dp, onClick = { vm.open(Screen.SessionInfo(last.id)) }) {
        CardHead("Letztes Mal", ago(Rules.date(last.startedAt)))
        Values(
            listOfNotNull(
                last.distanceKm?.takeIf { it > 0 }?.let { Triple("Strecke", oneDigit(it), "km") },
                last.ascentM?.takeIf { it > 0 }?.let { Triple("Anstieg", thousands(it), "m") },
                if (a.template == Template.KLETTERN && last.climbs.isNotEmpty()) Triple("Geschafft", "${last.climbs.count { it.done }}", "") else null,
                timeValue(last.durationSec),
                last.kcal?.let { Triple("Kalorien", thousands(it), "kcal") },
            ).take(3),
            3,
        )
    }
    val month = LocalDate.now().withDayOfMonth(1)
    val sum = ActivityStats.sum(mine.filter { Rules.date(it.startedAt) >= month })
    if (sum.count > 0) {
        Card(gap = 16.dp) {
            Heading("Dieser Monat")
            Values(listOf(Triple("Einheiten", "${sum.count}", ""), timeValue(sum.seconds), Triple("Kalorien", thousands(sum.kcal), "kcal")), 3)
        }
    }
    Card(vertical = 4.dp, onClick = { vm.open(Screen.StatActivity(a.id)) }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            LineIcon(Icons.CHART, 20.dp, C.Leise)
            T("Alle Einheiten", Modifier.weight(1f), weight = FontWeight.Medium)
            LineIcon(Icons.NEXT, 20.dp, C.Leise)
        }
    }
}

internal fun timeValue(seconds: Long) = if (seconds < 3570) Triple("Zeit", "${(seconds + 30) / 60}", "min") else Triple("Zeit", clockHours(seconds + 30), "h")

// ---- Laufendes Training ----

@Composable
fun LiveScreen(vm: AppViewModel) {
    val l = vm.running.live
    if (l == null) {
        LaunchedEffect(Unit) { if (vm.screen == Screen.Live) vm.tab(Screen.Training) }
        return
    }
    val a = vm.data.activity(l.activity)
    val paused = l.pausedAt != null
    val seconds = l.elapsedMs(rememberNow()) / 1000
    val track = if (a.gps) Tracker.view else TrackView()
    val kcal = vm.kcal(l, seconds, track)
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.padding(top = 16.dp, bottom = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            IconButton(Icons.DOWN, "Verkleinern", color = Color.Transparent) { vm.back() }
            Title(a.name, Modifier.weight(1f), 34.sp)
        }
        ScrollArea(16.dp) {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                Num(clock(seconds), size = 84.sp, weight = FontWeight.SemiBold)
                T(if (paused) "Angehalten" else if (a.gps) "unterwegs" else "läuft", color = if (paused) C.Lachs else C.Leise, align = TextAlign.Center)
            }
            Goal(l, seconds, track.meters / 1000)
            when (a.template) {
                Template.STRECKE -> OnTheWay(l, a, seconds, track, kcal)
                Template.KLETTERN -> Climbing(vm, l, a, kcal)
                Template.BAHNEN -> Lanes(vm, l, kcal)
                else -> Effort(vm, l, a, kcal)
            }
            if (vm.data.bodyKg == null) T(NO_WEIGHT, size = 15.sp, color = C.Leise)
        }
        Row(Modifier.padding(top = 12.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
            SmallButton("Beenden", Modifier.width(112.dp), height = 60.dp, padding = 8.dp) { vm.sheet = { StopLive(vm, a) } }
            BigButton(if (paused) "Weiter" else "Anhalten", Modifier.weight(1f), C.Text, C.Nacht) { vm.toggleLive() }
        }
    }
}

@Composable
private fun StopLive(vm: AppViewModel, a: Activity) {
    Heading("${a.name} beenden?")
    BigButton("Speichern und beenden") {
        vm.sheet = null
        vm.finishLive(save = true)
    }
    SmallButton("Weitermachen", Modifier.fillMaxWidth()) { vm.sheet = null }
    SmallButton("Verwerfen", Modifier.fillMaxWidth(), color = Color.Transparent, textColor = C.Lachs) {
        vm.sheet = null
        vm.finishLive(save = false)
    }
}

@Composable
private fun Goal(l: LiveActivity, seconds: Long, km: Double) {
    val share = l.goalKm?.let { km / it } ?: l.goalMin?.let { seconds / 60.0 / it } ?: return
    val goal = l.goalKm?.let { "${oneDigit(it)} km" } ?: "${clockHours(l.goalMin!! * 60L)} h"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ShareBar(share.toFloat().coerceIn(0f, 1f), Modifier.fillMaxWidth())
        T(if (share >= 1) "Ziel von $goal geschafft" else "Ziel $goal", size = 14.sp, color = if (share >= 1) C.Text else C.Leise)
    }
}

@Composable
private fun OnTheWay(l: LiveActivity, a: Activity, seconds: Long, track: TrackView, kcal: Int?) {
    val context = LocalContext.current
    val km = track.meters / 1000
    val now = track.kmh
    val dash = "–"
    if (!Gps.allowed(context)) {
        T("Ohne Standort läuft nur die Zeit. Die Strecke kannst du danach eintragen.", size = 15.sp, color = C.Leise)
    } else if (Tracker.accuracy == null && l.pausedAt == null) {
        T("Standort wird gesucht. Unter freiem Himmel geht es am schnellsten.", size = 15.sp, color = C.Leise)
    }
    Card {
        Values(
            listOf(
                Triple("Strecke", if (km < 100) kgText(km) else oneDigit(km), "km"),
                when {
                    now < 0.3 || l.pausedAt != null -> Triple("Tempo", dash, "")
                    a.pace -> Triple("Tempo", clock((3600 / now).toLong()), "/km")
                    else -> Triple("Tempo", oneDigit(now), "km/h")
                },
                Triple("Anstieg", thousands(track.ascent.roundToInt()), "m"),
                Triple("Höhe", track.alt?.let { thousands(it.roundToInt()) } ?: dash, if (track.alt == null) "" else "m"),
                Triple("Kalorien", kcal?.let { thousands(it) } ?: dash, if (kcal == null) "" else "kcal"),
                if (a.id in Activities.DOWNHILL) {
                    Triple("Abstieg", thousands(track.descent.roundToInt()), "m")
                } else if (km >= 0.1 && seconds > 0) {
                    speedText(a, km, seconds).let { (v, u) -> Triple("Im Schnitt", v, u) }
                } else {
                    Triple("Im Schnitt", dash, "")
                },
            ),
            2, big = true,
        )
    }
    if (track.points.size > 1) {
        Card(gap = 16.dp) {
            TrackLine(track.points)
            AltitudeProfile(track.points)
        }
    }
}

@Composable
private fun Climbing(vm: AppViewModel, l: LiveActivity, a: Activity, kcal: Int?) {
    val french = vm.data.settings.frenchGrades
    val grades = Activities.grades(a.id, french)
    // Weiter mit dem Grad vom letzten Eintrag, sonst vom letzten Mal.
    var grade by rememberSaveable {
        val before = vm.data.sessions.filter { it.activity == a.id }.maxByOrNull { it.startedAt }?.climbs.orEmpty()
        mutableIntStateOf(grades.indexOf((l.climbs.lastOrNull() ?: before.lastOrNull())?.grade).takeIf { it >= 0 } ?: (grades.size / 5))
    }
    var tries by rememberSaveable { mutableIntStateOf(1) }
    val thing = if (a.id == Activities.BOULDER) "Boulder" else if (a.id == Activities.FERRATA) "Steig" else "Route"
    Card {
        Values(
            listOfNotNull(
                Triple("Geschafft", "${l.climbs.count { it.done }}", ""),
                Triple("Versuche", "${l.climbs.sumOf { it.tries }}", ""),
                Triple("Schwerster", Activities.hardest(a.id, l.climbs) ?: "–", ""),
                kcal?.let { Triple("Kalorien", thousands(it), "kcal") },
            ),
            2,
        )
    }
    Card(color = C.Knopf, gap = 16.dp) {
        CardHead(if (a.id == Activities.BOULDER || a.id == Activities.FERRATA) "Nächster $thing" else "Nächste $thing", Activities.scaleName(a.id, french), next = false)
        CountRow("Grad", grades[grade], { grade = (grade - 1).coerceAtLeast(0) }, { grade = (grade + 1).coerceAtMost(grades.lastIndex) })
        CountRow("Versuche", "$tries", { tries = (tries - 1).coerceAtLeast(1) }, { tries = (tries + 1).coerceAtMost(99) })
        fun add(done: Boolean) {
            vm.live { it.copy(climbs = it.climbs + Climb(grades[grade], tries, done)) }
            tries = 1
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SmallButton("Nicht geschafft", Modifier.weight(1f), color = C.Bedien, padding = 6.dp) { add(false) }
            SmallButton("Geschafft", Modifier.weight(1f), color = C.Text, textColor = C.Nacht, padding = 6.dp) { add(true) }
        }
    }
    if (l.climbs.isNotEmpty()) {
        ClimbList(l.climbs.asReversed()) { i -> vm.live { it.copy(climbs = it.climbs.filterIndexed { n, _ -> n != it.climbs.lastIndex - i }) } }
    }
}

@Composable
internal fun ClimbList(climbs: List<Climb>, onRemove: ((Int) -> Unit)? = null) = Card(vertical = 8.dp) {
    climbs.forEachIndexed { i, c ->
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Num(c.grade, Modifier.width(56.dp), 22.sp, weight = FontWeight.SemiBold)
            T(
                if (!c.done) "${count(c.tries, "Versuch", "Versuche")}, nicht geschafft" else if (c.tries == 1) "Flash, 1 Versuch" else "${c.tries} Versuche",
                Modifier.weight(1f), 15.sp, C.Leise,
            )
            LineIcon(if (c.done) Icons.CHECK else Icons.CLOSE, 20.dp, if (c.done) C.Text else C.Leise)
            if (onRemove != null) IconButton(Icons.TRASH, "${c.grade} löschen", color = Color.Transparent, tint = C.Leise) { onRemove(i) }
        }
    }
}

@Composable
private fun Lanes(vm: AppViewModel, l: LiveActivity, kcal: Int?) {
    Card {
        Values(
            listOf(
                Triple("Strecke", thousands(l.laps * l.laneM), "m"),
                Triple("Kalorien", kcal?.let { thousands(it) } ?: "–", if (kcal == null) "" else "kcal"),
            ),
            2, big = true,
        )
    }
    Card(color = C.Knopf, gap = 16.dp) {
        CardHead("Bahnen", "${l.laneM} m", next = false)
        Num("${l.laps}", Modifier.fillMaxWidth(), 72.sp, weight = FontWeight.SemiBold, align = TextAlign.Center)
        fun add(n: Int) = vm.live { it.copy(laps = (it.laps + n).coerceIn(0, 9999)) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SmallButton("Eine weg", Modifier.weight(1f), color = C.Bedien, padding = 6.dp, height = 60.dp) { add(-1) }
            SmallButton("+1", Modifier.weight(1f), color = C.Text, textColor = C.Nacht, height = 60.dp) { add(1) }
            SmallButton("+4", Modifier.weight(1f), color = C.Text, textColor = C.Nacht, height = 60.dp) { add(4) }
        }
    }
}

@Composable
private fun Effort(vm: AppViewModel, l: LiveActivity, a: Activity, kcal: Int?) {
    if (kcal != null) Card { Values(listOf(Triple("Kalorien", thousands(kcal), "kcal")), 1, big = true) }
    if (a.met.distinct().size > 1) Card(vertical = 8.dp, side = 8.dp) { IntensityRows(vm, a, l.intensity) { i -> vm.live { it.copy(intensity = i) } } }
}
