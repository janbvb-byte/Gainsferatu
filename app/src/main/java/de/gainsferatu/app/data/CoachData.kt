package de.gainsferatu.app.data

import kotlinx.serialization.Serializable

/** Wie viel Gainsferatu mitredet. Jede Stufe enthält die davor. */
enum class CoachLevel(val label: String, val text: String, val proposals: Int) {
    GEWICHTE("Nur Gewichte", "Gewichtsvorschlag, Deload, Sicherheit", 0),
    WENIG("Wenig", "Dazu Lob bei Bestwerten und Hilfe, wenn es hakt", 0),
    NORMAL("Normal", "Dazu Tipps und ein Vorschlag je Training", 1),
    VIEL("Viel", "Bis zu drei Vorschläge und lustige Sprüche", 3),
}

enum class SayKind(val proposal: Boolean = false) {
    HILFE, BESTWERT, LOB, MEHR, TIPP,
    ZUSATZSATZ(true), ZUSATZUEBUNG(true), ALTERNATIVE(true), SUPERSATZ(true),
}

/** Das Eine, was Gainsferatu gerade sagt. Es gibt nie zwei Blasen zugleich. */
@Serializable
data class Say(
    val kind: SayKind,
    val title: String,
    val text: String = "",
    /** Zu welcher Übung der Einheit die Blase gehört. */
    val itemId: String,
    val exerciseId: String,
    /** Vorgeschlagene Übung oder Partner im Supersatz. */
    val otherId: String? = null,
    val partnerItemId: String? = null,
    val kg: Double? = null,
    val reps: Int? = null,
    val band: Band? = null,
    val hint: String = "",
    val moreRest: Boolean = false,
)

/** Wann welcher Vorschlag kam. [accepted] ist leer, wenn er einfach übergangen wurde. */
@Serializable
data class CoachEvent(val kind: SayKind, val exerciseId: String, val at: Long, val accepted: Boolean? = null)

@Serializable
data class CoachMemory(
    val events: List<CoachEvent> = emptyList(),
    /** Je Spruchgruppe die Zahl der bisher gezeigten Sprüche. So kommt keiner doppelt, bevor alle dran waren. */
    val used: Map<String, Int> = emptyMap(),
)
