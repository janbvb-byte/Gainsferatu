package de.gainsferatu.app

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.AppJson
import de.gainsferatu.app.data.DayStat
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.domain.BodyTip
import de.gainsferatu.app.domain.BodyTrend
import de.gainsferatu.app.domain.Energy
import de.gainsferatu.app.domain.EnergyStats
import de.gainsferatu.app.domain.HealthMerge
import de.gainsferatu.app.domain.HealthSnapshot
import de.gainsferatu.app.domain.Sleep
import de.gainsferatu.app.domain.SleepNight
import de.gainsferatu.app.domain.Sport
import de.gainsferatu.app.domain.SportStats
import de.gainsferatu.app.domain.StepStats
import de.gainsferatu.app.domain.TrendPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class BodyStatsTest {
    private val today = LocalDate.of(2026, 12, 24)
    private fun at(day: LocalDate, hour: Int) = day.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val noon = at(today, 12)
    private fun session(back: Long, minutes: Int, kind: SessionKind = SessionKind.KRAFT, title: String = "Push", kcal: Int? = 400) =
        Session(kind = kind, title = title, startedAt = at(today.minusDays(back), 8), durationSec = minutes * 60L, kcal = kcal)

    @Test
    fun `Verbrauch teilt sich ohne Rest auf`() {
        val data = AppData(
            sessions = listOf(session(0, 60, kcal = 430), session(1, 60, kcal = 500)),
            days = listOf(
                DayStat(today.toEpochDay(), kcal = 2190, basal = 1800),
                DayStat(today.toEpochDay() - 1, kcal = 2600, basal = 1800),
                DayStat(today.toEpochDay() - 2, kcal = 1500, basal = 1800),
            ),
        )
        // Bis mittags ist erst der halbe Grundumsatz angefallen.
        assertEquals(Energy(2190, 430, 900), EnergyStats.day(data, today, 0.5))
        assertEquals(860, EnergyStats.day(data, today, 0.5)!!.everyday)
        assertEquals(300, EnergyStats.day(data, today.minusDays(1))!!.everyday)
        // Weniger Gesamtverbrauch als Grundumsatz: Alltag wird nie negativ.
        assertEquals(0, EnergyStats.day(data, today.minusDays(2))!!.everyday)
        // Heute zählt nicht in den Durchschnitt.
        assertEquals(2050, EnergyStats.average(data, 7, noon)!!.total)
    }

    @Test
    fun `Ohne Messung gilt die Formel, ohne Gesamtwert nur das Training`() {
        val measured = listOf(Measurement(at = noon, kg = 82.6, fatPct = 17.8))
        val data = AppData(measurements = measured, days = listOf(DayStat(today.toEpochDay() - 3, kcal = 2700)), sessions = listOf(session(0, 60)))
        assertEquals(1837, EnergyStats.day(data, today.minusDays(3))!!.basal)
        assertEquals(1800, EnergyStats.basalFormula(81.8, null))
        assertEquals(Energy(null, 400, null), EnergyStats.day(data, today))
        assertNull(EnergyStats.day(data, today.minusDays(1)))
        // Ohne Gewicht bleibt der Rest ungeteilt.
        assertNull(EnergyStats.day(data.copy(measurements = emptyList()), today.minusDays(3))!!.basal)
    }

    @Test
    fun `Das Jahr zeigt je Monat den Schnitt eines Tages`() {
        val data = AppData(
            days = listOf(
                DayStat(LocalDate.of(2026, 11, 3).toEpochDay(), kcal = 2000, basal = 1800),
                DayStat(LocalDate.of(2026, 11, 9).toEpochDay(), kcal = 3000, basal = 1800),
                DayStat(today.toEpochDay(), kcal = 900, basal = 1800),
            ),
        )
        val months = EnergyStats.months(data, noon)
        assertEquals(12, months.size)
        assertEquals(LocalDate.of(2026, 1, 1), months.first().from)
        assertEquals(2500, months[10].energy!!.total)
        assertNull(months[11].energy)
    }

    @Test
    fun `Wochenziele zaehlen Anstrengendes doppelt und Kraft nach Tagen`() {
        val week = listOf(
            session(0, 60), session(0, 20), session(2, 60, SessionKind.UHR, "Krafttraining"),
            session(1, 30, SessionKind.LAUF, "Lauf"), session(3, 20, SessionKind.HIIT, "HIIT"),
            session(4, 15, SessionKind.UHR, "Box-HIIT"), session(5, 40, SessionKind.UHR, "Radfahren"), session(5, 40, SessionKind.UHR, "Yoga"),
        )
        // Ab 6 MET doppelt: Laufen, HIIT und Radfahren. Yoga liegt unter 3 und zählt nicht.
        assertEquals(60 + 40 + 30 + 80, SportStats.enduranceMinutes(week))
        assertEquals(2, SportStats.strengthDays(week))
        assertEquals(Sport.Group.HIIT to "Box-HIIT", SportStats.sport(week[5]).let { it.group to it.label })
        assertEquals("Kraft" to 1200, SportStats.kcalBySport(week).first().let { it.first.label to it.second })
        assertEquals(1, SportStats.recent(AppData(sessions = listOf(session(6, 10), session(7, 10))), 7, noon).size)
    }

    @Test
    fun `Gewichtstrend glaettet, fuellt Luecken und braucht sieben Messungen`() {
        assertTrue(BodyTrend.trend((0L..5L).map { TrendPoint(it, 80.0) }).isEmpty())
        val steady = BodyTrend.trend((0L..60L step 7).map { TrendPoint(it, 85.0 - it / 7.0 * 0.2) })
        assertEquals(57, steady.size)
        assertEquals(-0.2, BodyTrend.perWeek(steady)!!, 0.03)
        val jump = BodyTrend.trend((0L..9L).map { TrendPoint(it, if (it == 9L) 90.0 else 80.0) })
        assertEquals(81.0, jump.last().value, 0.001)
        val points = listOf(TrendPoint(0, 86.0), TrendPoint(40, 85.0), TrendPoint(70, 84.0))
        assertEquals(-1.0, BodyTrend.change(points, 30, 70)!!, 0.0)
        assertEquals(-2.0, BodyTrend.change(points, 365, 70)!!, 0.0)
        assertNull(BodyTrend.change(points.take(1), 30, 70))
    }

    @Test
    fun `Schritte ohne heute, mit Zeitraum davor und je Wochentag`() {
        val data = AppData(days = (0L..14L).map { DayStat(today.toEpochDay() - it, steps = if (it == 0L) 100 else if (it <= 7) 8000 else 6000) })
        assertEquals(100, StepStats.days(data, 7, noon).last().steps)
        assertEquals(List(7) { 8000 }, StepStats.full(data, 7, noon).map { it.second })
        assertEquals(List(7) { 6000 }, StepStats.full(data, 7, noon, shift = 1).map { it.second })
        assertEquals(List(7) { 7000 }, StepStats.byWeekday(StepStats.full(data, 30, noon)))
        assertEquals(7000, StepStats.months(data, noon).last().steps)
    }

    @Test
    fun `Schlaf gehoert zum Tag des Aufwachens und zaehlt nur einmal`() {
        val hour = 3_600_000L
        val evening = LocalDate.of(2026, 12, 23).atTime(23, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val nights = listOf(
            SleepNight(evening, evening + 8 * hour, 432),
            SleepNight(evening + hour, evening + 8 * hour, 400),
            SleepNight(evening + 15 * hour, evening + 16 * hour, 30),
        )
        val days = Sleep.perDay(nights, ZoneOffset.UTC)
        assertEquals(setOf(today.toEpochDay()), days.keys)
        assertEquals(462, days.values.single().sumOf { it.asleepMin })
    }

    @Test
    fun `Alte Daten bleiben lesbar und fehlende Rechte loeschen nichts`() {
        val old = AppJson.decodeFromString<AppData>("""{"measurements":[{"at":1,"kg":80.0,"source":"WAAGE"}],"days":[{"day":20000,"steps":5000,"kcal":2400}]}""")
        assertEquals(DayStat(20_000, 5000, 2400), old.days.single())
        assertNull(old.measurements.single().belly)
        val known = AppData(days = listOf(DayStat(20_000, 5000, 2400, 1800, 430, 54, 44.0)))
        val merged = HealthMerge.apply(known, HealthSnapshot(0, 1, days = listOf(DayStat(20_000, 5100, 2500))))
        assertEquals(DayStat(20_000, 5100, 2500, 1800, 430, 54, 44.0), merged.days.single())
    }

    @Test
    fun `Gainsferatu sagt, was sich getan hat`() {
        assertEquals("Trag dein Gewicht ein.", BodyTip.of(AppData(), noon)!!.first)
        val better = listOf(Measurement(at = at(today.minusDays(35), 8), kg = 83.0, fatPct = 18.9, muscleKg = 38.5), Measurement(at = at(today, 8), kg = 82.6, fatPct = 17.8, muscleKg = 38.9))
        assertEquals("Weniger Fett, mehr Muskeln.", BodyTip.of(AppData(measurements = better), noon)!!.first)
        val strong = AppData(measurements = better.drop(1), sessions = listOf(session(0, 60), session(2, 60), session(1, 38, SessionKind.LAUF, "Lauf")))
        assertTrue("74 Minuten" in BodyTip.of(strong, noon)!!.second)
    }
}
