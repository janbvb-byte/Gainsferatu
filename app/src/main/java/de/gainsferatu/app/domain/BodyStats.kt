package de.gainsferatu.app.domain

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.CoachLevel
import de.gainsferatu.app.data.DayStat
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

data class SleepNight(val start: Long, val end: Long, val asleepMin: Int)

object Sleep {
    /** Ordnet Schlaf dem Tag des Aufwachens zu. Haben zwei Apps dieselbe Nacht aufgezeichnet, zählt die längere. */
    fun perDay(nights: List<SleepNight>, zone: ZoneId = ZoneId.systemDefault()): Map<Long, List<SleepNight>> {
        val chosen = mutableListOf<SleepNight>()
        nights.filter { it.asleepMin > 0 }.sortedByDescending { it.asleepMin }.forEach { n ->
            if (chosen.none { it.start < n.end && n.start < it.end }) chosen += n
        }
        return chosen.groupBy { Rules.date(it.end, zone).toEpochDay() }
    }
}

/** Verbrauch eines Tages oder der Schnitt mehrerer Tage. */
data class Energy(
    /** Alles zusammen, null wenn nur das Training bekannt ist. */
    val total: Int?,
    val training: Int,
    /** Null, wenn Gewicht und Messung fehlen. Dann lässt sich der Rest nicht aufteilen. */
    val basal: Int?,
) {
    /** Was nach Training und Grundumsatz bleibt. */
    val everyday: Int? get() = if (total == null || basal == null) null else total - training - basal
    val sum: Int get() = total ?: training
}

/** Ein Balken im Verlauf: ein Tag oder ein Monat. */
data class EnergyBar(val from: LocalDate, val month: Boolean, val energy: Energy?)

object EnergyStats {
    /** Faustwert je Kilogramm und Tag, wenn der Fettanteil fehlt. */
    private const val KCAL_PER_KG = 22.0

    /** Grundumsatz aus Gewicht und Fettanteil (Katch-McArdle), ohne Fettanteil überschlagen. */
    fun basalFormula(kg: Double, fatPct: Double?): Int =
        (if (fatPct != null) 370 + 21.6 * kg * (1 - fatPct / 100) else KCAL_PER_KG * kg).roundToInt()

    /** Bis zum Tag bekannter Wert, sonst der erste danach. */
    private fun valueAt(data: AppData, day: LocalDate, value: (Measurement) -> Double?): Double? {
        val known = data.measurements.filter { value(it) != null }.sortedBy { it.at }
        return (known.lastOrNull { Rules.date(it.at) <= day } ?: known.firstOrNull())?.let(value)
    }

    private fun basal(data: AppData, day: LocalDate, stat: DayStat?): Int? =
        stat?.basal ?: valueAt(data, day) { it.kg }?.let { basalFormula(it, valueAt(data, day) { m -> m.fatPct }) }

    /** [dayShare] ist der Teil des Tages, der schon vorbei ist. Nur so viel Grundumsatz ist bisher angefallen. */
    fun day(data: AppData, day: LocalDate, dayShare: Double = 1.0): Energy? {
        val stat = data.days.firstOrNull { it.day == day.toEpochDay() }
        val burned = data.sessions.filter { !it.skipped && Rules.date(it.startedAt) == day }.sumOf { it.kcal ?: 0 }
        val total = stat?.kcal
        if (total == null) return if (burned > 0) Energy(null, burned, null) else null
        val training = burned.coerceAtMost(total)
        val basal = basal(data, day, stat)?.let { (it * dayShare).roundToInt().coerceAtMost(total - training) }
        return Energy(total, training, basal)
    }

    /** Mittel der Tage mit Gesamtwert. */
    fun average(days: List<Energy>): Energy? {
        val full = days.filter { it.total != null }
        if (full.isEmpty()) return null
        val basal = full.mapNotNull { it.basal }
        return Energy(
            total = full.map { it.sum }.average().roundToInt(),
            training = full.map { it.training }.average().roundToInt(),
            basal = if (basal.size == full.size) basal.average().roundToInt() else null,
        )
    }

    fun dayShare(now: Long, zone: ZoneId = ZoneId.systemDefault()): Double {
        val start = Rules.date(now, zone).atStartOfDay(zone).toInstant().toEpochMilli()
        return ((now - start).toDouble() / Rules.DAY_MS).coerceIn(0.0, 1.0)
    }

    /** Die letzten [count] Tage, heute zuletzt. */
    fun days(data: AppData, count: Int, now: Long): List<EnergyBar> {
        val today = Rules.date(now)
        return (count - 1 downTo 0).map { back ->
            val day = today.minusDays(back.toLong())
            EnergyBar(day, false, day(data, day, if (back == 0) dayShare(now) else 1.0))
        }
    }

    /** Die letzten zwölf Monate, je Monat der Schnitt eines Tages. Heute fehlt, weil der Tag noch läuft. */
    fun months(data: AppData, now: Long): List<EnergyBar> {
        val today = Rules.date(now)
        val known = data.days.map { it.day }.toSet()
        return (11 downTo 0).map { back ->
            val first = today.withDayOfMonth(1).minusMonths(back.toLong())
            val days = (0 until first.lengthOfMonth()).map { first.plusDays(it.toLong()) }.filter { it < today && it.toEpochDay() in known }
            EnergyBar(first, true, average(days.mapNotNull { day(data, it) }))
        }
    }

    /** Durchschnitt pro Tag über einen Zeitraum, ohne heute. */
    fun average(data: AppData, count: Int, now: Long): Energy? = average(days(data, count, now).dropLast(1).mapNotNull { it.energy })
}

/** Sportart für Symbole, Filter und Ziele. [label] steht in der App. */
data class Sport(val group: Group, val label: String) {
    enum class Group { KRAFT, HIIT, LAUFEN, ANDERE }
}

object SportStats {
    const val ENDURANCE_GOAL = 150
    const val STRENGTH_GOAL = 2

    private val strength = setOf("Krafttraining", "Eigengewichtstraining")
    private val calm = setOf("Yoga", "Pilates", "Dehnen", "Golf")

    fun sport(s: Session): Sport = when {
        s.kind == SessionKind.KRAFT || s.title in strength -> Sport(Sport.Group.KRAFT, "Kraft")
        s.kind == SessionKind.LAUF -> Sport(Sport.Group.LAUFEN, "Laufen")
        s.kind == SessionKind.HIIT || s.title.contains("HIIT", ignoreCase = true) || s.title == "Zirkeltraining" -> Sport(Sport.Group.HIIT, s.title)
        else -> Sport(Sport.Group.ANDERE, s.title)
    }

    /** Einheiten der letzten [days] Tage, heute zählt mit. */
    fun recent(data: AppData, days: Int, now: Long): List<Session> {
        val first = Rules.date(now).minusDays(days - 1L)
        return data.sessions.filter { !it.skipped && Rules.date(it.startedAt) >= first }.sortedByDescending { it.startedAt }
    }

    /** Ausdauerminuten nach der Empfehlung der WHO. Anstrengende Minuten zählen doppelt. */
    fun enduranceMinutes(sessions: List<Session>): Int = (
        sessions.sumOf { s ->
            val sport = sport(s)
            when {
                sport.group == Sport.Group.KRAFT || s.title in calm -> 0L
                sport.group == Sport.Group.HIIT -> 2 * s.durationSec
                else -> s.durationSec
            }
        } / 60
        ).toInt()

    fun strengthDays(sessions: List<Session>): Int =
        sessions.filter { sport(it).group == Sport.Group.KRAFT }.map { Rules.date(it.startedAt) }.distinct().size

    /** Kalorien je Sportart, die größte zuerst. */
    fun kcalBySport(sessions: List<Session>): List<Pair<Sport, Int>> =
        sessions.groupBy(::sport).mapValues { (_, list) -> list.sumOf { it.kcal ?: 0 } }.filterValues { it > 0 }.toList().sortedByDescending { it.second }
}

data class TrendPoint(val day: Long, val value: Double)

object BodyTrend {
    /** Weniger Messungen ergeben noch keinen Trend. */
    const val MIN_VALUES = 7
    private const val WEIGHT_OF_NEW = 0.1

    /** Ein Wert je Tag, der letzte zählt. */
    fun daily(measurements: List<Measurement>, value: (Measurement) -> Double?): List<TrendPoint> =
        measurements.filter { value(it) != null }.sortedBy { it.at }
            .associate { Rules.date(it.at).toEpochDay() to value(it)!! }
            .map { (day, v) -> TrendPoint(day, v) }

    /** Gleitender Trend: Jeder neue Tag zählt 10 %, Lücken sind gerade verbunden. */
    fun trend(points: List<TrendPoint>): List<TrendPoint> {
        if (points.size < MIN_VALUES) return emptyList()
        val filled = points.zipWithNext().flatMap { (a, b) ->
            (a.day until b.day).map { day -> TrendPoint(day, a.value + (b.value - a.value) * (day - a.day) / (b.day - a.day)) }
        } + points.last()
        var level = filled.first().value
        return filled.map { p ->
            level += WEIGHT_OF_NEW * (p.value - level)
            TrendPoint(p.day, level)
        }
    }

    /** Änderung pro Woche aus den letzten vier Wochen des Trends. */
    fun perWeek(trend: List<TrendPoint>): Double? {
        val last = trend.lastOrNull() ?: return null
        val first = trend.first { it.day >= last.day - 28 }
        return if (last.day - first.day < 7) null else (last.value - first.value) / (last.day - first.day) * 7
    }

    /** Änderung seit dem Beginn des Zeitraums: neuester Wert gegen den letzten davor, sonst gegen den ersten darin. */
    fun change(points: List<TrendPoint>, days: Int, today: Long): Double? {
        val last = points.lastOrNull() ?: return null
        val start = today - days
        val first = points.lastOrNull { it.day <= start } ?: points.first()
        return if (first.day == last.day) null else last.value - first.value
    }

    /** Vergleicht bei täglichen Werten die letzten sieben mit den ersten sieben des Zeitraums. */
    fun weekChange(values: List<Double>): Double? = if (values.size < 14) null else values.takeLast(7).average() - values.take(7).average()
}

/** Was Gainsferatu auf der Körper-Seite sagt: eine Feststellung und ein Rat. */
object BodyTip {
    fun of(data: AppData, now: Long): Pair<String, String>? {
        if (data.bodyKg == null) return "Trag dein Gewicht ein." to "Dann schätze ich auch, was dein Training verbrennt."
        if (data.settings.coach == CoachLevel.GEWICHTE) return null
        val today = Rules.date(now).toEpochDay()
        val fat = BodyTrend.change(BodyTrend.daily(data.measurements) { it.fatPct }, 30, today) ?: 0.0
        val muscle = BodyTrend.change(BodyTrend.daily(data.measurements) { it.muscleKg }, 30, today) ?: 0.0
        val week = SportStats.recent(data, 7, now)
        val missing = SportStats.ENDURANCE_GOAL - SportStats.enduranceMinutes(week)
        val strong = SportStats.strengthDays(week) >= SportStats.STRENGTH_GOAL
        return when {
            fat <= -0.3 && muscle >= 0.1 -> "Weniger Fett, mehr Muskeln." to "Genau so weiter."
            strong && missing <= 0 -> "Kraft und Ausdauer: beide Ziele geschafft." to "Jetzt gut schlafen, dann wächst du."
            fat <= -0.3 -> "Dein Fettanteil sinkt." to "Trainier weiter schwer, dann bleiben die Muskeln."
            strong -> "Die Kraft sitzt." to "Für die Ausdauer fehlen noch $missing Minuten. HIIT zählt doppelt."
            else -> null
        }
    }
}

/** Schritte eines Tages oder der Tagesschnitt eines Monats. */
data class StepBar(val from: LocalDate, val month: Boolean, val steps: Int?)

object StepStats {
    private fun byDay(data: AppData): Map<Long, Int> = data.days.mapNotNull { d -> d.steps?.let { d.day to it } }.toMap()

    fun days(data: AppData, count: Int, now: Long): List<StepBar> {
        val steps = byDay(data)
        val today = Rules.date(now)
        return (count - 1 downTo 0).map { today.minusDays(it.toLong()) }.map { StepBar(it, false, steps[it.toEpochDay()]) }
    }

    /** Zwölf Monate mit dem Schnitt je Tag. Heute zählt nicht, der Tag läuft noch. */
    fun months(data: AppData, now: Long): List<StepBar> {
        val steps = byDay(data)
        val today = Rules.date(now)
        return (11 downTo 0).map { back ->
            val first = today.withDayOfMonth(1).minusMonths(back.toLong())
            val values = (first.toEpochDay() until minOf(first.plusMonths(1).toEpochDay(), today.toEpochDay())).mapNotNull(steps::get)
            StepBar(first, true, values.takeIf { it.isNotEmpty() }?.average()?.roundToInt())
        }
    }

    /** Volle Tage des Zeitraums ohne heute, [shift] Zeiträume früher. */
    fun full(data: AppData, count: Int, now: Long, shift: Int = 0): List<Pair<LocalDate, Int>> {
        val end = Rules.date(now).toEpochDay() - shift.toLong() * count
        return byDay(data).filterKeys { it in end - count until end }.toSortedMap().map { (day, steps) -> LocalDate.ofEpochDay(day) to steps }
    }

    /** Schnitt je Wochentag, Montag zuerst. */
    fun byWeekday(days: List<Pair<LocalDate, Int>>): List<Int?> =
        (1..7).map { d -> days.filter { it.first.dayOfWeek.value == d }.map { it.second }.takeIf { it.isNotEmpty() }?.average()?.roundToInt() }
}
