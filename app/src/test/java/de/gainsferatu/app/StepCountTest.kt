package de.gainsferatu.app

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.DayStat
import de.gainsferatu.app.domain.HealthMerge
import de.gainsferatu.app.domain.HealthSnapshot
import de.gainsferatu.app.domain.StepCount
import de.gainsferatu.app.domain.StepPiece
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class StepCountTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val day = LocalDate.of(2026, 12, 24)
    private val key = day.toEpochDay()

    private fun at(time: String) = LocalDateTime.parse("${day}T$time").atZone(zone).toInstant().toEpochMilli()
    private fun piece(counter: String, from: String, to: String, count: Long) = StepPiece(counter, at(from), at(to), count)

    @Test
    fun `Je Stunde gilt der bessere Zaehler, addiert wird nicht`() {
        val pieces = listOf(
            // Einkaufswagen: Die Uhr merkt kaum etwas. Danach liegt das Handy auf dem Tisch.
            piece("Uhr", "09:00", "09:30", 200), piece("Handy", "09:00", "09:30", 3000),
            piece("Uhr", "11:00", "11:20", 1500), piece("Handy", "11:05", "11:10", 100),
        )
        assertEquals(4500, StepCount.best(pieces, zone)[key])
        assertEquals(mapOf("Uhr" to 1700, "Handy" to 3100), StepCount.perCounter(pieces, zone)[key])
    }

    @Test
    fun `Doppelt gemeldete Zeiten zaehlen einmal`() {
        val pieces = listOf(piece("Uhr", "09:00", "09:10", 500), piece("Uhr", "09:00", "09:10", 500), piece("Uhr", "09:10", "09:20", 300))
        assertEquals(800, StepCount.best(pieces, zone)[key])
    }

    @Test
    fun `Ein Tageswert mischt sich nicht mit Stunden`() {
        val pieces = listOf(piece("Samsung", "00:00", "13:00", 6000), piece("Handy", "09:00", "09:40", 3000))
        assertEquals(6000, StepCount.best(pieces, zone)[key])
        assertEquals(7000, StepCount.best(pieces + piece("Handy", "10:00", "10:50", 4000), zone)[key])
    }

    @Test
    fun `Mitternacht teilt einen Eintrag, leere stoeren nicht`() {
        val late = StepPiece("Handy", at("23:50"), at("23:50") + 20 * 60_000, 200)
        assertEquals(mapOf(key to 100, key + 1 to 100), StepCount.best(listOf(late, StepPiece("Handy", 5, 5, 9)), zone))
        assertTrue(StepCount.best(emptyList(), zone).isEmpty())
        assertEquals(mapOf(1L to 9, 2L to 4), StepCount.highest(listOf(mapOf(1L to 5, 2L to 4), mapOf(1L to 9))))
    }

    @Test
    fun `Ein genauer gezaehlter Tag wird spaeter nicht kleiner`() {
        val old = AppData(days = listOf(DayStat(key, steps = 6100, kcal = 2000)))
        val merged = HealthMerge.apply(old, HealthSnapshot(0, 1, days = listOf(DayStat(key, steps = 3000, kcal = 2500))))
        assertEquals(DayStat(key, steps = 6100, kcal = 2500), merged.days.single())
    }
}
