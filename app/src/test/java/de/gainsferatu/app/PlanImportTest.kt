package de.gainsferatu.app

import de.gainsferatu.app.data.Catalog
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.domain.AlphaProgression
import de.gainsferatu.app.domain.ExerciseMatcher
import de.gainsferatu.app.domain.PlanImport
import de.gainsferatu.app.domain.PlanImportException
import de.gainsferatu.app.domain.RawItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class PlanImportTest {
    @Test
    fun `Freier Text mit Planname, Tagen und Pausen`() {
        val plan = PlanImport.parse(
            """
            Oberkörper Unterkörper

            Tag 1: Oberkörper
            - Bankdrücken 4 x 6-8, Pause 2:30
            - 3x10 Seitheben (Kurzhanteln)
            2. Latzug: 3 Sätze à 8 bis 12 Wdh. 90 s
            Tag 2
            Kniebeuge 5×5 Pause 3 min
            Unterarmstütz 3 x 45 Sek.
            """.trimIndent(),
        )
        assertEquals("Oberkörper Unterkörper", plan.name)
        assertEquals(listOf("Tag 1: Oberkörper", "Tag 2"), plan.days.map { it.name })
        assertEquals(
            listOf(
                RawItem("Bankdrücken", null, 4, 6, 8, 150),
                RawItem("Seitheben", Equipment.KURZHANTEL, 3, 10, 10, null),
                RawItem("Latzug", null, 3, 8, 12, 90),
            ),
            plan.days[0].items,
        )
        assertEquals(listOf(RawItem("Kniebeuge", null, 5, 5, 5, 180), RawItem("Unterarmstütz", null, 3, 45, 45, null)), plan.days[1].items)
    }

    @Test
    fun `CSV mit Semikolon, Anfuehrungszeichen und fehlenden Werten`() {
        val plan = PlanImport.parse(
            "Tag;Übung;Sätze;Wiederholungen;Pause\nPush;\"Bankdrücken; flach\";4;8-10;120\n;Dips;3;12;\nPull;Rudern;;10;\n2;Klimmzüge;3;5–8;2 min",
        )
        assertEquals(listOf("Push", "Tag 2"), plan.days.map { it.name })
        assertEquals(RawItem("Bankdrücken; flach", null, 4, 8, 10, 120), plan.days[0].items[0])
        assertEquals(RawItem("Dips", null, 3, 12, 12, null), plan.days[0].items[1])
        assertEquals(120, plan.days[1].items[0].restSec)
        assertEquals(1, plan.notes.size)
    }

    @Test
    fun `Text ohne Uebungen wird abgelehnt`() {
        assertThrows(PlanImportException::class.java) { PlanImport.parse("Hallo\nWelt") }
        assertThrows(PlanImportException::class.java) { PlanImport.parse("  \n ") }
    }

    @Test
    fun `Uebungen aus Alpha Progression finden die richtige Entsprechung`() {
        fun id(name: String, gear: Equipment) = ExerciseMatcher.match(name, gear, emptyList()).let {
            assertTrue("$name ist unsicher", it.certain)
            it.exercise.id
        }
        assertEquals("bulgarische", id("Bulgarian Split Squats", Equipment.KURZHANTEL))
        assertEquals("sissy_squat", id("Sissy Squat", Equipment.KOERPERGEWICHT))
        assertEquals("kniebeugensprung", id("Squat Jumps", Equipment.KOERPERGEWICHT))
        assertEquals("goblet_sumo", id("Sumo Goblet Squats", Equipment.KURZHANTEL))
        assertEquals("wadenheben_lh", id("Standing Calf Raises", Equipment.LANGHANTEL))
        assertEquals("sit_up", id("Sit-Ups", Equipment.KOERPERGEWICHT))
        assertEquals("bankdruecken", id("Bench Press", Equipment.LANGHANTEL))
        assertEquals("schraegbank_kh", id("Incline Bench Press", Equipment.KURZHANTEL))
        assertEquals("fliegende", id("Flys", Equipment.KURZHANTEL))
        assertEquals("schraegbank_curls", id("Incline Curls", Equipment.KURZHANTEL))
        assertEquals("hammercurls", id("Hammer Curls", Equipment.KURZHANTEL))
        assertEquals("curls_kh", id("Twist Curls", Equipment.KURZHANTEL))
        assertEquals("kreuzheben", id("Deadlifts", Equipment.LANGHANTEL))
        assertEquals("rudern_untergriff", id("Bent-Over Rows with Reverse Grip", Equipment.LANGHANTEL))
        assertEquals("rudern_kh", id("One-Arm Rows", Equipment.KURZHANTEL))
        assertEquals("klappmesser", id("Jack Knife", Equipment.KOERPERGEWICHT))
        assertEquals("reverse_crunch", id("Reverse Crunches", Equipment.KOERPERGEWICHT))
        assertEquals("beinheben_haengend", id("Hanging Leg Raises", Equipment.KOERPERGEWICHT))
        assertEquals("dead_hang", id("Dead Hang", Equipment.GERAET))
        assertEquals("schulterdruecken_kh", id("Seated Shoulder Press", Equipment.KURZHANTEL))
        assertEquals("fliegende_schraeg_reverse", id("Incline Reverse Flys", Equipment.KURZHANTEL))
        assertEquals("seitheben_kh", id("Lateral Raises", Equipment.KURZHANTEL))
        assertEquals("shrugs_lh", id("Shrugs", Equipment.LANGHANTEL))
        assertEquals("trizeps_kh", id("Overhead Triceps Extensions", Equipment.KURZHANTEL))
        assertEquals("french_press", id("Skull Crushers", Equipment.LANGHANTEL))
    }

    @Test
    fun `Baender werden eine eigene Uebung mit Muskeln der Vorlage`() {
        val band = ExerciseMatcher.match("Triceps Pushdowns", Equipment.BAND, emptyList())
        assertTrue(band.isNew && band.certain)
        assertEquals("Trizepsdrücken (Widerstandsband)", band.exercise.name)
        assertEquals(Catalog.byId.getValue("trizeps_kabel").primary, band.exercise.primary)
        val saved = band.exercise.copy(id = "eigene-1")
        assertEquals("eigene-1", ExerciseMatcher.match("Triceps Pushdowns", Equipment.BAND, listOf(saved)).exercise.id)
    }

    @Test
    fun `Jede eigene Uebung findet sich selbst`() {
        Catalog.all.forEach { assertEquals(it.name, it.id, ExerciseMatcher.match(it.name, null, emptyList()).exercise.id) }
        val unknown = ExerciseMatcher.match("Zottman Superdrücken", null, emptyList())
        assertTrue(unknown.isNew && !unknown.certain)
    }
}

/** Baut eine Planseite im Aufbau von alphaprogression.com nach (Stand Dezember 2026). */
object AlphaPage {
    private val plan = listOf(
        "Beine/Bauch" to "Bulgarian Split Squats|Kurzhanteln|4|8;Sissy Squat|Körpergewicht|3|10;Squat Jumps|Körpergewicht|4|15;Sumo Goblet Squats|Kurzhanteln|5|12;Wadenheben im Stehen|Langhantel|4|10;Sit-Ups|Körpergewicht|4|12;Seitheben|Kurzhanteln|3|10",
        "Brust/Bizeps" to "Bankdrücken|Langhantel|4|10;Schrägbank\u00ADdrücken|Kurzhanteln|4|8-10;Fliegende|Kurzhanteln|3|12;Schrägbank Curls|Kurzhanteln|4|10;Hammer Curls|Kurzhanteln|3|10;Curls mit Drehung nach außen|Kurzhanteln|4|10",
        "Rücken &amp; Bauch" to "Kreuzheben|Langhantel|4|10;Rudern weit mit Neutralgriff|Widerstandsbänder|3|10;Vorgebeugtes Rudern mit Untergriff|Langhantel|3|10;Einarmiges Rudern|Kurzhanteln|3|10;Überzüge|Widerstandsbänder|3|10;Klappmesser|Körpergewicht|3|15|first;Beinheben auf dem Boden|Körpergewicht|3|15|last;Hängendes Beinheben|Körpergewicht|3|18",
        "Schulter/Trizeps" to "Dead Hang|Maschine|1|10;Schulterdrücken im Sitzen|Kurzhanteln|4|12;Reverse Flys auf der Schrägbank|Kurzhanteln|4|12;Seitheben|Kurzhanteln|4|12;Nackenheben|Hex-Bar|3|10;Trizepsdrücken|Widerstandsbänder|4|12;Trizepsdrücken über dem Kopf|Kurzhanteln|4|12;Stirnpressen|SZ-Stange|3|10",
    )

    fun html(): String = buildString {
        append("<html><body><nav><h3>Menü</h3></nav><main><section class=\"shared-content\"><div class=\"container\">\n<h1>4er Split Hammer</h1>\n")
        append("<p class=\"subtitle\">\n 4&nbsp;Tage </p>")
        plan.forEach { (day, items) ->
            append("<div class=\"card\"><h3>$day</h3><p class=\"subtitle\">7&nbsp;Übungen&nbsp;· 27&nbsp;Sätze</p><ul class=\"exercise-list\">\n")
            items.split(';').map { it.split('|') }.forEach { i ->
                val superset = i.getOrNull(4)
                append("<li ${if (superset != null) "class=\"supersets $superset\"" else ""}>\n<div class=\"img\">S</div> <div class=\"column\">\n")
                append("<div class=\"title\">${i[0]}&nbsp;· ${i[1]}</div>\n<div class=\"subtitle\">\n   ${i[2]}&nbsp;Sätze&nbsp;· ${i[3]}&nbsp;Wdh ")
                append(if (superset != null) "&nbsp;· Supersets" else "").append("</div>\n</div>\n</li>\n")
            }
            append("</ul></div>")
        }
        append("</div></section></main></body></html>")
    }
}

class AlphaProgressionTest {
    @Test
    fun `Link wird in jeder Form erkannt`() {
        listOf(
            "https://alphaprogression.com/21PHYy", "Schau mal: https://alphaprogression.com/de/21PHYy Viel Spaß!",
            "alphaprogression.com/en/21PHYy", "alphaprogression://21PHYy",
        ).forEach { assertEquals(it, "21PHYy", AlphaProgression.code(it)) }
        listOf("https://alphaprogression.com/de/blog/plan", "https://alphaprogression.com/de", "Bankdrücken 4x8").forEach { assertEquals(it, null, AlphaProgression.code(it)) }
    }

    @Test
    fun `Planseite wird vollstaendig gelesen und zugeordnet`() {
        val plan = AlphaProgression.parse(AlphaPage.html())
        assertEquals("4er Split Hammer", plan.name)
        assertEquals(listOf("Beine/Bauch", "Brust/Bizeps", "Rücken & Bauch", "Schulter/Trizeps"), plan.days.map { it.name })
        assertEquals(listOf(7, 6, 8, 8), plan.days.map { it.items.size })
        assertEquals(RawItem("Schrägbankdrücken", Equipment.KURZHANTEL, 4, 8, 10), plan.days[1].items[1])
        assertEquals(listOf("Klappmesser"), plan.days.flatMap { it.items }.filter { it.superset }.map { it.name })

        val matches = plan.days.map { d -> d.items.map { ExerciseMatcher.match(it.name, it.equipment, emptyList()) } }
        matches.flatten().forEach { assertTrue("${it.exercise.name} ist unsicher", it.certain) }
        assertEquals(
            listOf(
                listOf("bulgarische", "sissy_squat", "kniebeugensprung", "goblet_sumo", "wadenheben_lh", "sit_up", "seitheben_kh"),
                listOf("bankdruecken", "schraegbank_kh", "fliegende", "schraegbank_curls", "hammercurls", "curls_kh"),
                listOf("kreuzheben", "", "rudern_untergriff", "rudern_kh", "", "klappmesser", "beinheben_liegend", "beinheben_haengend"),
                listOf("dead_hang", "schulterdruecken_kh", "fliegende_schraeg_reverse", "seitheben_kh", "shrugs_lh", "", "trizeps_kh", "french_press"),
            ),
            matches.map { day -> day.map { it.exercise.id } },
        )
    }

    @Test
    fun `Andere Seiten ergeben eine verstaendliche Meldung`() {
        assertThrows(PlanImportException::class.java) { AlphaProgression.parse("<html><h1>Startseite</h1></html>") }
    }

    /** Prüft die echte Seite, nur auf Wunsch: ALPHA_LINK=https://alphaprogression.com/… */
    @Test
    fun `Echte Seite`() {
        val code = System.getenv("ALPHA_LINK")?.let(AlphaProgression::code)
        assumeTrue(code != null)
        val plan = AlphaProgression.parse(AlphaProgression.download(AlphaProgression.url(code!!)))
        assertTrue(plan.days.isNotEmpty() && plan.notes.isEmpty())
        plan.days.flatMap { it.items }.forEach { assertTrue(it.name, ExerciseMatcher.match(it.name, it.equipment, emptyList()).certain) }
    }
}
