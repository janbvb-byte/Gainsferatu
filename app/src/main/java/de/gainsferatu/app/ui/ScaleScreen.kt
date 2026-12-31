package de.gainsferatu.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.ScaleState
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.ScaleProfile
import de.gainsferatu.app.domain.ScaleGuest
import de.gainsferatu.app.domain.ScaleTalk
import java.time.LocalDate

private val activityText = listOf("kein Sport", "wenig, leichte Bewegung", "2 bis 4 Mal pro Woche 30 min", "4 bis 6 Mal pro Woche 30 min", "täglich mindestens 1 h")

private fun stateText(state: ScaleState) = when (state) {
    ScaleState.AUS -> "Nicht verbunden"
    ScaleState.SUCHT -> "Wartet, bis die Waage aufwacht"
    ScaleState.VERBINDET -> "Verbindet …"
    ScaleState.AUSWAHL -> "Wartet auf deine Auswahl"
    ScaleState.BEREIT -> "Verbunden"
}

/** Waage einrichten und wiegen. [onStart] holt erst die Rechte und verbindet dann. */
@Composable
fun ScaleScreen(vm: AppViewModel, onStart: () -> Unit) = Page("Waage", onBack = { vm.back() }, gap = 16.dp) {
    val scale = vm.scale
    scale.error?.let { Tip(it) }
    when {
        scale.state == ScaleState.AUSWAHL -> Choose(vm)
        scale.paired -> Weigh(vm, onStart)
        scale.state != ScaleState.AUS -> Card(gap = 12.dp) {
            Heading(if (scale.state == ScaleState.SUCHT) "Suche die Waage …" else "Verbinde …")
            T("Stell dich barfuß auf die Waage, damit sie aufwacht. Fragt Android nach einer Kopplung, bestätige sie.", color = C.Leise)
            SmallButton("Abbrechen", Modifier.fillMaxWidth()) { scale.close() }
        }
        else -> Setup(vm, onStart)
    }
}

@Composable
private fun Setup(vm: AppViewModel, onStart: () -> Unit) {
    val old = vm.data.settings.scale
    val today = LocalDate.now()
    var birth by rememberSaveable { mutableStateOf(old?.let { LocalDate.ofEpochDay(it.birth) }?.let { "${it.dayOfMonth}.${it.monthValue}.${it.year}" }.orEmpty()) }
    var height by rememberSaveable { mutableStateOf(old?.heightCm?.toString().orEmpty()) }
    var gender by rememberSaveable { mutableIntStateOf(if (old == null) -1 else if (old.male) 0 else 1) }
    var activity by rememberSaveable { mutableIntStateOf(old?.activity ?: 4) }
    val day = parseBirth(birth)
    // Das sind die Grenzen der Waage.
    val dayOk = day != null && day <= today.minusYears(10) && day > today.minusYears(101)
    val cm = height.trim().toIntOrNull()?.takeIf { it in 100..220 }
    T("Die Beurer BF 720 schickt Gewicht, Fett, Muskeln und Wasser direkt an die App. Aus diesen Angaben rechnet sie die Werte aus:", color = C.Leise)
    Card(gap = 16.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field("Geburtstag", birth, Modifier.weight(1.4f), placeholder = "24.12.1990") { birth = it }
            Field("Größe in cm", height, Modifier.weight(1f), KeyboardType.Number, "180") { height = it }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T("Körperformel der Waage", size = 14.sp, color = C.Leise)
            Segmented(listOf("Mann", "Frau"), gender, background = C.Nacht) { gender = it }
        }
        CountRow("Aktivität", "$activity", { activity = (activity - 1).coerceAtLeast(1) }, { activity = (activity + 1).coerceAtMost(5) }, activityText[activity - 1])
    }
    BigButton("Waage verbinden", enabled = dayOk && cm != null && gender >= 0) {
        vm.scale.save(ScaleProfile(day!!.toEpochDay(), cm!!, gender == 0, activity))
        onStart()
    }
    T("Leg an der Waage vorher nichts an, das macht die App. Zwei Benutzer mit fast gleichem Gewicht kann die Waage nicht unterscheiden.", size = 15.sp, color = C.Leise)
}

/** Auf der Waage ist schon jemand angelegt. */
@Composable
private fun Choose(vm: AppViewModel) {
    val scale = vm.scale
    Card(bottom = 12.dp) {
        Heading("Wer bist du auf der Waage?")
        scale.guests.forEach { g ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClickLabel = "Auswählen") {
                    vm.sheet = {
                        NumberSheet("PIN von ${guestName(g)}", "", scale.user?.takeIf { it.slot == g.slot }?.let { "%04d".format(it.pin) }.orEmpty()) { pin ->
                            vm.sheet = null
                            scale.login(g, pin.toInt().coerceIn(0, 9999))
                        }
                    }
                },
                Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically,
            ) {
                T(guestName(g), Modifier.weight(1f), weight = FontWeight.Medium)
                g.birth?.let { T("geb. ${it.dayOfMonth}.${it.monthValue}.${it.year}", size = 15.sp, color = C.Leise) }
                LineIcon(Icons.NEXT, 20.dp, C.Leise)
            }
        }
    }
    T("Die vierstellige PIN hat die Waage beim Anlegen gezeigt.", size = 15.sp, color = C.Leise)
    SmallButton("Mich neu anlegen", Modifier.fillMaxWidth()) { scale.register() }
}

private fun guestName(g: ScaleGuest) = "P${g.slot}" + if (g.initials.isEmpty()) "" else " ${g.initials}"

@Composable
private fun Weigh(vm: AppViewModel, onStart: () -> Unit) {
    val scale = vm.scale
    val last = vm.data.measurements.filter { it.id.startsWith(ScaleTalk.PREFIX) }.maxByOrNull { it.at }
    Card(gap = 12.dp) {
        Heading(stateText(scale.state))
        T("Stell dich barfuß auf die Waage und bleib stehen, bis sie fertig ist. Mit Socken misst sie nur das Gewicht.", color = C.Leise)
        when (scale.state) {
            ScaleState.AUS -> BigButton("Verbinden", onClick = onStart)
            ScaleState.BEREIT -> BigButton("Jetzt wiegen") { scale.measure() }
            else -> {}
        }
    }
    if (last != null) LastReading(last)
    T("Ist die App zu, merkt sich die Waage bis zu 30 Messungen und schickt sie, sobald du die App in ihrer Nähe öffnest.", size = 15.sp, color = C.Leise)
    scale.user?.let { T("Du bist dort P${it.slot} mit der PIN ${"%04d".format(it.pin)}.", size = 15.sp, color = C.Leise) }
    SmallButton("Waage trennen", Modifier.fillMaxWidth()) {
        vm.sheet = {
            Heading("Waage trennen?")
            T("Deine Messungen bleiben. Dein Platz auf der Waage bleibt auch, bis du ihn dort löschst.", color = C.Leise)
            BigButton("Trennen") {
                vm.sheet = null
                scale.forget()
            }
            SmallButton("Abbrechen", Modifier.fillMaxWidth()) { vm.sheet = null }
        }
    }
}

@Composable
private fun LastReading(m: Measurement) = Card(gap = 16.dp) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        T("Zuletzt gemessen, ${dayText(m.at)}", size = 15.sp, color = C.Leise)
        Amount(oneDigit(m.kg ?: 0.0), "kg", 52.sp, unitSize = 20.sp)
    }
    val facts = listOf(BodyMetric.FETT, BodyMetric.MUSKELN, BodyMetric.WASSER).mapNotNull { x -> x.value(m)?.let { x to it } }
    if (facts.isEmpty()) {
        T("Ohne Körperwerte. Dafür müssen die Füße nackt sein.", size = 15.sp, color = C.Leise)
        return@Card
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        facts.forEach { (x, value) ->
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                T(x.label, size = 14.sp, color = C.Leise, maxLines = 1)
                Amount(oneDigit(value), x.unit, 24.sp)
            }
        }
    }
}

/** Zugang zur eingerichteten Waage von den Körperdaten aus. */
@Composable
fun ScaleRow(vm: AppViewModel) = Card(vertical = 14.dp, onClick = { vm.open(Screen.Scale) }) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        T("Waage", Modifier.weight(1f), weight = FontWeight.Medium)
        T(stateText(vm.scale.state), size = 15.sp, color = C.Leise)
        LineIcon(Icons.NEXT, 20.dp, C.Leise)
    }
}

private val birthFormat = Regex("""\s*(\d{1,2})\.\s*(\d{1,2})\.\s*(\d{4})\s*""")

private fun parseBirth(text: String): LocalDate? {
    val (d, m, y) = birthFormat.matchEntire(text)?.destructured ?: return null
    return try {
        LocalDate.of(y.toInt(), m.toInt(), d.toInt())
    } catch (_: java.time.DateTimeException) {
        null
    }
}
