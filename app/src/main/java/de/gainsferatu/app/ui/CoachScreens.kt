package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.data.ActiveSession
import de.gainsferatu.app.data.CoachLevel
import de.gainsferatu.app.data.Say
import de.gainsferatu.app.data.SayKind

/** Hellgrauer Zweitknopf in der weißen Sprechblase. */
val Kreide = Color(0xFFE4E0D8)

@Composable
fun CoachScreen(vm: AppViewModel) = Page("Gainsferatu", onBack = { vm.back() }, gap = 28.dp) {
    val level = vm.data.settings.coach
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Heading("Wie viel redet er mit?")
        CoachLevel.entries.forEach { l ->
            val on = l == level
            Row(
                Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(RoundedCornerShape(18.dp)).background(if (on) C.Knopf else C.Karte)
                    .clickable(role = Role.RadioButton) { vm.setCoach(l) }.semantics { selected = on }.padding(horizontal = 18.dp, vertical = 12.dp),
                Arrangement.spacedBy(16.dp),
                Alignment.CenterVertically,
            ) {
                Box(Modifier.size(24.dp).border(2.dp, if (on) C.Text else C.Leise, CircleShape), Alignment.Center) {
                    if (on) Box(Modifier.size(12.dp).background(C.Text, CircleShape))
                }
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    T(l.label, size = 17.sp, weight = FontWeight.SemiBold)
                    T(l.text, size = 14.sp, color = C.Leise)
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Zum Beispiel")
        Tip(
            when (level) {
                CoachLevel.GEWICHTE -> "Heute 87,5 kg × 6."
                CoachLevel.WENIG -> "Neuer Bestwert! 1RM 104,8, das sind 2,3 kg mehr."
                CoachLevel.NORMAL -> "Noch ein Satz? 67,5 kg × 8, unten 2 Sekunden halten."
                CoachLevel.VIEL -> "Neuer Bestwert! 1RM 104,8. Dein Sarg braucht Übergröße."
            },
        )
    }
}

/** Die Blase, die zur gezeigten Übung gehört. Lob bleibt in der Pause und im Supersatz auch bei der nächsten Übung stehen. */
fun visibleSay(s: ActiveSession): Say? {
    val say = s.say ?: return null
    val current = s.items.getOrNull(s.current) ?: return null
    return say.takeIf { it.itemId == current.id || (!it.kind.proposal && (s.restEndsAt != null || s.supersetOf(s.current).any { i -> s.items[i].id == say.itemId })) }
}

@Composable
fun CoachBubble(vm: AppViewModel, say: Say, resting: Boolean) = Tip(horizontal = 14.dp, vertical = 14.dp) {
    val pictures = when (say.kind) {
        SayKind.ALTERNATIVE, SayKind.ZUSATZUEBUNG -> listOfNotNull(say.otherId)
        SayKind.SUPERSATZ -> listOfNotNull(say.exerciseId, say.otherId)
        else -> emptyList()
    }
    if (pictures.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(14.dp)).background(C.Knopf).padding(8.dp),
            Arrangement.SpaceEvenly,
            Alignment.CenterVertically,
        ) {
            pictures.forEachIndexed { i, id ->
                if (i > 0) LineIcon(Icons.CHAIN, 22.dp, C.Lachs)
                ExercisePicture(vm.data.exercise(id), 88.dp, inset = 2.dp)
            }
        }
    }
    T(say.title, size = 16.sp, color = C.Nacht, weight = FontWeight.SemiBold)
    if (say.text.isNotEmpty()) T(say.text, Modifier.padding(top = 2.dp), 15.sp, C.Nacht)
    val yes = when (say.kind) {
        SayKind.ZUSATZSATZ, SayKind.ZUSATZUEBUNG -> "Satz dazu"
        SayKind.ALTERNATIVE -> "Heute tauschen"
        SayKind.SUPERSATZ -> "Verbinden"
        SayKind.HILFE, SayKind.MEHR -> say.kg?.let { "Nächster mit ${kgText(it)}\u00A0kg" }
        else -> null
    }
    val rest = say.moreRest && resting
    if (yes == null && !rest) return@Tip
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
        if (yes != null) {
            SmallButton(yes, Modifier.weight(1f), color = C.Nacht, height = 48.dp, padding = 8.dp, size = 15.sp, radius = 13.dp) { vm.answer(true) }
        }
        if (say.kind.proposal) {
            SmallButton("Nein", color = Kreide, textColor = C.Nacht, height = 48.dp, padding = 14.dp, size = 15.sp, radius = 13.dp) { vm.answer(false) }
        }
        if (rest) {
            SmallButton("+30 s", color = Kreide, textColor = C.Nacht, height = 48.dp, padding = 12.dp, size = 15.sp, radius = 13.dp) { vm.moreRest() }
        }
    }
}
