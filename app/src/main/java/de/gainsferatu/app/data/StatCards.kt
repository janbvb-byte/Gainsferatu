package de.gainsferatu.app.data

import kotlinx.serialization.Serializable

/** Zeitraum für alle Karten der Statistik. */
enum class StatSpan(val label: String, val since: String) {
    WOCHEN("4 Wochen", "vor 4 Wochen"),
    MONATE("3 Monate", "vor 3 Monaten"),
    JAHR("Jahr", "vor einem Jahr"),
}

enum class CardKind(val label: String, val own: Boolean = false) {
    TRAINING("Training"),
    ZYKLUS("Zyklus"),
    MUSKELN("Muskeln"),
    BESTWERTE("Bestwerte"),
    WOCHE("Nächste Woche"),

    // Eigene Karten, die es mehrfach geben darf.
    UEBUNG("Übung", true),
    MUSKEL("Muskel", true),
    TRAININGSWERT("Training", true),
    KOERPER("Körper", true),
}

enum class Metric(val label: String) {
    /** Gerechnet wird immer mit einer Wiederholung, gezeigt der Wert aus den Einstellungen. */
    EINS_RM("1RM"),
    ZEHN_RM("10RM"),
    GEWICHT("Gewicht"),
    VOLUMEN("Volumen"),
    SAETZE("Sätze"),
    WIEDERHOLUNGEN("Wiederholungen"),
    RPE("RPE"),
    TRAININGS("Trainings"),
    KRAFT("Kraft"),
    ZEIT("Zeit"),
}

fun Metric.label(settings: Settings): String = if (this == Metric.EINS_RM) settings.repMax.label else label

/** Eine Karte der Statistik. [ref] nennt die Übung, den Muskel oder den Körperwert. */
@Serializable
data class StatCard(
    val id: String = newId(),
    val kind: CardKind,
    val metric: Metric = Metric.SAETZE,
    val ref: String = "",
)

/** Ein Zyklus mit dem Soll aus dem Plan, wie er zu Beginn war. Tage sind Epoch-Tage. */
@Serializable
data class Cycle(
    val planId: String,
    /** Montag der ersten Woche. */
    val start: Long,
    val loadWeeks: Int,
    val days: List<CycleDay>,
    /** Ab diesem Montag ist das Soll bekannt. Später als [start], wenn der Zyklus beim Speichern schon lief. */
    val from: Long = start,
)

/** Arbeitssätze eines Trainingstags, normal und im Deload. */
@Serializable
data class CycleDay(val id: String, val sets: Int, val deloadSets: Int)
