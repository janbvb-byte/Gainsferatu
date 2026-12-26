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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.HiitRun
import de.gainsferatu.app.domain.Rules

/** Stand der Intervalle zu einem Zeitpunkt. Wird immer aus der Uhrzeit berechnet und läuft deshalb nie auseinander. */
data class HiitPhase(val kind: Kind, val round: Int, val secondsLeft: Int) {
    enum class Kind { VORLAUF, ARBEIT, PAUSE, FERTIG }

    companion object {
        fun at(run: HiitRun, now: Long): HiitPhase {
            val lead = run.startedAt + run.pausedTotal - (run.pausedAt ?: now)
            if (lead > 0) return HiitPhase(Kind.VORLAUF, 0, ((lead + 999) / 1000).toInt())
            val ms = run.elapsedMs(now)
            val work = run.workSec * 1000L
            val cycle = work + run.restSec * 1000L
            val total = run.rounds * cycle - run.restSec * 1000L
            if (ms >= total) return HiitPhase(Kind.FERTIG, run.rounds - 1, 0)
            val round = (ms / cycle).toInt()
            val inside = ms % cycle
            return if (inside < work) {
                HiitPhase(Kind.ARBEIT, round, ((work - inside + 999) / 1000).toInt())
            } else {
                HiitPhase(Kind.PAUSE, round, ((cycle - inside + 999) / 1000).toInt())
            }
        }
    }
}

private fun name(data: AppData, exercises: List<String>, round: Int): String =
    if (exercises.isEmpty()) "Arbeit" else data.exercise(exercises[round % exercises.size]).name

@Composable
fun CardioScreen(vm: AppViewModel) {
    val run = vm.running.hiit
    if (run != null) {
        HiitRunning(vm, run)
        return
    }
    var tab by remember { mutableIntStateOf(0) }
    var km by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("") }
    var yesterday by remember { mutableStateOf(false) }
    val kmValue = parseNumber(km)?.takeIf { it > 0 && it < 500 }
    val minutesValue = parseNumber(minutes)?.takeIf { it > 0 && it < 3000 }
    val s = vm.data.settings
    Page(
        "Ausdauer",
        onBack = { vm.back() },
        bottom = {
            if (tab == 0) {
                BigButton("HIIT starten") { vm.startHiit() }
            } else {
                BigButton("Lauf speichern", enabled = kmValue != null && minutesValue != null) {
                    if (kmValue != null && minutesValue != null) {
                        vm.saveRun(minutesValue, kmValue, System.currentTimeMillis() - if (yesterday) Rules.DAY_MS else 0)
                    }
                }
            }
        },
    ) {
        Segmented(listOf("HIIT", "Laufen"), tab) { tab = it }
        if (tab == 0) {
            val total = s.hiitRounds * s.hiitWork + (s.hiitRounds - 1) * s.hiitRest
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Stat(clock(total.toLong()), "Gesamtzeit")
                Rules.hiitKcal(vm.data.bodyKg, s.hiitHard, total.toLong())?.let { Stat("$it", "kcal, geschätzt") }
            }
            Card(gap = 12.dp) {
                CountRow("Runden", "${s.hiitRounds}", { vm.settings { it.copy(hiitRounds = (it.hiitRounds - 1).coerceAtLeast(1)) } }, { vm.settings { it.copy(hiitRounds = (it.hiitRounds + 1).coerceAtMost(50)) } })
                CountRow("Arbeit", clock(s.hiitWork.toLong()), { vm.settings { it.copy(hiitWork = (it.hiitWork - 5).coerceAtLeast(5)) } }, { vm.settings { it.copy(hiitWork = (it.hiitWork + 5).coerceAtMost(600)) } })
                CountRow("Pause", clock(s.hiitRest.toLong()), { vm.settings { it.copy(hiitRest = (it.hiitRest - 5).coerceAtLeast(0)) } }, { vm.settings { it.copy(hiitRest = (it.hiitRest + 5).coerceAtMost(600)) } })
            }
            Segmented(listOf("Moderat", "Hart"), if (s.hiitHard) 1 else 0) { i -> vm.settings { it.copy(hiitHard = i == 1) } }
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
            SmallButton("Übung hinzufügen", Modifier.fillMaxWidth(), Icons.PLUS) { vm.open(Screen.Library(LibraryMode.HIIT)) }
        } else {
            Field("Strecke in km", km, keyboard = KeyboardType.Decimal) { km = it }
            Field("Dauer in Minuten", minutes, keyboard = KeyboardType.Decimal) { minutes = it }
            Segmented(listOf("Heute", "Gestern"), if (yesterday) 1 else 0) { yesterday = it == 1 }
            if (kmValue != null && minutesValue != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Stat(clock((minutesValue * 60 / kmValue).toLong()), "min je km")
                    Rules.runKcal(vm.data.bodyKg, kmValue)?.let { Stat("$it", "kcal, geschätzt") }
                }
            }
        }
    }
}

@Composable
private fun HiitRunning(vm: AppViewModel, run: HiitRun) {
    val phase = HiitPhase.at(run, rememberNow(100))
    val tone = remember {
        try {
            ToneGenerator(AudioManager.STREAM_ALARM, 90)
        } catch (_: RuntimeException) {
            null // Manche Geräte geben keinen Tongenerator frei, dann läuft das Training stumm weiter.
        }
    }
    DisposableEffect(Unit) { onDispose { tone?.release() } }
    LaunchedEffect(phase.kind, phase.round) {
        when (phase.kind) {
            HiitPhase.Kind.ARBEIT -> tone?.startTone(ToneGenerator.TONE_CDMA_HIGH_L, 500)
            HiitPhase.Kind.PAUSE -> tone?.startTone(ToneGenerator.TONE_CDMA_LOW_L, 500)
            HiitPhase.Kind.FERTIG -> vm.finishHiit(save = true)
            HiitPhase.Kind.VORLAUF -> Unit
        }
    }
    LaunchedEffect(phase.secondsLeft) {
        if (phase.secondsLeft in 1..3 && run.pausedAt == null) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
    }
    val paused = run.pausedAt != null
    Page(
        "Ausdauer",
        onBack = { vm.sheet = { StopHiit(vm) } },
        bottom = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallButton("Beenden", Modifier.width(104.dp), height = 60.dp, padding = 8.dp) { vm.sheet = { StopHiit(vm) } }
                BigButton(if (paused) "Weiter" else "Anhalten", Modifier.weight(1f), C.Text, C.Nacht) { vm.toggleHiit() }
            }
        },
    ) {
        val work = phase.kind == HiitPhase.Kind.ARBEIT
        Column(
            Modifier.fillMaxWidth().heightIn(min = 300.dp).clip(RoundedCornerShape(28.dp)).background(if (work) C.Rot else C.Karte).padding(16.dp),
            Arrangement.Center,
            Alignment.CenterHorizontally,
        ) {
            T(if (phase.kind == HiitPhase.Kind.VORLAUF) "Gleich geht es los" else "Runde ${phase.round + 1} von ${run.rounds}", size = 18.sp, weight = FontWeight.SemiBold)
            Num(clock(phase.secondsLeft.toLong()), size = 120.sp, weight = FontWeight.SemiBold)
            val label = when (phase.kind) {
                HiitPhase.Kind.ARBEIT -> name(vm.data, run.exercises, phase.round)
                HiitPhase.Kind.VORLAUF -> name(vm.data, run.exercises, 0)
                else -> "Pause"
            }
            T(if (paused) "Angehalten" else label, size = 26.sp, weight = FontWeight.SemiBold, align = TextAlign.Center)
        }
        val next = upcoming(vm.data, run, phase).take(3)
        if (next.isNotEmpty()) {
            Card(vertical = 8.dp) {
                next.forEach { (label, seconds) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(label, Modifier.weight(1f))
                        Num(clock(seconds.toLong()), size = 20.sp, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** Was nach der laufenden Phase kommt, Arbeit und Pausen im Wechsel. */
private fun upcoming(data: AppData, run: HiitRun, phase: HiitPhase): List<Pair<String, Int>> {
    val all = (0 until run.rounds).flatMap { r ->
        listOf(name(data, run.exercises, r) to run.workSec, "Pause" to run.restSec)
    }.dropLast(1)
    val passed = when (phase.kind) {
        HiitPhase.Kind.VORLAUF -> 0
        HiitPhase.Kind.ARBEIT -> phase.round * 2 + 1
        HiitPhase.Kind.PAUSE -> phase.round * 2 + 2
        HiitPhase.Kind.FERTIG -> all.size
    }
    return all.drop(passed).filter { it.second > 0 }
}

@Composable
private fun StopHiit(vm: AppViewModel) {
    Heading("HIIT beenden?")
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
