package de.gainsferatu.app.health

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import de.gainsferatu.app.data.DayStat
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.domain.BodyValue
import de.gainsferatu.app.domain.HealthFeed
import de.gainsferatu.app.domain.HealthSnapshot
import de.gainsferatu.app.domain.Sleep
import de.gainsferatu.app.domain.SleepNight
import de.gainsferatu.app.domain.StepCount
import de.gainsferatu.app.domain.StepPiece
import de.gainsferatu.app.domain.StepSource
import de.gainsferatu.app.domain.WatchWorkout
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.reflect.KClass

enum class HealthState { FEHLT, UPDATE, KEIN_ZUGRIFF, VERBUNDEN }

/** Zugang zu den Gesundheitsdaten. In Tests steht dahinter eine Attrappe. */
interface HealthGateway {
    suspend fun state(): HealthState
    suspend fun read(days: Long): HealthSnapshot
}

/** Liest nur. Gainsferatu schreibt nichts in Health Connect. */
class HealthConnect(private val context: Context) : HealthGateway {
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    override suspend fun state(): HealthState = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> if (granted().isEmpty()) HealthState.KEIN_ZUGRIFF else HealthState.VERBUNDEN
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthState.UPDATE
        else -> HealthState.FEHLT
    }

    private suspend fun granted(): Set<String> = client.permissionController.getGrantedPermissions().intersect(PERMISSIONS)

    override suspend fun read(days: Long): HealthSnapshot {
        val granted = granted()
        fun may(type: KClass<out Record>) = HealthPermission.getReadPermission(type) in granted
        val zone = ZoneId.systemDefault()
        val firstDay = LocalDate.now().minusDays(days - 1)
        val from = firstDay.atStartOfDay(zone).toInstant()
        val now = Instant.now()
        val range = TimeRangeFilter.between(from, now)

        // Einzelne Einträge nur für die letzten Tage, das sind schnell Tausende.
        val recent = extra(may(StepsRecord::class), emptyList()) {
            all(StepsRecord::class, TimeRangeFilter.between(LocalDate.now().minusDays(RECENT_DAYS - 1).atStartOfDay(zone).toInstant(), now))
        }
        val pieces = recent.map { StepPiece(counterName(it.metadata), it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), it.count) }
        // Zählen Uhr und Handy beide, bevorzugt Health Connect eine Quelle, auch wenn sie zu wenig gezählt hat.
        // Deshalb zusätzlich jede Quelle für sich, und zuletzt je Stunde der bessere Zähler.
        val steps = if (may(StepsRecord::class)) {
            val origins = recent.map { it.metadata.dataOrigin }.toSet() + DataOrigin(SAMSUNG)
            val counts = listOf(perDay(StepsRecord.COUNT_TOTAL, firstDay) { it.toInt() }) +
                origins.map { o -> extra(true, emptyMap()) { perDay(StepsRecord.COUNT_TOTAL, firstDay, setOf(o)) { it.toInt() } } }
            StepCount.highest(counts + StepCount.best(pieces, zone))
        } else {
            emptyMap()
        }
        val kcal = if (may(TotalCaloriesBurnedRecord::class)) {
            perDay(TotalCaloriesBurnedRecord.ENERGY_TOTAL, firstDay) { it.inKilocalories.roundToInt() }
        } else {
            emptyMap()
        }
        val basal = extra(may(BasalMetabolicRateRecord::class), emptyMap()) { basalPerDay(all(BasalMetabolicRateRecord::class, range), firstDay) }
        val nights = extra(may(SleepSessionRecord::class), emptyMap()) { Sleep.perDay(all(SleepSessionRecord::class, range).map(::night), zone) }
        val pulse = extra(may(HeartRateRecord::class), emptyMap()) {
            nights.mapNotNull { (day, list) -> pulse(list.maxBy { it.end - it.start })?.let { day to it } }.toMap()
        }
        val vo2 = extra(may(Vo2MaxRecord::class), emptyMap()) {
            all(Vo2MaxRecord::class, range).sortedBy { it.time }.associate { it.time.atZone(zone).toLocalDate().toEpochDay() to it.vo2MillilitersPerMinuteKilogram }
        }
        val sessions = if (may(ExerciseSessionRecord::class)) all(ExerciseSessionRecord::class, range) else emptyList()
        val workouts = sessions.map { workout(it, ::may) }
        val stats = (steps.keys + kcal.keys + basal.keys + nights.keys + vo2.keys).sorted().map { day ->
            DayStat(day, steps[day], kcal[day], basal[day], nights[day]?.sumOf { it.asleepMin }, pulse[day], vo2[day])
        }
        return HealthSnapshot(
            from = from.toEpochMilli(),
            to = now.toEpochMilli(),
            days = stats,
            weights = if (may(WeightRecord::class)) {
                all(WeightRecord::class, range).map { BodyValue(it.metadata.id, it.time.toEpochMilli(), it.weight.inKilograms, source(it.metadata)) }
            } else {
                emptyList()
            },
            fats = if (may(BodyFatRecord::class)) {
                all(BodyFatRecord::class, range).map { BodyValue(it.metadata.id, it.time.toEpochMilli(), it.percentage.value, source(it.metadata)) }
            } else {
                emptyList()
            },
            workouts = workouts,
            mayReadWorkouts = may(ExerciseSessionRecord::class),
            mayReadBody = NEW_IN_7.all(::may),
            feed = HealthFeed(
                steps = stepSources(pieces, zone),
                lastWorkout = workouts.maxByOrNull { it.end },
                samsungAt = (recent.filter { it.metadata.dataOrigin.packageName == SAMSUNG }.map { it.endTime } +
                    sessions.filter { it.metadata.dataOrigin.packageName == SAMSUNG }.map { it.endTime }).maxOrNull()?.toEpochMilli(),
            ),
        )
    }

    /** Zusatzwerte. Klemmt einer, kommt der Rest trotzdem an. */
    private suspend fun <T> extra(allowed: Boolean, none: T, read: suspend () -> T): T = if (!allowed) none else try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("Gainsferatu", "Zusatzwert aus Health Connect fehlt", e)
        none
    }

    private fun stepSources(pieces: List<StepPiece>, zone: ZoneId): List<StepSource> {
        val today = StepCount.perCounter(pieces, zone)[LocalDate.now(zone).toEpochDay()].orEmpty()
        return pieces.groupBy { it.counter }.map { (name, list) -> StepSource(name, today[name] ?: 0, list.maxOf { it.end }) }.sortedByDescending { it.today }
    }

    /** Samsung Health liefert Uhr und Handy unter demselben App-Namen, deshalb gehört das Gerät dazu. */
    private fun counterName(m: Metadata): String {
        val app = sourceName(m.dataOrigin.packageName)
        val device = when (m.device?.type) {
            Device.TYPE_WATCH, Device.TYPE_FITNESS_BAND, Device.TYPE_RING -> "Uhr"
            Device.TYPE_PHONE -> "Handy"
            else -> null
        }
        return if (device == null || device == app) app else "$app, $device"
    }

    private fun sourceName(id: String): String = when {
        id == SAMSUNG -> "Samsung Health"
        id == "android" || id.startsWith("com.android.healthconnect.phone") -> "Handy"
        id == "com.google.android.apps.fitness" -> "Google Fit"
        else -> "Andere App"
    }

    /** Ein gemessener Grundumsatz gilt, bis der nächste kommt. */
    private fun basalPerDay(records: List<BasalMetabolicRateRecord>, firstDay: LocalDate): Map<Long, Int> {
        if (records.isEmpty()) return emptyMap()
        val sorted = records.sortedBy { it.time }.map { it.time.atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() to it.basalMetabolicRate.inKilocaloriesPerDay.roundToInt() }
        return (firstDay.toEpochDay()..LocalDate.now().toEpochDay()).associateWith { day -> (sorted.lastOrNull { it.first <= day } ?: sorted.first()).second }
    }

    private fun night(r: SleepSessionRecord): SleepNight {
        val awake = setOf(SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED)
        val lost = r.stages.filter { it.stage in awake }.sumOf { it.endTime.epochSecond - it.startTime.epochSecond }
        val asleep = r.endTime.epochSecond - r.startTime.epochSecond - lost
        return SleepNight(r.startTime.toEpochMilli(), r.endTime.toEpochMilli(), (asleep / 60).toInt().coerceAtLeast(0))
    }

    private suspend fun pulse(night: SleepNight): Int? {
        if (night.end <= night.start) return null
        val time = TimeRangeFilter.between(Instant.ofEpochMilli(night.start), Instant.ofEpochMilli(night.end))
        return client.aggregate(AggregateRequest(setOf(HeartRateRecord.BPM_AVG), time))[HeartRateRecord.BPM_AVG]?.toInt()
    }

    private suspend fun <T : Any> perDay(metric: AggregateMetric<T>, firstDay: LocalDate, from: Set<DataOrigin> = emptySet(), convert: (T) -> Int): Map<Long, Int> =
        client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                setOf(metric),
                TimeRangeFilter.between(firstDay.atStartOfDay(), LocalDateTime.now()),
                Period.ofDays(1),
                from,
            ),
        ).mapNotNull { day ->
            // Ohne Messwerte rechnet Health Connect einen Grundumsatz mit Standardmaßen aus. Der hat keine Quelle und zählt nicht.
            val value = day.result[metric]?.takeIf { day.result.dataOrigins.isNotEmpty() } ?: return@mapNotNull null
            day.startTime.toLocalDate().toEpochDay() to convert(value)
        }.toMap()

    private suspend fun workout(r: ExerciseSessionRecord, may: (KClass<out Record>) -> Boolean): WatchWorkout {
        val metrics = buildSet {
            if (may(DistanceRecord::class)) add(DistanceRecord.DISTANCE_TOTAL)
            if (may(TotalCaloriesBurnedRecord::class)) add(TotalCaloriesBurnedRecord.ENERGY_TOTAL)
            if (may(ActiveCaloriesBurnedRecord::class)) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
            if (may(HeartRateRecord::class)) {
                add(HeartRateRecord.BPM_AVG)
                add(HeartRateRecord.BPM_MAX)
            }
        }
        val sum: AggregationResult? = if (metrics.isEmpty() || r.endTime <= r.startTime) {
            null
        } else {
            // Nur die App, die das Training aufgezeichnet hat, sonst zählt das Handy mit.
            client.aggregate(AggregateRequest(metrics, TimeRangeFilter.between(r.startTime, r.endTime), setOf(r.metadata.dataOrigin)))
        }
        return WatchWorkout(
            id = r.metadata.id,
            start = r.startTime.toEpochMilli(),
            end = r.endTime.toEpochMilli(),
            run = r.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING || r.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL,
            source = source(r.metadata),
            km = sum?.get(DistanceRecord.DISTANCE_TOTAL)?.inKilometers?.takeIf { it > 0 },
            kcal = (sum?.get(TotalCaloriesBurnedRecord.ENERGY_TOTAL) ?: sum?.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL))
                ?.inKilocalories?.roundToInt()?.takeIf { it > 0 },
            avgPulse = sum?.get(HeartRateRecord.BPM_AVG)?.toInt(),
            maxPulse = sum?.get(HeartRateRecord.BPM_MAX)?.toInt(),
            title = WorkoutTypes.title(r.exerciseType, r.title),
            casual = WorkoutTypes.casual(
                r.exerciseType,
                r.metadata.recordingMethod == Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED,
                (r.endTime.epochSecond - r.startTime.epochSecond) / 60,
            ),
        )
    }

    private suspend fun <T : Record> all(type: KClass<T>, range: TimeRangeFilter): List<T> {
        val out = mutableListOf<T>()
        var page: String? = null
        do {
            val response = client.readRecords(ReadRecordsRequest(type, range, pageToken = page))
            out += response.records
            page = response.pageToken
        } while (page != null)
        return out
    }

    private fun source(m: Metadata): Source = when (m.device?.type) {
        Device.TYPE_WATCH, Device.TYPE_FITNESS_BAND, Device.TYPE_RING -> Source.UHR
        Device.TYPE_SCALE -> Source.WAAGE
        else -> Source.HEALTH
    }

    companion object {
        const val SAMSUNG = "com.sec.android.app.shealth"
        private const val RECENT_DAYS = 3L

        /** Seit 0.7.0 dazugekommen. Wer schon verbunden war, muss sie einmal nachträglich erlauben. */
        private val NEW_IN_7 = listOf(SleepSessionRecord::class, BasalMetabolicRateRecord::class, Vo2MaxRecord::class)

        val PERMISSIONS: Set<String> = setOf(
            StepsRecord::class,
            TotalCaloriesBurnedRecord::class,
            ActiveCaloriesBurnedRecord::class,
            ExerciseSessionRecord::class,
            DistanceRecord::class,
            HeartRateRecord::class,
            WeightRecord::class,
            BodyFatRecord::class,
            SleepSessionRecord::class,
            BasalMetabolicRateRecord::class,
            Vo2MaxRecord::class,
        ).map { HealthPermission.getReadPermission(it) }.toSet()
    }
}
