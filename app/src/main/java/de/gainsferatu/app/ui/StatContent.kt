package de.gainsferatu.app.ui

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.CardKind
import de.gainsferatu.app.data.Metric
import de.gainsferatu.app.data.Muscle
import de.gainsferatu.app.data.label
import de.gainsferatu.app.data.StatCard
import de.gainsferatu.app.data.StatSpan
import de.gainsferatu.app.domain.BodyTrend
import de.gainsferatu.app.domain.SlotValue
import de.gainsferatu.app.domain.Totals
import de.gainsferatu.app.domain.TrainingStats
import de.gainsferatu.app.domain.TrendPoint
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** Werte der Seite Körper, die eine eigene Karte bekommen können. */
enum class BodyValue(val label: String, val unit: String, val screen: Screen, val points: (AppData) -> List<TrendPoint>) {
    GEWICHT(BodyMetric.GEWICHT),
    MUSKELN(BodyMetric.MUSKELN),
    FETT(BodyMetric.FETT),
    WASSER(BodyMetric.WASSER),
    BAUCH(BodyMetric.BAUCH),
    BRUST(BodyMetric.BRUST),
    OBERARM(BodyMetric.OBERARM),
    OBERSCHENKEL(BodyMetric.OBERSCHENKEL),
    SCHRITTE("Schritte", "am Tag", Screen.Steps, { d -> d.days.mapNotNull { s -> s.steps?.let { TrendPoint(s.day, it.toDouble()) } } }),
    VERBRAUCH("Verbrauch", "kcal am Tag", Screen.Energy, { d -> d.days.mapNotNull { s -> s.kcal?.let { TrendPoint(s.day, it.toDouble()) } } }),
    SCHLAF("Schlaf", "h", Screen.BodyData, { d -> d.days.mapNotNull { s -> s.sleepMin?.let { TrendPoint(s.day, it / 60.0) } } }),
    PULS("Puls im Schlaf", "", Screen.BodyData, { d -> d.days.mapNotNull { s -> s.sleepPulse?.let { TrendPoint(s.day, it.toDouble()) } } }),
    VO2MAX("VO2max", "", Screen.BodyData, { d -> d.days.mapNotNull { s -> s.vo2max?.let { TrendPoint(s.day, it) } } }),
    ;

    constructor(m: BodyMetric) : this(m.label, m.unit, Screen.BodyData, { BodyTrend.daily(it.measurements, m.value) })

    companion object {
        fun of(ref: String) = entries.firstOrNull { it.name == ref } ?: GEWICHT
    }
}

/** Alles, was eine Karte oder Detailseite zu einer Kennzahl zeigt. */
class StatContent(
    val title: String,
    val metric: String,
    val values: List<SlotValue>,
    val bars: Boolean,
    /** Mit Zielbereich von 10 bis 20 Sätzen. */
    val goal: Boolean,
    /** Null, wenn es im Zeitraum nichts gibt. */
    val headline: String?,
    val unit: String,
    val change: String,
    val text: (Double) -> String,
) {
    /** Name für die Liste der Karten und die Sprachausgabe. */
    val full: String get() = if (metric.isEmpty()) title else "$title, $metric"
}

internal fun metricText(metric: Metric, value: Double): String = when (metric) {
    Metric.VOLUMEN -> thousands(value)
    Metric.SAETZE, Metric.WIEDERHOLUNGEN, Metric.TRAININGS -> "${value.roundToInt()}"
    Metric.KRAFT -> signed(value).ifEmpty { "0" }
    else -> oneDigit(value)
}

private fun metricUnit(metric: Metric) = when (metric) {
    Metric.EINS_RM, Metric.ZEHN_RM, Metric.GEWICHT, Metric.VOLUMEN -> "kg"
    Metric.KRAFT -> "%"
    Metric.ZEIT -> "h"
    else -> ""
}

/** Änderung mit Vorzeichen, leer wenn sie gerundet null ist. */
internal fun changeText(change: Double?, text: (Double) -> String): String {
    val size = text(abs(change ?: return ""))
    return if (size == "0") "" else (if (change < 0) "−" else "+") + size
}

/** Tonnen ab einer Tonne, sonst Kilogramm. */
internal fun loadText(kg: Double): Pair<String, String> =
    if (kg < 1000) thousands(kg) to "kg" else (if (kg < 99_950) oneDigit(kg / 1000) else thousands(kg / 1000)) to "t"

internal fun hoursText(seconds: Long): String = (seconds / 3600.0).let { if (it < 10) oneDigit(it) else "${it.roundToInt()}" }

internal fun totalText(t: Totals, metric: Metric): Pair<String, String> = when (metric) {
    Metric.SAETZE -> thousands(t.sets) to ""
    Metric.VOLUMEN -> loadText(t.kg)
    Metric.ZEIT -> hoursText(t.seconds) to "h"
    else -> "${t.trainings}" to ""
}

/** Unterschied zum Zeitraum davor: beim Gewicht in Prozent, sonst als Zahl. */
internal fun totalChange(now: Totals, before: Totals?, metric: Metric): String {
    if (before == null) return ""
    val a = TrainingStats.metric(now, metric)
    val b = TrainingStats.metric(before, metric)
    return if (metric == Metric.VOLUMEN) {
        if (b <= 0) "" else changeText((a / b - 1) * 100) { "${it.roundToInt()}" }.let { if (it.isEmpty()) "" else "$it %" }
    } else {
        changeText(a - b) { if (metric == Metric.ZEIT) oneDigitUnder(it) else thousands(it) }.let { if (it.isEmpty() || metric != Metric.ZEIT) it else "$it h" }
    }
}

private fun oneDigitUnder(v: Double) = if (v < 10) oneDigit(v) else "${v.roundToInt()}"

internal fun content(data: AppData, card: StatCard, span: StatSpan, today: LocalDate): StatContent {
    val metric = card.metric
    val text = { v: Double -> metricText(metric, if (metric == Metric.EINS_RM) data.settings.repMax.of(v) else v) }
    return when (card.kind) {
        CardKind.UEBUNG -> {
            val exercise = data.exercise(card.ref)
            val values = TrainingStats.exercise(data, card.ref, metric, span, today)
            val name = if (metric == Metric.WIEDERHOLUNGEN && exercise.timed) "Sekunden" else metric.label(data.settings)
            if (metric == Metric.SAETZE) {
                val week = if (span == StatSpan.JAHR) TrainingStats.exercise(data, card.ref, metric, StatSpan.WOCHEN, today) else values
                StatContent(exercise.name, name, values, bars = true, goal = false, text(week.last().value ?: 0.0).takeIf { values.any { v -> v.value != null } || week.last().value != null }, "diese Woche", "", text)
            } else {
                val progress = TrainingStats.progress(values)
                StatContent(exercise.name, name, values, bars = false, goal = false, progress?.latest?.let(text), if (metric == Metric.WIEDERHOLUNGEN) exercise.repUnit else metricUnit(metric), changeText(progress?.change, text), text)
            }
        }
        CardKind.MUSKEL -> {
            val muscle = muscleOf(card.ref)
            val values = TrainingStats.muscle(data, muscle, metric, span, today)
            if (metric == Metric.KRAFT) {
                val latest = values.lastOrNull { it.value != null && !it.slot.deload }?.value
                StatContent(muscle.label, metric.label, values, bars = false, goal = false, latest?.let(text), "% beim 1RM", "", text)
            } else {
                val week = TrainingStats.muscleWeek(data, metric, today)[muscle] ?: 0.0
                StatContent(
                    muscle.label, metric.label, values, bars = true, goal = metric == Metric.SAETZE,
                    text(week).takeIf { week > 0 || values.any { it.value != null } }, "${metricUnit(metric)} diese Woche".trim(), "", text,
                )
            }
        }
        CardKind.TRAINING, CardKind.TRAININGSWERT -> {
            val now = TrainingStats.totals(data, span, today)
            val (value, unit) = totalText(now, metric)
            StatContent(
                if (card.kind == CardKind.TRAINING) "Training" else if (metric == Metric.VOLUMEN) "Bewegtes Gewicht" else if (metric == Metric.ZEIT) "Trainingszeit" else metric.label,
                "",
                TrainingStats.training(data, metric, span, today), bars = true, goal = false,
                value.takeIf { now.trainings > 0 }, unit, totalChange(now, TrainingStats.totalsBefore(data, span, today), metric),
                if (metric == Metric.VOLUMEN) ({ v -> if (v <= 0) "0" else loadText(v).let { "${it.first} ${it.second}" } }) else text,
            )
        }
        CardKind.KOERPER -> {
            val body = BodyValue.of(card.ref)
            val points = body.points(data)
            val values = TrainingStats.weeks(data, span, today).map { w ->
                SlotValue(w.copy(deload = false), points.filter { LocalDate.ofEpochDay(it.day) in w }.takeIf { it.isNotEmpty() }?.map { it.value }?.average())
            }
            val number = { v: Double -> if (abs(v) >= 1000) thousands(v) else oneDigit(v) }
            val progress = TrainingStats.progress(values)
            StatContent(body.label, "", values, bars = false, goal = false, progress?.latest?.let(number), body.unit, changeText(progress?.change, number), number)
        }
        else -> StatContent(card.kind.label, "", emptyList(), bars = false, goal = false, null, "", "", text)
    }
}

internal fun muscleOf(ref: String): Muscle = Muscle.entries.firstOrNull { it.name == ref } ?: Muscle.BRUST
