package de.gainsferatu.app

import de.gainsferatu.app.data.ActiveItem
import de.gainsferatu.app.data.ActiveSession
import de.gainsferatu.app.data.ActiveSet
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.BackupCodec
import de.gainsferatu.app.data.Band
import de.gainsferatu.app.data.Catalog
import de.gainsferatu.app.data.CoachEvent
import de.gainsferatu.app.data.CoachLevel
import de.gainsferatu.app.data.CoachMemory
import de.gainsferatu.app.data.Gear
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.LoggedSet
import de.gainsferatu.app.data.Muscle
import de.gainsferatu.app.data.Place
import de.gainsferatu.app.data.PlanItem
import de.gainsferatu.app.data.SayKind
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.SetState
import de.gainsferatu.app.data.Settings
import de.gainsferatu.app.data.move
import de.gainsferatu.app.data.possibleWith
import de.gainsferatu.app.domain.Alternatives
import de.gainsferatu.app.domain.Coach
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.TrainingStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachTest {
    private val now = 1_798_000_000_000L
    private val hotel = setOf(Gear.BAND)
    private val home = setOf(Gear.KURZHANTEL, Gear.BANK, Gear.BAND)

    private fun exercise(id: String) = Catalog.byId.getValue(id)
    private fun find(id: String, gear: Set<Gear>, vararg taken: String) =
        Alternatives.find(AppData(), exercise(id), gear, taken.toSet()).map { it.id }

    private fun past(daysAgo: Int, id: String, vararg sets: LoggedSet) =
        Session(title = "Test", startedAt = now - daysAgo * Rules.DAY_MS, exercises = listOf(LoggedExercise(id, 6, 8, sets.toList())))

    private fun data(level: CoachLevel, vararg sessions: Session, memory: CoachMemory = CoachMemory()) =
        AppData(sessions = sessions.toList(), settings = Settings(coach = level), coach = memory)

    private fun item(id: String, vararg sets: Pair<Int, Int>, open: Int = 0, kg: Double = 85.0) = ActiveItem(
        id = id, exerciseId = id, repMin = 6, repMax = 8, restSec = 150,
        sets = sets.map { (reps, rpe) -> ActiveSet(kg, reps, rpe, state = SetState.FERTIG, restSec = 150) } + List(open) { ActiveSet(kg, 8, restSec = 150) },
    )

    private fun session(vararg items: ActiveItem, deload: Boolean = false, recovery: Int? = null) =
        ActiveSession(planId = null, dayId = null, title = "Test", startedAt = now, deload = deload, recovery = recovery, items = items.toList())

    private fun after(data: AppData, s: ActiveSession, set: Int) = Coach.afterSet(data, s, 0, set, now)?.say

    @Test
    fun `Jede Uebung hat eine Bewegung und einen Ort`() {
        assertEquals(emptyList<String>(), Catalog.all.filter { it.move == null }.map { it.id })
        assertTrue(Catalog.all.all { it.possibleWith(Gear.entries.toSet()) })
        assertFalse(exercise("bankdruecken_kh").possibleWith(setOf(Gear.KURZHANTEL)))
        assertTrue(exercise("bankdruecken_kh").possibleWith(setOf(Gear.KURZHANTEL, Gear.BANK)))
        assertFalse(exercise("klimmzug").possibleWith(emptySet()))
        assertTrue(exercise("liegestuetz").possibleWith(emptySet()))
        java.io.File("build/ersatz.txt").writeText(
            Catalog.all.joinToString("\n") { e -> "${e.name}: zuhause ${if (e.possibleWith(home)) "ok" else find(e.id, home).take(3).toString()}, hotel ${if (e.possibleWith(hotel)) "ok" else find(e.id, hotel).take(3).toString()}" },
        )
    }

    @Test
    fun `Ersatz passt zu Muskel, Bewegung und Equipment`() {
        assertEquals("bankdruecken_kh", find("bankdruecken", home).first())
        assertEquals("schulterdruecken_kh", find("schulterdruecken_lh", home).first())
        assertEquals("liegestuetz", find("bankdruecken", hotel).first())
        assertEquals("liegestuetz_eng", find("schraegbank_kh", hotel, "liegestuetz").first())
        assertEquals("pike_liegestuetz", find("schulterdruecken_lh", hotel).first())
        assertEquals("band_seitheben", find("seitheben_kh", hotel).first())
        assertEquals("bankdips", find("trizeps_kabel", hotel).first())
        Catalog.all.forEach { e ->
            Alternatives.find(AppData(), e, hotel, emptySet()).forEach {
                assertTrue(it.possibleWith(hotel))
                assertTrue(it.name, e.primary.first() in it.primary + it.secondary)
            }
        }
        val pushUps = Alternatives.adapt(PlanItem(exerciseId = "bankdruecken", sets = 4, repMin = 6, repMax = 8), exercise("bankdruecken"), exercise("liegestuetz"))
        assertEquals(listOf(4, 12, 20), listOf(pushUps.sets, pushUps.repMin, pushUps.repMax))
    }

    @Test
    fun `Lief es schlechter, kommt zuerst Hilfe`() {
        val old = past(7, "bankdruecken", LoggedSet(85.0, 8, 8))
        val s = session(item("bankdruecken", 7 to 8, 6 to 9, 5 to 10, open = 1))
        val say = after(data(CoachLevel.WENIG, old), s, 2)!!
        assertEquals(SayKind.HILFE, say.kind)
        assertEquals("5 statt 6, kein Problem.", say.title)
        assertEquals("Drei harte Sätze stecken schon drin.", say.text)
        assertEquals(80.0, say.kg!!, 0.0)
        assertTrue(say.moreRest)
        assertNull(after(data(CoachLevel.GEWICHTE, old), s, 2))
        // In der Stufe Viel steht der Spruch hinter der Aussage.
        assertEquals("Ich hatte auch mal ein schlechtes Jahrhundert.", after(data(CoachLevel.VIEL, old), s, 2)!!.text)
    }

    @Test
    fun `Bestwert nennt die Zahl zuerst und wiederholt keinen Spruch`() {
        val old = past(7, "bankdruecken", LoggedSet(82.5, 7, 8))
        val s = session(item("bankdruecken", 7 to 8, open = 3))
        assertEquals("1RM 104,8, das sind 3,1 kg mehr.", after(data(CoachLevel.WENIG, old), s, 0)!!.text)
        var memory = CoachMemory()
        val texts = List(4) {
            val spoken = Coach.afterSet(data(CoachLevel.VIEL, old, memory = memory), s, 0, 0, now)!!
            memory = spoken.memory
            spoken.say
        }
        assertEquals(4, texts.map { it.text }.distinct().size)
        assertTrue(texts.all { it.text.startsWith("1RM 104,8. ") })
        assertTrue(texts.zipWithNext().all { (a, b) -> a.title != b.title })
        // Ohne Verlauf gibt es keinen Bestwert.
        assertNull(after(data(CoachLevel.WENIG), s, 0))
    }

    @Test
    fun `Zusatzsatz nur, wenn alles gut lief`() {
        val old = past(7, "bankdruecken", LoggedSet(90.0, 8, 8))
        val good = session(item("bankdruecken", 7 to 8, 7 to 8, 6 to 8))
        val say = after(data(CoachLevel.NORMAL, old), good, 2)!!
        assertEquals(SayKind.ZUSATZSATZ, say.kind)
        assertEquals("67,5 kg × 8, unten 2 Sekunden halten.", say.text)
        fun kind(data: AppData, s: ActiveSession) = after(data, s, s.items[0].sets.lastIndex)?.kind
        assertNull(kind(data(CoachLevel.WENIG, old), good))
        assertEquals(SayKind.LOB, kind(data(CoachLevel.NORMAL, old), good.copy(proposals = 1)))
        assertEquals(SayKind.LOB, kind(data(CoachLevel.NORMAL, old), good.copy(deload = true)))
        assertEquals(SayKind.LOB, kind(data(CoachLevel.NORMAL, old), good.copy(recovery = 2)))
        assertEquals(SayKind.LOB, kind(data(CoachLevel.NORMAL, old), session(item("bankdruecken", 7 to 8, 7 to 9))))
        val full = past(0, "butterfly", *Array(18) { LoggedSet(40.0, 10, 8) })
        assertEquals(SayKind.LOB, kind(data(CoachLevel.NORMAL, old, full), good))
        // Abgelehnt: zwei Wochen Ruhe. Danach auch einmal eine neue Übung.
        fun asked(days: Int) = CoachMemory(listOf(CoachEvent(SayKind.ZUSATZSATZ, "bankdruecken", now - days * Rules.DAY_MS, false)))
        val again = after(data(CoachLevel.NORMAL, old, memory = asked(3)), good, 2)!!
        assertEquals(SayKind.ZUSATZUEBUNG, again.kind)
        assertEquals("butterfly", again.otherId)
        val both = asked(3).let { it.copy(events = it.events + CoachEvent(SayKind.ZUSATZUEBUNG, "bankdruecken", now - Rules.DAY_MS, false)) }
        assertEquals(SayKind.LOB, kind(data(CoachLevel.NORMAL, old, memory = both), good))
    }

    @Test
    fun `Alternative nach drei Einheiten Stillstand, hoechstens alle vier Wochen`() {
        val same = Array(3) { past(7 * (it + 1), "schulterdruecken_lh", LoggedSet(55.0, 8, 8)) }
        val s = session(item("schulterdruecken_lh", open = 3))
        val say = Coach.beforeExercise(data(CoachLevel.NORMAL, *same), s, 0, now)!!.say
        assertEquals("Mal Arnold Press?", say.title)
        assertNull(Coach.beforeExercise(data(CoachLevel.WENIG, *same), s, 0, now))
        val better = arrayOf(past(7, "schulterdruecken_lh", LoggedSet(57.5, 8, 8)), same[1], same[2])
        assertNull(Coach.beforeExercise(data(CoachLevel.NORMAL, *better), s, 0, now))
        fun asked(days: Int) = CoachMemory(listOf(CoachEvent(SayKind.ALTERNATIVE, "schulterdruecken_lh", now - days * Rules.DAY_MS, true)))
        assertNull(Coach.beforeExercise(data(CoachLevel.NORMAL, *same, memory = asked(27)), s, 0, now))
        assertNotNull(Coach.beforeExercise(data(CoachLevel.NORMAL, *same, memory = asked(28)), s, 0, now))
        // Zuhause ohne Langhantel und Geräte schlägt er nichts vor, was dort nicht geht.
        val away = s.copy(place = Place(name = "Leer", gear = emptySet()))
        assertEquals("pike_liegestuetz", Coach.beforeExercise(data(CoachLevel.NORMAL, *same), away, 0, now)!!.say.otherId)
    }

    @Test
    fun `Supersatz fuer Gegenspieler, wenn nicht zwei Stationen belegt waeren`() {
        val s = session(item("curls_kh", open = 3), item("seitheben_kh", open = 3), item("trizeps_kabel", open = 3))
        val say = Coach.beforeExercise(data(CoachLevel.NORMAL), s, 0, now)!!.say
        assertEquals(SayKind.SUPERSATZ, say.kind)
        assertEquals("trizeps_kabel", say.partnerItemId)
        assertEquals("Bizepscurls und Trizepsdrücken im Wechsel. Spart etwa 8 Minuten.", say.text)
        val busy = session(item("beinstrecker", open = 3), item("beinbeuger_liegend", open = 3))
        assertNull(Coach.beforeExercise(data(CoachLevel.VIEL), busy, 0, now))
    }

    @Test
    fun `Zusatzsaetze zaehlen zum Volumen, aber nicht fuer Bestwert und Steigerung`() {
        val s = past(1, "bankdruecken", LoggedSet(80.0, 8, 8), LoggedSet(100.0, 8, 8, SetKind.ZUSATZ))
        val d = data(CoachLevel.NORMAL, s)
        assertEquals(Rules.oneRepMax(80.0, 8), Rules.bestMax(s.exercises[0]))
        assertEquals(2.0, TrainingStats.muscleSets(d, listOf(s))[Muscle.BRUST]!!, 0.0)
        assertEquals(1.0, TrainingStats.muscleSets(d, listOf(s))[Muscle.TRIZEPS]!!, 0.0)
        assertEquals(82.5, Rules.suggest(exercise("bankdruecken"), 6, 8, 0, Rules.normalPast(d, "bankdruecken"), Settings())!!.kg, 0.0)
    }

    @Test
    fun `Band steigt in Kilogramm, ohne Gewicht in Wiederholungen`() {
        fun tip(set: LoggedSet) = Rules.suggest(exercise("band_row"), 6, 8, 0, Rules.normalPast(AppData(sessions = listOf(past(1, "band_row", set))), "band_row"), Settings())!!
        assertEquals(62.5 to 6, tip(LoggedSet(60.0, 8, 8)).let { it.kg to it.reps })
        assertEquals(0.0 to 9, tip(LoggedSet(0.0, 8, 8, band = Band.MITTEL)).let { it.kg to it.reps })
    }

    @Test
    fun `Sicherung aus 0_5_2 bleibt lesbar`() {
        val old = """{"app":"gainsferatu","version":3,"exportedAt":1,"data":{"plans":[{"id":"p","name":"Mein Plan","loadWeeks":4,
            "days":[{"id":"d","name":"Push","items":[{"id":"i","exerciseId":"bankdruecken","sets":4,"repMin":6,"repMax":8,"restSec":150}]}],"nextDay":0,"cycleStart":20000}],
            "standardPlanId":"p","sessions":[{"id":"s","kind":"KRAFT","title":"Push","startedAt":5,"exercises":[{"exerciseId":"bankdruecken","repMin":6,"repMax":8,
            "sets":[{"kg":85.0,"reps":7,"rpe":8,"kind":"ARBEIT","failed":false}]}]}],"settings":{"incUpper":1.5}},
            "running":{"session":{"id":"r","planId":"p","dayId":"d","title":"Push","startedAt":9,"deload":false,
            "items":[{"id":"a","planItemId":"i","exerciseId":"bankdruecken","repMin":6,"repMax":8,"restSec":150,"sets":[{"kg":85.0,"reps":7,"restSec":150}]}]}}}"""
        val b = BackupCodec.decode(old)
        assertEquals("Studio", b.data.planPlace(b.data.plans[0]).name)
        assertEquals(CoachLevel.NORMAL, b.data.settings.coach)
        assertEquals(1.5, b.data.settings.incUpper, 0.0)
        assertEquals(85.0, b.data.sessions[0].exercises[0].sets[0].kg, 0.0)
        assertEquals(1, b.running.session!!.items.size)
        assertEquals(b.data, BackupCodec.decode(BackupCodec.encode(b)).data)
    }
}
