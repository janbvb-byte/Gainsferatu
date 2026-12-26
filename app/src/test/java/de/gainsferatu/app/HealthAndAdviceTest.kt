package de.gainsferatu.app

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.AppJson
import de.gainsferatu.app.data.DayStat
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.LoggedSet
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.PlanDay
import de.gainsferatu.app.data.PlanItem
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.domain.AdviceKind
import de.gainsferatu.app.domain.BodyValue
import de.gainsferatu.app.domain.HealthMerge
import de.gainsferatu.app.domain.HealthSnapshot
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.WatchWorkout
import de.gainsferatu.app.domain.WeekAdvice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import androidx.health.connect.client.records.ExerciseSessionRecord
import de.gainsferatu.app.health.WorkoutTypes
import org.junit.Test
import java.time.LocalDate

class HealthAndAdviceTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L

    private fun snapshot(workouts: List<WatchWorkout> = emptyList(), weights: List<BodyValue> = emptyList(), fats: List<BodyValue> = emptyList()) =
        HealthSnapshot(now - 10 * Rules.DAY_MS, now, listOf(DayStat(20_000, 5000, 2400)), weights, fats, workouts)

    @Test
    fun `Abgleich ist wiederholbar und fasst Gewicht und Fett zusammen`() {
        val manual = Measurement("m1", now - hour, kg = 80.0)
        val s = snapshot(
            weights = listOf(BodyValue("w", now - 2 * hour, 82.4, Source.WAAGE)),
            fats = listOf(BodyValue("f", now - 2 * hour + 5000, 17.8, Source.WAAGE), BodyValue("g", now - 30 * hour, 18.0, Source.UHR)),
        )
        val once = HealthMerge.apply(AppData(measurements = listOf(manual), days = listOf(DayStat(19_999, 1, 1), DayStat(20_000, 2, 2))), s)
        assertEquals(once, HealthMerge.apply(once, s))
        assertEquals(3, once.measurements.size)
        val both = once.measurements.first { it.id == "hc-w" }
        assertEquals(82.4, both.kg!!, 0.0)
        assertEquals(17.8, both.fatPct!!, 0.0)
        assertEquals(listOf(DayStat(19_999, 1, 1), DayStat(20_000, 5000, 2400)), once.days)
    }

    @Test
    fun `Geaenderte und geloeschte Werte ueberstehen den Abgleich`() {
        val s = snapshot(weights = listOf(BodyValue("a", now - hour, 82.0, Source.UHR), BodyValue("b", now - 2 * hour, 83.0, Source.UHR)))
        val edited = AppData(measurements = listOf(Measurement("hc-a", now - hour, kg = 81.0)), ignoredImports = setOf("hc-b"))
        assertEquals(edited.measurements, HealthMerge.apply(edited, s).measurements)
    }

    @Test
    fun `Laeufe kommen dazu, eigene Einheiten bekommen Kalorien und Puls der Uhr`() {
        val own = Session("k", title = "Push", startedAt = now - 3 * hour, durationSec = 3600, kcal = 300)
        val typed = Session("l", SessionKind.LAUF, "Lauf", startedAt = now - 30 * hour, durationSec = 1800, distanceKm = 5.0)
        val s = snapshot(
            listOf(
                WatchWorkout("1", now - 3 * hour - 60_000, now - 2 * hour, false, Source.UHR, kcal = 412, avgPulse = 118, maxPulse = 151),
                WatchWorkout("2", now - 5 * hour, now - 4 * hour, true, Source.UHR, km = 10.0, kcal = 800),
                WatchWorkout("3", now - 30 * hour, now - 29 * hour, true, Source.UHR, km = 5.1),
            ),
        )
        val merged = HealthMerge.apply(AppData(sessions = listOf(own, typed)), s)
        assertEquals(merged, HealthMerge.apply(merged, s))
        assertEquals(3, merged.sessions.size)
        val push = merged.sessions.first { it.id == "k" }
        assertEquals(412, push.kcal)
        assertEquals(Source.UHR, push.source)
        assertEquals(118, push.avgPulse)
        assertEquals(10.0, merged.sessions.first { it.id == "hc-2" }.distanceKm!!, 0.0)
        assertNull(merged.sessions.firstOrNull { it.id == "hc-3" })
    }

    @Test
    fun `Training, das nur die Uhr kennt, kommt dazu und verschwindet, sobald es in der App steht`() {
        val watch = WatchWorkout("k", now - 2 * hour, now - hour, false, Source.UHR, kcal = 380, avgPulse = 121, maxPulse = 160, title = "Krafttraining")
        val walk = WatchWorkout("w", now - 5 * hour, now - 5 * hour + 600_000, false, Source.UHR, title = "Gehen", casual = true)
        val s = snapshot(listOf(watch, walk))
        val alone = HealthMerge.apply(AppData(), s)
        val imported = alone.sessions.single()
        assertEquals(SessionKind.UHR, imported.kind)
        assertEquals("Krafttraining", imported.title)
        assertEquals(3600L, imported.durationSec)
        assertEquals(380, imported.kcal)
        assertEquals(alone, HealthMerge.apply(alone, s))
        // Dieselbe Einheit mit Sätzen aus der App: nur noch ein Eintrag, mit den Werten der Uhr.
        val own = Session("eigen", title = "Push", startedAt = now - 2 * hour + 120_000, durationSec = 3300)
        val both = HealthMerge.apply(alone.copy(sessions = alone.sessions + own), s)
        assertEquals("eigen", both.sessions.single().id)
        assertEquals(380, both.sessions.single().kcal)
        // Zwei kurze Aufzeichnungen während einer Einheit sind keine weiteren Trainings.
        val parts = snapshot(listOf(watch.copy(id = "a", end = now - 100 * 60_000), watch.copy(id = "b", start = now - 90 * 60_000)))
        assertEquals(listOf("eigen"), HealthMerge.apply(AppData(sessions = listOf(own)), parts).sessions.map { it.id })
        // Gelöscht bleibt gelöscht.
        assertTrue(HealthMerge.apply(AppData(ignoredImports = setOf("hc-k")), s).sessions.isEmpty())
    }

    @Test
    fun `Kurze Spaziergaenge der Uhr zaehlen nicht als Training`() {
        val walking = ExerciseSessionRecord.EXERCISE_TYPE_WALKING
        assertTrue(WorkoutTypes.casual(walking, false, 12))
        assertTrue(WorkoutTypes.casual(walking, true, 40))
        assertEquals(false, WorkoutTypes.casual(walking, false, 40))
        assertEquals(false, WorkoutTypes.casual(ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, true, 5))
        assertEquals("Krafttraining", WorkoutTypes.title(ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING))
        val other = ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
        assertEquals("Anderes Training", WorkoutTypes.title(other))
        assertEquals("Box-HIIT", WorkoutTypes.title(other, "Box-HIIT"))
        assertEquals(false, WorkoutTypes.casual(other, true, 10))
    }

    private fun session(daysAgo: Long, id: String, kg: Double, reps: Int, rpe: Int = 8) = Session(
        title = "A", startedAt = now - daysAgo * Rules.DAY_MS, durationSec = 3000,
        exercises = listOf(LoggedExercise(id, 6, 8, List(3) { LoggedSet(kg, reps, rpe) })),
    )

    private val plan = Plan(
        id = "p", name = "P",
        days = listOf(PlanDay("d", "A", listOf(PlanItem("1", "bankdruecken", 12, 6, 8), PlanItem("2", "kniebeuge", 3, 6, 8), PlanItem("3", "beinpresse", 5, 6, 8)))),
    )

    @Test
    fun `Empfehlungen steigern, senken und passen die Saetze an`() {
        val data = AppData(
            plans = listOf(plan),
            sessions = listOf(session(9, "kniebeuge", 100.0, 5), session(2, "kniebeuge", 100.0, 5), session(2, "bankdruecken", 80.0, 8)),
        )
        val advice = WeekAdvice.forNextWeek(data, plan, now)
        val bench = advice.first { it.exerciseId == "bankdruecken" }
        assertEquals(AdviceKind.STEIGERN, bench.kind)
        assertEquals("80 → 82,5 kg", bench.change)
        val squat = advice.first { it.exerciseId == "kniebeuge" }
        assertEquals(AdviceKind.REDUZIEREN, squat.kind)
        val legs = advice.first { it.group != null }
        assertEquals("2 Sätze mehr", legs.change)

        val changed = WeekAdvice.apply(data, plan, advice, LocalDate.of(2027, 1, 15))
        assertEquals(listOf(12, 5, 5), changed.days[0].items.map { it.sets })
        assertEquals(listOf(true, true, false), changed.days[0].items.map { it.useTip })
        val again = WeekAdvice.forNextWeek(data.copy(plans = listOf(changed)), changed, now)
        assertTrue(again.first { it.exerciseId == "bankdruecken" }.applied)
        assertFalse(again.any { it.group != null })
    }

    @Test
    fun `Vor der Deload-Woche steht der Deload oben`() {
        val today = Rules.date(now)
        val last = Rules.withWeek(plan, 3, today)
        val advice = WeekAdvice.forNextWeek(AppData(sessions = listOf(session(1, "bankdruecken", 80.0, 7))), last, now)
        assertEquals(AdviceKind.DELOAD, advice.first().kind)
        assertFalse(advice.first().applicable)
        assertTrue(WeekAdvice.forNextWeek(AppData(), last, now).isEmpty())
    }

    @Test
    fun `Daten aus Version 0_1_0 bleiben lesbar`() {
        val old = """{"plans":[{"id":"p","name":"P","loadWeeks":4,"days":[{"id":"d","name":"A","items":[{"id":"i","exerciseId":"bankdruecken","sets":4,"repMin":6,"repMax":8,"restSec":150}]}],"nextDay":0,"cycleStart":20000,"deloadSnoozedUntil":0}],"standardPlanId":"p","customExercises":[],"sessions":[{"id":"s","kind":"KRAFT","title":"A","planId":"p","dayId":"d","startedAt":1790000000000,"durationSec":3000,"deload":false,"skipped":false,"exercises":[{"exerciseId":"bankdruecken","repMin":6,"repMax":8,"sets":[{"kg":80.0,"reps":8,"rpe":8,"kind":"ARBEIT","failed":false}],"maxAttempt":false}],"recovery":null,"kcal":300,"distanceKm":null,"rounds":null}],"measurements":[{"id":"m","at":1790000000000,"kg":82.5,"muscleKg":null,"fatPct":null}],"settings":{"incUpper":2.5}}"""
        val data = AppJson.decodeFromString(AppData.serializer(), old)
        assertEquals(80.0, data.sessions[0].exercises[0].sets[0].kg, 0.0)
        assertEquals(Source.MANUELL, data.measurements[0].source)
        assertEquals("bankdruecken", data.plans[0].days[0].items[0].exerciseId)
    }
}
