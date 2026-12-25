package de.gainsferatu.app

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.LoggedSet
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.domain.AlphaHistory
import de.gainsferatu.app.domain.HistoryImport
import de.gainsferatu.app.domain.HistorySpan
import de.gainsferatu.app.domain.PlanImportException
import de.gainsferatu.app.domain.RawHistory
import de.gainsferatu.app.domain.RawLogged
import de.gainsferatu.app.domain.RawName
import de.gainsferatu.app.domain.RawSession
import de.gainsferatu.app.domain.RawSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class HistoryImportTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.of(2026, 12, 25)
    private val bench = RawName("Bankdrücken")

    private fun raw(day: LocalDate, seconds: Long = 3600, sets: List<RawSet> = listOf(RawSet(80.0, 8, 2.0))) =
        RawSession("Push", day.atTime(18, 0), seconds, listOf(RawLogged(bench, sets)))

    private fun ms(at: LocalDateTime) = at.atZone(zone).toInstant().toEpochMilli()

    private fun fresh(data: AppData, raw: RawHistory, span: HistorySpan = HistorySpan.MONAT) = HistoryImport.fresh(data, raw, span, today, zone)

    private fun add(data: AppData, sessions: List<RawSession>) = HistoryImport.apply(data, sessions, mapOf(bench to "bankdruecken"), zone)

    @Test
    fun `Zeitraum grenzt die Trainings ein`() {
        val raw = RawHistory(listOf(today.minusDays(3), LocalDate.of(2026, 11, 25), LocalDate.of(2026, 11, 24), LocalDate.of(2026, 1, 5)).map { raw(it) })
        assertEquals(2, fresh(AppData(), raw).size)
        assertEquals(3, fresh(AppData(), raw, HistorySpan.QUARTAL).size)
        assertEquals(4, fresh(AppData(), raw, HistorySpan.ALLES).size)
    }

    @Test
    fun `Zweites Einlesen legt nichts doppelt an`() {
        val raw = RawHistory(listOf(raw(today.minusDays(9)), raw(today.minusDays(2))))
        val first = add(AppData(), fresh(AppData(), raw))
        assertEquals(2, first.added.size)
        assertTrue(fresh(first.data, raw).isEmpty())
    }

    @Test
    fun `Training aus der App zur gleichen Zeit bleibt das einzige`() {
        val day = today.minusDays(2)
        val own = Session(title = "Push", startedAt = ms(day.atTime(18, 10)), durationSec = 3000)
        val raw = RawHistory(listOf(raw(day), raw(day.minusDays(1))))
        assertEquals(listOf(day.minusDays(1)), fresh(AppData(sessions = listOf(own)), raw).map { it.start.toLocalDate() })
    }

    @Test
    fun `Aufzeichnung der Uhr geht in der Einheit auf`() {
        val day = today.minusDays(2)
        val watch = Session(id = "hc-1", kind = SessionKind.UHR, title = "Krafttraining", startedAt = ms(day.atTime(18, 5)), durationSec = 3300, kcal = 410, avgPulse = 121, source = Source.UHR)
        val result = add(AppData(sessions = listOf(watch)), listOf(raw(day, seconds = 0)))
        val session = result.data.sessions.single()
        assertEquals(410, session.kcal)
        assertEquals(121, session.avgPulse)
        assertEquals(3300L, session.durationSec)
        assertEquals(SessionKind.KRAFT, session.kind)
        assertEquals(listOf(watch), result.replaced)
    }

    @Test
    fun `Saetze behalten Gewicht, Wiederholungen und Anstrengung`() {
        val sets = listOf(RawSet(40.0, 12, warmup = true), RawSet(82.5, 8, 2.0), RawSet(82.5, 6, 0.0), RawSet(80.0, 7), RawSet(80.0, 0), RawSet(0.0, 10), RawSet(-20.0, 5))
        val exercise = add(AppData(), listOf(raw(today, sets = sets))).data.sessions.single().exercises.single()
        assertEquals(
            LoggedExercise(
                "bankdruecken", 6, 8,
                listOf(LoggedSet(40.0, 12, 8, SetKind.AUFWAERMEN), LoggedSet(82.5, 8, 8), LoggedSet(82.5, 6, 10), LoggedSet(80.0, 7, 8)),
            ),
            exercise,
        )
    }

    /** Erfundene Werte im Aufbau der echten Datei. */
    private val file = """
        "Oberkörper/Arme · Tag 2 · Woche 3 · Mein Plan";"2026-12-03 7:04 Uhr";"1:06 Std."
        "1. Bankdrücken · Langhantel · 10 Wdh"
        #;KG;WDH
        1;62,5;10
        2;60;9
        3;-;-
        "2. Beinheben auf dem Boden · Körpergewicht · 15 Wdh · Superset 1"
        #;WDH
        1;14
        "3. Klimmzüge mit Unterstützung · Maschine · 8 Wdh"
        #;KG;WDH
        1;+5;4
        2;-0;6
        3;-17,5;8

        "Beine · Einzelnes Workout";"2026-12-01 18:30 Uhr";"53 Min."
        "1. Kniebeugen · Langhantel · 8 Wdh"
        #;KG;WDH;RIR
        1;90;8;1,5
    """.trimIndent().replace("\n", "\r\n")

    @Test
    fun `Datei aus Alpha Progression lesen`() {
        val raw = AlphaHistory.parse("\uFEFF$file")
        assertTrue(raw.notes.isEmpty())
        val (upper, legs) = raw.sessions
        assertEquals("Oberkörper/Arme", upper.title)
        assertEquals(LocalDateTime.of(2026, 12, 3, 7, 4), upper.start)
        assertEquals(listOf(3960L, 3180L), raw.sessions.map { it.durationSec })
        assertEquals(
            listOf(RawName("Bankdrücken", Equipment.LANGHANTEL), RawName("Beinheben auf dem Boden", Equipment.KOERPERGEWICHT), RawName("Klimmzüge mit Unterstützung", Equipment.GERAET)),
            upper.exercises.map { it.name },
        )
        assertEquals(listOf(RawSet(62.5, 10), RawSet(60.0, 9)), upper.exercises[0].sets)
        assertEquals(listOf(RawSet(0.0, 14)), upper.exercises[1].sets)
        assertEquals(listOf(RawSet(5.0, 4), RawSet(0.0, 6), RawSet(-17.5, 8)), upper.exercises[2].sets)
        assertEquals(listOf(RawSet(90.0, 8, 1.5)), legs.exercises.single().sets)
    }

    @Test
    fun `Fremde Dateien und Spalten werden abgelehnt`() {
        assertFalse(AlphaHistory.matches("Tag;Übung;Sätze;Wiederholungen\nPush;Dips;3;10"))
        assertThrows(PlanImportException::class.java) { AlphaHistory.parse("Hallo") }
        assertThrows(PlanImportException::class.java) { AlphaHistory.parse(file.replace("#;KG;WDH", "#;LBS;WDH")) }
    }

    @Test
    fun `Gleiche Uebung unter zwei Namen steht nur einmal in der Einheit`() {
        val narrow = RawName("Bankdrücken eng")
        val one = raw(today).let { it.copy(exercises = it.exercises + RawLogged(narrow, listOf(RawSet(50.0, 12)))) }
        val session = HistoryImport.apply(AppData(), listOf(one), mapOf(bench to "bankdruecken", narrow to "bankdruecken"), zone).data.sessions.single()
        assertEquals(listOf(80.0, 50.0), session.exercises.single().sets.map { it.kg })
    }

    @Test
    fun `Uebungen ohne Zuordnung bleiben draussen`() {
        val other = RawSession("Pull", today.atTime(9, 0), 0, listOf(RawLogged(RawName("Klimmzug"), listOf(RawSet(0.0, 8)))))
        val result = add(AppData(), listOf(raw(today), other))
        assertEquals(listOf("Push"), result.data.sessions.map { it.title })
        assertNull("Ohne Körpergewicht keine Kalorien", result.data.sessions.single().kcal)
    }
}
