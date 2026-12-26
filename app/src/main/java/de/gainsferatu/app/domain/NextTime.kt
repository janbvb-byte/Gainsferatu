package de.gainsferatu.app.domain

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Effort
import de.gainsferatu.app.data.Energy
import de.gainsferatu.app.data.Feedback
import de.gainsferatu.app.data.RestFeel
import de.gainsferatu.app.data.SessionKind

/** Macht aus den Antworten nach dem Training Tipps fürs nächste Mal. */
object NextTime {
    /** Tipps vor dem Trainingstag [dayId], aus dem letzten Mal, als er dran war. */
    fun tips(data: AppData, dayId: String): List<String> {
        val last = data.sessions.filter { it.dayId == dayId && !it.skipped && it.kind == SessionKind.KRAFT }.maxByOrNull { it.startedAt }
        return last?.feedback?.let { tips(data, it) }.orEmpty()
    }

    fun tips(data: AppData, f: Feedback): List<String> {
        val pain = f.pain.orEmpty().map { data.exercise(it).name }
        val tips = listOfNotNull(
            if (pain.isEmpty()) null else "Bei ${pain.joinToString(" und ")} hat es wehgetan. Fang dort leichter an oder tausch die Übung. Bleibt der Schmerz, lass ihn abklären.",
            when (f.effort) {
                Effort.SCHWER -> "Letztes Mal war es zu schwer. Bleib bei deinen Gewichten, bis alle Sätze sitzen."
                Effort.LEICHT -> "Letztes Mal war es zu leicht. Nimm heute die Vorschläge und leg ruhig etwas drauf."
                else -> null
            },
            when (f.rest) {
                RestFeel.KURZ -> "Die Pausen waren zu kurz. Häng heute mit +15 etwas dran oder verlängere sie in den Einstellungen."
                RestFeel.LANG -> "Die Pausen waren zu lang. Mach heute früher weiter oder verkürze sie in den Einstellungen."
                else -> null
            },
            if (f.energy == Energy.MUEDE) "Letztes Mal warst du müde. Schlaf dich aus und iss ein, zwei Stunden vorher etwas." else null,
        )
        return tips.ifEmpty { if (f.empty) emptyList() else listOf("Letztes Mal hat alles gepasst. Mach genau so weiter.") }
    }

    /** Hat die Übung beim letzten Mal wehgetan? */
    fun hurt(data: AppData, exerciseId: String): Boolean =
        Rules.past(data, exerciseId).firstOrNull()?.session?.feedback?.pain?.contains(exerciseId) == true
}
