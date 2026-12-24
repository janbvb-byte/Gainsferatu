package de.gainsferatu.app.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import de.gainsferatu.app.data.DayStat
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.domain.BodyValue
import de.gainsferatu.app.domain.HealthSnapshot
import de.gainsferatu.app.domain.WatchWorkout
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

        val steps = if (may(StepsRecord::class)) perDay(StepsRecord.COUNT_TOTAL, firstDay) { it.toInt() } else emptyMap()
        val kcal = if (may(TotalCaloriesBurnedRecord::class)) {
            perDay(TotalCaloriesBurnedRecord.ENERGY_TOTAL, firstDay) { it.inKilocalories.roundToInt() }
        } else {
            emptyMap()
        }
        val stats = (steps.keys + kcal.keys).sorted().map { DayStat(it, steps[it], kcal[it]) }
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
            workouts = if (may(ExerciseSessionRecord::class)) all(ExerciseSessionRecord::class, range).map { workout(it, ::may) } else emptyList(),
            mayReadWorkouts = may(ExerciseSessionRecord::class),
        )
    }

    private suspend fun <T : Any> perDay(metric: AggregateMetric<T>, firstDay: LocalDate, convert: (T) -> Int): Map<Long, Int> =
        client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                setOf(metric),
                TimeRangeFilter.between(firstDay.atStartOfDay(), LocalDateTime.now()),
                Period.ofDays(1),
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
        val PERMISSIONS: Set<String> = setOf(
            StepsRecord::class,
            TotalCaloriesBurnedRecord::class,
            ActiveCaloriesBurnedRecord::class,
            ExerciseSessionRecord::class,
            DistanceRecord::class,
            HeartRateRecord::class,
            WeightRecord::class,
            BodyFatRecord::class,
        ).map { HealthPermission.getReadPermission(it) }.toSet()
    }
}
