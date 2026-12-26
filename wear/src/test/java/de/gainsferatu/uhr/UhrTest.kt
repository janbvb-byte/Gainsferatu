package de.gainsferatu.uhr

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import de.gainsferatu.link.WatchAction
import de.gainsferatu.link.WatchCommand
import de.gainsferatu.link.WatchExercise
import de.gainsferatu.link.WatchMessage
import de.gainsferatu.link.WatchSet
import de.gainsferatu.link.WatchTraining
import de.gainsferatu.link.WatchWarmup
import org.junit.Assert.assertEquals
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
import org.robolectric.Robolectric
import java.io.File

/** Bedient die Uhr-App in der Größe der Galaxy Watch 6 mit 44 mm. Bilder liegen danach unter build/screenshots. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de-w240dp-h240dp-round-watch-xhdpi")
class UhrTest {
    private val sent = mutableListOf<WatchCommand>()
    private var reachable = true

    @get:Rule(order = 0)
    val fresh = object : ExternalResource() {
        override fun before() {
            val app: Application = RuntimeEnvironment.getApplication()
            shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WATCH, true)
            shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
            Training.link = object : PhoneLink {
                override fun send(command: WatchCommand, failed: () -> Unit) {
                    if (reachable) sent += command else failed()
                }

                override fun load(result: (WatchMessage) -> Unit) = Unit
            }
            Training.receive(app, WatchMessage(null, 0))
        }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<UhrActivity>()

    private val app: Application get() = RuntimeEnvironment.getApplication()

    private fun training(done: Int = 2, kg: Double = 50.0, reps: Int = 10, rest: Int? = null, name: String = "Rudern im Untergriff", now: Long = System.currentTimeMillis()) =
        WatchTraining(
            "s1", "Rücken/Bauch", now - 39 * 60_000,
            exercises = listOf(
                WatchExercise("a", "rudern_untergriff", name, done, 3, done == 3),
                WatchExercise("b", "rudern_kh", "Rudern einarmig", 0, 3, false),
                WatchExercise("c", "face_pull", "Face Pull", 0, 3, false),
            ),
            set = if (done < 3) {
                WatchSet("a", done, "Satz ${done + 1} von 3", kg, reps, 2.5, text = "${kgText(kg)} kg × $reps")
            } else {
                WatchSet("b", 0, "Satz 1 von 3", 30.0, 10, 2.5, text = "30 kg × 10")
            },
            restStartedAt = rest?.let { now - (90 - it) * 1000L },
            restEndsAt = rest?.let { now + it * 1000L },
        )

    private fun show(training: WatchTraining?) {
        rule.runOnUiThread { Training.receive(app, WatchMessage(training, 1)) }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `Satz drehen und fertig melden`() {
        show(training())
        shot("1-satz")
        rule.onRoot().performRotaryScrollInput { rotateToScrollVertically(70f) }
        rule.waitForIdle()
        assertEquals(52.5, Training.draft!!.kg, 0.0)
        rule.onNodeWithContentDescription("Wdh.").performClick()
        rule.onRoot().performRotaryScrollInput { rotateToScrollVertically(-70f) }
        shot("2-wiederholungen")
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(WatchCommand(WatchAction.AENDERN, "s1", "a", 2, 52.5, 9), sent.last())
        rule.onNodeWithText("Fertig").performClick()
        assertEquals(WatchCommand(WatchAction.FERTIG, "s1", "a", 2, 52.5, 9), sent.last())
        assertTrue(Training.waiting)
        // Doppelt tippen schickt nichts Zweites.
        val count = sent.size
        rule.onNodeWithText("…").performClick()
        assertEquals(count, sent.size)
        show(training(done = 3))
        assertNull(Training.draft)
        rule.onNodeWithText("Rudern einarmig").assertExists()
    }

    @Test
    fun `Wischen aendert den Wert`() {
        show(training())
        rule.onNodeWithContentDescription("kg").performTouchInput { swipeUp(durationMillis = 400) }
        rule.waitForIdle()
        assertTrue("${Training.draft}", Training.draft!!.kg > 50)
    }

    @Test
    fun `Ein aelterer Stand vom Handy ueberschreibt die Eingabe nicht`() {
        show(training())
        rule.runOnUiThread { Training.turn(kg = 2) }
        show(training(kg = 52.5))
        assertEquals(55.0, Training.draft!!.kg, 0.0)
        show(training(kg = 55.0))
        assertNull(Training.draft)
    }

    @Test
    fun `Pause mit Knoepfen und Wecker`() {
        rule.mainClock.autoAdvance = false
        val now = System.currentTimeMillis()
        show(training(rest = 67, now = now))
        rule.mainClock.advanceTimeBy(100)
        shot("3-pause")
        assertNotNull(shadowOf(app.getSystemService(AlarmManager::class.java)).nextScheduledAlarm)
        rule.onNodeWithContentDescription("15 Sekunden länger").performClick()
        assertEquals(15, sent.last().seconds)
        rule.onNodeWithText("50 kg × 10").performClick()
        rule.mainClock.advanceTimeBy(100)
        shot("4-pause-aendern")
        rule.onNodeWithText("Fertig").assertExists()
        show(training(done = 3, rest = 84, now = System.currentTimeMillis() + 5))
        rule.mainClock.advanceTimeBy(100)
        shot("5-naechste-uebung")
        rule.onNodeWithContentDescription("Pause beenden").performClick()
        assertEquals(WatchAction.PAUSE_BEENDEN, sent.last().action)
    }

    @Test
    fun `Uebung wechseln`() {
        show(training(done = 0))
        rule.onNodeWithText("Rudern im Untergriff").performClick()
        shot("6-uebungen")
        rule.onNodeWithText("Face Pull").performScrollTo().performClick()
        assertEquals(WatchCommand(WatchAction.UEBUNG, "s1", "c"), sent.last())
        // Bis das Handy antwortet, lässt sich für die alte Übung nichts mehr abschließen.
        rule.onNodeWithText("…").assertExists()
    }

    @Test
    fun `Abschluss schliesst die Uhr-App`() {
        val all = training()
        show(all.copy(exercises = all.exercises.map { it.copy(done = 3, finished = true) }, set = null))
        shot("7-fertig")
        rule.onNodeWithText("Abschließen").performClick()
        assertEquals(WatchAction.ABSCHLIESSEN, sent.last().action)
        rule.runOnUiThread { Training.receive(app, WatchMessage(null, 2)) }
        rule.waitForIdle()
        assertTrue(rule.activity.isFinishing)
        assertEquals(0, shadowOf(app.getSystemService(NotificationManager::class.java)).size())
    }

    @Test
    fun `Ohne Handy bleibt die Eingabe stehen`() {
        show(training())
        rule.runOnUiThread { Training.turn(reps = 1) }
        reachable = false
        rule.onNodeWithText("Fertig").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        shot("8-kein-handy")
        rule.onNodeWithText("Handy nicht erreichbar").performClick()
        assertEquals(11, Training.draft!!.reps)
        rule.onNodeWithText("Fertig").assertExists()
    }

    @Test
    fun `Geht die App nicht von selbst auf, meldet sich die Uhr`() {
        rule.runOnUiThread {
            Training.visible = false
            Training.receive(app, WatchMessage(training().copy(session = "neu"), 3))
        }
        val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
        assertEquals(1, notifications.size())
        Wecker.ring(app, 2)
        assertEquals(2, notifications.size())
    }

    @Test
    fun `Aufwaermen auf der Uhr`() {
        rule.mainClock.autoAdvance = false
        show(training(done = 0).copy(warmup = WatchWarmup(false, 10, "Rudermaschine")))
        rule.mainClock.advanceTimeBy(100)
        shot("13-aufwaermen-frage")
        rule.onNodeWithContentDescription("Aufwärmen starten").performClick()
        assertEquals(WatchCommand(WatchAction.AUFWAERMEN, "s1", seconds = 600), sent.last())
        show(training(done = 0, rest = 80).copy(warmup = WatchWarmup(true, 10, "Rudermaschine")))
        rule.mainClock.advanceTimeBy(100)
        shot("14-aufwaermen")
        rule.onNodeWithContentDescription("Aufwärmen beenden").performClick()
        assertEquals(WatchAction.PAUSE_BEENDEN, sent.last().action)
    }

    @Test
    fun `Einheiten je Hantel und Seite passen`() {
        show(training(name = "Bulgarische Kniebeuge").let { t -> t.copy(set = t.set!!.copy(kgUnit = "kg je Hantel", repUnit = "Wdh. je Seite", label = "Drop 1")) })
        shot("15-einheiten")
    }

    @Test
    fun `Kein Training und lange Namen`() {
        shot("9-kein-training")
        show(training(kg = 102.5, name = "Schrägbankdrücken mit Kurzhanteln"))
        shot("10-lang")
        show(training().let { t -> t.copy(set = t.set!!.copy(kg = 0.0, kgUnit = "kg extra", band = "mittel", text = "Band mittel × 10")) })
        shot("11-band")
    }

    @Test
    fun `Am Handy installiert erklaert sie sich`() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WATCH, false)
        Robolectric.buildActivity(UhrActivity::class.java).setup()
        rule.onNodeWithText("Das ist die Uhr-App.", substring = true).assertExists()
    }

    @Test
    fun `Abgedunkelt`() {
        rule.runOnUiThread { rule.activity.setContentForTest() }
        show(training())
        shot("12-dunkel")
    }

    private fun UhrActivity.setContentForTest() = setContent { Uhr(dark = true, minute = System.currentTimeMillis()) }
}
