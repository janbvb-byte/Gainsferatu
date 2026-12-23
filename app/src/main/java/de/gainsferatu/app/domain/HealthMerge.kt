package de.gainsferatu.app.domain

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.DayStat
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.Source
import kotlin.math.abs

/** Was Health Connect für einen Zeitraum geliefert hat. */
data class HealthSnapshot(
    val from: Long,
    val to: Long,
    val days: List<DayStat> = emptyList(),
    val weights: List<BodyValue> = emptyList(),
    val fats: List<BodyValue> = emptyList(),
    val workouts: List<WatchWorkout> = emptyList(),
)

data class BodyValue(val id: String, val at: Long, val value: Double, val source: Source)

data class WatchWorkout(
    val id: String,
    val start: Long,
    val end: Long,
    val run: Boolean,
    val source: Source,
    val km: Double? = null,
    val kcal: Int? = null,
    val avgPulse: Int? = null,
    val maxPulse: Int? = null,
)

/** Führt die Daten der Uhr mit den eigenen zusammen, ohne etwas doppelt zu zählen. */
object HealthMerge {
    const val PREFIX = "hc-"
    private const val SAME_MEASUREMENT_MS = 10 * 60_000L

    fun apply(data: AppData, s: HealthSnapshot): AppData {
        val days = (data.days.associateBy { it.day } + s.days.associateBy { it.day }).values.sortedBy { it.day }
        return data.copy(days = days, measurements = measurements(data, s), sessions = sessions(data, s))
    }

    /** Übernommene Werte werden bei jedem Abgleich ersetzt. Von Hand geänderte bleiben, wie sie sind. */
    private fun replaceable(id: String, source: Source, at: Long, s: HealthSnapshot) =
        id.startsWith(PREFIX) && source != Source.MANUELL && at in s.from..s.to

    private fun measurements(data: AppData, s: HealthSnapshot): List<Measurement> {
        val kept = data.measurements.filterNot { replaceable(it.id, it.source, it.at, s) }
        val taken = kept.map { it.id }.toSet() + data.ignoredImports
        val fats = s.fats.toMutableList()
        val fromWeight = s.weights.map { w ->
            val fat = fats.filter { abs(it.at - w.at) <= SAME_MEASUREMENT_MS }.minByOrNull { abs(it.at - w.at) }
            if (fat != null) fats.remove(fat)
            Measurement(PREFIX + w.id, w.at, kg = w.value, fatPct = fat?.value, source = w.source)
        }
        val onlyFat = fats.map { Measurement(PREFIX + it.id, it.at, fatPct = it.value, source = it.source) }
        return kept + (fromWeight + onlyFat).filter { it.id !in taken }
    }

    private fun sessions(data: AppData, s: HealthSnapshot): List<Session> {
        val kept = data.sessions.filterNot { replaceable(it.id, it.source, it.startedAt, s) && it.kind == SessionKind.LAUF }
        val updated = kept.map { own ->
            if (own.skipped || own.kind == SessionKind.LAUF) return@map own
            val watch = s.workouts.filter { !it.run }.maxByOrNull { overlap(own, it) }?.takeIf { covers(own, it) } ?: return@map own
            own.copy(
                kcal = watch.kcal ?: own.kcal,
                source = if (watch.kcal != null) watch.source else own.source,
                avgPulse = watch.avgPulse ?: own.avgPulse,
                maxPulse = watch.maxPulse ?: own.maxPulse,
            )
        }
        val taken = kept.map { it.id }.toSet() + data.ignoredImports
        val runs = s.workouts.filter { w ->
            // Einen von Hand eingetragenen Lauf zur gleichen Zeit gibt es dann schon.
            w.run && PREFIX + w.id !in taken && kept.none { it.kind == SessionKind.LAUF && overlap(it, w) > 0 }
        }.map { w ->
            Session(
                id = PREFIX + w.id,
                kind = SessionKind.LAUF,
                title = "Lauf",
                startedAt = w.start,
                durationSec = (w.end - w.start) / 1000,
                distanceKm = w.km,
                kcal = w.kcal ?: w.km?.let { Rules.runKcal(data.bodyKg, it) },
                source = w.source,
                avgPulse = w.avgPulse,
                maxPulse = w.maxPulse,
            )
        }
        return updated + runs
    }

    private fun overlap(own: Session, w: WatchWorkout): Long =
        (minOf(own.startedAt + own.durationSec * 1000, w.end) - maxOf(own.startedAt, w.start)).coerceAtLeast(0)

    private fun covers(own: Session, w: WatchWorkout): Boolean = own.durationSec > 0 && overlap(own, w) >= own.durationSec * 500
}
