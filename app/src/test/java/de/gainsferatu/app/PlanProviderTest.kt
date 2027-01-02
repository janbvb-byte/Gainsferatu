package de.gainsferatu.app

import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.net.Uri
import de.gainsferatu.app.data.ActiveSession
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.LiveActivity
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.PlanDay
import de.gainsferatu.app.data.Running
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.Store
import de.gainsferatu.app.domain.PlanShare
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.SharedPlan
import de.gainsferatu.app.domain.SharedSession
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlanProviderTest {
    private val app = RuntimeEnvironment.getApplication()
    private val today = LocalDate.of(2026, 12, 29)
    private val monday = LocalDate.of(2026, 12, 28).toEpochDay()
    private val plan = Plan(
        id = "p", name = "PPL", loadWeeks = 4, nextDay = 1, cycleStart = monday - 21,
        days = listOf(PlanDay("a", "Push A"), PlanDay("b", "Pull A"), PlanDay("c", "Legs")),
    )

    private fun at(daysAgo: Long) = today.minusDays(daysAgo).atTime(LocalTime.NOON).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val data = AppData(
        plans = listOf(plan),
        sessions = listOf(
            Session(title = "Push A", startedAt = at(0), kcal = 410),
            Session(title = "Legs", startedAt = at(2), skipped = true),
            Session(title = "Spaziergang", startedAt = at(3), kind = SessionKind.UHR),
            Session(title = "HIIT", startedAt = at(4), kind = SessionKind.HIIT),
            Session(title = "Uralt", startedAt = at(40)),
        ),
    )

    private fun ask(): String = app.contentResolver.query(Uri.parse("content://de.gainsferatu.app.plan"), null, null, null, null)!!.use {
        it.moveToFirst()
        it.getString(0)
    }

    @Test
    fun planDeloadUndTrainings() {
        val shared = PlanShare.of(data, Running(), today)
        assertEquals("PPL", shared.plan)
        assertEquals(listOf("Push A", "Pull A", "Legs"), shared.days)
        assertEquals(1, shared.next)
        // Vierte Belastungswoche läuft, danach kommt der Deload und fünf Wochen später der nächste.
        assertEquals(listOf(monday + 7, monday + 42), shared.deloadWeeks)
        assertEquals(listOf(SharedSession(today.toEpochDay() - 4, "HIIT", false), SharedSession(today.toEpochDay(), "Push A", true, 410)), shared.done)
        assertNull(shared.running)
    }

    @Test
    fun laufendeEinheitZaehltAlsBegonnen() {
        val live = Running(ActiveSession(planId = "p", dayId = "c", title = "Legs", startedAt = at(0), deload = false, items = emptyList()))
        val shared = PlanShare.of(data, live, today)
        assertEquals("Legs", shared.running)
        assertEquals(0, shared.next)
    }

    @Test
    fun andereTrainingsartenKommenMitNamenAn() {
        val hike = Session(title = "Wandern", startedAt = at(0), kind = SessionKind.SPORT, activity = "wandern", kcal = 900)
        val gym = Session(title = "Kraft", startedAt = at(1), kind = SessionKind.SPORT, activity = "kraft", kcal = 300)
        val shared = PlanShare.of(data.copy(sessions = listOf(hike, gym)), Running(live = LiveActivity(activity = "yoga", startedAt = at(0))), today)
        assertEquals("Yoga", shared.running)
        assertEquals(listOf("Kraft" to true, "Wandern" to false), shared.done.map { it.title to it.strength })
    }

    /** Diese Namen liest Nomnomicron. Sie dürfen sich nicht ändern. */
    @Test
    fun format() {
        val now = LocalDate.now()
        val sharing = data.copy(plans = listOf(plan.copy(cycleStart = Rules.monday(now).toEpochDay() - 28)), sessions = listOf(Session(title = "Push A", startedAt = System.currentTimeMillis(), kcal = 410)))
        Store(app.filesDir).run { saveData(sharing); flush() }
        val week = Rules.monday(now).toEpochDay()
        val expected = """{"plan":"PPL","days":["Push A","Pull A","Legs"],"next":1,"deloadWeeks":[$week,${week + 35}],"running":null,
            "done":[{"day":${now.toEpochDay()},"title":"Push A","strength":true,"kcal":410}]}"""
        assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement(ask()))
    }

    @Test
    fun leerOderBeschaedigtLiefertEinenLeerenPlanUndFasstNichtsAn() {
        assertEquals(SharedPlan(), Json.decodeFromString(SharedPlan.serializer(), ask()))
        val file = File(app.filesDir, "daten.json").apply { writeText("{kaputt") }
        assertEquals(SharedPlan(), Json.decodeFromString(SharedPlan.serializer(), ask()))
        assertEquals(listOf(file), app.filesDir.listFiles()!!.filter { it.name.startsWith("daten") })
    }

    @Test
    fun nurFuerAppsMitDemselbenSchluessel() {
        val provider = app.packageManager.resolveContentProvider("de.gainsferatu.app.plan", PackageManager.GET_META_DATA)
        assertNotNull(provider)
        val permission = app.packageManager.getPermissionInfo(provider!!.readPermission, 0)
        assertEquals(PermissionInfo.PROTECTION_SIGNATURE, permission.protection)
    }
}
