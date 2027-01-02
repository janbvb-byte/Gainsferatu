package de.gainsferatu.app.domain

import de.gainsferatu.app.data.Activities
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
    /** Falsch, wenn der Zugriff auf Trainings fehlt. Dann heißt eine leere Liste nichts. */
    val mayReadWorkouts: Boolean = true,
    /** Falsch, wenn Schlaf, Grundumsatz oder VO₂max noch nicht freigegeben sind. */
    val mayReadBody: Boolean = true,
    val feed: HealthFeed = HealthFeed(),
)

/** Welche App zuletzt etwas geliefert hat. Hilft, wenn Werte fehlen. */
data class HealthFeed(
    val steps: List<StepSource> = emptyList(),
    /** Neuestes Training in Health Connect, egal von welcher App. */
    val lastWorkout: WatchWorkout? = null,
    /** Neuester Eintrag von Samsung Health bei Schritten und Trainings. */
    val samsungAt: Long? = null,
) {
    /** Samsung Health hat seit einem Tag nichts geliefert, das Handy zählt aber Schritte. */
    fun samsungSilent(now: Long): Boolean = steps.isNotEmpty() && (samsungAt == null || now - samsungAt > Rules.DAY_MS)
}

/** Schritte von heute aus einer Quelle. */
data class StepSource(val name: String, val today: Int, val lastAt: Long)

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
    /** Trainingsart, zum Beispiel "Krafttraining". */
    val title: String = if (run) "Lauf" else "Training",
    /** Kurzer Spaziergang oder Atemübung. Die Uhr erkennt so etwas von selbst, es gehört nicht in die Liste. */
    val casual: Boolean = false,
)

/** Führt die Daten der Uhr mit den eigenen zusammen, ohne etwas doppelt zu zählen. */
object HealthMerge {
    const val PREFIX = "hc-"
    private const val SAME_MEASUREMENT_MS = 10 * 60_000L

    fun apply(data: AppData, s: HealthSnapshot): AppData {
        val known = data.days.associateBy { it.day }
        val days = (known + s.days.associate { it.day to it.orElse(known[it.day]) }).values.sortedBy { it.day }
        return data.copy(days = days, measurements = measurements(data, s), sessions = sessions(data, s))
    }

    /** Ein fehlender Wert löscht keinen bekannten, zum Beispiel wenn ein Recht entzogen wurde. */
    private fun DayStat.orElse(old: DayStat?) = if (old == null) this else copy(
        // Ältere Tage kommen nur noch als Summe an. Ein genauer gezählter Wert von vorher bleibt dann stehen.
        steps = listOfNotNull(steps, old.steps).maxOrNull(),
        kcal = kcal ?: old.kcal,
        basal = basal ?: old.basal,
        sleepMin = sleepMin ?: old.sleepMin,
        sleepPulse = sleepPulse ?: old.sleepPulse,
        vo2max = vo2max ?: old.vo2max,
    )

    /** Übernommene Werte werden bei jedem Abgleich ersetzt. Von Hand geänderte bleiben, wie sie sind. */
    private fun replaceable(id: String, source: Source, at: Long, s: HealthSnapshot) =
        id.startsWith(PREFIX) && source != Source.MANUELL && at in s.from..s.to

    private fun measurements(data: AppData, s: HealthSnapshot): List<Measurement> {
        val kept = data.measurements.filterNot { replaceable(it.id, it.source, it.at, s) }
        val taken = kept.map { it.id }.toSet() + data.ignoredImports
        // Die Beurer-App kann dieselbe Messung zusätzlich in Health Connect ablegen. Direkt von der Waage ist sie vollständiger.
        val direct = kept.filter { it.id.startsWith(ScaleTalk.PREFIX) }
        fun doubled(v: BodyValue) = direct.any { abs(it.at - v.at) <= SAME_MEASUREMENT_MS }
        val fats = s.fats.filterNot(::doubled).toMutableList()
        val fromWeight = s.weights.filterNot(::doubled).map { w ->
            val fat = fats.filter { abs(it.at - w.at) <= SAME_MEASUREMENT_MS }.minByOrNull { abs(it.at - w.at) }
            if (fat != null) fats.remove(fat)
            Measurement(PREFIX + w.id, w.at, kg = w.value, fatPct = fat?.value, source = w.source)
        }
        val onlyFat = fats.map { Measurement(PREFIX + it.id, it.at, fatPct = it.value, source = it.source) }
        return kept + (fromWeight + onlyFat).filter { it.id !in taken }
    }

    private fun sessions(data: AppData, s: HealthSnapshot): List<Session> {
        val kept = data.sessions.filterNot { replaceable(it.id, it.source, it.startedAt, s) }
        val updated = kept.map { own ->
            if (own.skipped || own.id.startsWith(PREFIX)) return@map own
            // Ein Lauf vor dem Krafttraining gehört nicht zu dessen Werten.
            val far = Activities.of(own).gps
            val watch = s.workouts.filter { !it.run || far }.maxByOrNull { overlap(own, it) }?.takeIf { covers(own, it) } ?: return@map own
            own.copy(
                kcal = if (own.ownKcal) own.kcal else watch.kcal ?: own.kcal,
                source = if (watch.kcal != null && !own.ownKcal) watch.source else own.source,
                distanceKm = own.distanceKm ?: watch.km?.takeIf { far },
                avgPulse = watch.avgPulse ?: own.avgPulse,
                maxPulse = watch.maxPulse ?: own.maxPulse,
            )
        }
        val taken = kept.map { it.id }.toSet() + data.ignoredImports
        val new = s.workouts.filter { w ->
            // Was in der App schon zur gleichen Zeit eingetragen ist, kommt nicht noch einmal dazu.
            !w.casual && PREFIX + w.id !in taken && kept.none { !it.skipped && same(it, w) }
        }.map { w ->
            Session(
                id = PREFIX + w.id,
                kind = if (w.run) SessionKind.LAUF else SessionKind.UHR,
                title = w.title,
                startedAt = w.start,
                durationSec = (w.end - w.start) / 1000,
                distanceKm = w.km,
                kcal = w.kcal ?: ActivityKcal.of(Activities.titled(w.title), data.bodyKg, (w.end - w.start) / 1000, km = w.km),
                source = w.source,
                avgPulse = w.avgPulse,
                maxPulse = w.maxPulse,
            )
        }
        return updated + new
    }

    private fun overlap(own: Session, w: WatchWorkout): Long =
        (minOf(own.startedAt + own.durationSec * 1000, w.end) - maxOf(own.startedAt, w.start)).coerceAtLeast(0)

    /** Läufe, Touren und Ähnliches derselben Art gelten schon bei kurzer Überschneidung als gleich, alles andere, wenn das kürzere zur Hälfte im längeren liegt. */
    private fun same(own: Session, w: WatchWorkout): Boolean {
        val common = overlap(own, w)
        if (common <= 0) return false
        val alike = Activities.of(own).let { it.gps && it.id == Activities.titled(w.title).id }
        return alike || common * 2 >= minOf(own.durationSec * 1000, w.end - w.start)
    }

    private fun covers(own: Session, w: WatchWorkout): Boolean = own.durationSec > 0 && overlap(own, w) >= own.durationSec * 500
}
