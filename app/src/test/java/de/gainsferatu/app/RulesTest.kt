package de.gainsferatu.app

import de.gainsferatu.app.data.ActiveItem
import de.gainsferatu.app.data.ActiveSession
import de.gainsferatu.app.data.ActiveSet
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.AppJson
import de.gainsferatu.app.data.Backup
import de.gainsferatu.app.data.BackupCodec
import de.gainsferatu.app.data.BackupException
import de.gainsferatu.app.data.Catalog
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.LoggedSet
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.PlanItem
import de.gainsferatu.app.data.RepMax
import de.gainsferatu.app.data.Running
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.SetState
import de.gainsferatu.app.data.Settings
import de.gainsferatu.app.data.StarterPlans
import de.gainsferatu.app.domain.Past
import de.gainsferatu.app.domain.Rules
import java.time.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test


class RulesTest {
    private val json = Json { ignoreUnknownKeys = true }

    private val settings = Settings()
    private val bench = Catalog.byId.getValue("bankdruecken")
    private val squat = Catalog.byId.getValue("kniebeuge")
    private val now = 1_798_000_000_000L

    private fun session(daysAgo: Int, id: String, vararg sets: LoggedSet, recovery: Int? = null, deload: Boolean = false) = Session(
        title = "Test",
        startedAt = now - daysAgo * Rules.DAY_MS,
        deload = deload,
        recovery = recovery,
        exercises = listOf(LoggedExercise(id, 6, 8, sets.toList())),
    )

    private fun past(vararg reps: Int, kg: Double = 82.5, rpe: Int = 8): Past {
        val s = session(7, bench.id, *reps.map { LoggedSet(kg, it, rpe) }.toTypedArray())
        return Past(s, s.exercises.single())
    }

    private fun suggest(vararg past: Past) = Rules.suggest(bench, 6, 8, 0, past.toList(), settings)!!

    @Test
    fun `Epley wie im Beispiel der Anforderungen`() {
        assertEquals(107.9, Rules.oneRepMax(LoggedSet(92.5, 5, 9))!!, 0.05)
        assertEquals(104.5, Rules.oneRepMax(LoggedSet(82.5, 8, 8))!!, 0.05)
        assertEquals(73.3, Rules.oneRepMax(LoggedSet(50.0, 14, 10))!!, 0.05)
        assertNull(Rules.oneRepMax(LoggedSet(60.0, 31, 8)))
        assertEquals(100.0, Rules.oneRepMax(LoggedSet(100.0, 1, 10))!!, 0.0)
        assertEquals(7, Rules.strongerFrom(85.0, 6, 8, 104.5))
        assertNull(Rules.strongerFrom(85.0, 6, 6, 104.5))
        assertNull(Rules.strongerFrom(85.0, 7, 8, 104.5))
        assertNull(Rules.strongerFrom(20.0, 12, 15, 30.0))
    }

    @Test
    fun `Alle oben heisst schwerer`() {
        val s = suggest(past(8, 8, 8, 8))
        assertEquals(85.0, s.kg, 0.0)
        assertEquals(6, s.reps)
        assertEquals(105.0, Rules.suggest(squat, 6, 8, 0, listOf(past(8, 8, kg = 100.0)), settings)!!.kg, 0.0)
    }

    @Test
    fun `Alle oben aber RPE 10 heisst halten`() = assertEquals(82.5, suggest(past(8, 8, rpe = 10)).kg, 0.0)

    @Test
    fun `Im Bereich heisst eine Wiederholung mehr`() {
        val s = suggest(past(7, 7, 6))
        assertEquals(82.5, s.kg, 0.0)
        assertEquals(8, s.reps)
    }

    @Test
    fun `Einmal darunter wiederholen, zweimal senken`() {
        assertEquals(82.5, suggest(past(6, 5), past(7, 7)).kg, 0.0)
        assertEquals(77.5, suggest(past(6, 5), past(5, 5)).kg, 0.0)
        // Auch leichte Gewichte werden wirklich leichter.
        assertEquals(7.5, suggest(past(5, kg = 10.0), past(5, kg = 10.0)).kg, 0.0)
    }

    @Test
    fun `Deload wie in den Mock-ups`() {
        assertEquals(listOf(2, 2), listOf(4, 3).map { Rules.deloadSets(it, settings) })
        assertEquals(listOf(77.5, 30.0, 50.0, 10.0, 32.5), listOf(85.0, 32.5, 55.0, 12.0, 35.0).map { Rules.deloadKg(it, settings) })
        assertEquals(1, Rules.deloadSets(1, settings))
    }

    @Test
    fun `Max-Versuch wie in den Mock-ups`() {
        val steps = Rules.maxSteps(108.0, 1, settings)
        assertEquals(listOf(55.0, 75.0, 87.5, 97.5, 102.5, 107.5, 110.0), steps.map { it.kg })
        assertEquals(listOf(5, 3, 2, 1, 1, 1, 1), steps.map { it.reps })
        val light = Rules.maxSteps(12.0, 5, settings).filter { it.kind == SetKind.VERSUCH }.map { it.kg }
        assertEquals(light.sorted().distinct(), light)
    }

    @Test
    fun `Zyklus zaehlt Kalenderwochen und beginnt nach dem Deload neu`() {
        val monday = LocalDate.of(2026, 12, 21)
        val plan = Plan(name = "x", loadWeeks = 4, cycleStart = monday.toEpochDay())
        assertEquals(0, Rules.weekIndex(plan, monday.plusDays(6)))
        assertEquals(1, Rules.weekIndex(plan, monday.plusDays(7)))
        assertTrue(Rules.isDeloadWeek(plan, monday.plusWeeks(4)))
        assertEquals(0, Rules.weekIndex(plan, monday.plusWeeks(5)))
        assertEquals(4, Rules.weekIndex(Rules.withWeek(plan, 4, monday.plusDays(3)), monday.plusDays(3)))
        assertEquals(0, Rules.weekIndex(plan.copy(cycleStart = null), monday.plusWeeks(9)))
    }

    @Test
    fun `Deload-Vorschlag braucht zwei Zeichen`() {
        val plan = Plan(name = "x")
        val oneSign = AppData(
            sessions = listOf(
                session(1, bench.id, LoggedSet(80.0, 5, 8)),
                session(8, bench.id, LoggedSet(82.5, 5, 8)),
            ),
        )
        assertNull(Rules.deloadHint(oneSign, plan, now))
        val twoSigns = AppData(
            sessions = listOf(
                session(1, bench.id, LoggedSet(80.0, 5, 10), recovery = 2),
                session(8, bench.id, LoggedSet(80.0, 5, 8), recovery = 1),
            ),
        )
        assertEquals(3, Rules.deloadHint(twoSigns, plan, now)!!.reasons.size)
        assertNull(Rules.deloadHint(twoSigns, plan.copy(deloadSnoozedUntil = Rules.date(now).toEpochDay() + 7), now))
        val afterDeload = twoSigns.copy(sessions = twoSigns.sessions + session(0, bench.id, LoggedSet(70.0, 6, 6), deload = true))
        assertNull(Rules.deloadHint(afterDeload, plan, now))
    }

    @Test
    fun `Kalorien brauchen ein Koerpergewicht`() {
        val log = listOf(LoggedExercise(bench.id, 6, 8, listOf(LoggedSet(80.0, 8, 8))))
        assertNull(Rules.strengthKcal(AppData(), log, 3600))
        val data = AppData(measurements = listOf(Measurement(at = now, kg = 80.0)))
        assertEquals(280, Rules.strengthKcal(data, log, 3600))
        assertEquals(400, Rules.strengthKcal(data, listOf(log[0].copy(exerciseId = squat.id)), 3600))
    }

    @Test
    fun `Umzugsdatei bringt alles unveraendert zurueck`() {
        val plans = StarterPlans.create()
        val data = AppData(
            plans = plans,
            standardPlanId = plans[1].id,
            customExercises = listOf(bench.copy(id = "eigene-1", name = "Käfigdrücken", custom = true)),
            sessions = listOf(session(3, bench.id, LoggedSet(82.5, 8, 8))),
            measurements = listOf(Measurement(at = now, kg = 82.4, fatPct = 17.8)),
            settings = Settings(incUpper = 1.5, mailButton = false),
        )
        assertEquals(data, BackupCodec.decode(BackupCodec.encode(Backup(data = data))).data)
    }

    @Test
    fun `Fremde oder neuere Dateien werden abgelehnt`() {
        listOf("", "hallo", "{}", "[1]", BackupCodec.encode(Backup(data = AppData())).dropLast(5)).forEach { text ->
            assertThrows(BackupException::class.java) { BackupCodec.decode(text) }
        }
        val newer = BackupCodec.encode(Backup(version = Backup.VERSION + 1, data = AppData()))
        assertTrue(assertThrows(BackupException::class.java) { BackupCodec.decode(newer) }.message!!.contains("neueren"))
    }

    @Test
    fun `Katalog und Startplaene sind vollstaendig`() {
        assertEquals(Catalog.all.size, Catalog.byId.size)
        assertEquals(Catalog.all.size, Catalog.all.map { it.name }.distinct().size)
        Catalog.all.forEach {
            assertTrue(it.id, it.primary.isNotEmpty() && it.steps.size >= 2 && it.mistakes.isNotEmpty())
            assertTrue(it.id, (it.primary intersect it.secondary.toSet()).isEmpty())
        }
        StarterPlans.create().flatMap { it.days }.flatMap { it.items }.forEach {
            assertNotNull(it.exerciseId, Catalog.byId[it.exerciseId])
            assertTrue(it.repMin <= it.repMax)
        }
        Settings().hiitExercises.forEach { assertNotNull(it, Catalog.byId[it]) }
    }

    @Test
    fun `Aufwaermen rundet auf ladbares Gewicht und laesst sinnlose Stufen weg`() {
        val bench = Catalog.byId.getValue("bankdruecken")
        assertEquals(listOf(50.0 to 5, 70.0 to 3, 85.0 to 2), Rules.warmup(bench, 100.0, Settings()))
        // Leichter als die leere Stange geht nicht.
        assertEquals(listOf(20.0 to 5, 22.5 to 2), Rules.warmup(bench, 27.5, Settings()))
        assertEquals(emptyList<Pair<Double, Int>>(), Rules.warmup(bench, 20.0, Settings()))
    }

    @Test
    fun `Laufende Einheit aus Version 0_2_0 bleibt lesbar`() {
        val old = """{"session":{"planId":"p","dayId":"d","title":"Push A","startedAt":1,"deload":false,"items":[{"exerciseId":"bankdruecken","repMin":6,"repMax":8,"restSec":150,"sets":[{"kg":82.5,"reps":8,"restSec":150}]}],"restEndsAt":5}}"""
        val item = json.decodeFromString<Running>(old).session!!.items.single()
        assertEquals("", item.note)
        assertEquals(0, item.movedSets)
    }

    @Test
    fun `5RM und 10RM kehren die Schaetzung um`() {
        assertEquals(80.0, RepMax.FUENF.of(Rules.oneRepMax(80.0, 5)!!), 0.001)
        assertEquals(50.0, RepMax.ZEHN.of(Rules.oneRepMax(50.0, 10)!!), 0.001)
        assertEquals(100.0, RepMax.EINS.of(100.0), 0.0)
    }

    @Test
    fun `Viele Wiederholungen bestimmen keinen Max-Versuch`() {
        fun past(vararg sets: LoggedSet) = LoggedExercise("bankdruecken", 6, 8, sets.toList()).let { Past(Session(title = "A", startedAt = 1, exercises = listOf(it)), it) }
        assertEquals(Rules.oneRepMax(80.0, 5), Rules.maxForAttempt(listOf(past(LoggedSet(80.0, 5, 8), LoggedSet(65.0, 20, 8))), 1))
        assertEquals(Rules.oneRepMax(65.0, 20), Rules.maxForAttempt(listOf(past(LoggedSet(65.0, 20, 8))), 1))
    }

    @Test
    fun `Steigerung zaehlt nur beim ersten staerkeren Satz`() {
        val log = LoggedExercise("bankdruecken", 6, 8, List(2) { LoggedSet(80.0, 8, 8) })
        val past = listOf(Past(Session(title = "A", startedAt = 1, exercises = listOf(log)), log))
        fun item(vararg sets: Pair<Double, Int>) = ActiveItem(exerciseId = "bankdruecken", repMin = 6, repMax = 8, restSec = 90, sets = sets.map { (kg, reps) -> ActiveSet(kg, reps, state = SetState.FERTIG, restSec = 90) })
        val sets = item(80.0 to 8, 80.0 to 9, 85.0 to 9)
        assertEquals(listOf(false, true, false), (0..2).map { Rules.beatsLast(sets, it, past, false) })
        assertFalse(Rules.beatsLast(sets, 1, emptyList(), false))
    }

    @Test
    fun `Pause kommt aus den Einstellungen, eigene Werte bleiben`() {
        val settings = Settings(restMain = 180, restIsolation = 60)
        fun rest(item: PlanItem) = Rules.rest(item, Catalog.byId.getValue(item.exerciseId), settings)
        assertEquals(180, rest(PlanItem(exerciseId = "bankdruecken")))
        assertEquals(60, rest(PlanItem(exerciseId = "seitheben_kh")))
        assertEquals(200, rest(PlanItem(exerciseId = "bankdruecken", restSec = 200)))
        assertEquals(90, rest(PlanItem(exerciseId = "bankdruecken", restSec = 90, ownRest = true)))
        // Pläne aus älteren Versionen kennen das Feld nicht.
        fun old(sec: Int) = AppJson.decodeFromString<PlanItem>("""{"exerciseId":"bankdruecken","restSec":$sec}""")
        assertEquals(listOf(180, 135), listOf(rest(old(150)), rest(old(135))))
    }

    @Test
    fun `Runde im Supersatz endet erst, wenn beide dran waren`() {
        fun item(done: Int, moved: Int = 0) = ActiveItem(
            exerciseId = "a", repMin = 8, repMax = 8, restSec = 90, superset = true, movedSets = moved,
            sets = List(3) { ActiveSet(10.0, 8, state = if (it < done) SetState.FERTIG else SetState.OFFEN, restSec = 90) },
        )
        fun partner(a: ActiveItem, b: ActiveItem, current: Int) =
            ActiveSession(planId = null, dayId = null, title = "", startedAt = 0, deload = false, items = listOf(a, b.copy(superset = false)), current = current).partnerThisRound()
        assertEquals(1, partner(item(1), item(0), 0))
        assertNull(partner(item(1), item(1), 1))
        // Mit der zweiten Übung angefangen.
        assertEquals(0, partner(item(0), item(1), 1))
        // Die erste Übung wurde nach zwei Sätzen ersetzt.
        assertNull(partner(item(0, moved = 2), item(2), 1))
        // Einer ist fertig, der andere macht mit Pause weiter.
        assertNull(partner(item(3), item(3).copy(sets = item(3).sets + ActiveSet(10.0, 8, restSec = 90)), 1))
    }
}
