package de.gainsferatu.app.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Ein Punkt des Weges. [alt] ist die Höhe über dem Meer aus GPS, [baro] die Höhe aus dem Luftdruck ohne festen Nullpunkt. */
data class Fix(val at: Long, val lat: Double, val lon: Double, val alt: Double? = null, val baro: Double? = null, val acc: Float = 5f) {
    fun line(): String = listOf(at, lat, lon, alt ?: "", baro ?: "", acc).joinToString(";")

    companion object {
        fun read(line: String): Fix? {
            val p = line.split(';')
            if (p.size != 6) return null
            return Fix(p[0].toLongOrNull() ?: return null, p[1].toDoubleOrNull() ?: return null, p[2].toDoubleOrNull() ?: return null, p[3].toDoubleOrNull(), p[4].toDoubleOrNull(), p[5].toFloatOrNull() ?: return null)
        }
    }
}

/** Punkt für Linie und Höhenprofil. */
data class TrackPoint(val lat: Double, val lon: Double, val alt: Double?)

/** Stand der Aufzeichnung zum Anzeigen und Speichern. */
data class TrackView(
    val meters: Double = 0.0,
    val ascent: Double = 0.0,
    val descent: Double = 0.0,
    val alt: Double? = null,
    val maxAlt: Double? = null,
    /** Tempo der letzten Zeit in km/h. */
    val kmh: Double = 0.0,
    val downhillSec: Long = 0,
    val points: List<TrackPoint> = emptyList(),
    val lastAt: Long = 0,
)

/**
 * Rechnet aus einzelnen Standorten Strecke, Tempo und Höhe. GPS schwankt auch im Stehen, deshalb zählt eine Bewegung erst
 * ab einem Mindestabstand, und Höhe erst ab einer Mindeständerung.
 */
class TrackEngine {
    private val points = mutableListOf<TrackPoint>()
    private val recent = ArrayDeque<Pair<Long, Double>>()
    private var anchor: Fix? = null
    private var meters = 0.0
    private var ascent = 0.0
    private var descent = 0.0
    private var useBaro: Boolean? = null
    private var smooth: Double? = null
    private var turn: Double? = null
    private var turnAt = 0L
    private var highest: Double? = null
    private var offsetSum = 0.0
    private var offsetCount = 0
    private var downhillMs = 0L
    private var lastAt = 0L

    /** Höhe über dem Meer zu einem gerechneten Höhenwert. Der Luftdruck wird an den ersten GPS-Höhen geeicht. */
    private fun sea(h: Double?): Double? = when {
        h == null -> null
        useBaro != true -> h
        offsetCount == 0 -> null
        else -> h + offsetSum / offsetCount
    }

    /** Falsch, wenn der Punkt zu ungenau ist. */
    fun add(f: Fix): Boolean {
        if (f.acc > MAX_ACC || f.at <= lastAt) return false
        val from = anchor
        val step = from?.let { distance(it.lat, it.lon, f.lat, f.lon) } ?: 0.0
        // Ein Sprung, den kein Mensch schafft, ist ein Messfehler.
        if (from != null && step / ((f.at - from.at) / 1000.0) > MAX_SPEED) return false
        lastAt = f.at
        height(f)
        if (from == null) {
            anchor = f
            mark(f)
        } else if (step >= max(MIN_STEP, f.acc * 0.6)) {
            meters += step
            anchor = f
            mark(f)
        }
        return true
    }

    private fun mark(f: Fix) {
        points += TrackPoint(f.lat, f.lon, smooth)
        recent.addLast(f.at to meters)
        while (recent.size > 2 && f.at - recent[1].first >= WINDOW_MS) recent.removeFirst()
    }

    private fun height(f: Fix) {
        val baro = useBaro ?: (f.baro != null).also { if (f.baro != null || f.alt != null) useBaro = it }
        if (baro && f.baro != null && f.alt != null && offsetCount < CALIBRATE) {
            offsetSum += f.alt - f.baro
            offsetCount++
        }
        val raw = (if (baro) f.baro else f.alt) ?: return
        val weight = if (baro) 0.5 else 0.15
        val h = smooth?.let { it + weight * (raw - it) } ?: raw
        smooth = h
        highest = max(highest ?: h, h)
        val base = turn
        val least = if (baro) MIN_CLIMB_BARO else MIN_CLIMB_GPS
        when {
            base == null -> {
                turn = h
                turnAt = f.at
            }
            h - base >= least -> {
                ascent += h - base
                turn = h
                turnAt = f.at
            }
            base - h >= least -> {
                descent += base - h
                // Nur zügig verlorene Höhe ist Abfahrt.
                downhillMs += (f.at - turnAt).coerceAtMost(60_000)
                turn = h
                turnAt = f.at
            }
        }
    }

    /** Nach einer Pause geht es am neuen Ort weiter, der Weg dazwischen zählt nicht. */
    fun split() {
        anchor = null
        recent.clear()
        turn = null
    }

    fun view(): TrackView {
        val last = recent.lastOrNull()
        val first = recent.firstOrNull()
        val kmh = if (last == null || first == null || last.first == first.first || lastAt - last.first > STILL_MS) 0.0 else (last.second - first.second) / (last.first - first.first) * 3600
        return TrackView(
            meters, ascent, descent, sea(smooth), sea(highest), kmh, downhillMs / 1000,
            thin(points, DRAW).map { it.copy(alt = sea(it.alt)) }, lastAt,
        )
    }

    companion object {
        const val MAX_ACC = 25f
        private const val MAX_SPEED = 45.0
        private const val MIN_STEP = 6.0
        private const val MIN_CLIMB_BARO = 2.0
        private const val MIN_CLIMB_GPS = 8.0
        private const val CALIBRATE = 60
        private const val WINDOW_MS = 40_000L
        private const val STILL_MS = 25_000L
        private const val DRAW = 240

        fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val a = sin(Math.toRadians(lat2 - lat1) / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(Math.toRadians(lon2 - lon1) / 2).pow(2)
            return 2 * 6_371_000.0 * asin(sqrt(a))
        }

        /** Höchstens [count] Punkte, Anfang und Ende bleiben. */
        fun <T> thin(list: List<T>, count: Int): List<T> =
            if (list.size <= count) list.toList() else (0 until count).map { list[(it.toLong() * (list.size - 1) / (count - 1)).toInt()] }
    }
}

/** Der Weg als kurzer Text in der Einheit: Unterschiede von Punkt zu Punkt, wie bei codierten Linienzügen üblich. */
object TrackCode {
    fun encode(points: List<TrackPoint>): String {
        val out = StringBuilder()
        var lat = 0L
        var lon = 0L
        var alt = 0L
        points.forEach { p ->
            val a = Math.round(p.lat * 1e5)
            val b = Math.round(p.lon * 1e5)
            val c = (p.alt ?: NO_ALT).roundToInt().toLong()
            write(out, a - lat)
            write(out, b - lon)
            write(out, c - alt)
            lat = a
            lon = b
            alt = c
        }
        return out.toString()
    }

    fun decode(text: String): List<TrackPoint> {
        val numbers = mutableListOf<Long>()
        var value = 0L
        var shift = 0
        text.forEach { ch ->
            val bits = ch.code - 63
            if (bits !in 0..63) return emptyList()
            value = value or ((bits and 31).toLong() shl shift)
            if (bits >= 32) {
                shift += 5
            } else {
                numbers += if (value and 1L == 1L) (value shr 1).inv() else value shr 1
                value = 0
                shift = 0
            }
        }
        var lat = 0L
        var lon = 0L
        var alt = 0L
        return numbers.chunked(3).filter { it.size == 3 }.map { (a, b, c) ->
            lat += a
            lon += b
            alt += c
            TrackPoint(lat / 1e5, lon / 1e5, alt.toDouble().takeIf { it > NO_ALT })
        }
    }

    private fun write(out: StringBuilder, delta: Long) {
        var v = if (delta < 0) (delta shl 1).inv() else delta shl 1
        while (v >= 32) {
            out.append(((32 or (v and 31).toInt()) + 63).toChar())
            v = v shr 5
        }
        out.append((v.toInt() + 63).toChar())
    }

    private const val NO_ALT = -9999.0
}
