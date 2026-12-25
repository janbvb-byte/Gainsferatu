package de.gainsferatu.app

import android.app.Application
import android.os.Looper
import de.gainsferatu.app.data.SetState
import de.gainsferatu.app.data.Store
import de.gainsferatu.link.WatchAction
import de.gainsferatu.link.WatchCommand
import de.gainsferatu.link.WatchMessage
import de.gainsferatu.link.WatchProtocol
import de.gainsferatu.link.WatchSet
import de.gainsferatu.link.WatchTraining
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class FakeWatch : WatchGateway {
    val sent = mutableListOf<WatchMessage>()
    var opened = 0

    override fun send(message: WatchMessage) {
        // Durch das echte Format hindurch, so wie es bei der Uhr ankommt.
        sent += WatchProtocol.message(WatchProtocol.encode(message))!!
    }

    override fun open() {
        opened++
    }
}

/** Das Handy im Gespräch mit einer nachgestellten Uhr. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de")
class WatchLinkTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val watch = FakeWatch()
    private lateinit var vm: AppViewModel

    private val training: WatchTraining get() {
        shadowOf(Looper.getMainLooper()).idle()
        return watch.sent.last().training!!
    }
    private val set: WatchSet get() = training.set!!

    @Before
    fun start() {
        AppViewModel.healthGateway = { FakeHealth }
        AppViewModel.watchGateway = { watch }
        vm = AppViewModel(app)
        val plan = vm.data.standardPlan!!
        vm.start(plan, plan.days.first(), deload = false, recovery = null)
    }

    private fun send(action: WatchAction, item: String = "", index: Int = -1, kg: Double = 0.0, reps: Int = 0, seconds: Int = 0) =
        vm.fromWatch(WatchCommand(action, vm.running.session?.id.orEmpty(), item, index, kg, reps, seconds))

    private fun done(s: WatchSet, kg: Double = s.kg, reps: Int = s.reps) = send(WatchAction.FERTIG, s.item, s.index, kg, reps)

    @Test
    fun `Start oeffnet die Uhr und schickt den ersten Satz`() {
        assertEquals(1, watch.opened)
        val item = vm.running.session!!.items.first()
        assertEquals(item.id, set.item)
        assertEquals(0, set.index)
        assertEquals(vm.running.session!!.items.size, training.exercises.size)
        assertEquals(1, watch.sent.count { it.training != null })
    }

    @Test
    fun `Fertig auf der Uhr speichert Werte und startet die Pause`() {
        val first = set
        done(first, kg = 42.5, reps = 7)
        val saved = vm.running.session!!.items.first().sets.first()
        assertEquals(SetState.FERTIG, saved.state)
        assertEquals(42.5, saved.kg, 0.0)
        assertEquals(7, saved.reps)
        assertNotNull(training.restEndsAt)
        assertEquals(1, set.index)
        // Doppelt angekommen zählt derselbe Satz nur einmal.
        done(first, kg = 50.0, reps = 3)
        assertEquals(1, vm.running.session!!.items.first().sets.count { it.state == SetState.FERTIG })
    }

    @Test
    fun `Pause laesst sich von der Uhr verlaengern und beenden`() {
        done(set)
        val ends = training.restEndsAt!!
        send(WatchAction.PAUSE_AENDERN, seconds = 15)
        assertEquals(ends + 15_000, training.restEndsAt)
        send(WatchAction.PAUSE_BEENDEN)
        assertNull(training.restEndsAt)
    }

    @Test
    fun `Werte aendern und Uebung wechseln`() {
        val s = set
        send(WatchAction.AENDERN, s.item, s.index, 33.0, 12)
        assertEquals(33.0, set.kg, 0.0)
        assertEquals(12, set.reps)
        val third = training.exercises[2]
        send(WatchAction.UEBUNG, third.item)
        assertEquals(third.item, set.item)
        // Ein Satz einer anderen Übung wechselt dorthin zurück.
        done(s)
        assertEquals(1, vm.running.session!!.items.first().sets.count { it.state == SetState.FERTIG })
    }

    @Test
    fun `Befehle eines alten Trainings gelten nicht, die Uhr bekommt trotzdem den Stand`() {
        val s = set
        val before = watch.sent.size
        vm.fromWatch(WatchCommand(WatchAction.FERTIG, "alt", s.item, s.index, 1.0, 1))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(before + 1, watch.sent.size)
        assertEquals(SetState.OFFEN, vm.running.session!!.items.first().sets.first().state)
    }

    @Test
    fun `Ein ganzes Training von der Uhr aus landet im Verlauf`() {
        var n = 0
        while (training.set != null) {
            done(set)
            check(++n < 200)
        }
        assertTrue(training.exercises.all { it.finished })
        send(WatchAction.ABSCHLIESSEN)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(watch.sent.last().training)
        assertEquals(n, vm.data.sessions.single().exercises.sumOf { it.sets.size })
    }

    @Test
    fun `Abschliessen geht erst, wenn alles fertig ist`() {
        send(WatchAction.ABSCHLIESSEN)
        assertNotNull(vm.running.session)
    }

    @Test
    fun `Bei geschlossener App uebernimmt der Dienst und die Oberflaeche liest danach dasselbe`() {
        assertSame(vm, Owner.get(app))
        done(set, kg = 77.0)
        Owner.release(vm)
        vm.flush()
        val service = Owner.get(app)
        assertEquals(77.0, service.running.session!!.items.first().sets.first().kg, 0.0)
        vm = service
        done(set, kg = 78.0)
        val ui = AppViewModel(app)
        assertSame(ui, Owner.get(app))
        assertEquals(78.0, ui.running.session!!.items.first().sets[1].kg, 0.0)
        assertEquals(ui.running, Store(app.filesDir).loadRunning())
    }
}
