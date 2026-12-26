package de.gainsferatu.app.domain

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Cycle
import de.gainsferatu.app.data.CycleDay
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SetKind
import java.time.LocalDate

/** Eine Zykluswoche. Die Werte sind null, solange nichts trainiert ist. */
data class CycleWeek(val number: Int, val deload: Boolean, val current: Boolean, val sets: Int?, val tons: Double?, val rpe: Double?)

data class CycleGoal(
    val trainings: Int,
    val trainingsGoal: Int,
    val sets: Int,
    val setsGoal: Int,
    /** Sätze mit einer Wiederholungszahl aus dem geplanten Bereich, von [rated]. */
    val inRange: Int,
    val rated: Int,
    /** Gesetzt, wenn das Soll erst mitten im Zyklus bekannt wurde. */
    val since: LocalDate?,
) {
    val percent: Int get() = if (setsGoal == 0) 0 else Math.round(sets * 100f / setsGoal)
}

/** 1RM einer Übung im Vergleich zum Zyklus davor. */
data class CycleMax(val exercise: Exercise, val before: Double, val now: Double)

data class CycleView(val number: Int, val loadWeeks: Int, val week: Int?, val weeks: List<CycleWeek>, val goal: CycleGoal?, val maxima: List<CycleMax>)

object CycleStats {
    private class Range(val start: LocalDate, val end: LocalDate, val loadWeeks: Int, val stored: Cycle?)

    /** So viele Tage darf ein Zyklus durch einen verschobenen Deload länger werden. */
    private const val LATER = 14L

    private fun length(loadWeeks: Int) = (loadWeeks + 1) * 7L

    /** Hält das Soll fest, sobald ein neuer Zyklus läuft. Ein verschobener Zyklus bleibt derselbe. */
    fun remember(data: AppData, today: LocalDate): AppData {
        val plan = data.standardPlan ?: return data
        if (plan.cycleStart == null || plan.days.isEmpty()) return data
        val monday = Rules.monday(today)
        val week = Rules.weekIndex(plan, today)
        val start = monday.toEpochDay() - 7L * week
        val last = data.cycles.filter { it.planId == plan.id }.maxByOrNull { it.start }
        // Woche 1 beginnt immer einen neuen Zyklus. Sonst gilt der gespeicherte, bis er länger als geplant vorbei ist.
        if (last != null && (last.start == start || (week > 0 && start < last.start + length(last.loadWeeks)))) return data
        val running = TrainingStats.sessions(data).any { s -> s.planId == plan.id && Rules.date(s.startedAt).let { it.toEpochDay() >= start && it < monday } }
        val days = plan.days.map { d -> CycleDay(d.id, d.items.sumOf { it.sets }, d.items.sumOf { Rules.deloadSets(it.sets, data.settings) }) }
        return data.copy(cycles = data.cycles + Cycle(plan.id, start, plan.loadWeeks, days, if (running) monday.toEpochDay() else start))
    }

    /** Zyklen des Plans, der älteste zuerst. Vor dem ersten gespeicherten wird in gleichen Schritten zurückgerechnet. */
    private fun ranges(data: AppData, plan: Plan, sessions: List<Session>, today: LocalDate): List<Range> {
        if (plan.cycleStart == null) return emptyList()
        val stored = data.cycles.filter { it.planId == plan.id }.sortedBy { it.start }
        val now = Rules.monday(today).minusWeeks(Rules.weekIndex(plan, today).toLong())
        val known = stored.mapIndexed { i, c ->
            val next = stored.getOrNull(i + 1)?.start
            val planned = c.start + length(c.loadWeeks)
            val end = when {
                // Ein verschobener Deload verlängert den Zyklus, eine lange Trainingspause nicht.
                next != null -> if (next <= planned + LATER) next else planned
                // Der laufende Zyklus endet so, wie der Plan jetzt steht.
                now.toEpochDay() < planned -> (now.toEpochDay() + length(plan.loadWeeks)).coerceAtLeast(c.start + 7)
                else -> planned
            }
            Range(LocalDate.ofEpochDay(c.start), LocalDate.ofEpochDay(end), c.loadWeeks, c)
        }
        val list = known.toMutableList()
        if (list.none { today >= it.start && today < it.end }) list += Range(now, now.plusDays(length(plan.loadWeeks)), plan.loadWeeks, null)
        val first = sessions.firstOrNull()?.let { Rules.date(it.startedAt) } ?: return list
        while (list.first().start > first) list.add(0, list.first().start.let { Range(it.minusDays(length(plan.loadWeeks)), it, plan.loadWeeks, null) })
        return list.filter { r -> today < r.end || sessions.any { inside(it, r) } }
    }

    private fun inside(s: Session, r: Range) = Rules.date(s.startedAt).let { it >= r.start && it < r.end }

    fun all(data: AppData, today: LocalDate): List<CycleView> {
        val plan = data.standardPlan ?: return emptyList()
        val sessions = TrainingStats.sessions(data).filter { it.planId == plan.id }
        val ranges = ranges(data, plan, sessions, today)
        return ranges.mapIndexed { i, r ->
            val inside = sessions.filter { inside(it, r) }
            val running = today >= r.start && today < r.end
            CycleView(
                i + 1,
                r.loadWeeks,
                if (running) Rules.weekIndex(plan, today) else null,
                weeks(plan, r, inside, today),
                r.stored?.let { goal(it, r, inside, today) },
                ranges.getOrNull(i - 1)?.let { before -> maxima(data, sessions.filter { inside(it, before) }, inside) }.orEmpty(),
            )
        }
    }

    private fun weeks(plan: Plan, r: Range, sessions: List<Session>, today: LocalDate): List<CycleWeek> {
        var number = 0
        val count = ((r.end.toEpochDay() - r.start.toEpochDay()) / 7).toInt()
        return (0 until count).map { i ->
            val monday = r.start.plusWeeks(i.toLong())
            val list = sessions.filter { Rules.monday(Rules.date(it.startedAt)) == monday }
            val ahead = monday >= Rules.monday(today)
            val deload = if (list.isEmpty()) (if (ahead) Rules.isDeloadWeek(plan, monday) else i == count - 1 && count > r.loadWeeks) else list.count { it.deload } * 2 >= list.size
            if (!deload) number++
            val sets = list.flatMap { it.exercises }.flatMap { it.sets }.filter(TrainingStats::counts)
            CycleWeek(
                number, deload, today >= monday && today < monday.plusWeeks(1),
                sets.size.takeIf { it > 0 },
                sets.sumOf { it.kg * it.reps }.takeIf { it > 0 }?.div(1000),
                sets.filter { it.kind == SetKind.ARBEIT }.takeIf { it.isNotEmpty() }?.map { it.rpe }?.average(),
            )
        }
    }

    /** Vergangene Wochen zählen mit dem vollen Soll, die laufende nur mit den schon trainierten Tagen. */
    private fun goal(c: Cycle, r: Range, sessions: List<Session>, today: LocalDate): CycleGoal? {
        val from = LocalDate.ofEpochDay(c.from)
        val done = sessions.filter { Rules.date(it.startedAt) >= from }
        var trainings = 0
        var sets = 0
        var monday = from
        while (monday < r.end && monday <= today) {
            val week = done.filter { Rules.monday(Rules.date(it.startedAt)) == monday }
            val deload = if (week.isEmpty()) monday.toEpochDay() - c.start >= c.loadWeeks * 7L else week.count { it.deload } * 2 >= week.size
            fun planned(d: CycleDay) = if (deload) d.deloadSets else d.sets
            if (today < monday.plusWeeks(1)) {
                val ids = week.map { it.dayId }
                trainings += minOf(week.size, c.days.size)
                sets += c.days.filter { it.id in ids }.sumOf(::planned)
            } else {
                trainings += c.days.size
                sets += c.days.sumOf(::planned)
            }
            monday = monday.plusWeeks(1)
        }
        if (sets == 0 || trainings == 0) return null
        val logs = done.flatMap { it.exercises }
        val rated = logs.filter { !it.maxAttempt }.flatMap { e -> e.workSets.map { it.reps in e.repMin..e.repMax } }
        return CycleGoal(
            done.size, trainings, logs.sumOf { it.sets.count(TrainingStats::counts) }, sets, rated.count { it }, rated.size,
            from.takeIf { c.from > c.start },
        )
    }

    private fun maxima(data: AppData, before: List<Session>, now: List<Session>): List<CycleMax> {
        fun best(list: List<Session>) = list.flatMap { it.exercises }.filter { !data.exercise(it.exerciseId).timed }
            .groupBy { it.exerciseId }.mapNotNull { (id, logs) -> logs.mapNotNull(Rules::bestMax).maxOrNull()?.let { id to it } }.toMap()
        val old = best(before)
        return best(now).mapNotNull { (id, max) -> old[id]?.let { CycleMax(data.exercise(id), it, max) } }.sortedBy { !it.exercise.main }
    }
}
