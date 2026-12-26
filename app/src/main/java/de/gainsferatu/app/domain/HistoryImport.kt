package de.gainsferatu.app.domain

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.LoggedSet
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.Source
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt

/** Trainings aus einer anderen App, bevor die Übungen zugeordnet sind. */
data class RawHistory(val sessions: List<RawSession>, val notes: List<String> = emptyList())

/** Der Beginn ist die Uhrzeit, die in der Datei steht, ohne Zeitzone. */
data class RawSession(
    val title: String,
    val start: LocalDateTime,
    val durationSec: Long = 0,
    val exercises: List<RawLogged>,
    /** Aus welcher App es kommt, als Anfang der Kennung. */
    val prefix: String = HistoryImport.ALPHA,
)

/** Gleicher Name und gleiches Gerät heißt gleiche Übung. */
data class RawName(val name: String, val equipment: Equipment? = null)

data class RawLogged(
    val name: RawName,
    val sets: List<RawSet>,
    /** Benachbarte Übungen mit gleicher Angabe waren ein Supersatz. */
    val superset: String? = null,
)

data class RawSet(
    /** Bei Körpergewicht das Zusatzgewicht. Unter null heißt mit Unterstützung. */
    val kg: Double,
    val reps: Int,
    /** Wiederholungen, die noch gegangen wären. Null, wenn nichts eingetragen ist. */
    val rir: Double? = null,
    val warmup: Boolean = false,
    /** Leichterer Satz ohne Pause direkt nach dem davor. */
    val drop: Boolean = false,
    /** [reps] sind Sekunden. */
    val seconds: Boolean = false,
)

enum class HistorySpan(val label: String, private val months: Long?) {
    MONAT("1 Monat", 1),
    QUARTAL("3 Monate", 3),
    ALLES("Alles", null),
    ;

    fun contains(day: LocalDate, today: LocalDate): Boolean = months == null || !day.isBefore(today.minusMonths(months))
}

/** Macht aus fremden Trainings eigene Einheiten, ohne etwas doppelt anzulegen. */
object HistoryImport {
    const val ALPHA = "ap-"
    const val HEVY = "hv-"

    /** Gilt für Sätze ohne Angabe zur Anstrengung, wie die Voreinstellung im Training. */
    const val DEFAULT_RPE = 8

    /** So lang gilt eine Einheit beim Vergleich, wenn ihre Dauer fehlt. */
    private const val ASSUMED_SEC = 3600L

    data class Result(val data: AppData, val added: Set<String>, val replaced: List<Session>)

    /** Bleibt für die gleiche Datei gleich, damit ein zweites Einlesen nichts verdoppelt. */
    fun id(raw: RawSession): String = "${raw.prefix}${raw.start}-${raw.title.trim()}"

    /** Die Trainings aus dem Zeitraum, die es in der App noch nicht gibt. */
    fun fresh(data: AppData, raw: RawHistory, span: HistorySpan, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<RawSession> {
        val own = data.sessions.filter { it.kind == SessionKind.KRAFT && !it.skipped }
        val ids = own.map { it.id }.toSet()
        return inSpan(raw, span, today)
            .filter { r -> id(r) !in ids && own.none { !it.id.startsWith(r.prefix) && overlaps(it, millis(r, zone), r.durationSec) } }
            .distinctBy { id(it) }
            .sortedBy { it.start }
    }

    fun inSpan(raw: RawHistory, span: HistorySpan, today: LocalDate): List<RawSession> =
        raw.sessions.filter { span.contains(it.start.toLocalDate(), today) }

    /** Je Trainingsname ein Tag nach dem letzten Training aus dem Zeitraum, das älteste zuerst. */
    fun plan(raw: RawHistory, span: HistorySpan, today: LocalDate, exercises: Map<RawName, Exercise>): List<RawDay> =
        inSpan(raw, span, today).groupBy { it.title.trim().lowercase() }.values
            .map { same -> same.maxBy { it.start } }
            .sortedBy { it.start }
            .map { s -> RawDay(s.title.trim().ifEmpty { "Training" }, planItems(s.exercises, exercises)) }
            .filter { it.items.isNotEmpty() }

    private fun planItems(logged: List<RawLogged>, exercises: Map<RawName, Exercise>): List<RawItem> {
        val kept = logged.mapNotNull { e ->
            val exercise = exercises[e.name] ?: return@mapNotNull null
            val work = e.sets.filter { it.reps > 0 && !it.warmup && !it.drop && (!it.seconds || exercise.timed) }.map { it.reps }
            if (work.isEmpty()) null else e to PlanImport.item(e.name.name, e.name.equipment, work.size, work.min(), work.max(), null)
        }
        return kept.mapIndexed { i, (e, item) -> item.copy(superset = e.superset != null && kept.getOrNull(i + 1)?.first?.superset == e.superset) }
    }

    /** Übungen ohne Zuordnung bleiben draußen, Einheiten ohne übrige Sätze auch. */
    fun apply(data: AppData, sessions: List<RawSession>, exercises: Map<RawName, String>, zone: ZoneId = ZoneId.systemDefault()): Result {
        val replaced = mutableListOf<Session>()
        val new = sessions.mapNotNull { raw ->
            // Zwei fremde Übungen können hier dieselbe sein. Dann stehen ihre Sätze zusammen.
            val logged = raw.exercises.filter { it.name in exercises }.groupBy({ exercises.getValue(it.name) }, { it.sets })
                .mapNotNull { (id, sets) -> logged(id, usable(data.exercise(id), sets.flatten())) }
            if (logged.isEmpty()) return@mapNotNull null
            val start = millis(raw, zone)
            // Hat die Uhr dieses Training aufgezeichnet, wird daraus eine Einheit mit den Werten der Uhr.
            val watch = data.sessions.firstOrNull { it.kind == SessionKind.UHR && it !in replaced && overlaps(it, start, raw.durationSec) }
            if (watch != null) replaced += watch
            val seconds = if (raw.durationSec > 0) raw.durationSec else watch?.durationSec ?: 0
            Session(
                id = id(raw),
                title = raw.title.trim().ifEmpty { "Training" },
                startedAt = start,
                durationSec = seconds,
                exercises = logged,
                kcal = watch?.kcal ?: if (seconds > 0) Rules.strengthKcal(data, logged, seconds) else null,
                avgPulse = watch?.avgPulse,
                maxPulse = watch?.maxPulse,
                source = watch?.takeIf { it.kcal != null }?.source ?: Source.MANUELL,
            )
        }
        val gone = replaced.map { it.id }.toSet()
        return Result(data.copy(sessions = data.sessions.filter { it.id !in gone } + new), new.map { it.id }.toSet(), replaced)
    }

    /**
     * Unterstützung kennt die App nicht, als Satz mit vollem Körpergewicht wäre er falsch.
     * Eine Hantel mit 0 kg ist nur nicht ausgefüllt und würde die nächste Empfehlung verderben.
     * Sekunden passen nur zu Übungen, die auch hier nach Zeit gehen.
     */
    fun usable(exercise: Exercise, sets: List<RawSet>): List<RawSet> =
        sets.filter { it.reps > 0 && (!it.seconds || exercise.timed) && (it.kg > 0 || (it.kg == 0.0 && (exercise.weightOptional || exercise.timed))) }

    private fun logged(exerciseId: String, raw: List<RawSet>): LoggedExercise? {
        val sets = raw.map {
            LoggedSet(it.kg, it.reps, rpe(it.rir), if (it.warmup) SetKind.AUFWAERMEN else if (it.drop) SetKind.DROP else SetKind.ARBEIT)
        }
        if (sets.isEmpty()) return null
        // Das damalige Ziel ist nicht bekannt. Was geschafft wurde, gilt als Ziel, damit nichts als verfehlt zählt.
        val reps = sets.filter { it.kind == SetKind.ARBEIT }.ifEmpty { sets }.map { it.reps }
        return LoggedExercise(exerciseId, reps.min(), reps.max(), sets)
    }

    /** Die App kennt RPE 6 bis 10. */
    fun rpe(rir: Double?): Int = if (rir == null) DEFAULT_RPE else (10 - rir).roundToInt().coerceIn(6, 10)

    private fun millis(raw: RawSession, zone: ZoneId) = raw.start.atZone(zone).toInstant().toEpochMilli()

    private fun overlaps(own: Session, start: Long, durationSec: Long): Boolean {
        val ownEnd = own.startedAt + (if (own.durationSec > 0) own.durationSec else ASSUMED_SEC) * 1000
        val end = start + (if (durationSec > 0) durationSec else ASSUMED_SEC) * 1000
        return start < ownEnd && own.startedAt < end
    }
}
