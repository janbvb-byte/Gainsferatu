package de.gainsferatu.app

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.load
import de.gainsferatu.app.data.Load
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.Catalog
import de.gainsferatu.app.data.AppJson
import de.gainsferatu.app.data.CardKind
import de.gainsferatu.app.data.CoachLevel
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.LoggedSet
import de.gainsferatu.app.data.Metric
import de.gainsferatu.app.data.Muscle
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.PlanDay
import de.gainsferatu.app.data.PlanItem
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.Settings
import de.gainsferatu.app.data.StatCard
import de.gainsferatu.app.data.StatSpan
import de.gainsferatu.app.domain.CycleStats
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.TrainingStats
import de.gainsferatu.app.ui.roof
import de.gainsferatu.app.ui.ticks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class TrainingStatsTest {
    /** Ein Donnerstag. */
    private val today = LocalDate.of(2026, 12, 24)
    private val monday = LocalDate.of(2026, 12, 21)

    private fun log(id: String, vararg sets: LoggedSet) = LoggedExercise(id, 6, 8, sets.toList())

    private fun session(day: LocalDate, vararg logs: LoggedExercise, deload: Boolean = false, dayId: String = "a") = Session(
        title = "A", planId = "p", dayId = dayId, deload = deload, durationSec = 3600,
        startedAt = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), exercises = logs.toList(),
    )

    private fun set(kg: Double, reps: Int, kind: SetKind = SetKind.ARBEIT, failed: Boolean = false, rpe: Int = 8) = LoggedSet(kg, reps, rpe, kind, failed)

    private fun bench(day: LocalDate, kg: Double, deload: Boolean = false) = session(day, log("bankdruecken", set(kg, 6), set(kg, 6)), deload = deload)

    private val plan = Plan(
        id = "p", name = "P", loadWeeks = 2,
        days = listOf(PlanDay("a", "A", listOf(PlanItem("1", "bankdruecken", 4, 6, 8))), PlanDay("b", "B", listOf(PlanItem("2", "kniebeuge", 5, 6, 8)))),
    )

    @Test
    fun `Wochenwert ist der beste Satz, Aufwaermen und Fehlversuche zaehlen nicht`() {
        val s = session(monday, log("bankdruecken", set(120.0, 1, SetKind.AUFWAERMEN), set(80.0, 6), set(85.0, 5), set(130.0, 1, SetKind.VERSUCH, failed = true)))
        val data = AppData(sessions = listOf(s, bench(monday.plusDays(2), 70.0)))
        fun now(m: Metric) = TrainingStats.exercise(data, "bankdruecken", m, StatSpan.WOCHEN, today).last().value!!
        assertEquals(99.17, now(Metric.EINS_RM), 0.01)
        assertEquals(74.375, now(Metric.ZEHN_RM), 0.01)
        assertEquals(85.0, now(Metric.GEWICHT), 0.0)
        assertEquals(905.0, now(Metric.VOLUMEN), 0.0)
        assertEquals(4.0, now(Metric.SAETZE), 0.0)
        assertEquals(6.0, now(Metric.WIEDERHOLUNGEN), 0.0)
        assertEquals(4, TrainingStats.exercise(data, "bankdruecken", Metric.EINS_RM, StatSpan.WOCHEN, today).size)
        assertEquals(12, TrainingStats.exercise(data, "bankdruecken", Metric.SAETZE, StatSpan.JAHR, today).size)
        assertEquals(52, TrainingStats.exercise(data, "bankdruecken", Metric.EINS_RM, StatSpan.JAHR, today).size)
    }

    @Test
    fun `Bewegtes Gewicht zaehlt beide Hanteln und beide Seiten, aber keine Sekunden`() {
        fun moved(id: String, vararg sets: LoggedSet) = TrainingStats.moved(AppData(), session(monday, log(id, *sets)))
        assertEquals(500.0, moved("bankdruecken", set(50.0, 10)), 0.0)
        assertEquals(400.0, moved("bankdruecken_kh", set(20.0, 10)), 0.0)
        assertEquals(400.0, moved("rudern_kh", set(20.0, 10)), 0.0)
        assertEquals(800.0, moved("bulgarische", set(20.0, 10)), 0.0)
        assertEquals(200.0, moved("trizeps_kh", set(20.0, 10)), 0.0)
        assertEquals(0.0, moved("farmers_walk", set(20.0, 60)), 0.0)
        // Drops zählen zum bewegten Gewicht, aber nicht als Bestwert.
        val data = AppData(sessions = listOf(session(monday, log("bankdruecken", set(50.0, 5), set(40.0, 20, SetKind.DROP)))))
        assertEquals(1050.0, TrainingStats.moved(data, data.sessions[0]), 0.0)
        assertEquals(5.0, TrainingStats.exercise(data, "bankdruecken", Metric.WIEDERHOLUNGEN, StatSpan.WOCHEN, today).last().value!!, 0.0)
    }

    @Test
    fun `Eigene Uebungen leiten ab, wie das Gewicht zaehlt`() {
        fun load(name: String, equipment: Equipment) = Exercise("x", name, equipment, emptyList(), custom = true).load
        assertEquals(Load.HANTEL, load("Curls", Equipment.KURZHANTEL))
        assertEquals(Load.SEITE, load("Drücken einarmig", Equipment.KURZHANTEL))
        assertEquals(Load.GESAMT, load("Drücken", Equipment.GERAET))
        assertTrue(Catalog.all.filter { it.equipment == Equipment.LANGHANTEL }.all { it.load == Load.GESAMT })
    }

    @Test
    fun `Deload-Wochen zaehlen nicht fuer die Aenderung`() {
        val data = AppData(sessions = listOf(bench(monday.minusWeeks(3), 70.0, deload = true), bench(monday.minusWeeks(2), 80.0), bench(monday.minusWeeks(1), 85.0), bench(monday, 60.0, deload = true)))
        val values = TrainingStats.exercise(data, "bankdruecken", Metric.GEWICHT, StatSpan.WOCHEN, today)
        assertEquals(listOf(true, false, false, true), values.map { it.slot.deload })
        val progress = TrainingStats.progress(values)!!
        assertEquals(85.0, progress.latest, 0.0)
        assertEquals(5.0, progress.change!!, 0.0)
        assertNull(TrainingStats.progress(values.take(2))!!.change)
        assertNull(TrainingStats.progress(emptyList()))
    }

    @Test
    fun `Ohne Gewicht gibt es kein 1RM`() {
        val data = AppData(sessions = listOf(session(monday, log("liegestuetz", set(0.0, 20)))))
        assertEquals(listOf(Metric.WIEDERHOLUNGEN, Metric.SAETZE, Metric.RPE), TrainingStats.metrics(data, StatCard("", CardKind.UEBUNG, ref = "liegestuetz")))
        assertEquals(Metric.WIEDERHOLUNGEN, TrainingStats.startCards(data, today).first { it.kind == CardKind.UEBUNG }.metric)
        assertTrue(TrainingStats.bests(data).isEmpty())
        assertTrue(TrainingStats.weighted(data, "bankdruecken"))
    }

    @Test
    fun `Helfer zaehlen halb, der Schnitt laesst Deload und laufende Woche weg`() {
        val data = AppData(
            sessions = listOf(
                bench(monday.minusWeeks(3), 80.0), bench(monday.minusWeeks(3).plusDays(2), 80.0),
                bench(monday.minusWeeks(2), 60.0, deload = true),
                bench(monday, 80.0),
            ),
        )
        assertEquals(4.0, TrainingStats.muscle(data, Muscle.BRUST, Metric.SAETZE, StatSpan.WOCHEN, today).first().value!!, 0.0)
        assertEquals(2.0, TrainingStats.muscle(data, Muscle.TRIZEPS, Metric.SAETZE, StatSpan.WOCHEN, today).first().value!!, 0.0)
        // Vier Sätze in der ersten Woche, keine in der ausgelassenen. Wochen vor dem ersten Training zählen nicht.
        assertEquals(2.0, TrainingStats.muscleMeans(data, Metric.SAETZE, StatSpan.MONATE, today)[Muscle.BRUST]!!, 0.0)
        assertEquals(1.0, TrainingStats.muscleMeans(data, Metric.TRAININGS, StatSpan.MONATE, today)[Muscle.BRUST]!!, 0.0)
        assertEquals(2.0, TrainingStats.muscleWeek(data, Metric.SAETZE, today)[Muscle.BRUST]!!, 0.0)
        val share = TrainingStats.muscleShares(data, Muscle.TRIZEPS, StatSpan.MONATE, today).single()
        assertTrue(share.half)
        assertEquals(1.0, share.counted, 0.0)
        assertEquals(2.0, share.sets, 0.0)
        // Ohne eine volle Woche zählt die laufende.
        assertEquals(2.0, TrainingStats.muscleMeans(AppData(sessions = listOf(bench(monday, 80.0))), Metric.SAETZE, StatSpan.MONATE, today)[Muscle.BRUST]!!, 0.0)
    }

    @Test
    fun `Kraft eines Muskels mittelt die Uebungen`() {
        val data = AppData(
            sessions = listOf(
                session(monday.minusWeeks(2), log("bankdruecken", set(100.0, 1)), log("schraegbank_kh", set(40.0, 1))),
                session(monday, log("bankdruecken", set(110.0, 1)), log("schraegbank_kh", set(40.0, 1))),
            ),
        )
        assertEquals(5.0, TrainingStats.muscle(data, Muscle.BRUST, Metric.KRAFT, StatSpan.WOCHEN, today).last().value!!, 0.001)
    }

    @Test
    fun `Vergleich nur, wenn der Zeitraum davor bekannt ist, und ohne Einheiten der Uhr`() {
        val recent = AppData(sessions = listOf(bench(monday.minusWeeks(4), 80.0), bench(monday, 80.0)))
        assertEquals(1, TrainingStats.totals(recent, StatSpan.WOCHEN, today).trainings)
        assertNull(TrainingStats.totalsBefore(recent, StatSpan.WOCHEN, today))
        val watch = session(monday).copy(kind = SessionKind.UHR)
        val long = recent.copy(sessions = recent.sessions + bench(monday.minusWeeks(6), 80.0) + watch)
        assertEquals(1, TrainingStats.totals(long, StatSpan.WOCHEN, today).trainings)
        val before = TrainingStats.totalsBefore(long, StatSpan.WOCHEN, today)!!
        assertEquals(2, before.trainings)
        assertEquals(4, before.sets)
        assertEquals(1920.0, before.kg, 0.0)
    }

    @Test
    fun `Bestwert je Wiederholungszahl ist der schwerste geschaffte Satz`() {
        val data = AppData(
            sessions = listOf(
                session(monday.minusWeeks(2), log("bankdruecken", set(90.0, 5), set(80.0, 8))),
                session(monday, log("bankdruecken", set(90.0, 5), set(100.0, 5, failed = true), set(82.5, 8), set(120.0, 8, SetKind.AUFWAERMEN))),
            ),
        )
        val bests = TrainingStats.repBests(data, "bankdruecken")
        assertEquals(listOf(5 to 90.0, 8 to 82.5), bests.map { it.reps to it.set.kg })
        // Der erste Tag mit diesem Gewicht gilt.
        assertEquals(monday.minusWeeks(2), Rules.date(bests[0].at))
        assertEquals(105.0, TrainingStats.bests(data).single().max, 0.0)
    }

    @Test
    fun `Startkarten zeigen die zwei haeufigsten Uebungen, alte Daten bekommen sie auch`() {
        val old = AppJson.decodeFromString(AppData.serializer(), """{"settings":{"incUpper":2.5}}""")
        assertNull(old.settings.statCards)
        assertEquals(StatSpan.MONATE, old.settings.statSpan)
        val data = old.copy(
            sessions = listOf(
                session(monday, log("bankdruecken", set(80.0, 6)), log("kniebeuge", set(80.0, 6)), log("kreuzheben", set(80.0, 6))),
                session(monday.minusDays(3), log("bankdruecken", set(80.0, 6)), log("kniebeuge", set(80.0, 6))),
            ),
        )
        val cards = TrainingStats.cards(data, today)
        assertEquals(listOf(CardKind.TRAINING, CardKind.ZYKLUS, CardKind.MUSKELN, CardKind.UEBUNG, CardKind.UEBUNG, CardKind.BESTWERTE, CardKind.WOCHE), cards.map { it.kind })
        assertEquals(setOf("bankdruecken", "kniebeuge"), cards.filter { it.kind == CardKind.UEBUNG }.map { it.ref }.toSet())
        val own = data.copy(settings = Settings(statCards = cards.reversed()))
        assertEquals(cards.reversed(), TrainingStats.cards(AppJson.decodeFromString(AppData.serializer(), AppJson.encodeToString(AppData.serializer(), own)), today))
    }

    @Test
    fun `Steht erst nach drei gezaehlten Wochen ohne Steigerung`() {
        fun data(vararg kg: Double, deload: Int = -1) = AppData(sessions = kg.mapIndexed { i, v -> bench(monday.minusWeeks(kg.size - 1L - i), v, deload = i == deload) })
        val (exercise, weeks, max) = TrainingStats.stuck(data(75.0, 80.0, 80.0, 80.0, 80.0), today)!!
        assertEquals("Bankdrücken", exercise.name)
        assertEquals(3, weeks)
        assertEquals(96.0, max, 0.0)
        assertNull(TrainingStats.stuck(data(75.0, 80.0, 80.0, 60.0, 80.0, deload = 3), today))
        assertNull(TrainingStats.stuck(data(80.0, 80.0, 80.0, 82.5), today))
        assertNull(TrainingStats.stuck(data(80.0, 80.0, 80.0, 80.0).copy(settings = Settings(coach = CoachLevel.GEWICHTE)), today))
    }

    // ---- Zyklen ----

    private fun data(start: LocalDate, sessions: List<Session> = emptyList()) = AppData(plans = listOf(plan.copy(cycleStart = start.toEpochDay())), standardPlanId = "p", sessions = sessions)

    @Test
    fun `Das Soll bleibt vom Beginn des Zyklus`() {
        val start = CycleStats.remember(data(monday.minusWeeks(1)), monday.minusWeeks(1))
        val cycle = start.cycles.single()
        assertEquals(listOf(4, 5), cycle.days.map { it.sets })
        assertEquals(cycle.start, cycle.from)
        // Eine Planänderung danach ändert das Soll nicht.
        val changed = start.copy(plans = start.plans.map { p -> p.copy(days = p.days.take(1)) })
        assertSame(changed, CycleStats.remember(changed, today))
        // Ein verschobener Deload verlängert denselben Zyklus.
        val later = start.copy(plans = listOf(Rules.withWeek(start.plans[0], 1, monday.plusWeeks(1))))
        assertSame(later, CycleStats.remember(later, monday.plusWeeks(1)))
        assertEquals(4, CycleStats.all(later, monday.plusWeeks(1)).last().weeks.size)
        // Drei Wochen später läuft der nächste.
        assertEquals(2, CycleStats.remember(start, monday.plusWeeks(2)).cycles.size)
    }

    @Test
    fun `Laeuft der Zyklus schon, zaehlt das Soll erst ab dieser Woche`() {
        val known = CycleStats.remember(data(monday.minusWeeks(1), listOf(bench(monday.minusWeeks(1), 80.0))), today)
        assertEquals(monday.toEpochDay(), known.cycles.single().from)
        val view = CycleStats.all(known, today).last()
        assertNull(view.goal)
        val trained = known.copy(sessions = known.sessions + bench(monday, 80.0))
        val goal = CycleStats.all(trained, today).last().goal!!
        assertEquals(monday, goal.since)
        assertEquals(listOf(1, 1, 2, 4), listOf(goal.trainings, goal.trainingsGoal, goal.sets, goal.setsGoal))
    }

    @Test
    fun `Plan gegen geschafft und 1RM gegen den Zyklus davor`() {
        val start = monday.minusWeeks(1)
        val before = CycleStats.remember(data(start), start)
        val now = before.copy(
            sessions = listOf(
                bench(start.minusWeeks(3), 80.0), bench(start.minusWeeks(1), 60.0, deload = true),
                session(start, log("bankdruecken", set(85.0, 6), set(85.0, 6), set(85.0, 5), set(85.0, 9))),
                bench(monday, 82.5),
            ),
        )
        val all = CycleStats.all(now, today)
        assertEquals(listOf(1, 2), all.map { it.number })
        assertNull(all[0].goal)
        assertNull(all[0].week)
        assertTrue(all[0].weeks.last().deload)
        val view = all[1]
        assertEquals(1, view.week)
        assertEquals(listOf(4, 2, null), view.weeks.map { it.sets })
        assertEquals(listOf(false, false, true), view.weeks.map { it.deload })
        val goal = view.goal!!
        // Vorige Woche waren zwei Trainings geplant, in dieser zählt erst der trainierte Tag.
        assertEquals(listOf(2, 3, 6, 13), listOf(goal.trainings, goal.trainingsGoal, goal.sets, goal.setsGoal))
        assertEquals(listOf(4, 6), listOf(goal.inRange, goal.rated))
        assertEquals(46, goal.percent)
        assertNull(goal.since)
        val max = view.maxima.single()
        assertEquals(96.0, max.before, 0.01)
        assertEquals(110.5, max.now, 0.01)
    }

    @Test
    fun `Ohne Zyklus im Plan gibt es keine Zyklen`() {
        val data = AppData(plans = listOf(plan), standardPlanId = "p", sessions = listOf(bench(monday, 80.0)))
        assertTrue(CycleStats.all(data, today).isEmpty())
        assertSame(data, CycleStats.remember(data, today))
        assertNotNull(TrainingStats.cards(data, today))
    }

    @Test
    fun `Hilfslinien sind rund und umschliessen die Werte`() {
        assertEquals(listOf(98.0, 100.0, 102.0, 104.0, 106.0), ticks(99.0, 104.8))
        ticks(80.0, 80.0).let { assertTrue(it.first() <= 80 && it.last() >= 80 && it.size >= 2) }
        assertEquals(5.0, roof(4.5), 0.0)
        assertEquals(60.0, roof(52.0), 0.0)
        assertFalse(roof(1.0) < 1)
    }
}
