package de.gainsferatu.app

import android.app.AlarmManager
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.DayStat
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.domain.BodyValue
import de.gainsferatu.app.domain.HealthSnapshot
import de.gainsferatu.app.domain.WatchWorkout
import de.gainsferatu.app.health.HealthGateway
import de.gainsferatu.app.health.HealthState
import de.gainsferatu.app.data.Backup
import de.gainsferatu.app.data.BackupCodec
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.LoggedSet
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SetState
import de.gainsferatu.app.data.StarterPlans
import de.gainsferatu.app.data.Store
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.ui.LibraryMode
import de.gainsferatu.app.ui.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Modifier
import java.time.LocalDate

/** Bedient die App wie auf dem Handy und legt Screenshots unter build/screenshots ab. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de-w390dp-h844dp-440dpi")
class AppFlowTest {
    /** Jeder Test beginnt wie nach der Installation. */
    @get:Rule(order = 0)
    val freshInstall = object : ExternalResource() {
        override fun before() {
            // Kein Test spricht mit dem echten Health Connect oder dem Internet.
            AppViewModel.healthGateway = { FakeHealth }
            FakeHealth.state = HealthState.KEIN_ZUGRIFF
            AppViewModel.download = { AlphaPage.html() }
            // Die Fabrik für ViewModels hält sonst die Application des vorigen Tests fest.
            ViewModelProvider.AndroidViewModelFactory::class.java.declaredFields
                .filter { Modifier.isStatic(it.modifiers) && it.type == ViewModelProvider.AndroidViewModelFactory::class.java }
                .forEach { field ->
                    field.isAccessible = true
                    field.set(null, null)
                }
            // Der FileProvider merkt sich Ordner statisch, Robolectric legt sie aber je Test neu an.
            FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
                .let { (it.get(null) as MutableMap<*, *>).clear() }
        }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private val vm get() = ViewModelProvider(rule.activity)[AppViewModel::class.java]
    private val app: Application get() = RuntimeEnvironment.getApplication()

    private fun shot(name: String) {
        rule.waitForIdle()
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tap(text: String) = rule.onAllNodesWithText(text).onFirst().performClick()

    private fun tapIcon(label: String) = rule.onNodeWithContentDescription(label).performClick()

    /** Acht Wochen Verlauf für den Standardplan. */
    private fun history(): AppData {
        val plan = StarterPlans.create().first()
        val now = System.currentTimeMillis()
        val sessions = (8 downTo 1).flatMap { week ->
            plan.days.take(3).mapIndexed { d, day ->
                Session(
                    title = day.name, planId = plan.id, dayId = day.id, durationSec = 3700,
                    startedAt = now - (week * 7L - d) * Rules.DAY_MS, deload = week == 4, kcal = 310,
                    exercises = day.items.map { item ->
                        val base = if (item.exerciseId == "bankdruecken") 82.5 else 40.0
                        val kg = (base - (week - 1) * 2.5 - if (week == 4) 7.5 else 0.0).coerceAtLeast(5.0)
                        LoggedExercise(item.exerciseId, item.repMin, item.repMax, List(item.sets) { LoggedSet(kg, item.repMax, 8) })
                    },
                )
            }
        }
        val start = Rules.monday(LocalDate.now()).toEpochDay() - 21
        return AppData(
            plans = listOf(plan.copy(cycleStart = start)) + StarterPlans.create().drop(1),
            standardPlanId = plan.id,
            sessions = sessions,
            measurements = (7 downTo 0).map { Measurement(at = now - it * 7 * Rules.DAY_MS, kg = 82.4 + it * 0.25, muscleKg = 38.9 - it * 0.05, fatPct = 17.8 + it * 0.15) },
        )
    }

    private fun load() = rule.runOnUiThread {
        vm.import(Backup(data = history()))
        vm.message = null
    }

    @Test
    fun `Eine ganze Einheit mit Pause, Vorschlag und Abschluss`() {
        load()
        shot("01-training")
        rule.onAllNodesWithText("Deload")[1].performClick()
        shot("02-training-deload")
        tap("Normal")
        tap("Training starten")
        shot("03-erholung")
        tap("4")
        shot("04-einheit")
        val first = vm.running.session!!.items[0].sets[0]
        assertEquals(82.5, first.kg, 0.0)
        assertEquals(85.0, first.tipKg!!, 0.0)
        tap("Übernehmen")
        assertEquals(85.0, vm.running.session!!.items[0].sets[0].kg, 0.0)
        assertEquals(6, vm.running.session!!.items[0].sets[0].reps)

        tap("Satz 1 fertig")
        shot("05-pause")
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        assertEquals(vm.running.session!!.restEndsAt, alarms.peekNextScheduledAlarm()!!.triggerAtMs)
        val before = vm.running.session!!.restEndsAt!!
        tap("+15")
        assertEquals(before + 15_000, vm.running.session!!.restEndsAt!!)
        assertEquals(before + 15_000, alarms.peekNextScheduledAlarm()!!.triggerAtMs)
        tap("Weiter")
        assertNull(vm.running.session!!.restEndsAt)
        assertNull(alarms.peekNextScheduledAlarm())

        // Der laufende Stand liegt schon auf dem Speicher und überlebt einen Absturz.
        vm.flush()
        assertEquals(vm.running, Store(app.filesDir).loadRunning())

        tap("Satz auslassen")
        tap("Satz dazu")
        assertEquals(5, vm.running.session!!.items[0].sets.size)
        tap("Übung auslassen")
        assertEquals(1, vm.running.session!!.current)

        tap("Beenden")
        shot("06-beenden")
        tap("Speichern und beenden")
        shot("07-abschluss")
        assertNull(vm.running.session)
        val saved = vm.data.sessions.last()
        assertEquals(listOf(LoggedSet(85.0, 6, 8)), saved.exercises.single().sets)
        assertEquals(1, vm.data.standardPlan!!.nextDay)
        rule.onNodeWithText("In den Plan übernehmen").performScrollTo().performClick()
        // Nicht mehr erreichte Übungen bleiben im Plan.
        assertEquals(5, vm.data.standardPlan!!.days[0].items.size)
        assertEquals(1, vm.data.standardPlan!!.days[0].items[0].sets)
        assertEquals(vm.data, Store(app.filesDir).also { vm.flush() }.loadData())
    }

    @Test
    fun `Max-Versuch ersetzt die Saetze und endet nach Fehlversuch`() {
        load()
        rule.runOnUiThread { vm.start(vm.data.standardPlan!!, vm.data.standardPlan!!.days[0], false, null) }
        tap("Max-Versuch")
        shot("08-max")
        tap("Aufwärmen starten")
        assertEquals(7, vm.running.session!!.items[0].sets.size)
        repeat(4) {
            rule.runOnUiThread { vm.finishSet(SetState.FERTIG) }
            rule.runOnUiThread { vm.stopRest() }
        }
        shot("09-versuch")
        tap("Nicht geschafft")
        rule.runOnUiThread { vm.stopRest() }
        shot("10-fehlversuch")
        tap("Versuche beenden")
        assertTrue(vm.running.session!!.items[0].done)
        rule.runOnUiThread { vm.finishSession() }
        assertTrue(vm.data.sessions.last().exercises.single().maxAttempt)
    }

    @Test
    fun `Erstes Oeffnen und erste Einheit ohne Verlauf`() {
        shot("11-erster-start")
        assertEquals(3, vm.data.plans.size)
        tap("Training starten")
        tap("Ohne Angabe starten")
        shot("12-erste-einheit")
        tapIcon("Gewicht erhöhen")
        tap("Satz 1 fertig")
        assertEquals(22.5, vm.running.session!!.items[0].sets[1].kg, 0.0)
        tap("Beenden")
        tap("Einheit verwerfen")
        tap("Ja, verwerfen")
        assertNull(vm.running.session)
        assertTrue(vm.data.sessions.isEmpty())
    }

    @Test
    fun `Einheit auslassen und zuruecknehmen`() {
        tap("Einheit auslassen")
        shot("13-ausgelassen")
        assertEquals(1, vm.data.standardPlan!!.nextDay)
        assertTrue(vm.data.sessions.single().skipped)
        tap("Rückgängig")
        assertEquals(0, vm.data.standardPlan!!.nextDay)
        assertTrue(vm.data.sessions.isEmpty())
    }

    @Test
    fun `Plan aendern, Uebung einfuegen, Standard wechseln`() {
        tapIcon("Übungsbibliothek")
        shot("14-bibliothek")
        tapIcon("Zurück")
        tap("Push Pull Beine")
        shot("15-plaene")
        rule.onAllNodesWithText("Push Pull Beine").onFirst().performClick()
        shot("16-plan")
        rule.onNodeWithText("Push A").performScrollTo().performClick()
        tap("Bankdrücken")
        shot("17-tag")
        tap("Übung hinzufügen")
        rule.onNodeWithContentDescription("Suche").performTextInput("dips")
        shot("18-suche")
        tap("Dips")
        tapIcon("Zurück")
        tap("Plan speichern")
        assertEquals("dips", vm.data.standardPlan!!.days[0].items.last().exerciseId)
        tap("Als Standard")
        assertEquals("Ganzkörper", vm.data.standardPlan!!.name)
    }

    @Test
    fun `Uebung, Verlauf, Statistik, Koerper, Ausdauer`() {
        load()
        rule.runOnUiThread { vm.open(Screen.ExerciseInfo("bankdruecken")) }
        shot("19-anleitung")
        tap("Verlauf")
        shot("20-verlauf")
        rule.runOnUiThread { vm.tab(Screen.Statistics) }
        shot("21-statistik")
        rule.runOnUiThread { vm.tab(Screen.Body) }
        shot("22-koerper")
        tap("Messung")
        shot("23-messung")
        rule.onNodeWithContentDescription("Gewicht in kg").performTextInput("81,9")
        tap("Messung speichern")
        assertEquals(81.9, vm.data.bodyKg!!, 0.0)
        rule.runOnUiThread { vm.open(Screen.ExerciseEdit()) }
        shot("24-eigene-uebung")
        rule.runOnUiThread { vm.replace(Screen.Cardio) }
        shot("25-hiit")
        tap("Laufen")
        rule.onNodeWithContentDescription("Strecke in km").performTextInput("5,2")
        rule.onNodeWithContentDescription("Dauer in Minuten").performTextInput("28")
        shot("26-lauf")
        tap("Lauf speichern")
        assertEquals(5.2, vm.data.sessions.last().distanceKm!!, 0.0)
        assertEquals(426, vm.data.sessions.last().kcal)
    }

    @Test
    fun `HIIT laeuft und speichert`() {
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread {
            vm.open(Screen.Cardio)
            vm.startHiit()
        }
        rule.mainClock.advanceTimeBy(200)
        rule.onNodeWithText("Gleich geht es los").assertIsDisplayed()
        val run = vm.running.hiit!!
        fun at(sec: Int) = de.gainsferatu.app.ui.HiitPhase.at(run, run.startedAt + sec * 1000L).let { Triple(it.kind.name, it.round, it.secondsLeft) }
        assertEquals(Triple("VORLAUF", 0, 5), at(-5))
        assertEquals(Triple("ARBEIT", 0, 40), at(0))
        assertEquals(Triple("PAUSE", 0, 20), at(40))
        assertEquals(Triple("ARBEIT", 1, 40), at(60))
        assertEquals("FERTIG", at(8 * 60 - 20).first)
    }

    @Test
    fun `Handywechsel ueber die Einstellungen`() {
        load()
        tapIcon("Einstellungen")
        shot("27-einstellungen")
        val file = vm.exportJson()
        val old = vm.data
        tap("Alles exportieren")
        val chooser = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)!!
        val shared = app.contentResolver.openInputStream(uri)!!.readBytes().decodeToString()
        assertEquals(old, BackupCodec.decode(shared).data)

        rule.runOnUiThread { vm.import(Backup(data = AppData())) }
        assertTrue(vm.data.plans.isEmpty())
        shot("28-ohne-plan")
        rule.runOnUiThread { vm.sheet = { de.gainsferatu.app.ui.ImportSheet(vm, BackupCodec.decode(file)) } }
        shot("29-import")
        tap("Ersetzen und übernehmen")
        assertEquals(old, vm.data)
    }

    @Test
    fun `E-Mail-Knopf oeffnet E-Mail mit Screenshot`() {
        tapIcon("Problem per E-Mail melden")
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("mailto", intent.selector!!.data!!.scheme)
        assertEquals(listOf("Jan.b.v.b@googlemail.com"), intent.getStringArrayExtra(Intent.EXTRA_EMAIL)!!.toList())
        assertEquals("Gainsferatu: Problem in „Training“", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertTrue(intent.getStringExtra(Intent.EXTRA_TEXT)!!.contains("App-Version: ${BuildConfig.VERSION_NAME}"))
        @Suppress("DEPRECATION")
        val uri = intent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
        assertNotNull(uri)
        assertTrue(app.contentResolver.openInputStream(uri!!)!!.readBytes().size > 1000)
        rule.runOnUiThread { vm.settings { it.copy(mailButton = false) } }
        rule.onNodeWithContentDescription("Problem per E-Mail melden").assertDoesNotExist()
    }

    @Test
    fun `Uebung im Training hinzufuegen und Verlauf oeffnen`() {
        load()
        rule.runOnUiThread { vm.start(vm.data.standardPlan!!, vm.data.standardPlan!!.days[0], false, null) }
        rule.runOnUiThread { vm.open(Screen.Library(LibraryMode.EINHEIT)) }
        rule.onNodeWithContentDescription("Suche").performTextInput("butterfly")
        rule.onAllNodesWithText("Butterfly").onFirst().performClick()
        val s = vm.running.session!!
        assertEquals("butterfly", s.items[s.current].exerciseId)
        assertEquals(6, s.items.size)
        assertFalse(vm.data.standardPlan!!.days[0].items.any { it.exerciseId == "butterfly" })
        rule.runOnUiThread { vm.select(0) }
        rule.onAllNodesWithText("Letztes Mal: ", substring = true).onFirst().performScrollTo().performClick()
        assertEquals(Screen.ExerciseInfo("bankdruecken", history = true), vm.screen)
        assertTrue(rule.onAllNodesWithText("Getestetes Max").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `Plan aus Alpha Progression teilen, pruefen und mit Supersatz trainieren`() {
        rule.runOnUiThread { vm.openImport("Mein Plan: https://alphaprogression.com/21PHYy") }
        rule.waitUntil(10_000) { vm.importDraft != null }
        shot("30-import-vorschau")
        rule.onNodeWithText("Alle 29 Übungen erkannt. Schau kurz drüber.").assertIsDisplayed()
        rule.onNodeWithText("Bulgarische Kniebeuge").performScrollTo().performClick()
        shot("31-import-zeile")
        tap("Andere Übung wählen")
        rule.onNodeWithContentDescription("Suche").performTextInput("Ausfallschritte ohne")
        rule.waitForIdle()
        rule.onNodeWithText("Ausfallschritte ohne Gewicht").performClick()
        tap("Plan speichern")
        val plan = vm.data.standardPlan!!
        assertEquals("4er Split Hammer", plan.name)
        assertEquals("ausfallschritt_kg", plan.days[0].items[0].exerciseId)
        assertEquals(3, vm.data.customExercises.size)
        assertTrue(plan.days[2].items[5].superset)
        shot("32-importierter-plan")

        // Supersatz: Klappmesser und Beinheben wechseln sich ab, Pause erst nach dem zweiten.
        rule.runOnUiThread {
            vm.start(plan, plan.days[2], false, null)
            vm.select(5)
        }
        shot("33-supersatz")
        tap("Satz 1 fertig")
        assertEquals(6, vm.running.session!!.current)
        assertNull(vm.running.session!!.restEndsAt)
        tap("Satz 1 fertig")
        assertNotNull(vm.running.session!!.restEndsAt)
        tap("Weiter")
        assertEquals(5, vm.running.session!!.current)
        repeat(4) { rule.runOnUiThread { vm.finishSet(SetState.FERTIG); vm.continueAfterRest() } }
        assertTrue(vm.running.session!!.items[5].done && vm.running.session!!.items[6].done)
        assertEquals(7, vm.running.session!!.current)
    }

    @Test
    fun `Plan als Text importieren und Fehler zeigen`() {
        rule.runOnUiThread { vm.open(Screen.Plans) }
        shot("34-plaene")
        tap("Plan importieren")
        rule.onNodeWithContentDescription("Link oder Plan als Text").performTextInput("Hallo")
        tap("Plan lesen")
        rule.waitUntil(5_000) { vm.importError != null }
        shot("35-import-eingabe")
        rule.onNodeWithContentDescription("Link oder Plan als Text").performTextInput("\nZottman Superdings 3 x 8-12\nBankdrücken 4x6")
        tap("Plan lesen")
        rule.waitUntil(5_000) { vm.importDraft != null }
        rule.onNodeWithText("Bei einer Übung bin ich unsicher. Tipp sie an und wähl die richtige.").assertIsDisplayed()
        tap("Nur speichern")
        tap("Plan speichern")
        assertEquals("Hallo", vm.data.plans.last().days[0].name)
        assertFalse(vm.data.standardPlan!!.id == vm.data.plans.last().id)
    }

    @Test
    fun `Empfehlungen uebernehmen und im Training vorausgefuellt sehen`() {
        load()
        rule.runOnUiThread { vm.tab(Screen.Statistics) }
        rule.onNodeWithText("In den Plan übernehmen").performScrollTo()
        shot("36-empfehlungen")
        tap("In den Plan übernehmen")
        val used = vm.data.standardPlan!!.days.flatMap { it.items }.filter { it.useTip }
        assertTrue(used.isNotEmpty())
        shot("37-uebernommen")
        val plan = vm.data.standardPlan!!
        val day = plan.days.first { d -> d.items.any { it.useTip } }
        val index = day.items.indexOfFirst { it.useTip }
        rule.runOnUiThread { vm.start(plan, day, false, null); vm.select(index) }
        assertEquals(AppViewModel.ADOPTED, vm.running.session!!.items[index].sets[0].source)
        shot("38-empfehlung-im-training")
        rule.runOnUiThread { vm.finishSet(SetState.FERTIG); vm.finishSession() }
        assertFalse(vm.data.standardPlan!!.days.first { it.id == day.id }.items[index].useTip)
    }

    @Test
    fun `Uhr verbinden zeigt Verbrauch, Schritte und Quellen`() {
        load()
        rule.runOnUiThread { vm.tab(Screen.Body) }
        shot("39-koerper-ohne-uhr")
        FakeHealth.state = HealthState.VERBUNDEN
        rule.runOnUiThread { vm.syncHealth(force = true) }
        rule.waitUntil(5_000) { vm.data.days.isNotEmpty() }
        shot("40-koerper-mit-uhr")
        rule.onNodeWithText("Mit Health Connect verbunden").assertIsDisplayed()
        val run = vm.data.sessions.first { it.id == "hc-lauf" }
        rule.runOnUiThread { vm.open(Screen.SessionInfo(run.id)) }
        shot("41-lauf-von-der-uhr")
        rule.runOnUiThread { vm.back(); vm.deleteSession(run.id); vm.syncHealth(force = true) }
        rule.waitForIdle()
        assertTrue(vm.data.sessions.none { it.id == run.id })
    }
}

private object FakeHealth : HealthGateway {
    var state = HealthState.KEIN_ZUGRIFF

    override suspend fun state() = state

    override suspend fun read(days: Long): HealthSnapshot {
        val now = System.currentTimeMillis()
        val today = LocalDate.now().toEpochDay()
        val hour = 3_600_000L
        return HealthSnapshot(
            from = now - days * 24 * hour,
            to = now,
            days = (0 until days).map { DayStat(today - it, (6000 + it * 397 % 7000).toInt(), (2300 + it * 173 % 900).toInt()) },
            weights = listOf(BodyValue("gewicht", now - hour, 82.4, Source.WAAGE)),
            fats = listOf(BodyValue("fett", now - hour, 17.8, Source.WAAGE)),
            workouts = listOf(WatchWorkout("lauf", now - 5 * hour, now - 5 * hour + 1_980_000, true, Source.UHR, 6.0, 512, 148, 171)),
        )
    }
}
