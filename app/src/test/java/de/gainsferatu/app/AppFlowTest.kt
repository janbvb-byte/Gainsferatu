package de.gainsferatu.app

import android.app.AlarmManager
import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Backup
import de.gainsferatu.app.data.BackupCodec
import de.gainsferatu.app.data.CardKind
import de.gainsferatu.app.data.Climb
import de.gainsferatu.app.data.CoachLevel
import de.gainsferatu.app.data.Cycle
import de.gainsferatu.app.data.CycleDay
import de.gainsferatu.app.data.DayStat
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.Gear
import de.gainsferatu.app.data.Intensity
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.LoggedSet
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.Metric
import de.gainsferatu.app.data.Muscle
import de.gainsferatu.app.data.Place
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.PlanDay
import de.gainsferatu.app.data.PlanItem
import de.gainsferatu.app.data.SayKind
import de.gainsferatu.app.data.ScaleProfile
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.SetState
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.data.StarterPlans
import de.gainsferatu.app.data.StatSpan
import de.gainsferatu.app.data.Store
import de.gainsferatu.app.data.Today
import de.gainsferatu.app.domain.BodyValue
import de.gainsferatu.app.domain.Fix
import de.gainsferatu.app.domain.HealthFeed
import de.gainsferatu.app.domain.HealthSnapshot
import de.gainsferatu.app.domain.HealthMerge
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.Release
import de.gainsferatu.app.domain.ScaleGuest
import de.gainsferatu.app.domain.ScaleReading
import de.gainsferatu.app.domain.ScaleUser
import de.gainsferatu.app.domain.StepSource
import de.gainsferatu.app.domain.TrackCode
import de.gainsferatu.app.domain.TrainingStats
import de.gainsferatu.app.domain.WatchWorkout
import de.gainsferatu.app.health.HealthGateway
import de.gainsferatu.app.health.HealthState
import de.gainsferatu.app.ui.ExerciseImages
import de.gainsferatu.app.ui.LibraryMode
import de.gainsferatu.app.ui.Screen
import java.io.File
import java.lang.reflect.Modifier
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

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
            AppViewModel.watchGateway = { FakeWatch() }
            FakeScale.reset()
            AppViewModel.scaleGateway = { FakeScale }
            FloatingTimer.explained(RuntimeEnvironment.getApplication())
            FakeHealth.state = HealthState.KEIN_ZUGRIFF
            FakeHealth.mayReadBody = true
            FakeHealth.feed = HealthFeed()
            AppViewModel.download = { AlphaPage.html() }
            FakeUpdates.reset()
            Updater.source = FakeUpdates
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

    /** Karte, deren Text mit [text] beginnt. */
    private fun tapCard(text: String) = rule.onNodeWithText(text, substring = true).performScrollTo().performClick()

    private fun tapIcon(label: String) = rule.onNodeWithContentDescription(label).performClick()

    /** Drei-Punkte-Menü der Übung öffnen und eine Zeile antippen. */
    private fun menu(text: String) {
        tapIcon("Mehr zu dieser Übung")
        rule.onNodeWithText(text).performScrollTo().performClick()
        rule.waitForIdle()
    }

    /** Pause über die Restzeit beenden. */
    private fun endRest() {
        rule.onNodeWithContentDescription("Restzeit", substring = true).performClick()
        tap("Pause beenden")
        rule.waitForIdle()
    }

    private fun askToEnd() {
        tapIcon("Menü")
        tap("Training beenden")
    }

    /** Von der Startseite zu einem Training. */
    private fun openDay(name: String = "Push A") = rule.onAllNodesWithText(name).onFirst().performScrollTo().performClick()

    private fun startFirst() = rule.runOnUiThread { vm.start(vm.data.standardPlan!!, vm.data.standardPlan!!.days[0], false, null); vm.skipWarmup() }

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
            measurements = (7 downTo 0).map { Measurement(at = now - it * 7 * Rules.DAY_MS, kg = 82.4 + it * 0.25, muscleKg = 38.9 - it * 0.05, fatPct = 17.8 + it * 0.15, belly = if (it % 4 == 0) 86.0 + it / 4 else null) },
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
        openDay()
        shot("01b-tag")
        tap("Deload")
        shot("02-training-deload")
        tap("Normal")
        tap("Training starten")
        shot("03-erholung")
        tap("4")
        shot("04a-aufwaermen")
        tap("Nein, gleich trainieren")
        shot("04-einheit")
        val first = vm.running.session!!.items[0].sets[0]
        assertEquals(82.5, first.kg, 0.0)
        assertEquals(85.0, first.tipKg!!, 0.0)
        tap("Übernehmen")
        assertEquals(85.0, vm.running.session!!.items[0].sets[0].kg, 0.0)
        assertEquals(6, vm.running.session!!.items[0].sets[0].reps)

        tap("Satz 1 fertig")
        shot("05-pause")
        rule.onNodeWithText("Satz 2 fertig").assertIsDisplayed()
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        assertEquals(vm.running.session!!.restEndsAt, alarms.peekNextScheduledAlarm()!!.triggerAtMs)
        val before = vm.running.session!!.restEndsAt!!
        rule.onNodeWithContentDescription("Restzeit", substring = true).performClick()
        shot("05b-pause-knoepfe")
        tap("+15")
        assertEquals(before + 15_000, vm.running.session!!.restEndsAt!!)
        assertEquals(before + 15_000, alarms.peekNextScheduledAlarm()!!.triggerAtMs)
        tap("Pause beenden")
        assertNull(vm.running.session!!.restEndsAt)
        assertNull(alarms.peekNextScheduledAlarm())

        // Der laufende Stand liegt schon auf dem Speicher und überlebt einen Absturz.
        vm.flush()
        assertEquals(vm.running, Store(app.filesDir).loadRunning())

        menu("Satz auslassen")
        menu("Satz hinzufügen")
        assertEquals(5, vm.running.session!!.items[0].sets.size)
        menu("Übung auslassen")
        assertEquals(1, vm.running.session!!.current)

        tapIcon("Menü")
        shot("06a-menue")
        tap("Training beenden")
        shot("06-beenden")
        tap("Speichern und beenden")
        shot("07-abschluss")
        assertNull(vm.running.session)
        val saved = vm.data.sessions.last()
        assertEquals(listOf(LoggedSet(85.0, 6, 8)), saved.exercises.single().sets)
        assertEquals(1, vm.data.standardPlan!!.nextDay)
        rule.onNodeWithText("Bankdrücken hatte 3 Sätze weniger.").assertExists()
        rule.onNodeWithText("In den Plan").performScrollTo().performClick()
        // Nicht mehr erreichte Übungen bleiben im Plan.
        assertEquals(5, vm.data.standardPlan!!.days[0].items.size)
        assertEquals(1, vm.data.standardPlan!!.days[0].items[0].sets)
        assertEquals(vm.data, Store(app.filesDir).also { vm.flush() }.loadData())
    }

    @Test
    fun `Max-Versuch ersetzt die Saetze und endet nach Fehlversuch`() {
        load()
        rule.runOnUiThread { vm.start(vm.data.standardPlan!!, vm.data.standardPlan!!.days[0], false, null); vm.skipWarmup() }
        menu("Max-Versuch")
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
        openDay()
        tap("Training starten")
        tap("Ohne Angabe starten")
        tap("Nein, gleich trainieren")
        shot("12-erste-einheit")
        tapIcon("Gewicht erhöhen")
        tap("Satz 1 fertig")
        assertEquals(22.5, vm.running.session!!.items[0].sets[1].kg, 0.0)
        askToEnd()
        tap("Einheit verwerfen")
        tap("Ja, verwerfen")
        assertNull(vm.running.session)
        assertTrue(vm.data.sessions.isEmpty())
    }

    @Test
    fun `Einheit auslassen und zuruecknehmen`() {
        openDay()
        tapIcon("Mehr zu diesem Training")
        shot("13a-menue")
        tap("Einheit auslassen")
        assertEquals(Screen.Training, vm.screen)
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
        tap("Plan bearbeiten")
        rule.waitForIdle()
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
        tap("Push Pull Beine")
        tap("Ganzkörper")
        assertEquals("Ganzkörper", vm.data.standardPlan!!.name)
        assertFalse(vm.planMenu)
        // Zurück klappt zuerst die Auswahl zu.
        tap("Ganzkörper")
        rule.waitForIdle()
        assertTrue(vm.planMenu)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertFalse(vm.planMenu)
        assertEquals(Screen.Training, vm.screen)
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
        tapIcon("Messung eintragen")
        shot("23-messung")
        // Nur angefasste Werte werden gespeichert, die anderen stehen blass als Vorlage da.
        rule.onNodeWithContentDescription("Gewicht verringern").performClick()
        tapIcon("Bauch erhöhen")
        shot("23b-messung-neu")
        tap("Speichern")
        val saved = vm.data.measurements.maxBy { it.at }
        assertEquals(82.3, saved.kg!!, 0.0)
        assertEquals(86.5, saved.belly!!, 0.0)
        assertNull(saved.fatPct)
        assertEquals(Screen.Body, vm.screen)
        // Eine alte Messung ändern und löschen.
        rule.runOnUiThread { vm.open(Screen.Measure(saved.id)) }
        tapIcon("Messung löschen")
        assertTrue(vm.data.measurements.none { it.id == saved.id })
        rule.runOnUiThread { vm.open(Screen.ExerciseEdit()) }
        shot("24-eigene-uebung")
        rule.runOnUiThread { vm.showActivity("hiit") }
        shot("25-hiit")
        rule.runOnUiThread { vm.showActivity("laufen") }
        tapIcon("Laufen nachtragen")
        rule.onNodeWithText("Strecke").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Strecke in km").performTextReplacement("5,2")
        rule.onNodeWithText("Übernehmen", substring = true).performClick()
        shot("26-lauf")
        tap("Speichern")
        assertEquals(5.2, vm.data.sessions.last().distanceKm!!, 0.0)
        assertEquals(428, vm.data.sessions.last().kcal)
    }

    @Test
    fun `HIIT laeuft und speichert`() {
        rule.runOnUiThread { vm.startHiit() }
        shot("25b-hiit-laeuft")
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
    fun `HIIT-Workout ansehen, anpassen und trainieren`() {
        rule.runOnUiThread { vm.showActivity("hiit") }
        shot("70-hiit-start")
        rule.onNodeWithText("Erste Nacht starten").assertIsDisplayed()
        rule.onNodeWithText("Leise").performScrollTo().performClick()
        rule.onNodeWithText("Mitternacht").assertDoesNotExist()
        rule.onNodeWithText("Alle").performClick()
        rule.onNodeWithText("Mitternacht").performScrollTo().performClick()
        rule.onNodeWithText("45/15").performClick()
        rule.onNodeWithText("Ohne Sprünge").performScrollTo()
        shot("71-hiit-workout")
        tap("Starten")
        shot("72-hiit-vorlauf")
        val run = vm.running.hiit!!
        assertEquals(18, run.rounds)
        assertEquals(45, run.workSec)
        assertEquals("Mitternacht", vm.data.hiitLast!!.name)

        rule.onNodeWithContentDescription("Pause überspringen").performClick()
        shot("73-hiit-uebung")
        rule.onNodeWithText("Übung 1 von 6").assertIsDisplayed()
        rule.onNodeWithContentDescription("Übung überspringen").performClick()
        assertEquals(setOf(0), vm.running.hiit!!.skipped)
        shot("74-hiit-pause")
        tap("Leise Variante")
        assertTrue("froschsprung" !in vm.running.hiit!!.exercises)
        tap("+ 15 s Pause")
        assertEquals(mapOf(0 to 15), vm.running.hiit!!.extraRest)
        rule.onNodeWithContentDescription("Pause überspringen").performClick()
        rule.onNodeWithText("Sumo-Kniebeuge").assertIsDisplayed()

        // Eine Stunde weiter, der Bildschirm war am Ende aus.
        rule.runOnUiThread {
            val earlier = vm.running.copy(hiit = vm.running.hiit!!.let { it.copy(startedAt = it.startedAt - 3_600_000) })
            AppViewModel::class.java.getDeclaredMethod("setRunning", earlier.javaClass).apply { isAccessible = true }.invoke(vm, earlier)
            vm.finishHiit(save = true)
        }
        val session = vm.data.sessions.last()
        assertEquals("Mitternacht", session.title)
        assertEquals(17, session.moves.size)
        assertTrue("${session.durationSec}", session.durationSec in 900..1100)
        shot("75-hiit-fertig")
        rule.runOnUiThread { vm.open(Screen.SessionInfo(session.id)) }
        rule.onNodeWithText("Sumo-Kniebeuge").performScrollTo()
        shot("76-hiit-einheit")
    }

    @Test
    fun `Random mischt und wird zum eigenen Workout`() {
        rule.runOnUiThread { vm.showActivity("hiit") }
        rule.onNodeWithText("Schwer").performScrollTo().performClick()
        val first = vm.hiitPlan!!
        assertEquals("Random schwer", first.name)
        shot("77-hiit-random")
        tap("Neu mischen")
        assertTrue(first.exercises != vm.hiitPlan!!.exercises)

        tapIcon("Als eigenes Workout bearbeiten")
        rule.onNodeWithContentDescription("Name").performTextReplacement("Sonnenaufgang")
        shot("78-hiit-bauen")
        rule.onNodeWithText("Zufall").performScrollTo().performClick()
        assertEquals(11, vm.hiitEdit!!.exercises.size)
        rule.runOnUiThread { vm.open(Screen.HiitPick(free = false)) }
        rule.onNodeWithContentDescription("Suche").performTextInput("jacks")
        rule.onNodeWithText("Air Jacks").performClick()
        rule.onNodeWithText("Plank Jacks").performClick()
        shot("79-hiit-auswahl")
        tap("2 Übungen hinzufügen")
        assertEquals(13, vm.hiitEdit!!.exercises.size)
        tap("Speichern")
        assertEquals("Sonnenaufgang", vm.data.hiitWorkouts.single().name)
        assertEquals(Screen.HiitPlan, vm.screen)
        tapIcon("Workout löschen")
        assertTrue(vm.data.hiitWorkouts.isEmpty())
        rule.runOnUiThread { vm.open(Screen.HiitFree) }
        shot("80-hiit-frei")
    }

    @Test
    fun `Jede Uebung hat ihr Bild und die Quellen stehen in der App`() {
        val missing = vm.data.allExercises().filter { ExerciseImages.load(app, it.id, 1) == null }
        // Für diese fünf gibt es in der Quelle keine Zeichnung, sie zeigen das Muskelbild.
        val noPicture = setOf("band_brustdruecken", "band_schulterdruecken", "band_seitheben", "band_curls", "band_trizeps")
        assertEquals(noPicture, missing.map { it.id }.toSet())
        // Jans eigene Übungen bekommen ihr Bild über den Namen, andere eigene behalten das Muskelbild.
        val own = Exercise("eigene-1", "Sit up, gespreitz ", Equipment.KOERPERGEWICHT, listOf(Muscle.BAUCH), custom = true)
        assertEquals(2, ExerciseImages.positions(app, own).size)
        assertEquals(0, ExerciseImages.positions(app, own.copy(name = "Etwas anderes")).size)
        val single = vm.data.allExercises().filter { it.id !in noPicture && ExerciseImages.load(app, it.id, 2) == null }
        assertEquals(setOf("plank", "wandsitz", "dead_hang", "ab_wheel", "seitstuetz"), single.map { it.id }.toSet())

        rule.runOnUiThread { vm.open(Screen.ExerciseInfo("bankdruecken")) }
        rule.onNodeWithContentDescription("Bankdrücken, Position 2 von 2").assertExists()
        rule.onNodeWithText("Gerät: Langhantel").performScrollTo()
        shot("52-anleitung-muskeln")
        rule.runOnUiThread { vm.open(Screen.ExerciseInfo("plank")) }
        rule.onNodeWithContentDescription("Unterarmstütz, Haltung").assertExists()
        shot("53-halteuebung")
        rule.runOnUiThread {
            vm.saveExercise(Exercise("", "Fasssprung", Equipment.KOERPERGEWICHT, listOf(Muscle.QUADRIZEPS)))
            vm.open(Screen.Library(LibraryMode.STOEBERN))
        }
        rule.onNodeWithContentDescription("Suche").performTextInput("sprung")
        shot("54-eigene-ohne-bild")

        rule.runOnUiThread { vm.open(Screen.Options) }
        rule.onNodeWithText("Bildquellen").performScrollTo().performClick()
        shot("55-bildquellen")
        tap("Lizenz CC BY-SA 4.0")
        assertEquals("https://creativecommons.org/licenses/by-sa/4.0/", shadowOf(app).nextStartedActivity.dataString)
    }

    @Test
    fun `Handywechsel ueber die Einstellungen`() {
        load()
        tapIcon("Einstellungen")
        shot("27-einstellungen")
        val file = vm.exportJson()
        val old = vm.data
        rule.onNodeWithText("Alles exportieren").performScrollTo().performClick()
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
        // Ohne Adresse fragt er einmal danach.
        tapIcon("Problem per E-Mail melden")
        rule.onNodeWithContentDescription("E-Mail-Adresse").performTextInput("test@example.org")
        shot("120-mail-adresse")
        tap("Speichern")
        assertNull(shadowOf(app).nextStartedActivity)
        tapIcon("Problem per E-Mail melden")
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("mailto", intent.selector!!.data!!.scheme)
        assertEquals(listOf("test@example.org"), intent.getStringArrayExtra(Intent.EXTRA_EMAIL)!!.toList())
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
        rule.runOnUiThread { vm.start(vm.data.standardPlan!!, vm.data.standardPlan!!.days[0], false, null); vm.skipWarmup() }
        rule.runOnUiThread { vm.open(Screen.Library(LibraryMode.EINHEIT)) }
        rule.onNodeWithContentDescription("Suche").performTextInput("butterfly")
        rule.onAllNodesWithText("Butterfly").onFirst().performClick()
        val s = vm.running.session!!
        assertEquals("butterfly", s.items[s.current].exerciseId)
        assertEquals(6, s.items.size)
        assertFalse(vm.data.standardPlan!!.days[0].items.any { it.exerciseId == "butterfly" })
        rule.runOnUiThread { vm.select(0) }
        rule.onNodeWithContentDescription("Verlauf").performScrollTo().performClick()
        assertEquals(Screen.ExerciseInfo("bankdruecken", history = true), vm.screen)
        assertTrue(rule.onAllNodesWithText("1RM, getestet").fetchSemanticsNodes().isNotEmpty())
        tapIcon("Zurück")
        assertEquals(Screen.Workout, vm.screen)
        menu("Verlauf ansehen")
        assertEquals(Screen.ExerciseInfo("bankdruecken", history = true), vm.screen)
        assertNull(vm.sheet)
    }

    @Test
    fun `1RM steht am Satz, an der Empfehlung und im Abschluss`() {
        load()
        startFirst()
        // Letztes Mal 82,5 × 8 = 104,5. Der Vorschlag 85 × 6 = 102 wäre schwächer, ab 7 Wiederholungen ist er stärker.
        assertTrue(rule.onAllNodesWithText("104,5").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("1RM\u00A0102").assertExists()
        rule.onNodeWithText("Ab 7 Wdh. stärker").assertExists()
        tap("Übernehmen")
        rule.onNodeWithText("−2,5").assertExists()
        rule.onNodeWithText("Übernehmen").assertDoesNotExist()
        tapIcon("Wiederholungen erhöhen")
        rule.onNodeWithText("104,8").assertExists()
        rule.onNodeWithText("+0,3").assertExists()
        rule.onNodeWithText("Übernehmen").assertDoesNotExist()
        shot("56-1rm-uebernommen")
        tap("RPE")
        rule.onNodeWithText("Eine wäre noch gegangen").assertExists()
        shot("57-rpe-info")
        rule.runOnUiThread { vm.sheet = null }
        tap("Satz 1 fertig")
        shot("58-1rm-pause")
        rule.runOnUiThread { vm.finishSession() }
        rule.onNodeWithText("Bester Satz").performScrollTo()
        assertTrue(rule.onAllNodesWithText("104,8").fetchSemanticsNodes().isNotEmpty())
        shot("59-1rm-abschluss")
        rule.runOnUiThread { vm.tab(Screen.Statistics) }
        rule.onNodeWithText("Bestwerte").performScrollTo().performClick()
        assertEquals(Screen.Bests, vm.screen)
        assertTrue(rule.onAllNodesWithText("Heute, 1RM\u00A0104,8").fetchSemanticsNodes().isNotEmpty())
        shot("60-1rm-bestwerte")
    }

    @Test
    fun `Aufwaermsaetze stehen vor dem ersten Satz und zaehlen nicht mit`() {
        load()
        startFirst()
        menu("Aufwärmsätze hinzufügen")
        shot("42-aufwaermen")
        val sets = vm.running.session!!.items[0].sets
        assertEquals(listOf(42.5 to 5, 57.5 to 3, 70.0 to 2), sets.take(3).map { it.kg to it.reps })
        repeat(3) { tap("Aufw. ${it + 1} fertig"); endRest() }
        tap("Satz 1 fertig")
        shot("43-nach-dem-aufwaermen")
        rule.runOnUiThread { vm.finishSession() }
        val done = vm.data.sessions.last()
        assertEquals(4, done.exercises.single().sets.size)
        assertEquals(1, done.exercises.single().workSets.size)
        assertEquals(done.exercises.single().workSets.sumOf { it.kg * it.reps }, TrainingStats.moved(vm.data, done), 0.0)
    }

    @Test
    fun `Uebung ersetzen behaelt fertige Saetze und fragt nach dem Plan`() {
        load()
        startFirst()
        tap("Satz 1 fertig")
        menu("Übung ersetzen")
        shot("44-ersetzen")
        rule.onNodeWithText("Bankdrücken").assertDoesNotExist()
        rule.onNodeWithContentDescription("Suche").performTextInput("butterfly")
        rule.onAllNodesWithText("Butterfly").onFirst().performClick()
        val s = vm.running.session!!
        assertEquals(listOf("bankdruecken", "butterfly"), s.items.take(2).map { it.exerciseId })
        assertEquals(1, s.current)
        assertEquals(1, s.items[0].sets.size)
        assertEquals(3, s.items[1].sets.size)
        assertNull(s.restEndsAt)
        shot("45-ersetzt")
        rule.runOnUiThread { vm.finishSet(SetState.FERTIG); vm.finishSession() }
        rule.waitForIdle()
        shot("46-abschluss-ersetzt")
        rule.onNodeWithText("Butterfly statt Bankdrücken.").assertExists()
        // Ohne Zustimmung bleibt der Plan, wie er war.
        assertEquals("bankdruecken", vm.data.standardPlan!!.days[0].items[0].exerciseId)
        rule.onNodeWithText("In den Plan").performScrollTo().performClick()
        val item = vm.data.standardPlan!!.days[0].items[0]
        assertEquals("butterfly" to 4, item.exerciseId to item.sets)
        assertEquals(5, vm.data.standardPlan!!.days[0].items.size)
    }

    @Test
    fun `Unberuehrte Uebung wird an Ort und Stelle ersetzt`() {
        load()
        startFirst()
        rule.runOnUiThread { vm.replaceExercise("butterfly") }
        val s = vm.running.session!!
        assertEquals(5, s.items.size)
        assertEquals("butterfly" to 4, s.items[0].exerciseId to s.items[0].sets.size)
    }

    @Test
    fun `Notiz erscheint beim naechsten Mal wieder`() {
        load()
        startFirst()
        menu("Notiz schreiben")
        rule.onNodeWithContentDescription("Erscheint beim nächsten Mal unter dem Namen").performTextInput("Bank auf Stufe 4")
        shot("47-notiz")
        tap("Notiz speichern")
        rule.onNodeWithText("Notiz: Bank auf Stufe 4").assertExists()
        tap("Satz 1 fertig")
        rule.runOnUiThread { vm.finishSession() }
        startFirst()
        rule.waitForIdle()
        rule.onNodeWithText("Notiz vom letzten Mal: Bank auf Stufe 4").assertExists()
        // Auch in der Umzugsdatei.
        assertEquals("Bank auf Stufe 4", BackupCodec.decode(vm.exportJson()).data.sessions.last().exercises[0].note)
    }

    @Test
    fun `Leiste fuehrt aus jedem Bereich zurueck ins Training`() {
        load()
        startFirst()
        tap("Satz 1 fertig")
        tapIcon("Training minimieren")
        rule.onNodeWithText("Push A läuft").assertIsDisplayed()
        shot("48-leiste-training")
        listOf("Statistik", "Körper").forEach {
            tap(it)
            rule.onNodeWithText("Satz 2 von 4, Bankdrücken").assertIsDisplayed()
        }
        tap("Statistik")
        shot("49-leiste-statistik")
        tap("Push A läuft")
        assertEquals(Screen.Workout, vm.screen)
    }

    private fun statTour(prefix: String) {
        // Welche Übungen eine Karte bekommen, hängt vom Wochentag ab, an dem der Test läuft.
        val exercise = TrainingStats.cards(vm.data, LocalDate.now()).first { it.kind == CardKind.UEBUNG }.ref
        listOf("Muskeln", vm.data.exercise(exercise).name, "Bestwerte", "Ordnen").forEachIndexed { i, text ->
            rule.onAllNodesWithText(text).onFirst().performScrollTo()
            shot("$prefix-$i-uebersicht")
        }
        listOf(
            "uebung" to Screen.StatExercise("bankdruecken"), "muskeln" to Screen.StatMuscles, "muskel" to Screen.StatMuscle(Muscle.BRUST),
            "zyklen" to Screen.Cycles, "karte" to Screen.CardNew, "ordnen" to Screen.CardOrder, "bestwerte" to Screen.Bests, "woche" to Screen.NextWeek,
        ).forEach { (name, screen) ->
            rule.runOnUiThread { vm.open(screen) }
            shot("$prefix-$name")
            rule.runOnUiThread { vm.back() }
        }
    }

    /** Ein halbes Jahr mit Zyklen aus vier harten Wochen und Deload, dazu das Soll des laufenden Zyklus. */
    private fun halfYear(): AppData {
        val base = history()
        val plan = base.standardPlan!!
        val now = System.currentTimeMillis()
        val monday = Rules.monday(LocalDate.now()).toEpochDay()
        val sessions = (26 downTo 0).flatMap { week ->
            val deload = (week + 1) % 5 == 0
            plan.days.take(3).mapIndexedNotNull { d, day ->
                val date = LocalDate.ofEpochDay(monday - week * 7L + d * 2)
                if (date > LocalDate.now()) return@mapIndexedNotNull null
                Session(
                    title = day.name, planId = plan.id, dayId = day.id, durationSec = 3700L + d * 300, kcal = 310, deload = deload,
                    startedAt = minOf(now, date.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()),
                    exercises = day.items.map { item ->
                        val top = if (item.exerciseId == "bankdruecken") 85.0 else 60.0
                        // Das Schulterdrücken steht seit Wochen.
                        val kg = (if (item.exerciseId == "schulterdruecken_lh") 50.0 else top - week / 2 * 1.25) * if (deload) 0.9 else 1.0
                        LoggedExercise(item.exerciseId, item.repMin, item.repMax, List(if (deload) 2 else item.sets) { n -> LoggedSet(kg, item.repMax - n / 2, 7 + n / 2) })
                    },
                )
            }
        }
        val start = monday - 21
        val cycle = Cycle(plan.id, start, 4, plan.days.take(3).map { d -> CycleDay(d.id, d.items.sumOf { it.sets }, d.items.size * 2) })
        return base.copy(plans = base.plans.map { if (it.id == plan.id) it.copy(cycleStart = start) else it }, sessions = sessions, cycles = listOf(cycle))
    }

    @Test
    fun `Statistik zeigt Karten, Details und merkt sich die eigene Ordnung`() {
        rule.runOnUiThread { vm.import(Backup(data = halfYear())); vm.message = null; vm.tab(Screen.Statistics) }
        shot("70-statistik")
        rule.onNodeWithText("Verglichen mit den 3 Monaten davor").assertExists()
        rule.onNodeWithText("vom Plan", substring = true).assertExists()
        statTour("71-stat")
        // Kennzahl ändern und Zeitraum wechseln: beides bleibt gemerkt.
        rule.onNodeWithContentDescription("Kennzahl Trainings, ändern").performScrollTo().performClick()
        shot("72-kennzahl")
        tap("Volumen")
        assertEquals(Metric.VOLUMEN, vm.data.settings.statCards!!.first().metric)
        rule.onNodeWithText("Jahr").performScrollTo().performClick()
        assertEquals(StatSpan.JAHR, vm.data.settings.statSpan)
        shot("73-jahr")
        statTour("73-jahr")
        rule.onNodeWithText("3 Monate").performScrollTo().performClick()
        // Der Titel öffnet die Details der Übung, Berühren der Kurve zeigt Datum und Wert.
        rule.onNodeWithText("Bankdrücken").performScrollTo().performClick()
        assertEquals("bankdruecken", (vm.screen as Screen.StatExercise).id)
        rule.onNodeWithContentDescription("1RM, Verlauf von", substring = true).performTouchInput { click(centerRight.copy(x = width * 0.4f)) }
        rule.onNodeWithText("Woche ab", substring = true).assertExists()
        shot("74-beruehrt")
        rule.onNodeWithText("RPE").performScrollTo().performClick()
        rule.onNodeWithContentDescription("RPE, Verlauf von", substring = true).assertExists()
        shot("74-rpe")
        rule.onAllNodesWithText("Mo, ", substring = true)[2].performScrollTo()
        shot("74-einheiten")
        tapIcon("Andere Übung")
        shot("75-andere")
        rule.runOnUiThread { vm.sheet = null; vm.back() }
        // Neue Karte für einen Muskel.
        rule.runOnUiThread { vm.open(Screen.CardNew) }
        tap("Muskel")
        shot("76-neue-karte-muskel")
        tap("Körper")
        shot("76-neue-karte-koerper")
        tap("Training")
        shot("76-neue-karte-training")
        tap("Muskel")
        tap("Karte hinzufügen")
        val cards = vm.data.settings.statCards!!
        assertEquals(CardKind.MUSKEL, cards[cards.indexOfLast { it.kind.own }].kind)
        rule.onNodeWithText("Brust").performScrollTo()
        shot("77-karte-muskel")
        // Ordnen per Ziehen, Entfernen und Zurückholen.
        rule.runOnUiThread { vm.message = null; vm.open(Screen.CardOrder) }
        rule.onNodeWithContentDescription("Zyklus verschieben").performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, 40f)); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(0f, height / 6f)) }; up() }
        rule.waitForIdle()
        assertTrue(vm.data.settings.statCards!!.indexOfFirst { it.kind == CardKind.ZYKLUS } > 1)
        tapIcon("Bestwerte entfernen")
        assertTrue(vm.data.settings.statCards!!.none { it.kind == CardKind.BESTWERTE })
        shot("78-ordnen")
        rule.runOnUiThread { vm.message = null }
        rule.onNodeWithText("Bestwerte").performScrollTo().performClick()
        assertEquals(CardKind.BESTWERTE, vm.data.settings.statCards!!.last().kind)
        // Zyklus davor
        rule.runOnUiThread { vm.open(Screen.Cycles) }
        rule.onNodeWithText("Plan geschafft").assertExists()
        rule.onNodeWithText("Plan geschafft").performScrollTo()
        shot("79-zyklus")
        rule.onNodeWithText("1RM gegen", substring = true).performScrollTo()
        shot("79-zyklus-1rm")
        tapIcon("Zyklus davor")
        rule.onNodeWithText("Plan geschafft").assertDoesNotExist()
    }

    /** 360 dp ist die Breite vieler Handys, zum Beispiel der Galaxy S. */
    private fun small(prefix: String) {
        load()
        shot("$prefix-training")
        openDay()
        shot("$prefix-tag")
        rule.onNodeWithText("Training starten").assertIsDisplayed()
        startFirst()
        shot("$prefix-einheit")
        tap("Satz 1 fertig")
        shot("$prefix-pause")
        rule.onNodeWithText("Satz 2 fertig").assertIsDisplayed()
        rule.onNodeWithContentDescription("Restzeit", substring = true).assertIsDisplayed().performClick()
        shot("$prefix-pause-knoepfe")
        rule.onNodeWithText("Pause beenden").assertIsDisplayed()
        rule.onNodeWithContentDescription("Mehr zu dieser Übung").performScrollTo().performClick()
        shot("$prefix-menue")
        rule.onNodeWithText("Satz hinzufügen").assertIsDisplayed()
        rule.runOnUiThread { vm.sheet = null; vm.tab(Screen.Statistics) }
        shot("$prefix-statistik")
        statTour("$prefix-stat")
        rule.runOnUiThread { vm.addExercise("negativbank"); vm.open(Screen.Workout) }
        shot("$prefix-langer-name")
    }

    @Test
    @Config(sdk = [35], qualifiers = "de-w360dp-h695dp-480dpi")
    fun `Schmales Handy`() = small("50-schmal")

    @Test
    @Config(sdk = [35], qualifiers = "de-w360dp-h640dp-320dpi", fontScale = 1.3f)
    fun `Kleines Handy mit grosser Schrift`() = small("51-gross")

    @Test
    fun `Schweigt Samsung Health, sagt es die App`() {
        val now = System.currentTimeMillis()
        load()
        FakeHealth.state = HealthState.VERBUNDEN
        FakeHealth.feed = HealthFeed(listOf(StepSource("Handy", 1200, now)))
        rule.runOnUiThread { vm.tab(Screen.Body); vm.syncHealth(force = true) }
        rule.waitUntil(5_000) { vm.feed.steps.isNotEmpty() }
        rule.runOnUiThread { vm.message = null }
        rule.onNodeWithText("Samsung Health liefert gerade nichts").assertIsDisplayed()
        shot("58-samsung-still")
        FakeHealth.feed = HealthFeed(listOf(StepSource("Samsung Health", 3500, now), StepSource("Handy", 1200, now)), WatchWorkout("k", now, now, false, Source.UHR, title = "Anderes Training"), now)
        rule.runOnUiThread { vm.syncHealth(force = true) }
        rule.waitUntil(5_000) { vm.feed.samsungAt != null }
        rule.onNodeWithText("Samsung Health liefert gerade nichts").assertDoesNotExist()
        rule.runOnUiThread { vm.message = null; vm.open(Screen.Options) }
        rule.onNodeWithText("Letztes Training").performScrollTo()
        rule.onNodeWithText("Zugriff").performScrollTo()
        shot("59-uhr-quellen")
    }

    /** Körper-Seiten mit Daten der Uhr, denen die neuen Rechte noch fehlen. */
    private fun bodyTour(prefix: String) {
        load()
        FakeHealth.state = HealthState.VERBUNDEN
        FakeHealth.mayReadBody = false
        rule.runOnUiThread { vm.tab(Screen.Body); vm.syncHealth(force = true) }
        rule.waitUntil(5_000) { vm.accessMissing }
        rule.runOnUiThread { vm.message = null }
        shot("$prefix-hinweis")
        tap("Nicht jetzt")
        rule.onNodeWithText("Erlauben").assertDoesNotExist()
        shot("$prefix-koerper")
        rule.onNodeWithText("Puls im Schlaf").performScrollTo()
        rule.onNodeWithText("Sport", substring = true).performScrollTo()
        shot("$prefix-kacheln")
        rule.onNodeWithText("Kraftwerte", substring = true).performScrollTo()
        shot("$prefix-koerper-unten")
        rule.runOnUiThread { vm.open(Screen.Energy) }
        shot("$prefix-verbrauch")
        rule.runOnUiThread { vm.replace(Screen.Steps) }
        shot("$prefix-schritte")
        rule.runOnUiThread { vm.replace(Screen.Sport) }
        shot("$prefix-sport")
        rule.runOnUiThread { vm.replace(Screen.BodyData) }
        shot("$prefix-koerperdaten")
        rule.onNodeWithText("Alle Messungen").performScrollTo()
        shot("$prefix-koerperdaten-unten")
        rule.runOnUiThread { vm.replace(Screen.Measure()) }
        shot("$prefix-messung")
    }

    @Test
    @Config(sdk = [35], qualifiers = "de-w360dp-h695dp-480dpi")
    fun `Koerper auf schmalem Handy`() = bodyTour("56")

    @Test
    @Config(sdk = [35], qualifiers = "de-w360dp-h640dp-320dpi", fontScale = 1.3f)
    fun `Koerper auf kleinem Handy mit grosser Schrift`() = bodyTour("57")

    // ---- Waage ----

    private fun setUpScale() {
        rule.runOnUiThread { vm.open(Screen.Scale) }
        rule.onNodeWithContentDescription("Geburtstag").performTextInput("24.12.1990")
        rule.onNodeWithContentDescription("Größe in cm").performTextInput("182")
        tap("Mann")
        rule.onAllNodesWithText("Waage verbinden").onLast().performScrollTo()
        shot("80-waage-einrichten")
        // Die Abfrage der Rechte zeigt Android selbst, sie ist hier übersprungen.
        rule.runOnUiThread {
            vm.scale.save(ScaleProfile(LocalDate.of(1990, 12, 24).toEpochDay(), 182, true))
            vm.scale.connect()
        }
        rule.onNodeWithText("Suche die Waage …").assertIsDisplayed()
        shot("81-waage-sucht")
        rule.runOnUiThread { FakeScale.found() }
    }

    @Test
    fun `Waage liefert Gewicht Fett Muskeln und Wasser`() {
        setUpScale()
        tap("Jetzt wiegen")
        assertEquals(1, FakeScale.asked)
        val reading = ScaleReading("waage-a", System.currentTimeMillis() - 60_000, 82.4, 17.8, 36.9, 58.9)
        rule.runOnUiThread {
            FakeScale.events.measured(reading)
            FakeScale.events.measured(reading)
        }
        val saved = vm.data.measurements.single()
        assertEquals(listOf(82.4, 17.8, 36.9, 58.9), listOf(saved.kg, saved.fatPct, saved.muscleKg, saved.waterPct))
        assertEquals(Source.WAAGE, saved.source)
        rule.onNodeWithText("Wasser").performScrollTo().assertIsDisplayed()
        shot("82-waage-gemessen")
        rule.onNodeWithText("Du bist dort P1", substring = true).performScrollTo()
        shot("83-waage-unten")
        rule.runOnUiThread { vm.replace(Screen.BodyData) }
        rule.onNodeWithText("Verbunden").assertIsDisplayed()
        shot("84-waage-koerperdaten")
        // Dieselbe Messung aus der Beurer-App über Health Connect zählt nicht noch einmal.
        val now = System.currentTimeMillis()
        val merged = HealthMerge.apply(vm.data, HealthSnapshot(now - 3_600_000, now, weights = listOf(BodyValue("b", reading.at + 5000, 82.4, Source.HEALTH)), fats = listOf(BodyValue("f", reading.at + 5000, 17.8, Source.HEALTH))))
        assertEquals(1, merged.measurements.size)
        // Gelöscht bleibt gelöscht, auch wenn die Waage sie wieder schickt.
        rule.runOnUiThread {
            vm.deleteMeasurement(saved)
            FakeScale.events.measured(reading)
        }
        assertTrue(vm.data.measurements.isEmpty())
    }

    @Test
    fun `Schon angelegt auf der Waage`() {
        FakeScale.guests = listOf(ScaleGuest(1, "JAN", LocalDate.of(1990, 12, 24)), ScaleGuest(2, "", null))
        setUpScale()
        shot("85-waage-auswahl")
        rule.onNodeWithText("P1 JAN").performClick()
        rule.onNodeWithContentDescription("PIN von P1 JAN").performTextReplacement("0815")
        rule.onNodeWithText("Übernehmen", substring = true).performClick()
        assertEquals(ScaleUser(1, 815), FakeScale.user)
        rule.runOnUiThread { vm.scale.failed("Die Verbindung ist abgebrochen.") }
        shot("86-waage-fehler")
        rule.runOnUiThread { vm.scale.forget() }
        rule.onNodeWithText("Geburtstag").assertIsDisplayed()
    }

    // ---- Gainsferatu als Coach ----

    private fun coach(level: CoachLevel) = rule.runOnUiThread { vm.setCoach(level) }

    @Test
    fun `Woanders trainieren tauscht nur fuer heute`() {
        load()
        coach(CoachLevel.VIEL)
        openDay()
        shot("60-ort-studio")
        val plan = vm.data.standardPlan!!
        tap("Studio")
        shot("61-ort-wahl")
        tap("Zuhause")
        shot("62-zuhause")
        rule.onNodeWithText("Heute zuhause.").assertIsDisplayed()
        rule.onNodeWithText("statt Bankdrücken").assertIsDisplayed()
        tapIcon("Anderen Ersatz für Bankdrücken wählen")
        shot("63-ersatz-wahl")
        tap("Liegestütz")
        assertEquals("liegestuetz", vm.data.today!!.swaps.values.single())
        tap("Zuhause")
        tap("Anderer Ort")
        rule.waitForIdle()
        tap("Kurzhanteln")
        tap("Ort merken")
        rule.onNodeWithContentDescription("Name").performTextInput("Bei Oma")
        shot("64-neuer-ort")
        tap("Für heute übernehmen")
        shot("65-bei-oma")
        assertEquals(setOf(Gear.KURZHANTEL), vm.data.today!!.place.gear)
        assertTrue(vm.data.places.any { it.name == "Bei Oma" })
        rule.runOnUiThread { vm.trainAt(plan, plan.days[0], vm.data.places.first { it.id == Place.HOTEL }) }
        shot("66-hotel")

        tap("Training starten")
        tap("4")
        tap("Nein, gleich trainieren")
        rule.waitForIdle()
        shot("67-hotel-training")
        assertEquals("Hotel", vm.running.session!!.place!!.name)
        tap("Satz 1 fertig")
        shot("68-hotel-pause")
        rule.runOnUiThread { vm.finishSession() }
        rule.waitForIdle()
        shot("69-hotel-abschluss")
        rule.onNodeWithText("Im Training geändert").assertDoesNotExist()
        assertNull(vm.data.today)
        assertEquals(plan.days, vm.data.plans.first { it.id == plan.id }.days)
        assertEquals(1, vm.data.plans.first { it.id == plan.id }.nextDay)
        assertEquals("liegestuetz", vm.data.sessions.last().exercises.single().exerciseId)
    }

    @Test
    fun `Der andere Ort gilt am naechsten Tag nicht mehr`() {
        load()
        val plan = vm.data.standardPlan!!
        rule.runOnUiThread { vm.update { it.copy(today = Today(LocalDate.now().toEpochDay() - 1, Place.defaults[2])) } }
        openDay()
        rule.waitForIdle()
        assertNull(vm.todayAway(plan, plan.days[0]))
        rule.onNodeWithText("Studio").assertIsDisplayed()
    }

    @Test
    fun `Trainingsort im Plan und fuer einen Tag`() {
        load()
        rule.runOnUiThread {
            vm.draft = vm.data.standardPlan
            vm.open(Screen.PlanEdit)
        }
        shot("70-plan-ort")
        tap("Studio")
        shot("71-plan-ort-wahl")
        tap("Zuhause")
        assertEquals("zuhause", vm.draft!!.placeId)
        rule.runOnUiThread { vm.open(Screen.DayEdit(vm.draft!!.days[1].id)) }
        shot("72-tag-ort")
        tap("Zuhause")
        tap("Hotel")
        assertEquals(Place.HOTEL, vm.draft!!.days[1].placeId)
        rule.runOnUiThread { vm.back() }
        shot("73-plan-mit-tag")
    }

    @Test
    fun `Stufen stehen in den Einstellungen`() {
        tapIcon("Einstellungen")
        rule.onNodeWithText("Redet mit: Normal").performScrollTo()
        shot("74-einstellungen")
        tap("Redet mit: Normal")
        shot("75-stufen")
        tap("Viel")
        shot("76-stufen-viel")
        assertEquals(CoachLevel.VIEL, vm.data.settings.coach)
    }

    private fun set(kg: Double, reps: Int, rpe: Int) = rule.runOnUiThread {
        val s = vm.running.session!!
        vm.editSet(s.current, s.items[s.current].openIndex) { it.copy(kg = kg, reps = reps, rpe = rpe) }
        vm.finishSet(SetState.FERTIG)
    }

    private fun coachTour(prefix: String, level: CoachLevel) {
        load()
        coach(level)
        startFirst()
        rule.waitForIdle()
        set(85.0, 8, 8)
        shot("$prefix-bestwert")
        assertEquals(SayKind.BESTWERT, vm.running.session!!.say!!.kind)
        endRest()
        assertNull(vm.running.session!!.say)
        set(85.0, 5, 10)
        shot("$prefix-hilfe")
        tap("+30 s")
        assertNull(vm.running.session!!.say)
        rule.runOnUiThread {
            vm.reopenSet(1)
            vm.running.session!!.let { vm.finishSet(SetState.FERTIG) }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Nächster mit 80\u00A0kg").performClick()
        assertEquals(80.0, vm.running.session!!.items[0].sets[2].kg, 0.0)
        rule.runOnUiThread {
            vm.reopenSet(1)
            vm.editSet(0, 1) { it.copy(reps = 7, rpe = 8) }
            vm.finishSet(SetState.FERTIG)
        }
        set(82.5, 7, 8)
        set(82.5, 7, 8)
        endRest()
        shot("$prefix-zusatzsatz")
        assertEquals(SayKind.ZUSATZSATZ, vm.running.session!!.say!!.kind)
        tap("Satz dazu")
        rule.waitForIdle()
        shot("$prefix-zusatzsatz-offen")
        rule.onNodeWithText("Zusatzsatz fertig").performClick()
        rule.waitForIdle()
        assertEquals(SetKind.ZUSATZ, vm.running.session!!.items[0].sets.last().kind)
        shot("$prefix-zusatzsatz-fertig")
        rule.runOnUiThread { vm.finishSession() }
        rule.waitForIdle()
        shot("$prefix-abschluss")
        assertEquals(SetKind.ZUSATZ, vm.data.sessions.last().exercises[0].sets.last().kind)
    }

    @Test
    fun `Coach im Training, Stufe Normal`() = coachTour("80", CoachLevel.NORMAL)

    @Test
    fun `Coach im Training, Stufe Viel`() = coachTour("81", CoachLevel.VIEL)

    @Test
    @Config(sdk = [35], qualifiers = "de-w360dp-h640dp-320dpi", fontScale = 1.3f)
    fun `Coach auf kleinem Handy mit grosser Schrift`() {
        coachTour("82", CoachLevel.VIEL)
        rule.runOnUiThread {
            vm.tab(Screen.Training)
            val plan = vm.data.standardPlan!!
            vm.trainAt(plan, plan.days[plan.nextDay], vm.data.places.first { it.id == Place.HOTEL })
            vm.open(Screen.Day(plan.days[plan.nextDay].id))
        }
        shot("82-hotel")
        tap("Hotel")
        shot("82-ort-wahl")
        tap("Anderer Ort")
        shot("82-neuer-ort")
    }

    /** Plan mit einem Armtag und stehendem Schulterdrücken. */
    private fun arms() = rule.runOnUiThread {
        val day = PlanDay(name = "Arme", items = listOf("schulterdruecken_lh", "curls_kh", "seitheben_kh", "trizeps_kabel").map { PlanItem(exerciseId = it, repMin = 8, repMax = 10, restSec = 90) })
        val plan = Plan(name = "Test", days = listOf(day), cycleStart = LocalDate.now().toEpochDay())
        val now = System.currentTimeMillis()
        val sessions = (1..3).map { Session(title = "Arme", startedAt = now - it * 7 * Rules.DAY_MS, exercises = listOf(LoggedExercise("schulterdruecken_lh", 8, 10, List(3) { LoggedSet(55.0, 9, 8) }))) }
        vm.import(Backup(data = AppData(plans = listOf(plan), standardPlanId = plan.id, sessions = sessions)))
        vm.message = null
        vm.setCoach(CoachLevel.VIEL)
    }

    private fun proposals(prefix: String) {
        arms()
        startFirst()
        rule.waitForIdle()
        shot("$prefix-alternative")
        rule.onNodeWithText("Mal Arnold Press?").assertExists()
        tap("Heute tauschen")
        assertEquals("arnold_press", vm.running.session!!.items[0].exerciseId)
        rule.runOnUiThread { vm.select(1) }
        rule.waitForIdle()
        shot("$prefix-supersatz")
        tap("Verbinden")
        rule.waitForIdle()
        shot("$prefix-verbunden")
        val s = vm.running.session!!
        assertEquals(listOf("arnold_press", "curls_kh", "trizeps_kabel", "seitheben_kh"), s.items.map { it.exerciseId })
        assertEquals(1..2, s.supersetOf(1))
        assertEquals(2, s.proposals)
    }

    @Test
    fun `Alternative und Supersatz vor dem ersten Satz`() {
        proposals("83")
        set(14.0, 9, 8)
        rule.waitForIdle()
        assertEquals(2, vm.running.session!!.current)
        // Ein Nein bleibt zwei Wochen gemerkt.
        rule.runOnUiThread { vm.discardSession() }
        arms()
        startFirst()
        rule.waitForIdle()
        tap("Nein")
        assertEquals(false, vm.data.coach.events.single().accepted)
        rule.runOnUiThread { vm.discardSession() }
        startFirst()
        assertNull(vm.running.session!!.say)
    }

    @Test
    @Config(sdk = [35], qualifiers = "de-w360dp-h695dp-480dpi")
    fun `Vorschlaege auf schmalem Handy`() = proposals("84")

    @Test
    fun `In der Pause steht schon die naechste Uebung da`() {
        load()
        startFirst()
        rule.runOnUiThread {
            repeat(3) { vm.finishSet(SetState.FERTIG); vm.continueAfterRest() }
            assertEquals(0, vm.running.session!!.current)
            vm.finishSet(SetState.FERTIG)
            if (vm.running.session!!.say?.kind?.proposal == true) vm.answer(false)
        }
        rule.waitForIdle()
        assertEquals(1, vm.running.session!!.current)
        assertNotNull(vm.running.session!!.restEndsAt)
        shot("89-pause-naechste")
        rule.runOnUiThread { vm.continueAfterRest() }
        assertEquals(1, vm.running.session!!.current)
        assertNull(vm.running.session!!.restEndsAt)
    }

    @Test
    fun `Pausen, 10RM und Toene einstellen`() {
        load()
        rule.runOnUiThread { vm.open(Screen.Options) }
        rule.onNodeWithText("Pausen").performScrollTo()
        shot("90-einstellungen-pause")
        rule.onNodeWithText("10RM").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Pause zu Ende").performScrollTo().performClick()
        rule.waitForIdle()
        shot("91-einstellungen-toene")
        assertFalse(Sounds.enabled(app, Sound.PAUSE_ENDE))
        assertTrue(Sounds.enabled(app, Sound.ERFOLG))
        var ended = false
        Sounds.play(app, Sound.PAUSE_ENDE) { ended = true }
        assertTrue(ended)
        rule.runOnUiThread { vm.tab(Screen.Training) }
        startFirst()
        rule.waitForIdle()
        rule.onAllNodesWithText("10RM").onFirst().assertIsDisplayed()
        shot("92-training-10rm")
        assertEquals(150, vm.running.session!!.items[0].restSec)
        assertEquals(90, vm.running.session!!.items[3].restSec)
    }

    @Test
    fun `Gewicht wischen und tippen ohne Einblendung`() {
        load()
        startFirst()
        fun kg() = vm.running.session!!.items[0].sets[0].kg
        // Zwei Raster nach links sind zwei Schritte mehr.
        rule.onNodeWithContentDescription("Gewicht").performTouchInput { swipe(center, center.copy(x = center.x - 80.dp.toPx() - viewConfiguration.touchSlop), 400) }
        assertEquals(87.5, kg(), 0.0)
        rule.onNodeWithContentDescription("Gewicht verringern").performClick()
        assertEquals(85.0, kg(), 0.0)
        rule.onNodeWithContentDescription("Gewicht").performClick()
        rule.waitForIdle()
        assertNull(vm.sheet)
        rule.onNodeWithContentDescription("Gewicht eintippen").performTextReplacement("61,25")
        shot("93-tippen")
        assertEquals(61.25, kg(), 0.0)
        // Ohne die Eingabe zu bestätigen gilt sie trotzdem. Der nächste Satz beginnt wieder mit den drei Zahlen.
        tap("Satz 1 fertig")
        assertEquals(61.25, kg(), 0.0)
        rule.onNodeWithContentDescription("Gewicht eintippen").assertDoesNotExist()
        rule.onNodeWithContentDescription("Wiederholungen").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Wiederholungen eintippen").performTextReplacement("0")
        assertEquals(1, vm.running.session!!.items[0].sets[1].reps)
    }

    @Test
    fun `Fertigen Satz aendern, ohne die Pause zu stoeren`() {
        load()
        startFirst()
        tap("Satz 1 fertig")
        val ends = vm.running.session!!.restEndsAt
        val doneAt = vm.running.session!!.items[0].sets[0].doneAt
        rule.runOnUiThread { vm.reopenSet(0) }
        rule.waitForIdle()
        shot("94-satz-aendern")
        rule.onNodeWithContentDescription("Wiederholungen erhöhen").performClick()
        tap("Satz 1 sichern")
        val set = vm.running.session!!.items[0].sets[0]
        assertEquals(SetState.FERTIG to 9, set.state to set.reps)
        assertEquals(doneAt, set.doneAt)
        assertEquals(ends, vm.running.session!!.restEndsAt)
        // Wer ohne Sichern weitergeht oder beendet, verliert den Satz nicht.
        rule.runOnUiThread {
            vm.reopenSet(0)
            vm.select(1)
            assertEquals(SetState.FERTIG, vm.running.session!!.items[0].sets[0].state)
            vm.select(0)
            vm.reopenSet(0)
            vm.finishSession()
        }
        assertEquals(9, vm.data.sessions.last().exercises.single().sets.single().reps)
    }

    @Test
    fun `Satz fertig in der Pause startet sie neu, bei 0 ist sie vorbei`() {
        load()
        startFirst()
        tap("Satz 1 fertig")
        rule.runOnUiThread { vm.changeRest(-60) }
        val before = vm.running.session!!.restEndsAt!!
        tap("Satz 2 fertig")
        assertTrue(vm.running.session!!.restEndsAt!! > before + 50_000)
        rule.runOnUiThread { vm.restOver() }
        assertNotNull(vm.running.session!!.restEndsAt)
        rule.runOnUiThread { vm.changeRest(-600) }
        assertNull(vm.running.session!!.restEndsAt)
        rule.onNodeWithContentDescription("Restzeit", substring = true).assertDoesNotExist()
    }

    @Test
    fun `Lautsprecher und Einstellungen im Training`() {
        load()
        startFirst()
        tapIcon("Töne stumm schalten")
        assertTrue(Sounds.muted(app))
        shot("95-stumm")
        tapIcon("Menü")
        tap("Zeit anhalten")
        assertNotNull(vm.running.session!!.pausedAt)
        tapIcon("Menü")
        tap("Einstellungen")
        rule.waitForIdle()
        shot("96-einstellungen-im-training")
        // Die neue Pause gilt gleich für die offenen Sätze.
        rule.onNodeWithContentDescription("Grundübung verringern").performClick()
        assertEquals(135, vm.running.session!!.items[0].sets[0].restSec)
        rule.onNodeWithText("Ton wieder an").performScrollTo().performClick()
        assertFalse(Sounds.muted(app))
        tapIcon("Zurück")
        assertEquals(Screen.Workout, vm.screen)
    }

    @Test
    fun `Schwebender Timer nur mit Erlaubnis, in der Pause und ausserhalb der App`() {
        load()
        app.getSharedPreferences("schwebender_timer", 0).edit().clear().commit()
        openDay()
        tap("Training starten")
        tap("4")
        rule.waitForIdle()
        shot("97-schwebend-erklaert")
        tap("Einschalten")
        assertEquals("android.settings.action.MANAGE_OVERLAY_PERMISSION", shadowOf(app).nextStartedActivity.action)
        rule.runOnUiThread { vm.sheet = { de.gainsferatu.app.ui.FloatBlockedSheet(vm, rule.activity) } }
        shot("98-schwebend-gesperrt")
        rule.runOnUiThread { vm.sheet = null; vm.skipWarmup() }
        tap("Satz 1 fertig")
        fun timers() = org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowWindowManagerImpl>(app.getSystemService(android.view.WindowManager::class.java)).views.filterIsInstance<TimerView>()
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        assertTrue(timers().isEmpty())
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        val timer = timers().single()
        val bitmap = Bitmap.createBitmap(timer.px(108f).toInt(), timer.px(56f).toInt(), Bitmap.Config.ARGB_8888)
        timer.layout(0, 0, bitmap.width, bitmap.height)
        timer.draw(Canvas(bitmap))
        File("build/screenshots/99-schwebend.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        assertTrue(timers().isEmpty())
    }

    @Test
    fun `Banduebung mit Kilogramm`() {
        rule.runOnUiThread {
            val day = PlanDay(name = "Band", items = listOf(PlanItem(exerciseId = "band_seitheben", repMin = 12, repMax = 15), PlanItem(exerciseId = "band_row")))
            val plan = Plan(name = "Band", days = listOf(day))
            vm.import(Backup(data = AppData(plans = listOf(plan), standardPlanId = plan.id)))
        }
        startFirst()
        rule.waitForIdle()
        shot("85-band")
        repeat(4) { tapIcon("Gewicht erhöhen") }
        tap("Satz 1 fertig")
        shot("86-band-pause")
        rule.runOnUiThread { vm.finishSession() }
        rule.waitForIdle()
        shot("87-band-abschluss")
        assertEquals(10.0, vm.data.sessions.single().exercises.single().sets.single().kg, 0.0)
        rule.runOnUiThread { vm.open(Screen.ExerciseInfo("band_seitheben", history = true)) }
        shot("88-band-verlauf")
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
            vm.skipWarmup()
            vm.select(5)
        }
        shot("33-supersatz")
        tap("Satz 1 fertig")
        assertEquals(6, vm.running.session!!.current)
        assertNull(vm.running.session!!.restEndsAt)
        tap("Satz 1 fertig")
        assertNotNull(vm.running.session!!.restEndsAt)
        // Schon in der Pause steht die nächste Übung da.
        assertEquals(5, vm.running.session!!.current)
        shot("33b-supersatz-pause")
        endRest()
        assertEquals(5, vm.running.session!!.current)
        repeat(4) { rule.runOnUiThread { vm.finishSet(SetState.FERTIG); vm.continueAfterRest() } }
        assertTrue(vm.running.session!!.items[5].done && vm.running.session!!.items[6].done)
        assertEquals(7, vm.running.session!!.current)
    }

    @Test
    fun `Plan als Text importieren und Fehler zeigen`() {
        rule.runOnUiThread { vm.planMenu = true }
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
        assertTrue(vm.planMenu)
    }

    @Test
    fun `Fremde Trainings pruefen, uebernehmen und zuruecknehmen`() {
        val today = LocalDate.now()
        val names = listOf("Bankdrücken · Langhantel", "Kniebeugen · Langhantel", "Latzug · Kabelzug", "Zottman Superdings · Kurzhanteln")
        val file = listOf(3L, 10L, 17L, 60L).joinToString("\n\n") { ago ->
            "\"Ganzkörper · Tag 1 · Woche 1 · Plan\";\"${today.minusDays(ago)} 18:00 Uhr\";\"1 Std.\"\n" +
                names.withIndex().joinToString("\n") { (i, n) -> "\"${i + 1}. $n · 8 Wdh\"\n#;KG;WDH\n1;60;8\n2;60;8\n3;0;8" }
        }
        val before = vm.data
        rule.runOnUiThread { vm.open(Screen.Options) }
        rule.onNodeWithText("Trainings übernehmen").performScrollTo().performClick()
        rule.runOnUiThread { vm.readFile("Bankdrücken 3 x 8") }
        rule.onNodeWithText("Das ist nicht die richtige Datei", substring = true).assertIsDisplayed()
        shot("35a-trainings-datei")
        rule.runOnUiThread { vm.readFile(file) }
        rule.waitUntil(5_000) { vm.historyDraft != null }
        rule.onNodeWithText("3 Einheiten übernehmen").assertIsDisplayed()
        shot("36-trainings-uebernehmen")
        tap("3 Monate")
        rule.onNodeWithText("4 Einheiten übernehmen").assertIsDisplayed()
        tapCard("Zottman Superdings")
        shot("37-trainings-uebung")
        tap("Nicht übernehmen")
        tap("4 Einheiten übernehmen")
        rule.waitForIdle()
        assertEquals(4, vm.data.sessions.size - before.sessions.size)
        assertEquals(before.customExercises, vm.data.customExercises)
        assertEquals("bankdruecken", vm.data.sessions.last().exercises.first().exerciseId)
        shot("38-trainings-uebernommen")
        rule.runOnUiThread { vm.readFile(file) }
        rule.waitUntil(5_000) { vm.historyDraft != null }
        rule.onNodeWithText("Nichts zu übernehmen").assertIsDisplayed()
        rule.runOnUiThread { vm.back() }
        tap("Rückgängig")
        rule.waitForIdle()
        assertEquals(before.sessions, vm.data.sessions)
    }

    @Test
    fun `Plan und Trainings aus der Hevy-Datei uebernehmen`() {
        val before = vm.data
        rule.runOnUiThread { vm.readFile(HevyFile.text.replace("Bent Over Row (Barbell)", "Zottman Superdings (Dumbbell)")) }
        rule.waitUntil(5_000) { vm.historyDraft != null }
        tap("Alles")
        shot("39-hevy-trainings")
        rule.onNodeWithText("Plan daraus machen").performScrollTo().performClick()
        rule.waitForIdle()
        shot("39b-hevy-plan")
        tap("Plan speichern")
        val plan = vm.data.plans.last()
        assertEquals("Plan aus Hevy", plan.name)
        assertEquals(listOf("Beine", "Einheit B"), plan.days.map { it.name })
        // Danach geht es mit den Trainings weiter, ohne die neue Übung doppelt anzulegen.
        tap("2 Einheiten übernehmen")
        rule.waitForIdle()
        assertEquals(2, vm.data.sessions.size - before.sessions.size)
        assertEquals(1, vm.data.customExercises.size - before.customExercises.size)
        assertEquals(plan.days[1].items[0].exerciseId, vm.data.sessions.first { it.title == "Einheit B" }.exercises[0].exerciseId)
    }

    @Test
    fun `Empfehlungen uebernehmen und im Training vorausgefuellt sehen`() {
        load()
        rule.runOnUiThread { vm.tab(Screen.Statistics) }
        rule.onNodeWithText("Nächste Woche").performScrollTo()
        shot("35b-naechste-woche")
        tap("Nächste Woche")
        rule.onNodeWithText("Empfehlungen in den Plan übernehmen").performScrollTo()
        shot("36-empfehlungen")
        tap("Empfehlungen in den Plan übernehmen")
        val used = vm.data.standardPlan!!.days.flatMap { it.items }.filter { it.useTip }
        assertTrue(used.isNotEmpty())
        shot("37-uebernommen")
        val plan = vm.data.standardPlan!!
        val day = plan.days.first { d -> d.items.any { it.useTip } }
        val index = day.items.indexOfFirst { it.useTip }
        rule.runOnUiThread { vm.start(plan, day, false, null); vm.skipWarmup(); vm.select(index) }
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
        rule.runOnUiThread { vm.message = null }
        shot("40-koerper-mit-uhr")
        rule.onNodeWithText("Uhr verbinden").assertDoesNotExist()
        rule.onNodeWithText("Uhr, gerade eben").assertIsDisplayed()
        rule.onNodeWithText("Puls im Schlaf").performScrollTo()
        shot("40b-koerper-sport")
        rule.onNodeWithText("Kraftwerte").performScrollTo()
        shot("40c-koerper-unten")
        tapCard("Verbrauch heute")
        assertEquals(Screen.Energy, vm.screen)
        shot("40d-verbrauch")
        tap("7 Tage")
        rule.onAllNodesWithContentDescription("kcal", substring = true)[2].performClick()
        shot("40e-verbrauch-tag")
        tap("Jahr")
        shot("40f-verbrauch-jahr")
        rule.runOnUiThread { vm.back() }
        rule.onNodeWithText("Schritte", substring = true).performScrollTo().performClick()
        assertEquals(Screen.Steps, vm.screen)
        shot("40l-schritte")
        rule.onNodeWithText("Schnitt je Wochentag").performScrollTo()
        shot("40m-schritte-unten")
        rule.runOnUiThread { vm.back(); vm.open(Screen.Sport) }
        shot("40g-sport")
        rule.onNodeWithText("Alle Einheiten").performScrollTo()
        tap("Laufen")
        rule.onNodeWithText("Lauf 6 km").performScrollTo().assertIsDisplayed()
        shot("40h-sport-laufen")
        rule.runOnUiThread { vm.back(); vm.open(Screen.BodyData) }
        shot("40i-koerperdaten")
        rule.onNodeWithText("Alle Messungen").performScrollTo()
        shot("40j-koerperdaten-unten")
        rule.runOnUiThread { vm.back(); vm.open(Screen.Options) }
        rule.onNodeWithText("Zugriff").performScrollTo().assertIsDisplayed()
        shot("40k-einstellungen-uhr")
        rule.runOnUiThread { vm.back() }
        val run = vm.data.sessions.first { it.id == "hc-lauf" }
        rule.runOnUiThread { vm.open(Screen.SessionInfo(run.id)) }
        shot("41-lauf-von-der-uhr")
        rule.runOnUiThread { vm.back(); vm.open(Screen.SessionInfo("hc-kraft")) }
        shot("41b-kraft-von-der-uhr")
        rule.onNodeWithText("Krafttraining").assertIsDisplayed()
        rule.runOnUiThread { vm.back(); vm.deleteSession(run.id); vm.syncHealth(force = true) }
        rule.waitForIdle()
        assertTrue(vm.data.sessions.none { it.id == run.id })
    }

    @Test
    fun `Aufwaermen laeuft als Zeit herunter und merkt sich Dauer und Geraet`() {
        load()
        startWithWarmup()
        rule.onNodeWithContentDescription("Minuten").assertIsDisplayed()
        // 10:00, zurück auf 9:59 geht über die Minuten, dann zweimal hoch über die volle Minute.
        tapIcon("Minuten verringern")
        rule.runOnUiThread { vm.setWarmup(9 * 60 + 59) }
        repeat(2) { tapIcon("Sekunden erhöhen") }
        assertEquals(601, vm.data.settings.warmupSeconds)
        repeat(2) { tapIcon("Minuten erhöhen") }
        repeat(36) { tapIcon("Sekunden erhöhen") }
        assertEquals(12 * 60 + 37, vm.data.settings.warmupSeconds)
        shot("109-aufwaermen-sekunden")
        tap("Rudermaschine")
        val from = System.currentTimeMillis()
        tap("Ja, Zeit starten")
        shot("110-aufwaermen-laeuft")
        assertTrue(vm.running.session!!.restEndsAt!! - from in 756_000L..762_000L)
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        assertEquals(vm.running.session!!.restEndsAt, alarms.peekNextScheduledAlarm()!!.triggerAtMs)
        val before = vm.running.session!!.restEndsAt!!
        tap("−1 min")
        assertEquals(before - 60_000, vm.running.session!!.restEndsAt!!)
        tap("+10 s")
        assertEquals(before - 50_000, vm.running.session!!.restEndsAt!!)
        assertEquals(11 * 60 + 47, vm.data.settings.warmupSeconds)
        rule.runOnUiThread { vm.back() }
        shot("111-leiste-aufwaermen")
        rule.runOnUiThread { vm.openWorkout() }
        tap("Aufgewärmt, weiter")
        assertNull(vm.running.session!!.warmup)
        assertNull(vm.running.session!!.restEndsAt)
        assertNull(alarms.peekNextScheduledAlarm())
        rule.onNodeWithText("Satz 1 fertig").assertIsDisplayed()

        // Beim nächsten Mal ist beides noch gewählt.
        rule.runOnUiThread { vm.discardSession() }
        startWithWarmup()
        assertEquals("Rudermaschine", vm.data.settings.warmupKind.label)
        assertEquals(11 * 60 + 47, vm.data.settings.warmupSeconds)
        shot("112-aufwaermen-gemerkt")
    }

    @Test
    fun `Neue Version wird geladen, angeboten und nicht mitten im Training installiert`() {
        wifi()
        fun settle() = rule.waitUntil(10_000) { Updater.state.let { it !is UpdateState.Loading && it !is UpdateState.Checking } }
        // Nichts Neues
        rule.runOnUiThread { vm.open(Screen.Options) }
        rule.onNodeWithText("Jetzt nachsehen").performScrollTo().performClick()
        settle()
        rule.onNodeWithText("Du hast die neueste Version", substring = true).assertExists()

        FakeUpdates.offer(BuildConfig.VERSION_CODE + 1, "9.9.9")
        runBlocking { Updater.check(app, byHand = true).join() }
        rule.waitForIdle()
        val ready = Updater.state as UpdateState.Ready
        assertEquals("9.9.9", ready.release.versionName)
        assertTrue(ready.file.exists())
        shot("121-update-einstellungen")
        rule.runOnUiThread { vm.tab(Screen.Training) }
        rule.onNodeWithText("Version 9.9.9 ist da").assertIsDisplayed()
        shot("122-update-leiste")
        // Ein zweites Nachsehen lädt nicht noch einmal.
        runBlocking { Updater.check(app, byHand = false).join() }
        assertEquals(1, FakeUpdates.loads)

        // Ohne Erlaubnis erklärt die App erst, was zu tun ist.
        tap("Installieren")
        rule.onNodeWithText("Darf Gainsferatu sich aktualisieren?").assertIsDisplayed()
        shot("123-update-erlauben")
        rule.runOnUiThread { vm.sheet = null }

        // Offene App oder laufendes Training: nicht anfassen.
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        assertFalse(runBlocking { Updater.background(app) })
        assertTrue(Updater.state is UpdateState.Ready)
        RestAlarm.appVisible = false
        assertTrue(Updater.quiet(app))
        startFirst()
        vm.flush()
        assertFalse(Updater.quiet(app))
        rule.onNodeWithText("Version 9.9.9 ist da").assertDoesNotExist()
        rule.runOnUiThread { vm.discardSession() }
        vm.flush()

        assertTrue(runBlocking { Updater.background(app) })
        assertTrue(Updater.state is UpdateState.Installing)
        assertEquals(1, app.packageManager.packageInstaller.mySessions.size)
        // Android will doch gefragt werden: Die Datei bleibt für den Knopf liegen.
        Updater.result(app, Intent().putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION))
        rule.waitUntil(10_000) { Updater.state is UpdateState.Ready }
        assertEquals(1, FakeUpdates.loads)
    }

    @Test
    fun `Beschaedigtes Update wird verworfen und ohne Netz bleibt es still`() {
        FakeUpdates.offer(BuildConfig.VERSION_CODE + 1, "9.9.9")
        // Im Mobilfunknetz bleibt es beim Hinweis.
        runBlocking { Updater.check(app, byHand = false).join() }
        assertTrue(Updater.state is UpdateState.Available)
        wifi()
        FakeUpdates.broken = true
        runBlocking { Updater.check(app, byHand = true).join() }
        assertTrue((Updater.state as UpdateState.Failed).text.contains("beschädigt"))
        assertTrue(File(app.filesDir, "update").listFiles()!!.isEmpty())
        FakeUpdates.release = null
        runBlocking { Updater.check(app, byHand = false).join() }
        assertEquals(UpdateState.None(), Updater.state)
    }

    @Suppress("DEPRECATION")
    private fun wifi() = shadowOf(app.getSystemService(android.net.ConnectivityManager::class.java)).setActiveNetworkInfo(
        org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, android.net.ConnectivityManager.TYPE_WIFI, 0, true, android.net.NetworkInfo.State.CONNECTED),
    )

    private fun startWithWarmup() {
        rule.runOnUiThread { vm.start(vm.data.standardPlan!!, vm.data.standardPlan!!.days[0], false, null) }
        rule.waitForIdle()
    }

    private fun drops() = vm.running.session!!.items[vm.running.session!!.current].sets.filter { it.kind == SetKind.DROP }

    @Test
    fun `Zu Dropset wechseln und zuruecknehmen`() {
        load()
        startFirst()
        tap("Satz 1 fertig")
        endRest()
        tapIcon("Mehr zu dieser Übung")
        shot("113-menue-dropset")
        tap("Zu Dropset wechseln")
        rule.waitForIdle()
        shot("114-dropset")
        assertEquals(listOf(65.0, 52.5), drops().map { it.kg })
        assertEquals(4, vm.running.session!!.items[0].sets.size)
        menu("Dropset entfernen")
        assertEquals(4, vm.running.session!!.items[0].workCount)
        assertTrue(vm.running.session!!.items[0].sets.filter { it.state == SetState.OFFEN }.all { it.restSec > 0 })

        menu("Zu Dropset wechseln")
        rule.runOnUiThread { vm.editSet(0, 1) { it.copy(kg = 100.0) } }
        tap("Satz 2 fertig")
        // Ohne Pause weiter, und die Drops richten sich nach dem wirklich bewegten Gewicht.
        assertNull(vm.running.session!!.restEndsAt)
        assertEquals(listOf(80.0, 65.0), drops().map { it.kg })
        shot("115-drop")
        tap("Drop 1 fertig")
        assertNull(vm.running.session!!.restEndsAt)
        tap("Drop 2 fertig")
        assertNotNull(vm.running.session!!.restEndsAt)
        assertEquals(1, vm.running.session!!.current)
        rule.runOnUiThread { vm.finishSession() }
        shot("116-abschluss-dropset")
        // Der Plan soll wegen des Dropsets keine Sätze verlieren.
        assertNull((vm.screen as Screen.Summary).changedDay)
        assertEquals(2, vm.data.sessions.last().exercises[0].workSets.size)
    }

    @Test
    fun `Dropset nach den Saetzen, auch wenn sie schon fertig sind`() {
        load()
        startFirst()
        menu("Dropset nach den Sätzen anfügen")
        val sets = vm.running.session!!.items[0].sets
        assertEquals(6, sets.size)
        assertEquals(listOf(true, true, true, false, false, true), sets.map { it.restSec > 0 })
        menu("Dropset entfernen")
        repeat(4) { rule.runOnUiThread { vm.finishSet(SetState.FERTIG); vm.stopRest() } }
        rule.runOnUiThread { vm.select(0) }
        menu("Dropset nach den Sätzen anfügen")
        rule.onNodeWithText("Drop 1 fertig").assertIsDisplayed()
    }

    @Test
    fun `Dropset im Supersatz bleibt bis zum letzten Drop bei der Uebung`() {
        load()
        startFirst()
        rule.runOnUiThread {
            vm.answer(false)
            val plan = vm.data.standardPlan!!
            vm.discardSession()
            vm.updatePlan(plan.id) { p -> p.copy(days = p.days.mapIndexed { i, d -> if (i == 0) d.copy(items = d.items.mapIndexed { j, it -> if (j == 0) it.copy(superset = true) else it }) else d }) }
        }
        startFirst()
        rule.runOnUiThread { vm.switchToDropset() }
        rule.runOnUiThread { vm.finishSet(SetState.FERTIG) }
        assertEquals(0, vm.running.session!!.current)
        repeat(2) { rule.runOnUiThread { vm.finishSet(SetState.FERTIG) } }
        assertEquals(1, vm.running.session!!.current)
        assertNull(vm.running.session!!.restEndsAt)
    }

    @Test
    fun `Fragen nach dem Training werden Tipps fuers naechste Mal`() {
        load()
        startFirst()
        tap("Satz 1 fertig")
        rule.runOnUiThread { vm.finishSession() }
        rule.onNodeWithText("Zu schwer").performScrollTo().performClick()
        rule.onNodeWithText("Müde").performScrollTo().performClick()
        rule.onNodeWithText("Ja").performScrollTo().performClick()
        rule.onNodeWithText("Bei welcher Übung?").performScrollTo()
        rule.onAllNodesWithText("Bankdrücken").onFirst().performScrollTo().performClick()
        shot("117-fragen")
        val feedback = vm.data.sessions.last().feedback!!
        assertEquals(listOf("bankdruecken"), feedback.pain)
        rule.onNodeWithText("Das sage ich dir beim nächsten Mal:").performScrollTo()
        shot("118-fragen-tipps")
        // Noch nicht mit Fertig geschlossen: Nach einem Neustart steht der Abschluss wieder da.
        vm.flush()
        assertTrue(AppViewModel(app).screen is Screen.Summary)
        rule.runOnUiThread { vm.closeSummary() }
        assertNull(vm.data.openSummary)

        openDay()
        shot("119-tipps-vorher")
        rule.onNodeWithText("Letztes Mal war es zu schwer.", substring = true).assertExists()
        startFirst()
        shot("120-schmerz")
        rule.onNodeWithText("Letztes Mal hat es hier wehgetan.").assertIsDisplayed()

        rule.runOnUiThread { vm.settings { it.copy(askAfter = false) }; vm.finishSet(SetState.FERTIG); vm.finishSession() }
        rule.waitForIdle()
        rule.onNodeWithText("Kurz gefragt").assertDoesNotExist()
        assertNull(vm.data.openSummary)
    }

    @Test
    fun `Jeder Ton kommt vor und keiner zweimal hintereinander`() {
        Sound.entries.forEach { sound ->
            val played = List(300) { sound.pick() }
            assertEquals(if (sound == Sound.PAUSE_ENDE) 4 else 5, played.toSet().size)
            assertTrue(played.zipWithNext().all { (a, b) -> a != b })
        }
    }

    // ---- Alle Trainingsarten ----

    @Test
    fun `Training gedrueckt halten waehlt die Art, die Startseite bleibt darauf`() {
        rule.onAllNodesWithText("Training").onLast().performTouchInput { longClick() }
        rule.onNodeWithText("Zuletzt").assertIsDisplayed()
        shot("60-auswahl")
        rule.onNodeWithContentDescription("Trainingsart suchen").performTextInput("wand")
        rule.onNodeWithText("Wandern").performScrollTo().performClick()
        assertEquals("wandern", vm.data.settings.activity)
        rule.onNodeWithText("Wandern starten").assertIsDisplayed()
        shot("61-wandern")
        for (id in listOf("hiit", "yoga", "bouldern", "klettern", "schwimmen", "boxen", "kajak")) {
            rule.runOnUiThread { vm.showActivity(id) }
            shot("62-start-$id")
        }
        rule.runOnUiThread { vm.chooseActivity() }
        rule.onNodeWithText("Eigene Art").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Name").performTextInput("Holz hacken")
        tap("Hart")
        shot("63-eigene-art")
        tap("Anlegen")
        assertEquals("Holz hacken", vm.data.activity(vm.data.settings.activity).name)
        rule.onNodeWithText("Holz hacken starten").assertIsDisplayed()
    }

    @Test
    fun `Nachtragen braucht nur Art und Dauer`() {
        rule.runOnUiThread { vm.saveMeasurement(Measurement(at = 1, kg = 80.0)); vm.showActivity("yoga") }
        tapIcon("Yoga nachtragen")
        tapIcon("Dauer verringern")
        shot("64-nachtragen")
        tap("Speichern")
        val yoga = vm.data.sessions.last()
        assertEquals(listOf("yoga", "Yoga", 3300L, true, 198), listOf(yoga.activity, yoga.title, yoga.durationSec, yoga.byHand, yoga.kcal))
        // Alles Weitere geht auch, und die Kalorien lassen sich überschreiben.
        rule.runOnUiThread { vm.open(Screen.Entry("wandern")) }
        rule.onNodeWithText("Wann").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Datum").performTextReplacement("1.2.2026")
        rule.onNodeWithContentDescription("Uhrzeit").performTextReplacement("9:30")
        shot("65-wann")
        tap("Übernehmen")
        rule.onNodeWithText("berechnet, antippen zum Ändern").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Kalorien").performTextReplacement("900")
        rule.onNodeWithText("Übernehmen", substring = true).performClick()
        tap("Speichern")
        val tour = vm.data.sessions.last()
        assertEquals(900, tour.kcal)
        assertEquals(LocalDate.of(2026, 2, 1), Rules.date(tour.startedAt))
        rule.runOnUiThread { vm.setIntensity(tour.id, Intensity.HART) }
        assertEquals(900, vm.data.sessions.first { it.id == tour.id }.kcal)
    }

    @Test
    fun `Wandern zeichnet Weg und Hoehe auf`() {
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.POST_NOTIFICATIONS)
        rule.runOnUiThread { vm.saveMeasurement(Measurement(at = 1, kg = 80.0)); vm.showActivity("wandern") }
        tap("Wandern starten")
        assertEquals(Screen.Live, vm.screen)
        assertEquals(TrackService::class.java.name, shadowOf(app).nextStartedService.component!!.className)
        val start = vm.running.live!!.startedAt
        rule.runOnUiThread {
            repeat(200) { i ->
                Tracker.add(Fix(start + i * 10_000L, 47.5 + i * 0.0001, 11.0 + kotlin.math.sin(i / 20.0) * 0.004, 900.0, i * 1.0))
            }
        }
        shot("66-wandern-laeuft")
        rule.onNodeWithText("Höhe").assertExists()
        // Verkleinern, die Leiste führt zurück, eine andere Art geht solange nicht.
        tapIcon("Verkleinern")
        rule.onNodeWithText("Wandern läuft").assertIsDisplayed()
        rule.runOnUiThread { vm.chooseActivity() }
        assertNull(vm.picker)
        shot("67-leiste")
        tap("Wandern läuft")
        tap("Beenden")
        tap("Speichern und beenden")
        val s = vm.data.sessions.last()
        assertEquals("wandern", s.activity)
        assertTrue("${s.distanceKm}", s.distanceKm!! in 2.2..5.0)
        assertTrue("${s.ascentM}", s.ascentM!! in 190..200)
        assertTrue(TrackCode.decode(s.track!!).size > 50)
        assertNull(vm.running.live)
        shot("68-wandern-fertig")
        tap("Fertig")
        assertEquals(Screen.Training, vm.screen)
    }

    @Test
    fun `Klettern, Schwimmen und Yoga laufen und speichern`() {
        rule.runOnUiThread { vm.saveMeasurement(Measurement(at = 1, kg = 80.0)); vm.showActivity("bouldern") }
        tap("Bouldern starten")
        tapIcon("Grad erhöhen")
        tapIcon("Versuche erhöhen")
        rule.onAllNodesWithText("Geschafft").onLast().performScrollTo().performClick()
        rule.onNodeWithText("Nicht geschafft").performScrollTo().performClick()
        shot("69-bouldern")
        rule.runOnUiThread { vm.finishLive(true) }
        assertEquals(listOf(2 to true, 1 to false), vm.data.sessions.last().climbs.map { it.tries to it.done })
        shot("70-bouldern-fertig")
        rule.runOnUiThread { vm.closeSummary(); vm.showActivity("schwimmen") }
        tap("Schwimmen starten")
        tap("+4")
        tap("+1")
        shot("71-schwimmen")
        rule.runOnUiThread { vm.finishLive(true) }
        assertEquals(0.125, vm.data.sessions.last().distanceKm!!, 1e-9)
        rule.runOnUiThread { vm.closeSummary(); vm.showActivity("yoga") }
        tap("Yoga starten")
        shot("72-yoga")
        rule.runOnUiThread { vm.toggleLive() }
        rule.onNodeWithText("Angehalten").assertIsDisplayed()
        val count = vm.data.sessions.size
        rule.runOnUiThread { vm.finishLive(false) }
        assertEquals(count, vm.data.sessions.size)
    }

    @Test
    fun `Statistik Aktivitaet zaehlt alles zusammen und jede Art fuer sich`() {
        val now = System.currentTimeMillis()
        fun s(id: String, back: Int, min: Int, kcal: Int, km: Double? = null, up: Int? = null) =
            Session(kind = SessionKind.SPORT, title = Activities.byId.getValue(id).name, startedAt = now - back * Rules.DAY_MS - 3600_000, durationSec = min * 60L, kcal = kcal, activity = id, distanceKm = km, ascentM = up)
        rule.runOnUiThread {
            vm.import(Backup(exportedAt = now, data = history().let { d -> d.copy(sessions = d.sessions + listOf(
                s("wandern", 1, 222, 1247, 12.4, 640), s("wandern", 9, 198, 819, 10.8, 170), s("wandern", 11, 150, 1094).copy(byHand = true),
                s("bouldern", 3, 90, 700).copy(climbs = listOf(Climb("6B", 2), Climb("6A", 1), Climb("7A", 4, false))), s("yoga", 5, 40, 127),
            )) }))
            vm.tab(Screen.Statistics)
        }
        tap("Aktivität")
        rule.onNodeWithText("Alle Trainings").assertIsDisplayed()
        shot("73-statistik-aktivitaet")
        rule.onNodeWithText("Bouldern 1×").performScrollTo()
        shot("74-statistik-arten")
        rule.onNodeWithText("Wandern 3×").performScrollTo().performClick()
        assertEquals(Screen.StatActivity("wandern"), vm.screen)
        shot("75-art")
        rule.onNodeWithText("Größter Anstieg").performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("nachgetragen", substring = true).onFirst().performScrollTo()
        shot("76-art-unten")
        rule.runOnUiThread { vm.back(); vm.open(Screen.StatActivity("bouldern")) }
        rule.onNodeWithText("Schwerster Grad").performScrollTo().assertIsDisplayed()
        shot("77-art-bouldern")
    }
}

/** Waage, die sofort antwortet. */
internal object FakeScale : ScaleGateway {
    override var paired = false
    override var user: ScaleUser? = null
    var guests = emptyList<ScaleGuest>()
    var asked = 0
    lateinit var events: ScaleEvents

    fun reset() {
        paired = false
        user = null
        guests = emptyList()
        asked = 0
    }

    override fun allowed() = true
    override fun bluetoothOn() = true
    override fun connect(profile: ScaleProfile, events: ScaleEvents) {
        this.events = events
        events.state(ScaleState.SUCHT)
    }

    fun found() = if (guests.isEmpty()) register() else {
        events.state(ScaleState.AUSWAHL)
        events.choose(guests)
    }

    override fun register() = login(ScaleUser(1, 4711))
    override fun login(user: ScaleUser) {
        this.user = user
        paired = true
        events.state(ScaleState.BEREIT)
    }

    override fun measure() {
        asked++
    }

    override fun close() = Unit
    override fun forget() {
        paired = false
    }
}

internal object FakeHealth : HealthGateway {
    var state = HealthState.KEIN_ZUGRIFF
    var mayReadBody = true
    var feed = HealthFeed()

    override suspend fun state() = state

    override suspend fun read(days: Long): HealthSnapshot {
        val now = System.currentTimeMillis()
        val today = LocalDate.now().toEpochDay()
        val hour = 3_600_000L
        return HealthSnapshot(
            from = now - days * 24 * hour,
            to = now,
            days = (0 until days).map { DayStat(today - it, (6000 + it * 397 % 7000).toInt(), (if (it == 0L) 2150 else 2500 + it * 173 % 700).toInt(), 1830, (432 - it * 37 % 90).toInt(), (54 + it % 5).toInt(), 44.0 - it / 10) },
            weights = listOf(BodyValue("gewicht", now - hour, 82.4, Source.WAAGE)),
            fats = listOf(BodyValue("fett", now - hour, 17.8, Source.WAAGE)),
            workouts = listOf(WatchWorkout("lauf", now - 5 * hour, now - 5 * hour + 1_980_000, true, Source.UHR, 6.0, 512, 148, 171), WatchWorkout("kraft", now - 26 * hour, now - 25 * hour, false, Source.UHR, null, 402, 122, 164, "Krafttraining")),
            mayReadBody = mayReadBody,
            feed = feed,
        )
    }
}

/** Öffentliches Repo ohne Netz. */
private object FakeUpdates : UpdateSource {
    var release: String? = null
    var broken = false
    var loads = 0
    private val apk = ByteArray(200_000) { it.toByte() }

    fun reset() {
        release = null
        broken = false
        loads = 0
        offer(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)
        Updater.state = UpdateState.None()
    }

    fun offer(code: Int, name: String) {
        val file = File.createTempFile("apk", null).apply { writeBytes(apk) }
        release = """{"versionCode":$code,"versionName":"$name","apk":"apk/neu.apk","size":${apk.size},"sha256":"${Release.hash(file)}","notes":["Erste Neuerung","Zweite Neuerung"],"spaeter":1}"""
        file.delete()
    }

    override fun text(url: String) = release ?: throw java.io.IOException("kein Netz")

    override fun file(url: String, file: File, progress: (Long) -> Unit) {
        assertEquals("https://raw.githubusercontent.com/janbvb-byte/Gainsferatur-App/main/apk/neu.apk", url)
        loads++
        file.writeBytes(if (broken) apk.copyOf(100) else apk)
        progress(file.length())
    }
}
