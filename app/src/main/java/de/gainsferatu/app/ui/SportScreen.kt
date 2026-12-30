package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.Sport
import de.gainsferatu.app.domain.SportStats
import java.time.LocalDate

internal fun sportIcon(sport: Sport): String = activityIcon(sport.activity)

/** Filter: HIIT-Arten zusammen, alles andere einzeln. */
private fun filterName(s: Session): String = SportStats.sport(s).let { if (it.group == Sport.Group.HIIT) "HIIT" else it.label }

/** Alle Einheiten aus App und Uhr, als Kalender und als Liste. */
@Composable
fun SportScreen(vm: AppViewModel) {
    val sessions = remember(vm.data.sessions) { vm.data.sessions.sortedByDescending { it.startedAt } }
    val names = remember(sessions) {
        val first = listOf("Kraft", "HIIT", "Laufen")
        val present = sessions.groupingBy(::filterName).eachCount()
        first.filter { it in present } + (present - first.toSet()).entries.sortedByDescending { it.value }.map { it.key }
    }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var back by rememberSaveable { mutableIntStateOf(0) }
    var shown by rememberSaveable { mutableIntStateOf(20) }
    val chosen = remember(sessions, filter) { sessions.filter { filter == null || filterName(it) == filter } }
    Page(
        "Sport",
        onBack = { vm.back() },
        action = { IconButton(Icons.PLUS, "Einheit nachtragen") { vm.open(Screen.Entry(vm.data.settings.activity)) } },
        gap = 16.dp,
    ) {
        if (names.size > 1) {
            ChipRow {
                Chip("Alle", filter == null) { filter = null }
                names.forEach { n -> Chip(n, filter == n) { filter = n } }
            }
        }
        Month(vm, chosen, back) { back = it }
        if (chosen.isNotEmpty()) {
            Card(bottom = 8.dp) {
                Heading("Alle Einheiten", Modifier.padding(bottom = 8.dp))
                chosen.take(shown).forEach { s -> SessionRow(s) { vm.open(Screen.SessionInfo(s.id)) } }
            }
        }
        if (chosen.size > shown) SmallButton("Mehr zeigen", Modifier.fillMaxWidth()) { shown += 40 }
    }
}

@Composable
private fun Month(vm: AppViewModel, all: List<Session>, back: Int, onMove: (Int) -> Unit) {
    val today = LocalDate.now()
    val first = today.withDayOfMonth(1).minusMonths(back.toLong())
    val month = remember(all, first) { all.filter { !it.skipped && Rules.date(it.startedAt).withDayOfMonth(1) == first } }
    val byDay = month.groupBy { Rules.date(it.startedAt).dayOfMonth }
    Card(gap = 16.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(Icons.BACK, "Voriger Monat") { onMove(back + 1) }
            T(monthName(first), Modifier.weight(1f), 17.sp, weight = FontWeight.SemiBold, align = TextAlign.Center)
            IconButton(Icons.NEXT, "Nächster Monat", tint = if (back == 0) C.Bedien else C.Text) { if (back > 0) onMove(back - 1) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth()) {
                listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So").forEach { T(it, Modifier.weight(1f), 13.sp, C.Leise, align = TextAlign.Center) }
            }
            val lead = first.dayOfWeek.value - 1
            val cells = List(lead) { 0 } + (1..first.lengthOfMonth())
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                    (week + List(7 - week.size) { 0 }).forEach { day ->
                        Box(Modifier.weight(1f).heightIn(min = 40.dp), Alignment.Center) {
                            if (day > 0) Day(vm, first.withDayOfMonth(day), byDay[day].orEmpty(), today)
                        }
                    }
                }
            }
        }
        if (month.isEmpty()) T("In diesem Monat gibt es keine Einheit.", size = 15.sp, color = C.Leise) else SportSums(month)
    }
}

@Composable
private fun Day(vm: AppViewModel, date: LocalDate, sessions: List<Session>, today: LocalDate) {
    val isToday = date == today
    if (sessions.isEmpty()) {
        T("${date.dayOfMonth}", size = 14.sp, color = if (isToday) C.Text else C.Leise, weight = if (isToday) FontWeight.SemiBold else FontWeight.Medium, align = TextAlign.Center)
        return
    }
    val main = sessions.maxBy { it.durationSec }
    val name = "${date.dayOfMonth}. ${monthName(date)}: ${sessions.joinToString(", ") { it.title }}"
    Box(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp)).background(if (isToday) C.Text else C.Knopf)
            .clickable {
                if (sessions.size == 1) {
                    vm.open(Screen.SessionInfo(main.id))
                } else {
                    vm.sheet = {
                        Heading(dayText(main.startedAt))
                        Column {
                            sessions.forEach { s ->
                                SessionRow(s) {
                                    vm.sheet = null
                                    vm.open(Screen.SessionInfo(s.id))
                                }
                            }
                        }
                    }
                }
            }.semantics { contentDescription = name },
        Alignment.Center,
    ) { LineIcon(sportIcon(SportStats.sport(main)), 20.dp, if (isToday) C.Nacht else C.Text) }
}

/** Einheiten, Stunden und Kalorien nebeneinander. */
@Composable
internal fun SportSums(sessions: List<Session>) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
    Stat("${sessions.size}", if (sessions.size == 1) "Einheit" else "Einheiten")
    Stat(clockHours(sessions.sumOf { it.durationSec }), "Stunden")
    val kcal = sessions.sumOf { it.kcal ?: 0 }
    if (kcal > 0) Stat(thousands(kcal), "kcal")
}

@Composable
internal fun SessionRow(s: Session, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick).padding(vertical = 6.dp),
    Arrangement.spacedBy(14.dp),
    Alignment.CenterVertically,
) {
    val km = s.distanceKm?.takeIf { it > 0 }
    val a = Activities.of(s)
    Box(Modifier.size(44.dp).background(LocalButtonColor.current, RoundedCornerShape(12.dp)), Alignment.Center) {
        LineIcon(sportIcon(SportStats.sport(s)), 20.dp, if (s.skipped) C.Leise else C.Text)
    }
    Column(Modifier.weight(1f)) {
        T(if (km != null) "${s.title} ${oneDigit(km)} km" else s.title, color = if (s.skipped) C.Leise else C.Text, weight = FontWeight.Medium)
        T(
            listOfNotNull(
                nearDay(Rules.date(s.startedAt)),
                if (s.skipped) "ausgelassen" else duration(s.durationSec),
                if (s.deload) "Deload" else null,
                if (km != null && s.durationSec > 0) speedText(a, km, s.durationSec).let { (v, u) -> "$v\u00A0${u.replace("/", "/\u2060")}" } else s.avgPulse?.let { "Puls\u00A0$it" },
                if (s.byHand) "nachgetragen" else null,
            ).joinToString(", "),
            size = 14.sp, color = C.Leise,
        )
    }
    if (!s.skipped) s.kcal?.let { Amount(thousands(it), "kcal", 21.sp) }
}
