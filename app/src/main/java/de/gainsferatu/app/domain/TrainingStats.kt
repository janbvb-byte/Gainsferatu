package de.gainsferatu.app.domain

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.CardKind
import de.gainsferatu.app.data.CoachLevel
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.LoggedSet
import de.gainsferatu.app.data.Metric
import de.gainsferatu.app.data.Muscle
import de.gainsferatu.app.data.RepMax
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.StatCard
import de.gainsferatu.app.data.StatSpan
import de.gainsferatu.app.data.load
import java.time.LocalDate

/** Eine Woche oder ein Monat. [end] gehört nicht mehr dazu. */
data class Slot(val from: LocalDate, val end: LocalDate, val deload: Boolean = false, val month: Boolean = false) {
    operator fun contains(day: LocalDate) = day >= from && day < end
}

/** Wert einer Woche oder eines Monats, null ohne Daten. */
data class SlotValue(val slot: Slot, val value: Double?)

/** Stand am Ende eines Zeitraums und die Änderung seit seinem Beginn. */
data class Progress(val latest: Double, val change: Double?)

data class Totals(val trainings: Int, val sets: Int, val kg: Double, val seconds: Long)

data class MuscleShare(val exercise: Exercise, val counted: Double, val sets: Double, val half: Boolean)

data class RepBest(val reps: Int, val set: LoggedSet, val at: Long)

data class ExerciseBest(val exercise: Exercise, val set: LoggedSet, val max: Double, val at: Long)

/**
 * Kraftwerte für die Statistik. Aufwärmsätze und Fehlversuche zählen nie, Einheiten nur von der Uhr haben keine
 * Sätze und fehlen deshalb.
 */
object TrainingStats {
    private const val HELPER = 0.5
    private const val MAX_WEEKS_STILL = 3

    fun counts(set: LoggedSet) = set.kind != SetKind.AUFWAERMEN && !set.failed

    /** Bewegtes Gewicht: beide Hanteln und beide Seiten. Sekunden sind keine Wiederholungen, Körpergewicht bleibt außen vor. */
    fun moved(exercise: Exercise, log: LoggedExercise): Double =
        if (exercise.timed) 0.0 else log.sets.filter(::counts).sumOf { it.kg * it.reps } * exercise.load.times

    fun moved(data: AppData, session: Session): Double = session.exercises.sumOf { moved(data.exercise(it.exerciseId), it) }

    /** Krafteinheiten mit mindestens einem gewerteten Satz, die älteste zuerst. */
    fun sessions(data: AppData): List<Session> =
        data.sessions.filter { s -> s.kind == SessionKind.KRAFT && !s.skipped && s.exercises.any { e -> e.sets.any(::counts) } }.sortedBy { it.startedAt }

    // ---- Zeiträume ----

    private fun weekCount(span: StatSpan) = when (span) {
        StatSpan.WOCHEN -> 4
        StatSpan.MONATE -> 13
        StatSpan.JAHR -> 52
    }

    fun start(span: StatSpan, today: LocalDate): LocalDate = Rules.monday(today).minusWeeks(weekCount(span) - 1L)

    private fun isDeload(sessions: List<Session>) = sessions.isNotEmpty() && sessions.count { it.deload } * 2 >= sessions.size

    /** Wochen des Zeitraums, die laufende zuletzt. */
    fun weeks(data: AppData, span: StatSpan, today: LocalDate): List<Slot> {
        val byWeek = sessions(data).groupBy { Rules.monday(Rules.date(it.startedAt)) }
        val first = start(span, today)
        return (0 until weekCount(span)).map { first.plusWeeks(it.toLong()) }.map { Slot(it, it.plusWeeks(1), isDeload(byWeek[it].orEmpty())) }
    }

    fun months(today: LocalDate): List<Slot> = (11 downTo 0).map { today.withDayOfMonth(1).minusMonths(it.toLong()) }.map { Slot(it, it.plusMonths(1), month = true) }

    /** Balken im Jahr sind Monate, sonst Wochen. */
    private fun barSlots(data: AppData, span: StatSpan, today: LocalDate) = if (span == StatSpan.JAHR) months(today) else weeks(data, span, today)

    /** Wochen, die in Durchschnitte eingehen: ab dem ersten Training, ohne Deload und ohne die laufende. */
    private fun countedWeeks(data: AppData, weeks: List<Slot>, today: LocalDate): List<Slot> {
        val first = sessions(data).firstOrNull()?.let { Rules.monday(Rules.date(it.startedAt)) } ?: return emptyList()
        return weeks.filter { !it.deload && it.from >= first && today !in it }
    }

    // ---- Übungen ----

    /** Bänder, Körpergewicht ohne Zusatzlast und Übungen auf Zeit haben kein 1RM. */
    fun weighted(data: AppData, id: String): Boolean =
        !data.exercise(id).timed && Rules.past(data, id).let { past ->
            if (past.isEmpty()) !data.exercise(id).weightOptional else past.any { p -> p.log.sets.any { counts(it) && it.kg > 0 } }
        }

    fun metrics(data: AppData, card: StatCard): List<Metric> = when (card.kind) {
        CardKind.UEBUNG -> exerciseMetrics(data, card.ref)
        CardKind.MUSKEL -> listOf(Metric.SAETZE, Metric.VOLUMEN, Metric.TRAININGS, Metric.KRAFT)
        CardKind.MUSKELN -> listOf(Metric.SAETZE, Metric.VOLUMEN, Metric.TRAININGS)
        CardKind.TRAINING, CardKind.TRAININGSWERT -> listOf(Metric.TRAININGS, Metric.SAETZE, Metric.VOLUMEN, Metric.ZEIT)
        else -> emptyList()
    }

    /** Das erste Maß ist das aus den Einstellungen. Steht dort 10RM, wäre das zweite doppelt. */
    fun exerciseMetrics(data: AppData, id: String): List<Metric> =
        if (weighted(data, id)) {
            listOf(Metric.EINS_RM, Metric.ZEHN_RM, Metric.GEWICHT, Metric.VOLUMEN, Metric.SAETZE, Metric.WIEDERHOLUNGEN, Metric.RPE)
                .filter { it != Metric.ZEHN_RM || data.settings.repMax != RepMax.ZEHN }
        } else {
            listOf(Metric.WIEDERHOLUNGEN, Metric.SAETZE, Metric.RPE)
        }

    /** Sätze je Woche werden als Balken gezeigt, alles andere einer Übung als Kurve. */
    fun isBar(kind: CardKind, metric: Metric): Boolean = when (kind) {
        CardKind.UEBUNG -> metric == Metric.SAETZE
        CardKind.MUSKEL -> metric != Metric.KRAFT
        CardKind.KOERPER -> false
        else -> true
    }

    private fun value(exercise: Exercise, log: LoggedExercise, metric: Metric): Double? {
        val sets = log.sets.filter(::counts)
        val best = sets.filter { !it.kind.extra }
        return when (metric) {
            Metric.EINS_RM -> Rules.bestMax(log)
            Metric.ZEHN_RM -> Rules.bestMax(log)?.let(RepMax.ZEHN::of)
            Metric.GEWICHT -> best.maxOfOrNull { it.kg }?.takeIf { it > 0 }
            Metric.VOLUMEN -> moved(exercise, log).takeIf { it > 0 }
            Metric.SAETZE -> sets.size.toDouble().takeIf { it > 0 }
            Metric.WIEDERHOLUNGEN -> best.maxOfOrNull { it.reps }?.toDouble()
            Metric.RPE -> sets.filter { it.kind == SetKind.ARBEIT }.takeIf { it.isNotEmpty() }?.map { it.rpe }?.average()
            else -> null
        }
    }

    /** Je Woche der beste Wert, bei Sätzen die Summe und bei RPE der Schnitt. */
    fun exercise(data: AppData, id: String, metric: Metric, span: StatSpan, today: LocalDate): List<SlotValue> {
        val past = Rules.past(data, id)
        if (metric == Metric.SAETZE) {
            return perWeek(data, span, today) { week -> past.filter { Rules.date(it.session.startedAt) in week }.sumOf { value(data.exercise(id), it.log, metric) ?: 0.0 } }
        }
        val byWeek = past.groupBy { Rules.monday(Rules.date(it.session.startedAt)) }
        return weeks(data, span, today).map { week ->
            val values = byWeek[week.from].orEmpty().mapNotNull { value(data.exercise(id), it.log, metric) }
            SlotValue(week, if (metric == Metric.RPE) values.takeIf { it.isNotEmpty() }?.average() else values.maxOrNull())
        }
    }

    /** Wochenwerte, im Jahr je Monat der Schnitt einer gezählten Woche. */
    private fun perWeek(data: AppData, span: StatSpan, today: LocalDate, sum: (Slot) -> Double): List<SlotValue> {
        val weeks = weeks(data, span, today)
        if (span != StatSpan.JAHR) return weeks.map { SlotValue(it, sum(it).takeIf { v -> v > 0 }) }
        val counted = countedWeeks(data, weeks(data, span, today), today)
        return months(today).map { m ->
            // Eine Woche gehört zu dem Monat, in dem ihr Donnerstag liegt.
            val inside = counted.filter { it.from.plusDays(3) in m }
            SlotValue(m, inside.takeIf { it.isNotEmpty() }?.map(sum)?.average()?.takeIf { it > 0 })
        }
    }

    /** Neuester Wert und Änderung im Zeitraum. Deload-Wochen bleiben außen vor, solange es andere gibt. */
    fun progress(values: List<SlotValue>): Progress? {
        val known = values.filter { it.value != null }
        val normal = known.filter { !it.slot.deload }.ifEmpty { known }
        val latest = normal.lastOrNull()?.value ?: return null
        return Progress(latest, if (normal.size < 2) null else latest - normal.first().value!!)
    }

    /** Je Wiederholungszahl der schwerste geschaffte Satz, bei gleichem Gewicht der erste. */
    fun repBests(data: AppData, id: String): List<RepBest> =
        Rules.past(data, id).reversed()
            .flatMap { p -> p.log.sets.filter { counts(it) && !it.kind.extra && it.kg > 0 && it.reps > 0 }.map { RepBest(it.reps, it, p.session.startedAt) } }
            .groupBy { it.reps }.map { (_, list) -> list.maxBy { it.set.kg } }.sortedBy { it.reps }

    /** Bester Satz je Übung nach 1RM, der jüngste Bestwert zuerst. */
    fun bests(data: AppData): List<ExerciseBest> =
        frequent(data, null).filter { !data.exercise(it).timed }.mapNotNull { id ->
            Rules.past(data, id).reversed()
                .flatMap { p -> p.log.sets.filter { it.kind == SetKind.ARBEIT || it.kind == SetKind.VERSUCH }.mapNotNull { set -> Rules.oneRepMax(set)?.let { ExerciseBest(data.exercise(id), set, it, p.session.startedAt) } } }
                .maxByOrNull { it.max }
        }.sortedByDescending { it.at }

    /** Übungen mit gewerteten Sätzen, die häufigste zuerst, bei Gleichstand Hauptübungen. [since] begrenzt den Blick zurück. */
    fun frequent(data: AppData, since: LocalDate?): List<String> =
        sessions(data).filter { since == null || Rules.date(it.startedAt) >= since }
            .flatMap { s -> s.exercises.filter { e -> e.sets.any(::counts) }.map { it.exerciseId }.distinct() }
            .groupingBy { it }.eachCount().entries
            .sortedWith(compareBy({ -it.value }, { !data.exercise(it.key).main })).map { it.key }

    // ---- Muskeln ----

    /** Der Hauptmuskel bekommt den ganzen Satz, ein Helfer den halben. */
    fun share(exercise: Exercise, muscle: Muscle): Double = when (muscle) {
        in exercise.primary -> 1.0
        in exercise.secondary -> HELPER
        else -> 0.0
    }

    fun muscleSets(data: AppData, sessions: List<Session>): Map<Muscle, Double> {
        val sums = mutableMapOf<Muscle, Double>()
        sessions.filter { !it.skipped }.flatMap { it.exercises }.forEach { e ->
            val exercise = data.exercise(e.exerciseId)
            val sets = e.sets.count(::counts)
            (exercise.primary + exercise.secondary).distinct().forEach { m -> sums.merge(m, sets * share(exercise, m), Double::plus) }
        }
        return sums
    }

    private fun muscleValue(data: AppData, sessions: List<Session>, muscle: Muscle, metric: Metric): Double {
        fun of(e: LoggedExercise) = share(data.exercise(e.exerciseId), muscle)
        return when (metric) {
            Metric.SAETZE -> sessions.sumOf { s -> s.exercises.sumOf { of(it) * it.sets.count(::counts) } }
            Metric.VOLUMEN -> sessions.sumOf { s -> s.exercises.sumOf { e -> of(e) * moved(data.exercise(e.exerciseId), e) } }
            // Ein halber Satz nebenbei ist noch kein Training für den Muskel.
            Metric.TRAININGS -> sessions.count { s -> s.exercises.sumOf { of(it) * it.sets.count(::counts) } >= 1 }.toDouble()
            else -> 0.0
        }
    }

    fun muscle(data: AppData, muscle: Muscle, metric: Metric, span: StatSpan, today: LocalDate): List<SlotValue> {
        if (metric == Metric.KRAFT) return strength(data, muscle, span, today)
        val byWeek = sessions(data).groupBy { Rules.monday(Rules.date(it.startedAt)) }
        return perWeek(data, span, today) { muscleValue(data, byWeek[it.from].orEmpty(), muscle, metric) }
    }

    /** Durchschnitt je Woche ohne Deload und ohne die laufende. Gibt es noch keine volle Woche, zählt die laufende. */
    fun muscleMeans(data: AppData, metric: Metric, span: StatSpan, today: LocalDate): Map<Muscle, Double> {
        val counted = countedWeeks(data, weeks(data, span, today), today)
        if (counted.isEmpty()) return muscleWeek(data, metric, today)
        val byWeek = sessions(data).groupBy { Rules.monday(Rules.date(it.startedAt)) }
        val lists = counted.map { byWeek[it.from].orEmpty() }
        return Muscle.entries.associateWith { m -> lists.map { muscleValue(data, it, m, metric) }.average() }
    }

    /** Nur die laufende Woche. */
    fun muscleWeek(data: AppData, metric: Metric, today: LocalDate): Map<Muscle, Double> {
        val monday = Rules.monday(today)
        val week = sessions(data).filter { Rules.date(it.startedAt) >= monday }
        return Muscle.entries.associateWith { muscleValue(data, week, it, metric) }
    }

    /** Mittlere Änderung des 1RM in Prozent über alle Übungen mit diesem Hauptmuskel, gemessen am Beginn des Zeitraums. */
    private fun strength(data: AppData, muscle: Muscle, span: StatSpan, today: LocalDate): List<SlotValue> {
        val curves = frequent(data, start(span, today)).filter { muscle in data.exercise(it).primary && weighted(data, it) }
            .map { exercise(data, it, Metric.EINS_RM, span, today) }
        val base = curves.map { c -> (c.firstOrNull { it.value != null && !it.slot.deload } ?: c.firstOrNull { it.value != null })?.value }
        val last = arrayOfNulls<Double>(curves.size)
        return weeks(data, span, today).mapIndexed { i, week ->
            val trained = curves.any { it[i].value != null }
            curves.forEachIndexed { n, c ->
                val start = base[n]
                val v = c[i].value
                if (start != null && v != null) last[n] = (v / start - 1) * 100
            }
            SlotValue(week, last.filterNotNull().takeIf { trained && it.isNotEmpty() }?.average())
        }
    }

    /** Übungen eines Muskels mit ihren Sätzen je Woche, die wichtigste zuerst. */
    fun muscleShares(data: AppData, muscle: Muscle, span: StatSpan, today: LocalDate): List<MuscleShare> {
        val counted = countedWeeks(data, weeks(data, span, today), today).ifEmpty { listOf(Rules.monday(today).let { Slot(it, it.plusWeeks(1)) }) }
        val sets = mutableMapOf<String, Int>()
        sessions(data).filter { s -> counted.any { Rules.date(s.startedAt) in it } }.flatMap { it.exercises }
            .forEach { e -> sets.merge(e.exerciseId, e.sets.count(::counts), Int::plus) }
        return sets.mapNotNull { (id, n) ->
            val exercise = data.exercise(id)
            val share = share(exercise, muscle)
            val perWeek = n.toDouble() / counted.size
            if (share == 0.0 || n == 0) null else MuscleShare(exercise, perWeek * share, perWeek, share < 1)
        }.sortedByDescending { it.counted }
    }

    // ---- Training gesamt ----

    private fun totals(data: AppData, sessions: List<Session>) =
        Totals(sessions.size, sessions.sumOf { s -> s.exercises.sumOf { it.sets.count(::counts) } }, sessions.sumOf { moved(data, it) }, sessions.sumOf { it.durationSec })

    private fun totalsFrom(span: StatSpan, today: LocalDate) = if (span == StatSpan.JAHR) months(today).first().from else start(span, today)

    fun totals(data: AppData, span: StatSpan, today: LocalDate): Totals {
        val from = totalsFrom(span, today)
        return totals(data, sessions(data).filter { Rules.date(it.startedAt) >= from })
    }

    /** Der gleich lange Zeitraum direkt davor. Null, wenn der Verlauf ihn nicht ganz abdeckt. */
    fun totalsBefore(data: AppData, span: StatSpan, today: LocalDate): Totals? {
        val from = totalsFrom(span, today)
        val before = from.minusDays(today.toEpochDay() - from.toEpochDay() + 1)
        val all = sessions(data)
        // Der Anfang darf eine Woche fehlen: Nicht jeder Zeitraum beginnt mit einem Trainingstag.
        if (all.isEmpty() || Rules.date(all.first().startedAt) > before.plusDays(6)) return null
        return totals(data, all.filter { Rules.date(it.startedAt).let { d -> d >= before && d < from } }).takeIf { it.trainings > 0 }
    }

    fun training(data: AppData, metric: Metric, span: StatSpan, today: LocalDate): List<SlotValue> {
        val all = sessions(data)
        return barSlots(data, span, today).map { slot ->
            val t = totals(data, all.filter { Rules.date(it.startedAt) in slot })
            SlotValue(slot, metric(t, metric).takeIf { it > 0 })
        }
    }

    fun metric(t: Totals, metric: Metric): Double = when (metric) {
        Metric.SAETZE -> t.sets.toDouble()
        Metric.VOLUMEN -> t.kg
        Metric.ZEIT -> t.seconds / 3600.0
        else -> t.trainings.toDouble()
    }

    // ---- Karten ----

    fun startCards(data: AppData, today: LocalDate): List<StatCard> {
        fun fixed(kind: CardKind, metric: Metric = Metric.SAETZE) = StatCard(kind.name, kind, metric)
        val top = frequent(data, start(StatSpan.WOCHEN, today)).take(2)
        return listOf(fixed(CardKind.TRAINING, Metric.TRAININGS), fixed(CardKind.ZYKLUS), fixed(CardKind.MUSKELN)) +
            top.map { StatCard("${CardKind.UEBUNG}-$it", CardKind.UEBUNG, exerciseMetrics(data, it).first(), it) } +
            listOf(fixed(CardKind.BESTWERTE), fixed(CardKind.WOCHE))
    }

    fun cards(data: AppData, today: LocalDate): List<StatCard> = data.settings.statCards ?: startCards(data, today)

    // ---- Tipp ----

    /** Hauptübung, deren 1RM seit mindestens drei gezählten Wochen nicht mehr steigt: Name, Wochen, Wert. */
    fun stuck(data: AppData, today: LocalDate): Triple<Exercise, Int, Double>? {
        if (data.settings.coach == CoachLevel.GEWICHTE) return null
        val active = frequent(data, today.minusDays(13)).toSet()
        return frequent(data, today.minusDays(55)).filter { it in active && data.exercise(it).main && weighted(data, it) }.mapNotNull { id ->
            val values = exercise(data, id, Metric.EINS_RM, StatSpan.JAHR, today).filter { !it.slot.deload }.mapNotNull { it.value }
            if (values.isEmpty()) return@mapNotNull null
            val best = values.max()
            // Wer gerade schwächer ist, steht nicht, sondern fällt. Darum kümmert sich der Deload-Hinweis.
            if (values.last() < best * 0.97) return@mapNotNull null
            val still = values.size - 1 - values.indexOfFirst { it >= best - 0.01 }
            if (still < MAX_WEEKS_STILL) null else Triple(data.exercise(id), still, best)
        }.maxByOrNull { it.second }
    }
}
