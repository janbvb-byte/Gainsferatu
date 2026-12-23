package de.gainsferatu.app.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.domain.Rules

@Composable
fun MaxScreen(vm: AppViewModel, itemIndex: Int) {
    val item = vm.running.session?.items?.getOrNull(itemIndex) ?: return
    val exercise = vm.data.exercise(item.exerciseId)
    val past = remember(vm.data, exercise.id) { Rules.past(vm.data, exercise.id) }
    val known = remember(past) { Rules.currentMax(past, System.currentTimeMillis()) }
    var estimate by remember { mutableDoubleStateOf(known ?: 60.0) }
    var goal by remember { mutableIntStateOf(1) }
    val steps = Rules.maxSteps(estimate, goal, vm.data.settings)
    Page(
        "Max-Versuch",
        onBack = { vm.back() },
        bottom = {
            BigButton("Aufwärmen starten", color = C.Bernstein, textColor = C.Nacht) {
                vm.startMax(itemIndex, goal, estimate)
                vm.back()
            }
        },
    ) {
        if (known != null) {
            val tested = Rules.testedMax(past)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                T("${exercise.name}, geschätztes Maximum", size = 15.sp, color = C.Leise)
                Num("${oneDigit(known)} kg", size = 64.sp, color = C.Bernstein, weight = FontWeight.SemiBold)
                T(tested?.let { "Zuletzt getestet: ${kgText(it)} kg" } ?: "Noch nie getestet", size = 15.sp, color = C.Leise)
            }
        } else {
            T("${exercise.name}. Ich kenne dein Maximum noch nicht. Was schaffst du ungefähr einmal?")
            Stepper(
                kgText(estimate), "kg", "Geschätztes Maximum", Modifier.fillMaxWidth(),
                onMinus = { estimate = (estimate - 2.5).coerceAtLeast(5.0) },
                onPlus = { estimate += 2.5 },
                onType = {
                    vm.sheet = {
                        NumberSheet("Geschätztes Maximum", "kg", kgText(estimate)) {
                            estimate = it.coerceIn(5.0, 999.0)
                            vm.sheet = null
                        }
                    }
                },
            )
        }
        Segmented(listOf("1 Wdh.", "3 Wdh.", "5 Wdh."), listOf(1, 3, 5).indexOf(goal), activeColor = C.Bernstein) { goal = listOf(1, 3, 5)[it] }
        Tip(if (exercise.spotter) "Hol dir jemanden zum Sichern. Nach einem Fehlversuch ist Schluss." else "Wärm dich gut auf. Nach einem Fehlversuch ist Schluss.")
        Card(vertical = 8.dp) {
            steps.forEach { step ->
                val attempt = step.kind == SetKind.VERSUCH
                val color = if (attempt) C.Text else C.Leise
                Row(Modifier.fillMaxWidth().heightIn(min = if (attempt) 52.dp else 44.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(step.label, Modifier.weight(1f), 15.sp, color)
                    Num("${kgText(step.kg)} kg × ${step.reps}", Modifier.weight(1.1f), if (attempt) 26.sp else 20.sp, color, FontWeight.SemiBold)
                    T(if (step.restSec > 0) clock(step.restSec.toLong()) else "", Modifier.width(44.dp), 15.sp, C.Leise, align = TextAlign.End)
                }
            }
        }
        SmallButton("Doch normal trainieren", Modifier.fillMaxWidth()) { vm.back() }
    }
}
