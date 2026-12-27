package de.gainsferatu.app

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Catalog
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.domain.AlphaHistory
import de.gainsferatu.app.domain.ExerciseMatcher
import de.gainsferatu.app.domain.HevyHistory
import de.gainsferatu.app.domain.HistoryImport
import de.gainsferatu.app.domain.HistorySpan
import de.gainsferatu.app.domain.PlanImportException
import de.gainsferatu.app.domain.RawName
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

/** Erfundene Werte im Aufbau der Workouts-Datei von Hevy (Stand Dezember 2026). */
object HevyFile {
    const val HEAD = "\"title\",\"start_time\",\"end_time\",\"description\",\"exercise_title\",\"superset_id\",\"exercise_notes\",\"set_index\",\"set_type\",\"weight_kg\",\"reps\",\"distance_km\",\"duration_seconds\",\"rpe\""
    private const val PULL = "\"Einheit B\",\"3 Dec 2026, 18:00\",\"3 Dec 2026, 19:06\",\"Gut, \"\"richtig\"\" gut\nzweite Zeile\""
    private const val LEGS = "\"Beine\",\"1 Dec 2026, 07:30\",\"1 Dec 2026, 08:15\",\"\""
    val text = listOf(
        HEAD,
        "$PULL,\"Bent Over Row (Barbell)\",,\"\",0,\"warmup\",40,10,,,",
        "$PULL,\"Bent Over Row (Barbell)\",,\"\",1,\"normal\",62.5,8,,,8.5",
        "$PULL,\"Bent Over Row (Barbell)\",,\"\",2,\"failure\",62.5,7,,,",
        "$PULL,\"Bent Over Row (Barbell)\",,\"\",3,\"dropset\",50,9,,,",
        "$PULL,\"Pull Up (Assisted)\",1,\"\",0,\"normal\",20,8,,,",
        "$PULL,\"Pull Up (Weighted)\",1,\"\",0,\"normal\",5,4,,,",
        "$PULL,\"Plank\",,\"\",0,\"normal\",,,,60,",
        "$PULL,\"Treadmill\",,\"\",0,\"normal\",,,2.5,900,",
        "$LEGS,\"Squat (Barbell)\",,\"\",0,\"normal\",90,8,,,",
        "$LEGS,\"Squat (Barbell)\",,\"\",1,\"normal\",,,,,",
    ).joinToString("\r\n", "\uFEFF")
}

class HevyHistoryTest {
    private val zone = ZoneId.of("Europe/Berlin")

    @Test
    fun `Datei aus Hevy lesen`() {
        assertTrue(HevyHistory.matches(HevyFile.text))
        assertFalse(AlphaHistory.matches(HevyFile.text))
        val raw = HevyHistory.parse(HevyFile.text)
        assertEquals(listOf("1 Ausdauer-Eintrag fällt weg, hier kommen nur Kraftübungen an."), raw.notes)
        val (pull, legs) = raw.sessions
        assertEquals("Einheit B", pull.title)
        assertEquals(LocalDateTime.of(2026, 12, 3, 18, 0), pull.start)
        assertEquals(listOf(3960L, 2700L), raw.sessions.map { it.durationSec })
        assertEquals(
            listOf(RawName("Bent Over Row", Equipment.LANGHANTEL), RawName("Pull Up", Equipment.KOERPERGEWICHT), RawName("Plank")),
            pull.exercises.map { it.name },
        )
        assertEquals(
            listOf(RawSet(40.0, 10, warmup = true), RawSet(62.5, 8, 1.5), RawSet(62.5, 7, 0.0), RawSet(50.0, 9, drop = true)),
            pull.exercises[0].sets,
        )
        assertEquals("Unterstützung zieht ab", listOf(RawSet(-20.0, 8), RawSet(5.0, 4)), pull.exercises[1].sets)
        assertEquals(listOf(RawSet(0.0, 60, seconds = true)), pull.exercises[2].sets)
        assertEquals("Leere Sätze fallen weg", listOf(RawSet(90.0, 8)), legs.exercises.single().sets)
    }

    @Test
    fun `Uebernommene Trainings kommen kein zweites Mal`() {
        val raw = HevyHistory.parse(HevyFile.text)
        fun fresh(data: AppData) = HistoryImport.fresh(data, raw, HistorySpan.MONAT, LocalDate.of(2026, 12, 26), zone)
        val ids = raw.sessions.flatMap { s -> s.exercises.map { it.name } }.distinct().associateWith { ExerciseMatcher.match(it.name, it.equipment, emptyList()).exercise.id }
        val data = HistoryImport.apply(AppData(), fresh(AppData()), ids, zone).data
        assertTrue(fresh(data).isEmpty())
        val row = data.sessions.first { it.title == "Einheit B" }.exercises.first { it.exerciseId == "rudern_lh" }
        assertEquals(listOf(SetKind.AUFWAERMEN, SetKind.ARBEIT, SetKind.ARBEIT, SetKind.DROP), row.sets.map { it.kind })
        assertEquals("Drops zählen nicht zum Ziel", 7 to 8, row.repMin to row.repMax)
        // Dieselbe Uhrzeit aus einer anderen App ist dasselbe Training.
        val alpha = raw.copy(sessions = raw.sessions.map { it.copy(prefix = HistoryImport.ALPHA) })
        assertTrue(HistoryImport.fresh(data, alpha, HistorySpan.MONAT, LocalDate.of(2026, 12, 26), zone).isEmpty())
    }

    @Test
    fun `Plan aus dem letzten Training jeder Einheit`() {
        val raw = HevyHistory.parse(HevyFile.text)
        val older = raw.sessions[0].let { it.copy(start = it.start.minusDays(7), exercises = it.exercises.take(1)) }
        val history = raw.copy(sessions = raw.sessions + older)
        val names = raw.sessions.flatMap { s -> s.exercises.map { it.name } }.distinct().associateWith { ExerciseMatcher.match(it.name, it.equipment, emptyList()).exercise }
        fun plan(map: Map<RawName, Exercise>) = HistoryImport.plan(history, HistorySpan.MONAT, LocalDate.of(2026, 12, 26), map)
        val days = plan(names)
        assertEquals(listOf("Beine", "Einheit B"), days.map { it.name })
        // Aufwärm- und Dropsätze gehören nicht zum Ziel.
        assertEquals(listOf(Triple(2, 7, 8), Triple(2, 4, 8), Triple(1, 60, 60)), days[1].items.map { Triple(it.sets, it.repMin, it.repMax) })
        assertTrue(days[1].items.none { it.superset })
        assertEquals("Abgewählte Übungen fehlen", 2, plan(names - RawName("Plank"))[1].items.size)
        val paired = HevyHistory.parse(HevyFile.text.replace("\"Plank\",,", "\"Plank\",1,"))
        assertEquals(listOf(false, true, false), HistoryImport.plan(paired, HistorySpan.MONAT, LocalDate.of(2026, 12, 26), names)[1].items.map { it.superset })
    }

    @Test
    fun `Sekunden zaehlen nur bei Uebungen nach Zeit`() {
        val sets = listOf(RawSet(0.0, 60, seconds = true), RawSet(0.0, 12))
        assertEquals(2, HistoryImport.usable(Catalog.byId.getValue("plank"), sets).size)
        assertEquals(1, HistoryImport.usable(Catalog.byId.getValue("liegestuetz"), sets).size)
    }

    @Test
    fun `Datum in allen bekannten Schreibweisen`() {
        val expected = LocalDateTime.of(2026, 3, 5, 17, 0)
        listOf("5 Mar 2026, 17:00", "05 Mar 2026, 17:00", "5. März 2026, 17:00", "Mar 5, 2026, 5:00 PM", "2026-03-05 17:00:00").forEach {
            assertEquals(it, expected, HevyHistory.date(it))
        }
        assertEquals(LocalDateTime.of(2026, 3, 5, 0, 30), HevyHistory.date("Mar 5, 2026, 12:30 AM"))
        assertNull(HevyHistory.date("gestern"))
        assertNull(HevyHistory.date("31 Feb 2026, 10:00"))
    }

    @Test
    fun `Pfund werden umgerechnet, andere Dateien abgelehnt`() {
        val lbs = HevyFile.text.replace("weight_kg", "weight_lbs").replace("Squat (Barbell)\",,\"\",0,\"normal\",90", "Squat (Barbell)\",,\"\",0,\"normal\",225")
        assertEquals(102.06, HevyHistory.parse(lbs).sessions[1].exercises.single().sets.single().kg, 0.0)
        assertFalse(HevyHistory.matches("date,weight_kg,fat_percent\n2026-12-01,80,15"))
        assertThrows(PlanImportException::class.java) { HevyHistory.parse("Hallo") }
        assertThrows(PlanImportException::class.java) { HevyHistory.parse(HevyFile.text.replace("Dec 2026", "Xyz")) }
    }

    @Test
    fun `Uebungen aus Hevy finden die richtige Entsprechung`() {
        fun id(title: String) = HevyHistory.name(title).let { ExerciseMatcher.match(it.name, it.equipment, emptyList()) }.let {
            assertTrue("$title ist unsicher", it.certain)
            it.exercise.id
        }
        mapOf(
            "Bench Press (Barbell)" to "bankdruecken", "Bench Press - Close Grip (Barbell)" to "bank_eng", "Butterfly (Pec Deck)" to "butterfly",
            "Cable Fly Crossovers" to "kabelzug_brust", "Chest Dip (Assisted)" to "dips", "Triceps Dip" to "dips", "Bench Dip" to "bankdips",
            "Seated Overhead Press (Barbell)" to "schulterdruecken_lh", "Shoulder Press (Machine Plates)" to "schulterpresse",
            "Single Arm Lateral Raise (Cable)" to "seitheben_kabel", "Rear Delt Reverse Fly (Machine)" to "reverse_butterfly", "Face Pull" to "face_pull",
            "Pull Up (Weighted)" to "klimmzug", "Chin Up" to "chin_up", "Lat Pulldown (Cable)" to "latzug", "Lat Pulldown - Close Grip (Cable)" to "latzug_eng",
            "Straight Arm Lat Pulldown (Cable)" to "ueberzug_kabel", "Rope Straight Arm Pulldown" to "ueberzug_kabel", "Dumbbell Row" to "rudern_kh",
            "Seated Cable Row - V Grip (Cable)" to "rudern_kabel", "Iso-Lateral Row (Machine)" to "rudern_geraet", "T Bar Row" to "t_bar",
            "Straight Leg Deadlift" to "rumaen_kreuzheben", "Back Extension (Hyperextension)" to "rueckenstrecker",
            "Bicep Curl (Dumbbell)" to "curls_kh", "Bicep Curl (Cable)" to "kabelcurls", "Preacher Curl (Machine)" to "scottcurls", "Hammer Curl (Dumbbell)" to "hammercurls",
            "Triceps Rope Pushdown" to "trizeps_kabel", "Skullcrusher (Barbell)" to "french_press", "Triceps Kickback (Dumbbell)" to "kickbacks",
            "Squat (Barbell)" to "kniebeuge", "Walking Lunge (Dumbbell)" to "ausfallschritt", "Leg Press (Machine)" to "beinpresse",
            "Hanging Knee Raise" to "beinheben_haengend", "Lying Leg Raise" to "beinheben_liegend", "Bankdrücken (Langhantel)" to "bankdruecken",
        ).forEach { (title, expected) -> assertEquals(title, expected, id(title)) }
    }
}
