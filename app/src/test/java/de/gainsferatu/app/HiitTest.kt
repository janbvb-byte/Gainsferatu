package de.gainsferatu.app

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Backup
import de.gainsferatu.app.data.BackupCodec
import de.gainsferatu.app.data.Catalog
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.HiitMoves
import de.gainsferatu.app.data.HiitRun
import de.gainsferatu.app.data.HiitWorkout
import de.gainsferatu.app.data.HiitWorkouts
import de.gainsferatu.app.data.Intensity
import de.gainsferatu.app.domain.HiitMix
import de.gainsferatu.app.ui.HiitPhase
import kotlin.random.Random
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiitTest {
    private val catalog = Catalog.all.associateBy { it.id }

    @Test
    fun `Alle HIIT-Uebungen stehen im Katalog und brauchen kein Geraet`() {
        assertEquals(HiitMoves.all.size, HiitMoves.byId.size)
        HiitMoves.all.forEach { m ->
            assertEquals(m.id, Equipment.KOERPERGEWICHT, catalog.getValue(m.id).equipment)
            assertTrue(m.id, m.level in 1..3)
            m.quiet?.let { assertFalse("${m.id} -> $it", HiitMoves.byId.getValue(it).jump) }
        }
    }

    @Test
    fun `Mitgelieferte Workouts sind vollstaendig`() {
        assertEquals(7, HiitWorkouts.all.map { it.id }.distinct().size)
        HiitWorkouts.all.forEach { w -> w.exercises.forEach { assertTrue("${w.name}: $it", it in HiitMoves.byId) } }
        fun of(id: String) = HiitWorkouts.all.first { it.id == id }
        assertEquals(0, of("leise_sohlen").jumps)
        assertEquals(20, of("blutrausch").exercises.size)
        assertEquals(6 * 3 * 60 - 20L, of("mitternacht").seconds)
    }

    @Test
    fun `Ohne Spruenge bleibt keine springende und moeglichst keine doppelte Uebung`() {
        HiitWorkouts.all.forEach { w ->
            val quiet = w.copy(quiet = true).moves
            assertEquals(w.exercises.size, quiet.size)
            assertTrue(w.name, quiet.none { HiitMoves.byId.getValue(it).jump })
            if (w.exercises.distinct().size == w.exercises.size) assertEquals(w.name, quiet.size, quiet.distinct().size)
        }
    }

    @Test
    fun `Random passt zur Schwierigkeit`() {
        val levels = mapOf(Intensity.LOCKER to 1..1, Intensity.MITTEL to 1..2, Intensity.HART to 2..3)
        repeat(500) { seed ->
            levels.forEach { (level, allowed) ->
                val w = HiitMix.create(level, random = Random(seed))
                val moves = w.exercises.map { HiitMoves.byId.getValue(it) }
                assertEquals(moves.size, moves.distinct().size)
                assertTrue(moves.all { it.level in allowed && !it.needsWall })
                assertTrue(moves.count { it.level == allowed.last } * 10 >= moves.size * 6)
                assertTrue("$level $seed", moves.zipWithNext().none { (a, b) -> a.zone == b.zone })
            }
        }
    }

    @Test
    fun `Neu mischen bringt andere Uebungen`() {
        repeat(200) { seed ->
            val random = Random(seed)
            Intensity.entries.forEach { level ->
                val first = HiitMix.create(level, random = random).exercises
                val second = HiitMix.create(level, first.toSet(), random).exercises
                // Schwere Übungen gibt es nur zehn, da lassen sich Wiederholungen nicht ganz vermeiden.
                assertTrue("$level $seed: ${first.intersect(second.toSet())}", first.intersect(second.toSet()).size <= if (level == Intensity.HART) 6 else 2)
            }
        }
    }

    private val run = HiitRun(0, 4, 40, 20, false, listOf("skater", "plank", "skater", "plank"), name = "Test", perRound = 2)

    private fun HiitRun.at(sec: Int) = HiitPhase.at(this, sec * 1000L).let { Triple(it.kind.name, it.round, it.secondsLeft) }

    @Test
    fun `Ablauf mit laengerer Pause und uebersprungener Zeit`() {
        assertEquals(Triple("VORLAUF", 0, 5), run.at(-5))
        assertEquals(Triple("PAUSE", 0, 20), run.at(40))
        assertEquals(Triple("FERTIG", 3, 0), run.at(220))
        val longer = run.copy(extraRest = mapOf(0 to 15))
        assertEquals(Triple("PAUSE", 0, 5), longer.at(70))
        assertEquals(Triple("ARBEIT", 1, 40), longer.at(75))
        assertEquals(235_000L, longer.totalMs)
        assertEquals(Triple("PAUSE", 0, 20), run.copy(jumpedMs = 30_000).at(10))
    }

    @Test
    fun `Alte Daten ohne die neuen Felder lassen sich lesen`() {
        val json = Json { ignoreUnknownKeys = true }
        val old = json.decodeFromString<HiitRun>("""{"startedAt":0,"rounds":3,"workSec":40,"restSec":20,"hard":true,"exercises":["burpees"]}""")
        assertEquals(Intensity.HART, old.intensity)
        assertEquals("burpees", old.exerciseAt(2))
        assertEquals(Triple("ARBEIT", 1, 40), old.at(60))
        val backup = BackupCodec.decode("""{"version":10,"data":{}}""")
        assertTrue(backup.data.hiitWorkouts.isEmpty())
        val own = AppData(hiitWorkouts = listOf(HiitWorkout("x", "Mein HIIT", listOf("plank"))), hiitLast = HiitWorkouts.all[0])
        assertEquals(own, BackupCodec.decode(BackupCodec.encode(Backup(data = own))).data)
    }
}
