package de.gainsferatu.app.domain

import java.time.ZoneId

/** Schritte eines Zählers in einer Zeitspanne. [counter] ist App und Gerät zusammen, zum Beispiel "Samsung Health, Uhr". */
data class StepPiece(val counter: String, val start: Long, val end: Long, val count: Long)

/**
 * Uhr und Handy zählen dieselben Schritte, aber jeder verpasst welche: die Uhr am Einkaufswagen, das Handy auf dem Tisch.
 * Deshalb gilt je Stunde der Zähler mit dem höheren Wert. Addiert wird nie, sonst zählten Schritte doppelt.
 */
object StepCount {
    private const val HOUR = 3_600_000L

    /** Hat derselbe Zähler dieselbe Zeit zweimal gemeldet, bleibt der größere Eintrag. */
    private fun single(pieces: List<StepPiece>): List<StepPiece> {
        val kept = mutableListOf<StepPiece>()
        pieces.filter { it.count > 0 && it.end > it.start }.sortedByDescending { it.count }.forEach { p ->
            val double = kept.any { k -> (minOf(k.end, p.end) - maxOf(k.start, p.start)) * 2 > minOf(k.end - k.start, p.end - p.start) }
            if (!double) kept += p
        }
        return kept
    }

    /** Verteilt einen Eintrag gleichmäßig auf die Stunden, die er berührt. */
    private fun hours(p: StepPiece): List<Pair<Long, Double>> =
        (p.start / HOUR..(p.end - 1) / HOUR).map { h ->
            val part = minOf(p.end, (h + 1) * HOUR) - maxOf(p.start, h * HOUR)
            h to p.count.toDouble() * part / (p.end - p.start)
        }

    private fun day(hour: Long, zone: ZoneId) = Rules.date(hour * HOUR, zone).toEpochDay()

    /** Schritte je Tag und Zähler. */
    fun perCounter(pieces: List<StepPiece>, zone: ZoneId = ZoneId.systemDefault()): Map<Long, Map<String, Int>> {
        val out = sortedMapOf<Long, MutableMap<String, Double>>()
        pieces.groupBy { it.counter }.forEach { (counter, list) ->
            single(list).flatMap(::hours).forEach { (h, n) -> out.getOrPut(day(h, zone)) { mutableMapOf() }.merge(counter, n, Double::plus) }
        }
        return out.mapValues { (_, counters) -> counters.mapValues { Math.round(it.value).toInt() } }
    }

    /** Beste Schätzung je Tag. */
    fun best(pieces: List<StepPiece>, zone: ZoneId = ZoneId.systemDefault()): Map<Long, Int> {
        // Lange Einträge sagen nicht, in welcher Stunde die Schritte waren. So ein Zähler zählt nur als ganzer Tag.
        val fine = pieces.groupBy { it.counter }.values.map(::single).filter { list -> list.all { it.end - it.start <= HOUR } }
        val top = mutableMapOf<Long, Double>()
        fine.forEach { list ->
            list.flatMap(::hours).groupBy({ it.first }, { it.second }).forEach { (h, parts) -> top.merge(h, parts.sum(), ::maxOf) }
        }
        val mixed = top.entries.groupBy({ day(it.key, zone) }, { it.value }).mapValues { Math.round(it.value.sum()).toInt() }
        val whole = perCounter(pieces, zone).mapValues { it.value.values.max() }
        return highest(listOf(mixed, whole))
    }

    /** Je Tag der höchste Wert. */
    fun highest(counts: List<Map<Long, Int>>): Map<Long, Int> =
        counts.flatMap { it.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.max() }
}
