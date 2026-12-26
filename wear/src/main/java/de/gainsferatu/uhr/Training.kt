package de.gainsferatu.uhr

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.core.net.toUri
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import de.gainsferatu.link.WatchAction
import de.gainsferatu.link.WatchCommand
import de.gainsferatu.link.WatchMessage
import de.gainsferatu.link.WatchProtocol
import de.gainsferatu.link.WatchSet
import de.gainsferatu.link.WatchTraining

class UhrApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Meldungen.createChannels(this)
        Training.link = WearLink(this)
    }
}

/** Weg zum Handy. Tests setzen einen eigenen ein. */
interface PhoneLink {
    /** [failed] kommt, wenn das Handy nicht erreichbar ist. */
    fun send(command: WatchCommand, failed: () -> Unit)

    /** Holt den letzten Stand, der auf der Uhr liegt. */
    fun load(result: (WatchMessage) -> Unit)
}

class WearLink(private val context: Context) : PhoneLink {
    override fun send(command: WatchCommand, failed: () -> Unit) {
        val bytes = WatchProtocol.encode(command)
        Wearable.getNodeClient(context).connectedNodes
            .addOnFailureListener { failed() }
            .addOnSuccessListener { nodes ->
                if (nodes.isEmpty()) failed()
                nodes.forEach { node ->
                    Wearable.getMessageClient(context).sendMessage(node.id, WatchProtocol.COMMAND_PATH, bytes)
                        .addOnFailureListener { failed() }
                }
            }
    }

    override fun load(result: (WatchMessage) -> Unit) {
        Wearable.getDataClient(context).getDataItems("wear://*${WatchProtocol.STATE_PATH}".toUri()).addOnSuccessListener { items ->
            val newest = items.mapNotNull { it.data?.let(WatchProtocol::message) }.maxByOrNull { it.sentAt }
            items.release()
            newest?.let(result)
        }
    }
}

/** Auf der Uhr geänderte Werte, bis das Handy sie bestätigt. */
data class Draft(val item: String, val index: Int, val kg: Double, val reps: Int)

/** Das laufende Training auf der Uhr. Es kommt immer vom Handy, hier liegt nur, was gerade eingegeben wird. Nur im Hauptfaden benutzen. */
@SuppressLint("StaticFieldLeak") // Hält nur die Application.
object Training {
    lateinit var link: PhoneLink

    /** Falsch, solange noch gar kein Stand gelesen wurde. */
    var known by mutableStateOf(false)
        private set
    var now by mutableStateOf<WatchTraining?>(null)
        private set
    var draft by mutableStateOf<Draft?>(null)
        private set

    /** Ein Befehl ist unterwegs, dessen Antwort noch fehlt. */
    var waiting by mutableStateOf(false)
        private set
    var unreachable by mutableStateOf(false)
        private set

    var visible = false

    private const val PREFS = "uhr"
    private const val LAST = "training"
    private const val ANSWER_MS = 8_000L
    private const val FIRST_MS = 3_000L
    private val handler = Handler(Looper.getMainLooper())
    private val noAnswer = Runnable { fail() }

    fun receive(context: Context, message: WatchMessage) {
        val training = message.training
        handler.removeCallbacks(noAnswer)
        known = true
        waiting = false
        unreachable = false
        now = training
        // Der Entwurf gilt, bis das Handy dieselben Werte hat oder ein anderer Satz dran ist.
        val set = training?.set
        draft = draft?.takeIf { set != null && it.item == set.item && it.index == set.index && (it.kg != set.kg || it.reps != set.reps) }

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val started = training != null && training.session != prefs.getString(LAST, null)
        if (training?.session != prefs.getString(LAST, null)) prefs.edit { putString(LAST, training?.session) }
        Wecker.plan(context, training?.restEndsAt)
        if (training == null) Meldungen.clear(context) else Meldungen.running(context, training)
        if (started && !visible) Wecker.planCheck(context)
    }

    fun shown(set: WatchSet): Draft =
        draft?.takeIf { it.item == set.item && it.index == set.index } ?: Draft(set.item, set.index, set.kg, set.reps)

    fun turn(kg: Int = 0, reps: Int = 0) {
        val set = now?.set ?: return
        val old = shown(set)
        draft = old.copy(
            kg = (old.kg + kg * set.kgStep).coerceIn(0.0, 999.0),
            reps = (old.reps + reps * set.repStep).coerceIn(1, 999),
        )
    }

    /** Schickt geänderte Werte schon vor "Fertig", damit Handy und Pause sie auch zeigen. */
    fun sendDraft() {
        val d = draft ?: return
        send(WatchCommand(WatchAction.AENDERN, item = d.item, set = d.index, kg = d.kg, reps = d.reps), wait = false, quiet = true)
    }

    fun finishSet() {
        val d = shown(now?.set ?: return)
        send(WatchCommand(WatchAction.FERTIG, item = d.item, set = d.index, kg = d.kg, reps = d.reps))
    }

    fun select(item: String) = send(WatchCommand(WatchAction.UEBUNG, item = item))

    fun changeRest(seconds: Int) = send(WatchCommand(WatchAction.PAUSE_AENDERN, seconds = seconds), wait = false)

    fun endRest() = send(WatchCommand(WatchAction.PAUSE_BEENDEN), wait = false)

    /** Ja mit der Dauer, nein mit 0. */
    fun warmup(seconds: Int) = send(WatchCommand(WatchAction.AUFWAERMEN, seconds = seconds))

    fun finish() = send(WatchCommand(WatchAction.ABSCHLIESSEN))

    /** Beim Öffnen: erst der Stand auf der Uhr, dann fragt sie beim Handy nach. */
    fun refresh(context: Context) {
        if (!known) link.load { if (!known) receive(context, it) }
        link.send(WatchCommand(WatchAction.STAND)) { known = true }
        // Antwortet niemand, soll der Bildschirm nicht schwarz bleiben.
        handler.postDelayed({ known = true }, FIRST_MS)
    }

    /** [wait] sperrt weitere Eingaben, bis das Handy geantwortet hat. [quiet] meldet nicht, wenn es fehlt, dann folgt noch ein "Fertig". */
    private fun send(command: WatchCommand, wait: Boolean = true, quiet: Boolean = false) {
        if (wait) {
            if (waiting) return
            waiting = true
            unreachable = false
            handler.removeCallbacks(noAnswer)
            handler.postDelayed(noAnswer, ANSWER_MS)
        }
        link.send(command.copy(session = now?.session ?: return)) { if (!quiet) handler.post { fail() } }
    }

    /** Der Hinweis ist gelesen. */
    fun dismiss() {
        unreachable = false
    }

    private fun fail() {
        handler.removeCallbacks(noAnswer)
        waiting = false
        unreachable = true
    }
}

/** Bekommt jeden neuen Stand vom Handy, auch wenn die Uhr-App zu ist. */
class StandService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        val message = events.filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path == WatchProtocol.STATE_PATH }
            .mapNotNull { it.dataItem.data?.let(WatchProtocol::message) }
            .maxByOrNull { it.sentAt } ?: return
        val app = applicationContext
        Handler(Looper.getMainLooper()).post { Training.receive(app, message) }
        // Der Dienst bleibt, bis der Wecker gestellt ist, sonst könnte Android die App vorher anhalten.
        SystemClock.sleep(100)
    }
}
