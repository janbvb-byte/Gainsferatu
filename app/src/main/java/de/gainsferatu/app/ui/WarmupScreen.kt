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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("−1 min" to -60, "−10 s" to -10, "+10 s" to 10, "+1 min" to 60).forEach { (text, seconds) ->
                    SmallButton(text, Modifier.weight(1f), padding = 6.dp) { vm.changeWarmup(seconds) }
                }
            }
        } else {
            Title("Aufwärmen?", Modifier.padding(top = 12.dp))
            // Über 59 Sekunden hinaus läuft es in die nächste Minute.
            val length = settings.warmupSeconds
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberWheel(
                    (length / 60).toDouble(), 1.0, 0.0, "Minuten", "Minuten", Modifier.weight(1f),
                    onStep = { vm.setWarmup(vm.data.settings.warmupSeconds + it * 60) },
                    onType = { vm.setWarmup(it.roundToInt() * 60 + vm.data.settings.warmupSeconds % 60) },
                )
                NumberWheel(
                    (length % 60).toDouble(), 1.0, 0.0, "Sekunden", "Sekunden", Modifier.weight(1f),
                    onStep = { vm.setWarmup(vm.data.settings.warmupSeconds + it) },
                    onType = { vm.setWarmup(vm.data.settings.warmupSeconds / 60 * 60 + it.roundToInt().coerceAtMost(59)) },
                )
            }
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
