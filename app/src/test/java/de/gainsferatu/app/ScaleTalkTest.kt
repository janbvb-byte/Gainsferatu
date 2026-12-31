package de.gainsferatu.app

import de.gainsferatu.app.data.ScaleProfile
import de.gainsferatu.app.domain.ScaleGuest
import de.gainsferatu.app.domain.ScaleId
import de.gainsferatu.app.domain.ScaleListener
import de.gainsferatu.app.domain.ScaleProblem
import de.gainsferatu.app.domain.ScaleReading
import de.gainsferatu.app.domain.ScaleTalk
import de.gainsferatu.app.domain.ScaleUser
import de.gainsferatu.app.domain.ScaleWire
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Die Messpakete stammen von echten BF 720, veröffentlicht in den openScale-Meldungen 789 und 1282. */
class ScaleTalkTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val sent = mutableListOf<Pair<Int, String>>()
    private val readings = mutableListOf<ScaleReading>()
    private val problems = mutableListOf<ScaleProblem>()
    private var guests: List<ScaleGuest>? = null
    private var ready: ScaleUser? = null

    private val wire = object : ScaleWire {
        override fun listen(service: Int, characteristic: Int) = Unit
        override fun send(service: Int, characteristic: Int, bytes: ByteArray) {
            sent += characteristic to bytes.joinToString(" ") { "%02X".format(it) }
        }
    }
    private val listener = object : ScaleListener {
        override fun choose(guests: List<ScaleGuest>) { this@ScaleTalkTest.guests = guests }
        override fun ready(user: ScaleUser) { ready = user }
        override fun measured(reading: ScaleReading) { readings += reading }
        override fun failed(problem: ScaleProblem) { problems += problem }
    }

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int) = LocalDateTime.of(y, mo, d, h, mi, s).atZone(berlin).toInstant().toEpochMilli()

    private fun talk(user: ScaleUser?, now: Long = at(2026, 12, 31, 9, 0, 0)) =
        ScaleTalk(wire, listener, ScaleProfile(LocalDate.of(1990, 12, 24).toEpochDay(), 182, true, 4), user, berlin, { now }, { 4711 }).also { it.start() }

    private fun ScaleTalk.get(characteristic: Int, hex: String) = received(characteristic, hex.split(" ").map { it.toInt(16).toByte() }.toByteArray())

    @Test
    fun `Neue Waage legt dich an und misst`() {
        val t = talk(null)
        assertEquals(ScaleId.CURRENT_TIME to "EA 07 0C 1F 09 00 00 04 00 00", sent[0])
        assertEquals(ScaleId.USER_LIST to "00", sent[1])
        t.get(ScaleId.USER_LIST, "02")
        // Die Waage beendet die Liste, der Wecker dafür kommt trotzdem noch: nicht doppelt anlegen.
        t.listOver()
        assertEquals(listOf(ScaleId.USER_CONTROL to "01 67 12"), sent.drop(2))
        t.get(ScaleId.USER_CONTROL, "20 01 01 03")
        assertEquals(ScaleId.USER_CONTROL to "02 03 67 12", sent.last())
        assertFalse(t.open)
        t.get(ScaleId.USER_CONTROL, "20 02 01")
        assertTrue(t.open)
        assertEquals(ScaleUser(3, 4711), ready)
        assertEquals(
            listOf(
                ScaleId.BIRTH to "C6 07 0C 18", ScaleId.GENDER to "00", ScaleId.HEIGHT to "B6 00",
                ScaleId.ACTIVITY to "04", ScaleId.USER_CHANGED to "01 00 00 00", ScaleId.MEASURE to "00",
            ),
            sent.takeLast(6),
        )
    }

    @Test
    fun `Bekannte Waage liefert gespeicherte Messungen`() {
        val t = talk(ScaleUser(1, 815))
        assertEquals(ScaleId.USER_CONTROL to "02 01 2F 03", sent.last())
        t.get(ScaleId.USER_CONTROL, "20 02 01")
        assertTrue(sent.none { it.first == ScaleId.MEASURE || it.first == ScaleId.BIRTH })
        // 74,16 kg, Fett 16,3 %, Muskeln 43,0 %, Wasser 58,8 %
        t.get(ScaleId.WEIGHT_VALUE, "0E F0 39 EA 07 01 0A 11 00 20 01 EF 00 E0 06")
        assertTrue(readings.isEmpty())
        t.get(ScaleId.COMPOSITION_VALUE, "98 03 A3 00 D7 1A AE 01 06 2E 10 22 12 11")
        val r = readings.single()
        assertEquals(74.2, r.kg, 0.0)
        assertEquals(16.3, r.fatPct!!, 0.0)
        assertEquals(31.9, r.muscleKg!!, 0.0)
        assertEquals(58.8, r.waterPct!!, 0.0)
        assertEquals(at(2026, 1, 10, 17, 0, 32), r.at)
        // Dieselbe Messung hat beim nächsten Mal dieselbe Kennung.
        t.get(ScaleId.WEIGHT_VALUE, "0E F0 39 EA 07 01 0A 11 00 20 01 EF 00 E0 06")
        t.settle()
        assertEquals(r.id, readings[1].id)
    }

    @Test
    fun `Mit Socken bleibt nur das Gewicht`() {
        val t = talk(ScaleUser(2, 1), now = at(2021, 11, 4, 21, 0, 0))
        t.get(ScaleId.WEIGHT_VALUE, "0E 2E 4C E5 07 0B 04 14 39 2F 02 26 01 1C 07")
        t.get(ScaleId.COMPOSITION_VALUE, "98 03 00 00 00 00 00 00 00 00 00 00 00 00")
        val r = readings.single()
        assertEquals(97.5, r.kg, 0.0)
        assertNull(r.fatPct)
        assertNull(r.muscleKg)
        assertNull(r.waterPct)
        // Die Uhr der Waage stand vor 2024, dann zählt die Zeit des Empfangs.
        assertEquals(at(2021, 11, 4, 21, 0, 0), r.at)
    }

    @Test
    fun `Fremde und abgeschnittene Pakete zaehlen nicht`() {
        val t = talk(ScaleUser(1, 1))
        t.get(ScaleId.WEIGHT_VALUE, "0E 36 4C E5 07 0B 04 14 3A 30 02 26 01 1C 07")
        t.get(ScaleId.WEIGHT_VALUE, "0E F0")
        t.get(ScaleId.USER_CONTROL, "20")
        t.settle()
        assertTrue(readings.isEmpty())
    }

    @Test
    fun `Angelegte Benutzer stehen zur Wahl und eine falsche PIN faellt auf`() {
        val t = talk(null)
        t.get(ScaleId.USER_LIST, "00 01 4A 41 4E C6 07 0C 18 B6 00 04")
        t.get(ScaleId.USER_LIST, "00 02 FF FF FF C6 07 00 00 B6 00 04")
        t.get(ScaleId.USER_LIST, "01")
        assertEquals(listOf(ScaleGuest(1, "JAN", LocalDate.of(1990, 12, 24)), ScaleGuest(2, "", null)), guests)
        t.login(ScaleUser(1, 1234))
        t.get(ScaleId.USER_CONTROL, "20 02 05")
        assertEquals(listOf(ScaleProblem.PIN), problems)
        t.register()
        t.get(ScaleId.USER_CONTROL, "20 01 04")
        assertEquals(ScaleProblem.VOLL, problems.last())
        assertNull(ready)
    }
}
