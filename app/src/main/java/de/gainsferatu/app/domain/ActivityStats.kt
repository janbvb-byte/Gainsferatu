package de.gainsferatu.app.domain

import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.Activity
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.StatSpan
import de.gainsferatu.app.data.Template
import java.time.LocalDate

enum class ActivityMetric(val label: String) {
    STRECKE("Strecke"),
    ANSTIEG("Anstieg"),
    GESCHAFFT("Geschafft"),
    ZEIT("Zeit"),
    EINHEITEN("Einheiten"),
    KALORIEN("Kalorien"),
    TEMPO("Tempo"),
}

/** Summe über Einheiten. */
data class ActivitySum(val count: Int, val seconds: Long, val kcal: Int, val km: Double, val ascent: Int, val climbs: Int)

data class ActivityShare(val activity: Activity, val sum: ActivitySum)

/** Statistik über alle Trainings, zusammen und nach Art. */
object ActivityStats {
    fun sum(list: List<Session>) = ActivitySum(
        list.size, list.sumOf { it.durationSec }, list.sumOf { it.kcal ?: 0 }, list.sumOf { it.distanceKm ?: 0.0 },
        list.sumOf { it.ascentM ?: 0 }, list.sumOf { s -> s.climbs.count { it.done } },
    )

    fun slots(span: StatSpan, today: LocalDate): List<Slot> = if (span == StatSpan.JAHR) {
        TrainingStats.months(today)
    } else {
        val first = TrainingStats.start(span, today)
        generateSequence(first) { it.plusWeeks(1) }.takeWhile { it <= today }.map { Slot(it, it.plusWeeks(1)) }.toList()
    }

    /** Einheiten des Zeitraums, die neueste zuerst. Ohne [activity] alle. */
    fun sessions(data: AppData, span: StatSpan, today: LocalDate, activity: String? = null): List<Session> {
        val from = slots(span, today).first().from
        return data.sessions.filter { !it.skipped && Rules.date(it.startedAt) >= from && (activity == null || Activities.of(it).id == activity) }
            .sortedByDescending { it.startedAt }
    }

    fun shares(sessions: List<Session>): List<ActivityShare> =
        sessions.groupBy { Activities.of(it).id }.values.map { ActivityShare(Activities.of(it.first()), sum(it)) }
            .sortedWith(compareByDescending<ActivityShare> { it.sum.seconds }.thenBy { it.activity.name })

    fun metrics(activity: Activity, sessions: List<Session>): List<ActivityMetric> = ActivityMetric.entries.filter { m ->
        when (m) {
            ActivityMetric.STRECKE, ActivityMetric.TEMPO -> sessions.any { (it.distanceKm ?: 0.0) > 0 }
            ActivityMetric.ANSTIEG -> sessions.any { (it.ascentM ?: 0) > 0 }
            ActivityMetric.GESCHAFFT -> activity.template == Template.KLETTERN
            else -> true
        }
    }

    /** Tempo in km/h nur aus Einheiten mit Strecke. */
    fun kmh(sessions: List<Session>): Double? {
        val far = sessions.filter { (it.distanceKm ?: 0.0) > 0 && it.durationSec > 0 }
        return if (far.isEmpty()) null else far.sumOf { it.distanceKm!! } / far.sumOf { it.durationSec } * 3600
    }

    fun value(sessions: List<Session>, metric: ActivityMetric): Double? {
        if (sessions.isEmpty()) return null
        val s = sum(sessions)
        return when (metric) {
            ActivityMetric.STRECKE -> s.km
            ActivityMetric.ANSTIEG -> s.ascent.toDouble()
            ActivityMetric.GESCHAFFT -> s.climbs.toDouble()
            ActivityMetric.ZEIT -> s.seconds / 3600.0
            ActivityMetric.EINHEITEN -> s.count.toDouble()
            ActivityMetric.KALORIEN -> s.kcal.toDouble()
            ActivityMetric.TEMPO -> kmh(sessions)
        }?.takeIf { it > 0 }
    }

    fun course(sessions: List<Session>, metric: ActivityMetric, span: StatSpan, today: LocalDate): List<SlotValue> =
        slots(span, today).map { slot -> SlotValue(slot, value(sessions.filter { Rules.date(it.startedAt) in slot }, metric)) }
}
