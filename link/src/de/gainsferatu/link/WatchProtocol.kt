package de.gainsferatu.link

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Was Handy und Uhr miteinander austauschen. Die Quelle ist in beiden Apps eingebunden.
 * Nur ergänzen, nichts umbenennen oder entfernen, neue Felder immer mit Standardwert: Eine ältere Uhr-App muss weiterlaufen.
 * Das Handy führt das Training und schickt nach jeder Änderung den ganzen Stand, die Uhr schickt nur Befehle.
 */
object WatchProtocol {
    /** Der Stand liegt als ein Datensatz im Wearable Data Layer und kommt auch nach einer Funklücke noch an. */
    const val STATE_PATH = "/gainsferatu/stand"
    const val COMMAND_PATH = "/gainsferatu/befehl"

    /** Steht in der Uhr-App in res/values/wear.xml. Daran erkennt das Handy, auf welcher Uhr sie installiert ist. */
    const val CAPABILITY = "gainsferatu_uhr"
    const val START_URI = "gainsferatu://training"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(message: WatchMessage): ByteArray = json.encodeToString(WatchMessage.serializer(), message).encodeToByteArray()

    fun encode(command: WatchCommand): ByteArray = json.encodeToString(WatchCommand.serializer(), command).encodeToByteArray()

    /** Null, wenn die andere Seite etwas schickt, das diese Version nicht versteht. */
    fun message(bytes: ByteArray): WatchMessage? = decode { json.decodeFromString(WatchMessage.serializer(), bytes.decodeToString()) }

    fun command(bytes: ByteArray): WatchCommand? = decode { json.decodeFromString(WatchCommand.serializer(), bytes.decodeToString()) }

    private fun <T> decode(read: () -> T): T? = try {
        read()
    } catch (_: IllegalArgumentException) {
        null
    }
}

/** [training] ist leer, wenn keins läuft. [sentAt] sorgt dafür, dass auch ein gleicher Stand noch einmal zugestellt wird. */
@Serializable
data class WatchMessage(val training: WatchTraining?, val sentAt: Long)

@Serializable
data class WatchTraining(
    val session: String,
    val title: String,
    /** Startzeit, um angehaltene Zeit nach hinten verschoben. */
    val startedAt: Long,
    val pausedAt: Long? = null,
    val exercises: List<WatchExercise>,
    /** Der nächste offene Satz. Leer, wenn alles geschafft ist. */
    val set: WatchSet? = null,
    val restStartedAt: Long? = null,
    val restEndsAt: Long? = null,
    /** Vor der ersten Übung. Bis 0.12.2 kennt die Uhr das nicht und zeigt die laufende Zeit als Pause. */
    val warmup: WatchWarmup? = null,
)

/** Solange nicht [running], steht noch die Frage da, ob aufgewärmt wird. */
@Serializable
data class WatchWarmup(
    val running: Boolean,
    /** Aufgerundet, für Uhren bis 1.6.0. */
    val minutes: Int,
    val kind: String,
    /** Genaue Dauer, seit 1.7.0. */
    val seconds: Int? = null,
)

@Serializable
data class WatchExercise(
    val item: String,
    val exercise: String,
    val name: String,
    val done: Int,
    val total: Int,
    val finished: Boolean,
    val skipped: Boolean = false,
)

@Serializable
data class WatchSet(
    val item: String,
    val index: Int,
    val label: String,
    val kg: Double,
    val reps: Int,
    val kgStep: Double,
    val repStep: Int = 1,
    val kgUnit: String = "kg",
    val repUnit: String = "Wdh.",
    /** Bandstärke statt Kilogramm. */
    val band: String? = null,
    /** Kurzfassung für Pause und abgedunkelten Bildschirm, zum Beispiel "50 kg × 10". */
    val text: String,
)

enum class WatchAction {
    FERTIG, AENDERN, UEBUNG, PAUSE_AENDERN, PAUSE_BEENDEN, ABSCHLIESSEN, STAND,

    /** Antwort auf die Frage nach dem Aufwärmen: [WatchCommand.seconds] über 0 heißt ja. */
    AUFWAERMEN,
}

@Serializable
data class WatchCommand(
    val action: WatchAction,
    val session: String = "",
    val item: String = "",
    val set: Int = -1,
    val kg: Double = 0.0,
    val reps: Int = 0,
    val seconds: Int = 0,
)
