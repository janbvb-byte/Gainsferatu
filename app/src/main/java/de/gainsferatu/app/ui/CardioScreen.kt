package de.gainsferatu.app.ui

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.Activity
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.HiitRun
import de.gainsferatu.app.data.Intensity
import de.gainsferatu.app.domain.ActivityKcal

/** Stand der Intervalle zu einem Zeitpunkt. Wird immer aus der Uhrzeit berechnet und läuft deshalb nie auseinander. */
data class HiitPhase(val kind: Kind, val round: Int, val secondsLeft: Int) {
    enum class Kind { VORLAUF, ARBEIT, PAUSE, FERTIG }

    companion object {
        fun at(run: HiitRun, now: Long): HiitPhase {
            val at = run.position(now)
            if (at < 0) return HiitPhase(Kind.VORLAUF, 0, ((-at + 999) / 1000).toInt())
            var start = 0L
            for (round in 0 until run.rounds) {
                val workEnd = start + run.workSec * 1000L
                if (at < workEnd) return HiitPhase(Kind.ARBEIT, round, ((workEnd - at + 999) / 1000).toInt())
                start = workEnd + run.restAfter(round) * 1000L
                if (at < start) return HiitPhase(Kind.PAUSE, round, ((start - at + 999) / 1000).toInt())
            }
            return HiitPhase(Kind.FERTIG, run.rounds - 1, 0)
        }
    }
}

/** Laufende Intervalle. Eingestellt und gestartet werden sie auf der Startseite. */
@Composable
fun CardioScreen(vm: AppViewModel) {
    val run = vm.running.hiit
    if (run != null) HiitRunning(vm, run) else LaunchedEffect(Unit) { if (vm.screen == Screen.Cardio) vm.tab(Screen.Training) }
}

@Composable
internal fun HiitSetup(vm: AppViewModel, a: Activity) {
    val s = vm.data.settings
    val total = (s.hiitRounds * s.hiitWork + (s.hiitRounds - 1) * s.hiitRest).toLong()
    val kcal = ActivityKcal.of(a, vm.data.bodyKg, total, if (s.hiitHard) Intensity.HART else Intensity.MITTEL)
    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Stat(clock(total), "Gesamtzeit")
        if (kcal != null) Stat("$kcal", "kcal, geschätzt")
    }
    Card(gap = 12.dp) {
        CountRow("Runden", "${s.hiitRounds}", { vm.settings { it.copy(hiitRounds = (it.hiitRounds - 1).coerceAtLeast(1)) } }, { vm.settings { it.copy(hiitRounds = (it.hiitRounds + 1).coerceAtMost(50)) } })
        CountRow("Arbeit", clock(s.hiitWork.toLong()), { vm.settings { it.copy(hiitWork = (it.hiitWork - 5).coerceAtLeast(5)) } }, { vm.settings { it.copy(hiitWork = (it.hiitWork + 5).coerceAtMost(600)) } })
        CountRow("Pause", clock(s.hiitRest.toLong()), { vm.settings { it.copy(hiitRest = (it.hiitRest - 5).coerceAtLeast(0)) } }, { vm.settings { it.copy(hiitRest = (it.hiitRest + 5).coerceAtMost(600)) } })
    }
    Segmented(listOf("Mittel", "Hart"), if (s.hiitHard) 1 else 0) { i -> vm.settings { it.copy(hiitHard = i == 1) } }
    Heading("Übungen im Wechsel")
    if (s.hiitExercises.isNotEmpty()) {
        Card(vertical = 8.dp) {
            s.hiitExercises.forEachIndexed { i, id ->
                Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    ExercisePicture(vm.data.exercise(id), 60.dp)
                    T(vm.data.exercise(id).name, Modifier.weight(1f), weight = FontWeight.Medium)
                    IconButton(Icons.CLOSE, "Entfernen", color = Color.Transparent, tint = C.Leise) {
                        vm.settings { it.copy(hiitExercises = it.hiitExercises.filterIndexed { n, _ -> n != i }) }
                    }
                }
            }
        }
    }
    SmallButton("Übung hinzufügen", Modifier.fillMaxWidth(), Icons.PLUS) { vm.open(Screen.HiitPick(free = true)) }
}

@Composable
internal fun StopHiit(vm: AppViewModel) {
    Heading("Intervalle beenden?")
    BigButton("Speichern und beenden") {
        vm.sheet = null
        vm.finishHiit(save = true)
    }
    SmallButton("Weitermachen", Modifier.fillMaxWidth()) { vm.sheet = null }
    SmallButton("Verwerfen", Modifier.fillMaxWidth(), color = Color.Transparent, textColor = C.Lachs) {
        vm.sheet = null
        vm.finishHiit(save = false)
    }
}
