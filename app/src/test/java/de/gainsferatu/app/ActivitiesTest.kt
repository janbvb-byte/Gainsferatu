package de.gainsferatu.app

import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.BackupCodec
import de.gainsferatu.app.data.Climb
import de.gainsferatu.app.data.Intensity
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.data.StatSpan
import de.gainsferatu.app.domain.ActivityKcal
import de.gainsferatu.app.domain.ActivityMetric
import de.gainsferatu.app.domain.ActivityStats
import de.gainsferatu.app.domain.Fix
import de.gainsferatu.app.domain.HealthMerge
import de.gainsferatu.app.domain.HealthSnapshot
import de.gainsferatu.app.domain.TrackCode
import de.gainsferatu.app.domain.TrackEngine
import de.gainsferatu.app.domain.TrackPoint
import de.gainsferatu.app.domain.WatchWorkout
import de.gainsferatu.app.ui.parseDate
import de.gainsferatu.app.ui.parseTime
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivitiesTest {
    private fun a(id: String) = Activities.byId.getValue(id)

    @Test
    fun `Der Katalog ist eindeutig und vollstaendig`() {
        assertEquals(Activities.all.size, Activities.byId.size)
        val names = Activities.all.flatMap { it.aliases + it.name }.map { it.lowercase() }
        assertEquals(names.size, names.toSet().size)
        Activities.all.forEach { assertTrue(it.name, it.met.size == 3 && it.met == it.met.sorted() && it.met[0] > 1) }
    }

    @Test
    fun `Alte Einheiten und die Uhr finden ihre Art`() {
        fun of(kind: SessionKind, title: String) = Activities.of(Session(kind = kind, title = title, startedAt = 0)).id
        assertEquals("kraft", of(SessionKind.KRAFT, "Push A"))
        assertEquals("laufen", of(SessionKind.LAUF, "Lauf"))
        assertEquals("hiit", of(SessionKind.HIIT, "HIIT"))
        assertEquals("kraft", of(SessionKind.UHR, "Krafttraining"))
        assertEquals("spazieren", of(SessionKind.UHR, "Gehen"))
        assertEquals("inlineskaten", of(SessionKind.UHR, "Skaten"))
        assertEquals("titel:Anderes Training", of(SessionKind.UHR, "Anderes Training"))
    }

    @Test
    fun `Kalorien je Art`() {
        val body = 82.6
        // 12,4 km, 640 m Anstieg in 3:42 h nach der Gehformel des ACSM.
        assertEquals(1246, ActivityKcal.of(a("wandern"), body, 13_320, km = 12.4, ascentM = 640))
        assertEquals(1094, ActivityKcal.of(a("wandern"), body, 9_000))
        assertEquals(223, ActivityKcal.of(a("yoga"), body, 3600))
        assertEquals(413, ActivityKcal.of(a("laufen"), body, 1800, km = 5.0))
        // Auf der Piste zählt nur die Abfahrt voll, im Lift Ruhe.
        assertEquals((80 * (6.3 + 1.5)).toInt(), ActivityKcal.of(a("ski"), 80.0, 7200, km = 20.0, downhillSec = 3600))
        assertTrue(ActivityKcal.of(a("wandern"), body, 9_000, packKg = 10.0)!! > 1094)
        assertNull(ActivityKcal.of(a("yoga"), null, 3600))
        assertEquals(0, ActivityKcal.of(a("yoga"), body, 0))
    }

    @Test
    fun `Stillstand mit schwankendem GPS ergibt fast keine Strecke`() {
        val e = TrackEngine()
        val r = Random(1)
        repeat(900) { e.add(Fix(1000L + it * 2000, 47.0 + r.nextDouble(-2.0, 2.0) / 111_000, 11.0 + r.nextDouble(-2.0, 2.0) / 76_000, 800 + r.nextDouble(-4.0, 4.0), acc = 6f)) }
        assertTrue("${e.view().meters}", e.view().meters < 20)
        assertTrue("${e.view().ascent}", e.view().ascent < 10)
        assertEquals(0.0, e.view().kmh, 0.0)
    }

    @Test
    fun `Strecke, Tempo und Hoehe stimmen, Ausreisser und Pausen zaehlen nicht`() {
        val e = TrackEngine()
        // 2 m/s nach Norden, erst 100 m hoch, dann 100 m runter. Der Luftdruck liegt 50 m daneben.
        fun fix(i: Int, lat: Double = 47.0 + i * 4 / 111_195.0) = Fix(i * 2000L + 1, lat, 11.0, 900.0 + if (i <= 500) i * 0.2 else 200 - i * 0.2, 850.0 + if (i <= 500) i * 0.2 else 200 - i * 0.2)
        (0..1000).forEach { i ->
            assertTrue(e.add(fix(i)))
            if (i == 300) {
                assertFalse(e.add(fix(i, 48.0).copy(at = i * 2000L + 500)))
                assertFalse(e.add(fix(i).copy(at = i * 2000L + 600, acc = 60f)))
            }
        }
        val v = e.view()
        assertEquals(4000.0, v.meters, 15.0)
        assertEquals(7.2, v.kmh, 0.1)
        assertEquals(100.0, v.ascent, 4.0)
        assertEquals(100.0, v.descent, 4.0)
        assertEquals(1000.0, v.maxAlt!!, 7.0)
        e.split()
        e.add(Fix(9_000_000, 48.0, 11.0))
        assertEquals(v.meters, e.view().meters, 0.0)
        assertEquals(fix(3), Fix.read(fix(3).line()))
        assertNull(Fix.read("kaputt;1"))
    }

    @Test
    fun `Der Unterschied zum Meeresspiegel kommt vom Empfaenger`() {
        assertEquals(46.9, Nmea.geoid("\$GNGGA,123519,4807.038,N,01131.000,E,1,08,0.9,545.4,M,46.9,M,,*47")!!, 0.0)
        assertNull(Nmea.geoid("\$GNGGA,123519,,,,,0,00,,,M,,M,,*47"))
        assertNull(Nmea.geoid("\$GPRMC,123519,A"))
    }

    @Test
    fun `Der Weg uebersteht das Speichern`() {
        val points = listOf(TrackPoint(47.12345, 11.54321, 880.0), TrackPoint(-33.5, -70.25, 1485.0), TrackPoint(0.0, 0.0, null))
        assertEquals(points, TrackCode.decode(TrackCode.encode(points)))
        assertEquals(emptyList<TrackPoint>(), TrackCode.decode("ä"))
    }

    @Test
    fun `Der schwerste Grad zaehlt nur geschafft`() {
        val climbs = listOf(Climb("6A"), Climb("6B+", 3), Climb("7A", 5, false))
        assertEquals("6B+", Activities.hardest("bouldern", climbs))
        assertEquals("6a+", Activities.hardest("klettern", listOf(Climb("5c"), Climb("6a+"))))
        assertEquals("7-", Activities.hardest("klettern", listOf(Climb("6+"), Climb("7-"))))
        assertNull(Activities.hardest("bouldern", climbs.takeLast(1)))
    }

    @Test
    fun `Statistik zaehlt alles zusammen und getrennt`() {
        val today = LocalDate.of(2026, 12, 30)
        fun s(id: String, day: Long, min: Int, km: Double? = null) = Session(
            kind = SessionKind.SPORT, title = a(id).name, activity = id, durationSec = min * 60L, kcal = min * 5, distanceKm = km,
            startedAt = today.minusDays(day).atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        )
        val data = AppData(sessions = listOf(s("wandern", 0, 120, 10.0), s("wandern", 8, 60), s("yoga", 1, 30), s("yoga", 90, 30), s("yoga", 2, 30).copy(skipped = true)))
        val month = ActivityStats.sessions(data, StatSpan.WOCHEN, today)
        assertEquals(3, ActivityStats.sum(month).count)
        assertEquals(listOf("wandern" to 2, "yoga" to 1), ActivityStats.shares(month).map { it.activity.id to it.sum.count })
        val course = ActivityStats.course(month, ActivityMetric.ZEIT, StatSpan.WOCHEN, today)
        assertEquals(listOf(null, null, 1.0, 2.5), course.map { it.value })
        // Einheiten ohne Strecke verfälschen das Tempo nicht.
        assertEquals(5.0, ActivityStats.value(ActivityStats.sessions(data, StatSpan.JAHR, today, "wandern"), ActivityMetric.TEMPO)!!, 1e-9)
        assertEquals(12, ActivityStats.slots(StatSpan.JAHR, today).size)
    }

    @Test
    fun `Die Uhr ergaenzt eigene Einheiten statt sie doppelt anzulegen`() {
        val own = Session(id = "x", kind = SessionKind.SPORT, title = "Wandern", activity = "wandern", startedAt = 1_000_000, durationSec = 7200, kcal = 700)
        val watch = WatchWorkout("w", 1_100_000, 8_000_000, false, Source.HEALTH, km = 9.0, kcal = 812, avgPulse = 118, maxPulse = 160, title = "Wandern")
        fun merged(s: Session) = HealthMerge.apply(AppData(sessions = listOf(s), measurements = listOf(Measurement(at = 1, kg = 80.0))), HealthSnapshot(0, 9_000_000, workouts = listOf(watch))).sessions
        val one = merged(own).single()
        assertEquals(listOf("x", 812, 118, 9.0, Source.HEALTH), listOf(one.id, one.kcal, one.avgPulse, one.distanceKm, one.source))
        val fixed = merged(own.copy(ownKcal = true)).single()
        assertEquals(700 to 118, fixed.kcal to fixed.avgPulse)
        // Fremdes ohne Kalorien bekommt eine Schätzung.
        val alone = HealthMerge.apply(AppData(measurements = listOf(Measurement(at = 1, kg = 80.0))), HealthSnapshot(0, 9_000_000, workouts = listOf(watch.copy(kcal = null)))).sessions.single()
        assertTrue(alone.kcal!! > 300)
    }

    @Test
    fun `Sicherungen aus Format 8 lassen sich weiter lesen`() {
        val old = """{"app":"gainsferatu","version":8,"exportedAt":1,"data":{"sessions":[{"id":"a","kind":"LAUF","title":"Lauf","startedAt":5,"durationSec":1800,"distanceKm":5.0}]}}"""
        val s = BackupCodec.decode(old).data.sessions.single()
        assertEquals("laufen", Activities.of(s).id)
        assertEquals(Intensity.MITTEL, s.intensity ?: Intensity.MITTEL)
    }

    @Test
    fun `Datum und Uhrzeit von Hand`() {
        val today = LocalDate.of(2026, 3, 5)
        assertEquals(LocalDate.of(2026, 2, 28), parseDate("28.2.", today))
        assertEquals(LocalDate.of(2025, 12, 19), parseDate("19.12.", today))
        assertEquals(LocalDate.of(2024, 12, 19), parseDate("19.12.24", today))
        assertNull(parseDate("31.2.", today))
        assertNull(parseDate("6.3.2026", today))
        assertEquals(570, parseTime("9:30"))
        assertEquals(540, parseTime("9"))
        assertNull(parseTime("25:00"))
    }
}
