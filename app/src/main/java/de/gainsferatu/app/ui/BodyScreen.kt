package de.gainsferatu.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.DayStat
import de.gainsferatu.app.domain.BodyTip
import de.gainsferatu.app.domain.BodyTrend
import de.gainsferatu.app.domain.Energy
import de.gainsferatu.app.domain.EnergyStats
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.SportStats
import de.gainsferatu.app.domain.TrendPoint
import de.gainsferatu.app.health.HealthConnect
import de.gainsferatu.app.health.HealthState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.roundToInt

/** Übersicht: Verbrauch, Bewegung, Schlaf, Sport und Körper. Jede Karte öffnet ihre Detailseite. */
@Composable
fun BodyScreen(vm: AppViewModel, onConnect: () -> Unit) {
    val now = rememberNow(30_000)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = if (vm.health == HealthState.VERBUNDEN) 0.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy((-6).dp)) {
                Title("Körper")
                if (vm.health == HealthState.VERBUNDEN) SyncLine(vm, now)
            }
            IconButton(Icons.PLUS, "Messung eintragen", color = C.Rot, tint = Color.White) { vm.open(Screen.Measure()) }
        }
        if (vm.health != null && vm.health != HealthState.VERBUNDEN) {
            Card(gap = 12.dp) { ConnectHint(vm, onConnect) }
        } else if (vm.accessMissing && !vm.data.settings.accessHintOff) {
            AccessHint(vm, onConnect)
        }
        if (vm.health == HealthState.VERBUNDEN && vm.feed.samsungSilent(now)) SilentHint(vm)
        EnergyCard(vm, now)
        Tiles(vm, now)
        BodyTip.of(vm.data, now)?.let { (fact, advice) ->
            Tip {
                T(fact, size = 15.sp, color = C.Nacht, weight = FontWeight.SemiBold)
                T(advice, size = 15.sp, color = C.Nacht)
            }
        }
        SportCard(vm, now)
        BodyCard(vm, now)
        Card(onClick = { vm.tab(Screen.Statistics) }) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                LineIcon(Icons.DUMBBELL, color = C.Leise)
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    T("Kraftwerte", weight = FontWeight.SemiBold)
                    T("1RM, Sätze und Empfehlungen in Statistik", size = 14.sp, color = C.Leise)
                }
                LineIcon(Icons.NEXT, 20.dp)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SyncLine(vm: AppViewModel, now: Long) {
    val minutes = ((now - vm.lastSync) / 60_000).coerceAtLeast(0)
    val text = when {
        vm.syncing -> "Uhr, gleicht ab"
        vm.lastSync == 0L -> "Uhr"
        minutes < 1 -> "Uhr, gerade eben"
        minutes < 60 -> "Uhr, vor $minutes min"
        else -> "Uhr, vor ${minutes / 60} h"
    }
    Row(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Jetzt abgleichen", role = Role.Button) { vm.syncHealth(force = true) }.padding(end = 12.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        LineIcon(Icons.SYNC, 16.dp, C.Leise)
        T(text, size = 15.sp, color = C.Leise)
    }
}

// ---- Verbrauch ----

@Composable
internal fun CardHead(title: String, side: String = "", next: Boolean = true) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Heading(title, Modifier.weight(1f))
    if (side.isNotEmpty()) T(side, size = 14.sp, color = C.Leise)
    if (next) LineIcon(Icons.NEXT, 20.dp, C.Leise)
}

/** Große Zahl mit kleiner Einheit dahinter. */
@Composable
internal fun Amount(value: String, unit: String = "", size: TextUnit, modifier: Modifier = Modifier, unitSize: TextUnit = size * 0.45f, color: Color = C.Text) = Row(modifier) {
    Num(value, Modifier.alignByBaseline(), size, color, FontWeight.SemiBold)
    if (unit.isNotEmpty()) Num(unit, Modifier.padding(start = 4.dp).alignByBaseline(), if (unitSize.value < 14) 14.sp else unitSize, C.Leise)
}

/** Farbe, Name und Wert der Teile des Verbrauchs. Ohne Aufteilung bleibt der Rest ein Stück. */
internal fun parts(e: Energy): List<Triple<Color, String, Int>> {
    val total = e.total
    val basal = e.basal
    return listOfNotNull(
        Triple(C.Rot, "Training", e.training),
        e.everyday?.let { Triple(C.Lachs, "Alltag", it) },
        if (basal != null) Triple(C.Grund, "Grundumsatz", basal) else total?.let { Triple(C.Grund, "Alltag und Grundumsatz", it - e.training) },
    ).filter { it.third > 0 }
}

@Composable
internal fun Swatch(color: Color) = Box(Modifier.size(10.dp).background(color, RoundedCornerShape(3.dp)))

@Composable
private fun EnergyCard(vm: AppViewModel, now: Long) {
    val data = vm.data
    val bars = remember(data, now) { EnergyStats.days(data, 7, now) }
    val today = bars.last().energy
    if (today == null && bars.none { it.energy?.total != null }) return
    Card(gap = 20.dp, onClick = { vm.open(Screen.Energy) }) {
        CardHead("Verbrauch heute")
        when {
            today == null -> T("Für heute liegen noch keine Werte vor.", size = 15.sp, color = C.Leise)
            today.total == null -> Amount(thousands(today.training), "kcal im Training", 38.sp)
            // Bei großer Schrift passen die Namen nicht mehr neben den Ring.
            LocalDensity.current.fontScale > 1.1f -> Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Donut(today)
                parts(today).forEach { (color, label, value) ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Swatch(color)
                        T(label, Modifier.weight(1f), 14.sp, C.Leise)
                        Num(thousands(value), size = 22.sp, weight = FontWeight.SemiBold)
                    }
                }
            }
            else -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
                Donut(today)
                Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) {
                    parts(today).forEach { (color, label, value) ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.padding(top = 4.dp)) { Swatch(color) }
                            Column {
                                T(label, size = 14.sp, color = C.Leise)
                                Num(thousands(value), size = 24.sp, weight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
        // Ein einzelner Balken sagt nichts.
        if (bars.count { it.energy?.total != null } > 1) {
            Divider()
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Bars(bars.mapIndexed { i, b -> energyBar(b, weekday(b.from), i == bars.lastIndex) }, 66.dp, barShare = 0.55f, line = false)
                remember(data, now) { EnergyStats.average(data, 7, now) }?.let { average ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        T("Durchschnitt pro Tag", Modifier.weight(1f), 14.sp, C.Leise)
                        Num("${thousands(average.sum)} kcal", size = 20.sp, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** Ring aus den Teilen des Tages, in der Mitte die Summe. */
@Composable
private fun Donut(e: Energy) = Box(Modifier.size(140.dp), Alignment.Center) {
    val slices = parts(e).reversed()
    Canvas(Modifier.fillMaxSize()) {
        val width = 13.dp.toPx()
        val radius = (size.width - width) / 2
        val gap = if (slices.size > 1) (2.dp.toPx() / (2 * PI * radius) * 360).toFloat() else 0f
        var angle = -90f
        slices.forEach { (color, _, value) ->
            val sweep = value * 360f / e.sum
            if (sweep > gap) drawArc(color, angle + gap / 2, sweep - gap, false, Offset(width / 2, width / 2), Size(radius * 2, radius * 2), style = Stroke(width))
            angle += sweep
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Num(thousands(e.sum), size = 34.sp, weight = FontWeight.SemiBold)
        T("kcal bisher", size = 13.sp, color = C.Leise)
    }
}

// ---- Kacheln ----

private class Tile(val icon: String, val label: String, val value: String, val unit: String, val note: String?, val screen: Screen)

@Composable
private fun Tiles(vm: AppViewModel, now: Long) {
    val data = vm.data
    val tiles = remember(data, now) {
        val today = Rules.date(now).toEpochDay()
        val stat = data.days.firstOrNull { it.day == today }
        val week = data.days.filter { it.day in today - 7 until today }
        fun average(value: (DayStat) -> Int?): Int? = week.mapNotNull(value).takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val sport = SportStats.recent(data, 7, now)
        val todayMin = sport.filter { Rules.date(it.startedAt).toEpochDay() == today }.sumOf { it.durationSec }
        val weekTime = clockHours(sport.sumOf { it.durationSec })
        listOfNotNull(
            stat?.steps?.let { Tile(Icons.STEPS, "Schritte", thousands(it), "", average(DayStat::steps)?.let { s -> "Schnitt ${thousands((s + 5) / 10 * 10)}" }, Screen.Steps) },
            when {
                todayMin > 0 -> duration(todayMin).split(" ").let { (value, unit) -> Tile(Icons.CLOCK, "Trainiert", value, unit, "7 Tage $weekTime h", Screen.Sport) }
                sport.isNotEmpty() -> Tile(Icons.CLOCK, "Trainiert", weekTime, "h", "in 7 Tagen", Screen.Sport)
                else -> null
            },
            stat?.sleepMin?.let { Tile(Icons.MOON, "Schlaf", clockHours(it * 60L), "h", average(DayStat::sleepMin)?.let { s -> "Schnitt ${clockHours(s * 60L)} h" }, Screen.BodyData) },
            stat?.sleepPulse?.let { Tile(Icons.HEART, "Puls im Schlaf", "$it", "", average(DayStat::sleepPulse)?.let { s -> "Schnitt $s" }, Screen.BodyData) },
        )
    }
    if (tiles.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                pair.forEach { t ->
                    Card(Modifier.weight(1f).fillMaxHeight(), gap = 6.dp, vertical = 16.dp, side = 16.dp, onClick = { vm.open(t.screen) }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                            LineIcon(t.icon, 16.dp, C.Leise)
                            T(t.label, size = 14.sp, color = C.Leise, maxLines = 2)
                        }
                        Amount(t.value, t.unit, 32.sp)
                        t.note?.let { T(it, size = 14.sp, color = C.Leise, maxLines = 2) }
                    }
                }
            }
        }
    }
}

// ---- Sport und Körper ----

@Composable
private fun SportCard(vm: AppViewModel, now: Long) {
    val data = vm.data
    if (data.sessions.none { !it.skipped }) return
    val week = remember(data, now) { SportStats.recent(data, 7, now) }
    val latest = remember(data) { data.sessions.filter { !it.skipped }.sortedByDescending { it.startedAt }.take(3) }
    Card(gap = 20.dp, bottom = 12.dp, onClick = { vm.open(Screen.Sport) }) {
        CardHead("Sport", "7 Tage")
        if (week.isNotEmpty()) SportSums(week)
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Goal("Ausdauer", SportStats.enduranceMinutes(week), SportStats.ENDURANCE_GOAL, "min")
            Goal("Kraft", SportStats.strengthDays(week), SportStats.STRENGTH_GOAL, "Tagen")
        }
        Column {
            Divider()
            Spacer(Modifier.height(8.dp))
            latest.forEach { s -> SessionRow(s) { vm.open(Screen.SessionInfo(s.id)) } }
        }
    }
}

@Composable
private fun Goal(label: String, value: Int, goal: Int, unit: String) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth()) {
        T(label, Modifier.weight(1f).alignByBaseline(), 15.sp)
        Num("$value", Modifier.alignByBaseline(), 20.sp, weight = FontWeight.SemiBold)
        T("von $goal $unit", Modifier.padding(start = 6.dp).alignByBaseline(), 14.sp, C.Leise)
    }
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        val y = size.height / 2
        val from = Offset(y, y)
        drawLine(C.Bedien, from, Offset(size.width - y, y), size.height, StrokeCap.Round)
        if (value > 0) drawLine(C.Text, from, Offset(y + (size.width - 2 * y) * (value.toFloat() / goal).coerceAtMost(1f), y), size.height, StrokeCap.Round)
    }
}

@Composable
private fun BodyCard(vm: AppViewModel, now: Long) {
    val data = vm.data
    if (data.measurements.isEmpty()) return
    val today = Rules.date(now).toEpochDay()
    val weights = remember(data.measurements) { BodyTrend.daily(data.measurements) { it.kg } }
    val trend = remember(weights) { BodyTrend.trend(weights) }
    Card(gap = 20.dp, onClick = { vm.open(Screen.BodyData) }) {
        CardHead("Körperdaten", "30 Tage")
        val shown = trend.ifEmpty { weights }
        if (shown.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    Amount(oneDigit(shown.last().value), "kg", 46.sp)
                    BodyTrend.change(shown, 30, today)?.let(::signed)?.takeIf { it.isNotEmpty() }?.let { T("$it kg", size = 14.sp, color = C.Leise) }
                }
                val curve = trend.filter { it.day >= today - 30 }
                if (curve.size > 1) TrendLine(curve, Modifier.weight(1f))
            }
        }
        val facts = BodyMetric.entries.drop(1).mapNotNull { m ->
            val points = BodyTrend.daily(data.measurements, m.value)
            points.lastOrNull()?.let { m to points }
        }.take(3)
        if (facts.isNotEmpty()) {
            if (shown.isNotEmpty()) Divider()
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                facts.forEach { (m, points) -> BodyFact(m, points, today) }
                repeat(3 - facts.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun RowScope.BodyFact(m: BodyMetric, points: List<TrendPoint>, today: Long) = Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
    T(m.label, size = 14.sp, color = C.Leise, maxLines = 1)
    Amount(oneDigit(points.last().value), m.unit, 24.sp)
    BodyTrend.change(points, 30, today)?.let(::signed)?.takeIf { it.isNotEmpty() }?.let { T(it, size = 14.sp, color = C.Leise) }
}

@Composable
private fun TrendLine(points: List<TrendPoint>, modifier: Modifier) = Canvas(modifier.height(48.dp).semantics { contentDescription = "Verlauf der letzten 30 Tage" }) {
    val low = points.minOf { it.value }
    val high = points.maxOf { it.value }
    // Kleine Schwankungen sollen klein aussehen.
    val span = (high - low).coerceAtLeast(3.0)
    val middle = (high + low) / 2
    val edge = 5.dp.toPx()
    val first = points.first().day
    val length = points.last().day - first
    val spots = points.map {
        Offset(edge + (size.width - 2 * edge) * (it.day - first) / length, (size.height / 2 - (size.height - 2 * edge) * (it.value - middle) / span).toFloat())
    }
    spots.zipWithNext { a, b -> drawLine(C.Lachs, a, b, 2.dp.toPx(), StrokeCap.Round) }
    drawCircle(C.Karte, 6.dp.toPx(), spots.last())
    drawCircle(C.Lachs, 4.dp.toPx(), spots.last())
}

// ---- Verbindung zur Uhr ----

@Composable
private fun ConnectHint(vm: AppViewModel, onConnect: () -> Unit) {
    if (vm.health == HealthState.FEHLT) {
        T("Health Connect gibt es auf diesem Gerät nicht. Trag deine Werte von Hand ein.", size = 15.sp, color = C.Leise)
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        LineIcon(Icons.WATCH)
        Heading("Uhr verbinden")
    }
    T("Trainings, Schritte, Verbrauch, Schlaf, Puls und Gewicht kommen dann von selbst, über Samsung Health und Health Connect.", size = 15.sp, color = C.Leise)
    SmallButton(if (vm.health == HealthState.UPDATE) "Health Connect aktualisieren" else "Mit Health Connect verbinden", Modifier.fillMaxWidth(), color = C.Text, textColor = C.Nacht, onClick = onConnect)
}

/** Wer schon verbunden war, muss die neuen Werte einmal nachträglich erlauben. */
@Composable
private fun AccessHint(vm: AppViewModel, onConnect: () -> Unit) = Card(gap = 12.dp) {
    Heading("Mehr von der Uhr")
    T("Erlaube auch Schlaf, Grundumsatz und VO₂max. Dann zeige ich sie dir hier.", size = 15.sp, color = C.Leise)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SmallButton("Nicht jetzt", Modifier.weight(1f)) { vm.settings { it.copy(accessHintOff = true) } }
        SmallButton("Erlauben", Modifier.weight(1f), color = C.Text, textColor = C.Nacht, onClick = onConnect)
    }
}

private const val SAMSUNG = "Samsung Health"
private const val SAMSUNG_HELP = "Fehlt etwas? Erlaube in Samsung Health unter Einstellungen, Health Connect, App-Berechtigungen alles. Tipp dort danach auf „Mit Samsung-Konto synchronisieren“ und „Jetzt synchronisieren“."

/** "heute 08:10", "gestern 21:30" */
private fun timeText(at: Long): String = nearDay(Rules.date(at)).lowercase().let { if (it == "heute" || it == "gestern") it else nearDay(Rules.date(at)) } +
    " " + Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))

@Composable
private fun FeedRow(label: String, value: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    T(label, Modifier.weight(1f), 15.sp)
    T(value, Modifier.weight(1.3f), 15.sp, weight = FontWeight.Medium, align = TextAlign.End)
}

/** Verbunden, aber es kommen nur die Schritte des Handys an. */
@Composable
private fun SilentHint(vm: AppViewModel) = Card(gap = 12.dp) {
    val context = LocalContext.current
    Heading("Samsung Health liefert gerade nichts")
    T("Du siehst nur, was dein Handy selbst zählt. Trainings und Schritte der Uhr fehlen. $SAMSUNG_HELP", size = 15.sp, color = C.Leise)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        context.packageManager.getLaunchIntentForPackage(HealthConnect.SAMSUNG)?.let { open ->
            SmallButton("Samsung Health öffnen", Modifier.weight(1f), color = C.Text, textColor = C.Nacht) { context.startActivity(open) }
        }
        SmallButton("Abgleichen", Modifier.weight(1f)) { vm.syncHealth(force = true) }
    }
}

/** Zugriff und Hilfe in den Einstellungen. */
@Composable
fun HealthCard(vm: AppViewModel, onConnect: () -> Unit, onManage: () -> Unit) = Card(gap = 12.dp) {
    if (vm.health != HealthState.VERBUNDEN) {
        ConnectHint(vm, onConnect)
        return@Card
    }
    Heading("Uhr")
    T("Mit Health Connect verbunden. Das kam beim letzten Abgleich an:", size = 15.sp, color = C.Leise)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val feed = vm.feed
        if (feed.steps.none { it.name.startsWith(SAMSUNG) }) FeedRow("Samsung Health", feed.samsungAt?.let { "zuletzt ${timeText(it)}" } ?: "nichts")
        feed.steps.forEach { FeedRow(it.name, "${thousands(it.today)} Schritte, ${timeText(it.lastAt)}") }
        vm.data.days.lastOrNull { it.day == LocalDate.now().toEpochDay() }?.steps?.let { FeedRow("In der App", "${thousands(it)} Schritte") }
        FeedRow("Letztes Training", feed.lastWorkout?.let { "${it.title}, ${timeText(it.end)}" } ?: "keins")
    }
    T(SAMSUNG_HELP, size = 15.sp, color = C.Leise)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SmallButton("Zugriff", Modifier.weight(1f), onClick = onManage)
        SmallButton(if (vm.syncing) "Läuft …" else "Abgleichen", Modifier.weight(1f)) { vm.syncHealth(force = true) }
    }
}
