package de.gainsferatu.app.data

import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

enum class MuscleGroup(val label: String) {
    RUECKEN("Rücken"),
    BRUST("Brust"),
    SCHULTERN("Schultern"),
    ARME("Arme"),
    BEINE("Beine"),
    BAUCH("Bauch"),
}

enum class Muscle(val label: String, val group: MuscleGroup) {
    BRUST("Brust", MuscleGroup.BRUST),
    SCHULTER("Schulter", MuscleGroup.SCHULTERN),
    HINTERE_SCHULTER("Hintere Schulter", MuscleGroup.SCHULTERN),
    NACKEN("Nacken", MuscleGroup.RUECKEN),
    LAT("Oberer Rücken", MuscleGroup.RUECKEN),
    UNTERER_RUECKEN("Unterer Rücken", MuscleGroup.RUECKEN),
    BIZEPS("Bizeps", MuscleGroup.ARME),
    TRIZEPS("Trizeps", MuscleGroup.ARME),
    UNTERARM("Unterarm", MuscleGroup.ARME),
    BAUCH("Bauch", MuscleGroup.BAUCH),
    SCHRAEGER_BAUCH("Seitlicher Bauch", MuscleGroup.BAUCH),
    QUADRIZEPS("Vorderer Oberschenkel", MuscleGroup.BEINE),
    BEINBEUGER("Hinterer Oberschenkel", MuscleGroup.BEINE),
    GESAESS("Gesäß", MuscleGroup.BEINE),
    WADEN("Waden", MuscleGroup.BEINE),
}

enum class Equipment(val label: String) {
    LANGHANTEL("Langhantel"),
    KURZHANTEL("Kurzhantel"),
    KETTLEBELL("Kettlebell"),
    GERAET("Gerät"),
    KABEL("Kabel"),
    KOERPERGEWICHT("Körpergewicht"),
}

@Serializable
data class Exercise(
    val id: String,
    val name: String,
    val equipment: Equipment,
    val primary: List<Muscle>,
    val secondary: List<Muscle> = emptyList(),
    val steps: List<String> = emptyList(),
    val mistakes: List<String> = emptyList(),
    /** Mehrgelenkige Hauptübung, zählt für die Deload-Erkennung. */
    val main: Boolean = false,
    /** Liegt bei einem Fehlversuch eine Last über dem Körper? Dann gibt es den Sicherungshinweis. */
    val spotter: Boolean = false,
    /** Wird in Sekunden statt Wiederholungen gezählt, zum Beispiel Unterarmstütz. */
    val timed: Boolean = false,
    /** Kniebeugen und Kreuzheben haben einen höheren Energiewert. */
    val heavyLegs: Boolean = false,
    val custom: Boolean = false,
) {
    val lowerBody: Boolean get() = primary.firstOrNull()?.group == MuscleGroup.BEINE
    val bodyweight: Boolean get() = equipment == Equipment.KOERPERGEWICHT
    val repUnit: String get() = if (timed) "Sek." else "Wdh."
}

@Serializable
data class PlanItem(
    val id: String = newId(),
    val exerciseId: String,
    val sets: Int = 3,
    val repMin: Int = 8,
    val repMax: Int = 12,
    val restSec: Int = 120,
)

@Serializable
data class PlanDay(
    val id: String = newId(),
    val name: String,
    val items: List<PlanItem> = emptyList(),
)

@Serializable
data class Plan(
    val id: String = newId(),
    val name: String,
    val loadWeeks: Int = 4,
    val days: List<PlanDay> = emptyList(),
    val nextDay: Int = 0,
    /** Montag der ersten Zykluswoche als Epoch-Tag. Leer, bis mit dem Plan trainiert wird. */
    val cycleStart: Long? = null,
    /** Bis zu diesem Epoch-Tag erscheint kein vorgezogener Deload-Vorschlag. */
    val deloadSnoozedUntil: Long = 0,
)

enum class SetKind { ARBEIT, AUFWAERMEN, VERSUCH }

enum class SetState { OFFEN, FERTIG, AUSGELASSEN, FEHLVERSUCH }

@Serializable
data class LoggedSet(
    val kg: Double,
    val reps: Int,
    val rpe: Int,
    val kind: SetKind = SetKind.ARBEIT,
    val failed: Boolean = false,
)

@Serializable
data class LoggedExercise(
    val exerciseId: String,
    val repMin: Int,
    val repMax: Int,
    val sets: List<LoggedSet>,
    val maxAttempt: Boolean = false,
) {
    val workSets: List<LoggedSet> get() = sets.filter { it.kind == SetKind.ARBEIT && !it.failed }
}

enum class SessionKind { KRAFT, HIIT, LAUF }

@Serializable
data class Session(
    val id: String = newId(),
    val kind: SessionKind = SessionKind.KRAFT,
    val title: String,
    val planId: String? = null,
    val dayId: String? = null,
    val startedAt: Long,
    val durationSec: Long = 0,
    val deload: Boolean = false,
    val skipped: Boolean = false,
    val exercises: List<LoggedExercise> = emptyList(),
    /** Selbst bewertete Erholung vor dem Start, 1 bis 5. */
    val recovery: Int? = null,
    val kcal: Int? = null,
    val distanceKm: Double? = null,
    val rounds: Int? = null,
) {
    val volume: Double
        get() = exercises.sumOf { e -> e.sets.filter { !it.failed }.sumOf { it.kg * it.reps } }
}

@Serializable
data class Measurement(
    val id: String = newId(),
    val at: Long,
    val kg: Double? = null,
    val muscleKg: Double? = null,
    val fatPct: Double? = null,
)

@Serializable
data class Settings(
    val incUpper: Double = 2.5,
    val incLower: Double = 5.0,
    val failDropPct: Int = 5,
    val deloadSetsPct: Int = 40,
    val deloadKgPct: Int = 10,
    val roundTo: Double = 2.5,
    val mailButton: Boolean = true,
    /** Senkrechte Position des E-Mail-Knopfs, 0 oben bis 1 unten. */
    val mailButtonPos: Float = 0.24f,
    val hiitRounds: Int = 8,
    val hiitWork: Int = 40,
    val hiitRest: Int = 20,
    val hiitHard: Boolean = false,
    val hiitExercises: List<String> = listOf("burpees", "kniebeugensprung", "bergsteiger", "liegestuetz"),
)

@Serializable
data class AppData(
    val plans: List<Plan> = emptyList(),
    val standardPlanId: String? = null,
    val customExercises: List<Exercise> = emptyList(),
    val sessions: List<Session> = emptyList(),
    val measurements: List<Measurement> = emptyList(),
    val settings: Settings = Settings(),
) {
    val standardPlan: Plan? get() = plans.firstOrNull { it.id == standardPlanId } ?: plans.firstOrNull()
    val bodyKg: Double? get() = measurements.filter { it.kg != null }.maxByOrNull { it.at }?.kg

    fun exercise(id: String): Exercise =
        customExercises.firstOrNull { it.id == id }
            ?: Catalog.byId[id]
            ?: Exercise(id, "Unbekannte Übung", Equipment.GERAET, listOf(Muscle.BRUST))

    fun allExercises(): List<Exercise> = (customExercises + Catalog.all).sortedBy { it.name.lowercase() }
}

@Serializable
data class ActiveSet(
    val kg: Double,
    val reps: Int,
    val rpe: Int = 8,
    val kind: SetKind = SetKind.ARBEIT,
    val state: SetState = SetState.OFFEN,
    /** Woher die Vorbelegung stammt, zum Beispiel "Stand vom letzten Mal". */
    val source: String = "",
    val tipKg: Double? = null,
    val tipReps: Int? = null,
    val tipReason: String = "",
    val restSec: Int,
    val doneAt: Long? = null,
)

@Serializable
data class ActiveItem(
    val id: String = newId(),
    val planItemId: String? = null,
    val exerciseId: String,
    val repMin: Int,
    val repMax: Int,
    val restSec: Int,
    val sets: List<ActiveSet>,
    val maxGoal: Int? = null,
    /** Normale Sätze, falls der Max-Versuch vor dem ersten Satz zurückgenommen wird. */
    val normalSets: List<ActiveSet>? = null,
) {
    val openIndex: Int get() = sets.indexOfFirst { it.state == SetState.OFFEN }
    val done: Boolean get() = openIndex < 0
    val skipped: Boolean get() = sets.isNotEmpty() && sets.all { it.state == SetState.AUSGELASSEN }
    val untouched: Boolean get() = sets.all { it.state == SetState.OFFEN }
}

@Serializable
data class ActiveSession(
    val id: String = newId(),
    val planId: String?,
    val dayId: String?,
    val title: String,
    val startedAt: Long,
    val deload: Boolean,
    val recovery: Int? = null,
    val items: List<ActiveItem>,
    val current: Int = 0,
    val pausedAt: Long? = null,
    val pausedTotal: Long = 0,
    val restEndsAt: Long? = null,
) {
    fun elapsedMs(now: Long): Long = ((pausedAt ?: now) - startedAt - pausedTotal).coerceAtLeast(0)
}

@Serializable
data class HiitRun(
    val startedAt: Long,
    val rounds: Int,
    val workSec: Int,
    val restSec: Int,
    val hard: Boolean,
    val exercises: List<String>,
    val pausedAt: Long? = null,
    val pausedTotal: Long = 0,
) {
    fun elapsedMs(now: Long): Long = ((pausedAt ?: now) - startedAt - pausedTotal).coerceAtLeast(0)
}

/** Alles, was gerade läuft. Liegt in einer eigenen kleinen Datei und wird nach jedem Satz gesichert. */
@Serializable
data class Running(val session: ActiveSession? = null, val hiit: HiitRun? = null)

/** Inhalt der Umzugsdatei: Pläne, Verlauf, Übungen, Körperdaten, Einstellungen und laufende Einheit. */
@Serializable
data class Backup(
    val app: String = APP,
    val version: Int = VERSION,
    val exportedAt: Long = 0,
    val data: AppData,
    val running: Running = Running(),
) {
    companion object {
        const val APP = "gainsferatu"
        const val VERSION = 1
    }
}
