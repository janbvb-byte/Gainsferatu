package de.gainsferatu.app.ui

import de.gainsferatu.app.Record
import de.gainsferatu.app.data.Metric
import de.gainsferatu.app.data.Muscle
import de.gainsferatu.app.data.PlanDay

enum class LibraryMode { STOEBERN, EINHEIT, TRAININGSTAG, ZUORDNEN, ERSETZEN }

enum class PlaceUse { HEUTE, PLAN, BEARBEITEN }

/** Alle Bildschirme. Der Titel steht auch in der Problem-E-Mail. */
sealed class Screen(val title: String) {
    data object Training : Screen("Training")
    data object Statistics : Screen("Statistik")
    data class StatExercise(val id: String, val metric: Metric? = null) : Screen("Übung im Detail")
    data object StatMuscles : Screen("Muskeln")
    data class StatMuscle(val muscle: Muscle) : Screen("Muskel")
    data object Cycles : Screen("Zyklen")
    data object Bests : Screen("Bestwerte")
    data object NextWeek : Screen("Nächste Woche")
    data object CardNew : Screen("Neue Karte")
    data object CardOrder : Screen("Karten ordnen")
    data object Body : Screen("Körper")
    data object Energy : Screen("Verbrauch")
    data object Steps : Screen("Schritte")
    data object Sport : Screen("Sport")
    data object BodyData : Screen("Körperdaten")
    data object Scale : Screen("Waage")
    data class Measure(val id: String? = null) : Screen("Messung")
    data class Day(val id: String) : Screen("Trainingstag")
    data class PlanImport(val text: String = "") : Screen("Plan importieren")
    data object HistoryImport : Screen("Trainings übernehmen")
    data object PlanEdit : Screen("Plan bearbeiten")
    data class DayEdit(val dayId: String) : Screen("Trainingstag bearbeiten")
    data class Library(val mode: LibraryMode, val dayId: String? = null) : Screen("Übungen")
    data class ExerciseInfo(val id: String, val history: Boolean = false) : Screen("Übung")
    data class ExerciseEdit(val id: String? = null) : Screen("Eigene Übung")
    data object Workout : Screen("Training läuft")
    data class MaxAttempt(val item: Int) : Screen("Max-Versuch")
    data class Summary(val sessionId: String, val records: List<Record>, val changedDay: PlanDay?) : Screen("Abschluss")
    data class SessionInfo(val sessionId: String) : Screen("Einheit")
    /** Laufende Intervalle. */
    data object Cardio : Screen("Intervalle")

    /** Freie Intervalle mit eigenen Zeiten. */
    data object HiitFree : Screen("Freie Intervalle")
    data object HiitPlan : Screen("HIIT-Workout")
    data object HiitEdit : Screen("Eigenes HIIT")

    /** Übungen auswählen, für das eigene Workout oder die freien Intervalle. */
    data class HiitPick(val free: Boolean) : Screen("HIIT-Übungen")

    /** Laufendes Training jeder anderen Art. */
    data object Live : Screen("Training läuft")

    /** Nachtragen oder Ändern einer Einheit. */
    data class Entry(val activity: String, val sessionId: String? = null) : Screen("Nachtragen")
    data class StatActivity(val id: String) : Screen("Trainingsart")
    data object Options : Screen("Einstellungen")
    data object Coach : Screen("Gainsferatu")
    data class PlaceEdit(val use: PlaceUse, val dayId: String? = null, val placeId: String? = null) : Screen("Ort")
    data object ImageSources : Screen("Bildquellen")
}
