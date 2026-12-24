package de.gainsferatu.app.domain

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Band
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.LoggedSet
import de.gainsferatu.app.data.MuscleGroup
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.Settings
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Eine frühere Einheit einer Übung. */
data class Past(val session: Session, val log: LoggedExercise)

data class Suggestion(val kg: Double, val reps: Int, val reason: String, val band: Band? = null)

data class MaxStep(val label: String, val kg: Double, val reps: Int, val restSec: Int, val kind: SetKind)

/** [curve] beginnt mit dem ältesten Wert. */
data class MaxTrend(val latest: Double, val change: Double?, val curve: List<Double>)

data class DeloadHint(val reasons: List<String>)

object Rules {
    /** Darüber wird die Schätzung zu ungenau. */
    private const val MAX_REPS_FOR_1RM = 10

    fun date(ms: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun monday(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun round(kg: Double, step: Double): Double = if (step <= 0) kg else (kg / step).roundToLong() * step

    // ---- Geschätztes Maximum ----

    /** Epley, nur für Sätze mit höchstens 10 Wiederholungen. Eine einzelne Wiederholung ist ihr eigenes Maximum. */
    fun oneRepMax(set: LoggedSet): Double? = if (set.failed) null else oneRepMax(set.kg, set.reps)

    fun oneRepMax(kg: Double, reps: Int): Double? = when {
        kg <= 0 || reps !in 1..MAX_REPS_FOR_1RM -> null
        reps == 1 -> kg
        else -> kg * (1 + reps / 30.0)
    }

    /**
     * Mehr Gewicht mit weniger Wiederholungen kann ein kleineres 1RM ergeben als letztes Mal. Dann die kleinste
     * Wiederholungszahl, ab der es größer ist. Null, wenn der Vorschlag schon stärker ist oder die Zahl außerhalb des Bereichs liegt.
     */
    fun strongerFrom(kg: Double, reps: Int, repMax: Int, before: Double): Int? {
        val now = oneRepMax(kg, reps) ?: return null
        if (now >= before) return null
        return (reps + 1..minOf(repMax, MAX_REPS_FOR_1RM)).firstOrNull { oneRepMax(kg, it)!! > before }
    }

    /** 1RM des besten Satzes der letzten Einheit und die Änderung zur Einheit vor vier Wochen. Deload zählt nicht. */
    fun maxTrend(past: List<Past>, now: Long): MaxTrend? {
        val values = past.filter { !it.session.deload }.mapNotNull { p -> bestMax(p.log)?.let { p.session.startedAt to it } }
        val latest = values.firstOrNull() ?: return null
        val before = values.drop(1).firstOrNull { now - it.first >= 28L * DAY_MS }
        return MaxTrend(latest.second, before?.let { latest.second - it.second }, values.take(8).map { it.second }.reversed())
    }

    fun bestMax(log: LoggedExercise): Double? = log.sets.filter { it.kind == SetKind.ARBEIT || it.kind == SetKind.VERSUCH }.mapNotNull(::oneRepMax).maxOrNull()

    /** Höchstes tatsächlich bewegtes Gewicht für eine Wiederholung. */
    fun testedMax(past: List<Past>): Double? =
        past.flatMap { it.log.sets }.filter { it.reps == 1 && !it.failed && it.kg > 0 && (it.kind == SetKind.ARBEIT || it.kind == SetKind.VERSUCH) }
            .maxOfOrNull { it.kg }

    /** Aktuelles Maximum: bester Wert der letzten 6 Wochen, sonst der zuletzt erreichte. */
    fun currentMax(past: List<Past>, now: Long): Double? {
        val recent = past.filter { now - it.session.startedAt < 42L * DAY_MS }.mapNotNull { bestMax(it.log) }.maxOrNull()
        return recent ?: past.firstNotNullOfOrNull { bestMax(it.log) }
    }

    // ---- Verlauf ----

    /** Alle Einheiten einer Übung, neueste zuerst. */
    fun past(data: AppData, exerciseId: String): List<Past> =
        data.sessions.asSequence()
            .filter { !it.skipped }
            .flatMap { s -> s.exercises.asSequence().filter { it.exerciseId == exerciseId && it.sets.isNotEmpty() }.map { Past(s, it) } }
            .sortedByDescending { it.session.startedAt }
            .toList()

    /** Notiz aus der letzten Einheit, in der die Übung vorkam. */
    fun lastNote(data: AppData, exerciseId: String): String =
        data.sessions.filter { !it.skipped }.sortedByDescending { it.startedAt }
            .firstNotNullOfOrNull { s -> s.exercises.filter { it.exerciseId == exerciseId }.takeIf { it.isNotEmpty() } }
            ?.firstOrNull { it.note.isNotEmpty() }?.note.orEmpty()

    /** Nur normale Einheiten: Deload und Max-Versuche verfälschen den Vergleich. */
    fun normalPast(data: AppData, exerciseId: String): List<Past> =
        past(data, exerciseId).filter { !it.session.deload && !it.log.maxAttempt && it.log.workSets.isNotEmpty() }

    // ---- Nächstes Gewicht ----

    fun suggest(
        exercise: Exercise,
        repMin: Int,
        repMax: Int,
        setIndex: Int,
        past: List<Past>,
        settings: Settings,
    ): Suggestion? {
        val sets = past.firstOrNull()?.log?.workSets ?: return null
        val last = sets.getOrElse(setIndex) { sets.last() }
        val unweighted = sets.all { it.kg <= 0 }
        val oneMore = if (exercise.timed) 5 else 1
        val missed = sets.any { it.reps < repMin }
        return when {
            missed -> {
                val before = past.getOrNull(1)?.log?.workSets
                val twice = before != null && before.any { it.reps < repMin }
                if (twice && !unweighted) {
                    val lower = round(last.kg * (1 - settings.failDropPct / 100.0), settings.roundTo)
                        .let { if (it >= last.kg) (last.kg - settings.roundTo).coerceAtLeast(0.0) else it }
                    Suggestion(lower, repMin, "Zweimal unter $repMin. Leichter neu anlaufen.")
                } else {
                    Suggestion(last.kg, repMin, "Letztes Mal unter $repMin. Nochmal gleich.", last.band)
                }
            }
            sets.all { it.reps >= repMax } && sets.all { it.rpe <= 9 } ->
                if (last.band != null && last.band != Band.SCHWER) {
                    Suggestion(0.0, repMin, "Zuletzt alle $repMax!", Band.entries[last.band.ordinal + 1])
                } else if (unweighted) {
                    Suggestion(0.0, last.reps + oneMore, "Zuletzt alle $repMax geschafft!", last.band)
                } else {
                    val step = if (exercise.lowerBody) settings.incLower else settings.incUpper
                    Suggestion(last.kg + step, repMin, "Zuletzt alle $repMax!")
                }
            sets.all { it.reps >= repMax } -> Suggestion(last.kg, last.reps, "Letztes Mal am Limit. Erst festigen.", last.band)
            else -> {
                val reps = (last.reps + oneMore).coerceAtMost(repMax)
                if (reps > last.reps) {
                    Suggestion(last.kg, reps, "Eine Schippe mehr als letztes Mal.", last.band)
                } else {
                    Suggestion(last.kg, last.reps, "Halten, bis alle Sätze $repMax haben.", last.band)
                }
            }
        }
    }

    /** Pause, wenn ein Plan keine nennt: schwere Grundübungen brauchen länger. */
    fun defaultRest(exercise: Exercise, repMin: Int): Int = when {
        exercise.timed -> 60
        exercise.main && repMin <= 8 -> 150
        exercise.main -> 120
        else -> 90
    }

    // ---- Deload ----

    fun deloadSets(sets: Int, settings: Settings): Int =
        (sets * (100 - settings.deloadSetsPct) / 100.0).roundToInt().coerceAtLeast(1)

    fun deloadKg(kg: Double, settings: Settings): Double =
        round(kg * (100 - settings.deloadKgPct) / 100.0, settings.roundTo).coerceAtMost(kg)

    /** Woche im Zyklus, ab 0. Der Wert loadWeeks ist die Deload-Woche. */
    fun weekIndex(plan: Plan, today: LocalDate): Int {
        val start = plan.cycleStart ?: return 0
        val weeks = Math.floorDiv(monday(today).toEpochDay() - start, 7L)
        return Math.floorMod(weeks, (plan.loadWeeks + 1).toLong()).toInt()
    }

    fun isDeloadWeek(plan: Plan, today: LocalDate): Boolean = weekIndex(plan, today) == plan.loadWeeks

    /** Verschiebt den Zyklus so, dass heute die gewünschte Woche ist. */
    fun withWeek(plan: Plan, week: Int, today: LocalDate): Plan =
        plan.copy(cycleStart = monday(today).toEpochDay() - 7L * week)

    /** Zeichen für einen vorgezogenen Deload. Erst zwei zusammen ergeben einen Vorschlag. */
    fun deloadHint(data: AppData, plan: Plan, now: Long): DeloadHint? {
        val today = date(now)
        if (today.toEpochDay() < plan.deloadSnoozedUntil || isDeloadWeek(plan, today)) return null
        val strength = data.sessions.filter { it.kind == SessionKind.KRAFT && !it.skipped }.sortedByDescending { it.startedAt }
        val sinceDeload = strength.takeWhile { !it.deload }.filter { now - it.startedAt < 28L * DAY_MS }
        if (sinceDeload.size < 2) return null
        val reasons = mutableListOf<String>()

        val ids = sinceDeload.flatMap { s -> s.exercises.map { it.exerciseId } }.distinct()
        val histories = ids.associateWith { id ->
            sinceDeload.mapNotNull { s ->
                s.exercises.firstOrNull { it.exerciseId == id && !it.maxAttempt && it.workSets.isNotEmpty() }
            }
        }

        val falling = histories.count { (id, logs) ->
            if (!data.exercise(id).main || logs.size < 2) return@count false
            val newest = bestMax(logs[0]) ?: return@count false
            val before = bestMax(logs[1]) ?: return@count false
            newest <= before * 0.97
        }
        if (falling >= 2) reasons += "Dein 1RM fällt bei $falling Hauptübungen."

        val harder = histories.values.mapNotNull { logs ->
            if (logs.size < 2) return@mapNotNull null
            val a = logs[0].workSets
            val b = logs[1].workSets
            if (a.maxOf { it.kg } != b.maxOf { it.kg } || a.sumOf { it.reps } > b.sumOf { it.reps }) return@mapNotNull null
            a.map { it.rpe }.average() - b.map { it.rpe }.average()
        }
        if (harder.isNotEmpty() && harder.average() >= 1.0) reasons += "Gleiches Gewicht fühlt sich schwerer an."

        val missed = sinceDeload.take(2).all { s ->
            s.exercises.any { e -> !e.maxAttempt && e.workSets.any { it.reps < e.repMin } }
        }
        if (missed) reasons += "Zweimal nacheinander hast du den Bereich verfehlt."

        val recovery = sinceDeload.mapNotNull { it.recovery }.take(2)
        if (recovery.size == 2 && recovery.all { it <= 2 }) reasons += "Du bist zweimal schlecht erholt gestartet."

        return if (reasons.size >= 2) DeloadHint(reasons) else null
    }

    // ---- Aufwärmen ----

    /** Drei leichtere Sätze vor dem Arbeitsgewicht. Stufen, die gerundet zusammenfallen oder zu schwer wären, entfallen. */
    fun warmup(exercise: Exercise, kg: Double, settings: Settings): List<Pair<Double, Int>> {
        val step = settings.roundTo.takeIf { it > 0 } ?: 0.5
        val lowest = if (exercise.equipment == Equipment.LANGHANTEL) BAR_KG else step
        return listOf(50 to 5, 70 to 3, 85 to 2)
            .map { (pct, reps) -> round(kg * pct / 100.0, step).coerceAtLeast(lowest) to reps }
            .filter { it.first < kg }
            .distinctBy { it.first }
    }

    // ---- Max-Versuch ----

    fun maxSteps(oneRepMax: Double, goal: Int, settings: Settings): List<MaxStep> {
        // Bei 3 oder 5 Wiederholungen gelten die Anteile für das Gewicht, das so oft gehen sollte.
        val target = if (goal == 1) oneRepMax else oneRepMax / (1 + goal / 30.0)
        val step = settings.roundTo.takeIf { it > 0 } ?: 0.5
        fun kg(pct: Int) = round(target * pct / 100.0, step).coerceAtLeast(step)
        val warmup = listOf(
            MaxStep("Aufwärmen", kg(50), 5, 90, SetKind.AUFWAERMEN),
            MaxStep("Aufwärmen", kg(70), 3, 120, SetKind.AUFWAERMEN),
            MaxStep("Aufwärmen", kg(80), 2, 120, SetKind.AUFWAERMEN),
            MaxStep("Aufwärmen", kg(90), 1, 180, SetKind.AUFWAERMEN),
        )
        val first = kg(95)
        val second = kg(100).coerceAtLeast(first + step)
        val third = kg(102).coerceAtLeast(second + step)
        return warmup + listOf(first, second, third).mapIndexed { i, kg ->
            MaxStep("Versuch ${i + 1}", kg, goal, if (i < 2) 240 else 0, SetKind.VERSUCH)
        }
    }

    // ---- Kalorien ----

    fun strengthKcal(data: AppData, exercises: List<LoggedExercise>, durationSec: Long): Int? {
        val body = data.bodyKg ?: return null
        val sets = exercises.flatMap { e -> e.sets.map { e.exerciseId to it } }
        if (sets.isEmpty()) return 0
        val rated = sets.filter { it.second.kind != SetKind.AUFWAERMEN }
        val met = if (rated.isNotEmpty() && rated.map { it.second.rpe }.average() >= 9) {
            6.0
        } else {
            sets.map { (id, _) -> if (data.exercise(id).heavyLegs) 5.0 else 3.5 }.average()
        }
        return (met * body * durationSec / 3600.0).roundToInt()
    }

    fun hiitKcal(bodyKg: Double?, hard: Boolean, durationSec: Long): Int? =
        bodyKg?.let { ((if (hard) 11.0 else 7.0) * it * durationSec / 3600.0).roundToInt() }

    /** Laufen kostet überschlägig 1 kcal je Kilogramm und Kilometer, fast unabhängig vom Tempo. */
    fun runKcal(bodyKg: Double?, km: Double): Int? = bodyKg?.let { (it * km).roundToInt() }

    // ---- Wochenstatistik ----

    data class GroupStat(val group: MuscleGroup, val sets: Int, val volume: Double)

    fun weekSessions(data: AppData, monday: LocalDate): List<Session> =
        data.sessions.filter { monday(date(it.startedAt)) == monday }.sortedByDescending { it.startedAt }

    /** Zählt jeden Arbeitssatz beim Hauptmuskel. */
    fun groupStats(data: AppData, sessions: List<Session>): List<GroupStat> {
        val sets = mutableMapOf<MuscleGroup, Int>()
        val volume = mutableMapOf<MuscleGroup, Double>()
        sessions.filter { !it.skipped }.flatMap { it.exercises }.forEach { e ->
            val done = e.sets.filter { it.kind != SetKind.AUFWAERMEN && !it.failed }
            data.exercise(e.exerciseId).primary.map { it.group }.distinct().forEach { g ->
                sets.merge(g, done.size, Int::plus)
                volume.merge(g, done.sumOf { it.kg * it.reps }, Double::plus)
            }
        }
        return MuscleGroup.entries.map { GroupStat(it, sets[it] ?: 0, volume[it] ?: 0.0) }
    }

    /** Leere Langhantel. */
    private const val BAR_KG = 20.0
    const val DAY_MS = 86_400_000L
}
