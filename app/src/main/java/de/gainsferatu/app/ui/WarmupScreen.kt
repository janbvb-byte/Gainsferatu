package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.ActiveSession
import de.gainsferatu.app.data.WarmupKind
import kotlin.math.roundToInt

/** Steht vor der ersten Übung: erst die Frage, bei Ja die ablaufende Zeit. */
@Composable
fun WarmupScreen(vm: AppViewModel, s: ActiveSession) = Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
    val settings = vm.data.settings
    val running = s.warmup?.startedAt != null
    WorkoutTopBar(vm, s)
    ScrollArea(28.dp) {
        if (running) {
            val ends = s.restEndsAt
            Column(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                T("Aufwärmen", size = 18.sp, color = C.Leise)
                Num(clock(if (ends == null) 0 else restSeconds(ends, rememberNow()).coerceAtLeast(0)), size = 104.sp, weight = FontWeight.SemiBold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallButton("−1 min", Modifier.weight(1f)) { vm.changeWarmup(-1) }
                SmallButton("+1 min", Modifier.weight(1f)) { vm.changeWarmup(1) }
            }
        } else {
            Title("Aufwärmen?", Modifier.padding(top = 12.dp))
            NumberWheel(
                settings.warmupMin.toDouble(), 1.0, AppViewModel.WARMUP_MINUTES.first.toDouble(), "Minuten", "Dauer", Modifier.fillMaxWidth(),
                onStep = { vm.setWarmupMinutes(vm.data.settings.warmupMin + it) },
                onType = { vm.setWarmupMinutes(it.roundToInt()) },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            WarmupKind.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { kind -> KindButton(kind, kind == settings.warmupKind, Modifier.weight(1f)) { vm.setWarmupKind(kind) } }
                }
            }
        }
        s.items.getOrNull(s.current)?.let { T("Danach: ${vm.data.exercise(it.exerciseId).name}", size = 15.sp, color = C.Leise) }
    }
    Column(Modifier.padding(top = 12.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
        if (running) {
            BigButton("Aufgewärmt, weiter") { vm.skipWarmup() }
        } else {
            // Rot ist, was beim letzten Mal gewählt war.
            BigButton("Ja, Zeit starten", color = if (settings.warmup) C.Rot else C.Knopf) { vm.startWarmup() }
            BigButton("Nein, gleich trainieren", color = if (settings.warmup) C.Knopf else C.Rot) { vm.skipWarmup() }
        }
    }
}

@Composable
private fun KindButton(kind: WarmupKind, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.heightIn(min = 64.dp).clip(RoundedCornerShape(16.dp)).background(if (on) C.Text else C.Karte)
        .clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on }.padding(horizontal = 8.dp),
    Alignment.Center,
) { T(kind.label, size = 17.sp, color = if (on) C.Nacht else C.Text, weight = FontWeight.SemiBold, maxLines = 1) }
