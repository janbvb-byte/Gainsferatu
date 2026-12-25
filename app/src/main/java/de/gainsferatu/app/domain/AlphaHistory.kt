package de.gainsferatu.app.domain

import java.time.DateTimeException
import java.time.LocalDateTime

/**
 * Liest die Datei, die Alpha Progression unter Einstellungen, Trainingsdaten exportieren, Workouts erzeugt.
 *
 * Jedes Training beginnt mit Name, Beginn und Dauer. Darunter steht je Übung eine Zeile mit Name, Gerät und Ziel,
 * dann eine Kopfzeile wie `#;KG;WDH` und je Satz eine Zeile.
 */
object AlphaHistory {
    private val session = Regex("""^"(.+)";"(\d{4})-(\d{1,2})-(\d{1,2}) (\d{1,2}):(\d{2})[^"]*"(?:;"([^"]*)")?$""")
    private val exercise = Regex("""^"\d+\. (.+)"$""")
    private val set = Regex("""^\d+;(.*)$""")
    private val target = Regex("""^\d+(?:\s*-\s*\d+)? (?:Wdh\.?|reps?|s|Sek\.?)$""", RegexOption.IGNORE_CASE)

    /** Falsch zum Beispiel bei einem Trainingsplan. */
    fun matches(text: String): Boolean = lines(text).firstOrNull { it.isNotEmpty() }?.let { session.matches(it) } == true

    fun parse(text: String): RawHistory {
        if (!matches(text)) throw PlanImportException("Das ist keine Workouts-Datei aus Alpha Progression.")
        val sessions = mutableListOf<RawSession>()
        var columns = emptyList<String>()
        var unread = 0
        // Eine unlesbare Übung darf ihre Sätze nicht an die Übung davor abgeben.
        var open = false
        lines(text).filter { it.isNotEmpty() }.forEach { line ->
            val head = session.find(line)
            val name = exercise.find(line)
            when {
                head != null -> {
                    sessions += session(head) ?: throw PlanImportException("Ein Datum in der Datei ist nicht lesbar: ${head.groupValues[1]}")
                    open = false
                }
                name != null && sessions.isNotEmpty() -> {
                    sessions.addTo(RawLogged(name(name.groupValues[1]), emptyList()))
                    columns = emptyList()
                    open = true
                }
                line.startsWith("#;") -> {
                    columns = line.split(';').drop(1).map { it.trim().uppercase() }
                    if (columns.any { it !in KNOWN } || columns.none { it in REPS }) {
                        throw PlanImportException("Diese Spalten kenne ich nicht: $line")
                    }
                }
                open && columns.isNotEmpty() && set.matches(line) -> {
                    val cells = line.split(';').drop(1)
                    val read = set(columns, cells)
                    when {
                        // Ein Strich heißt, dass der Satz nicht gemacht wurde.
                        cells.all { it.trim() == "-" } -> Unit
                        read == null -> unread++
                        else -> sessions.addTo(read)
                    }
                }
                else -> unread++
            }
        }
        return RawHistory(sessions, listOfNotNull(if (unread == 1) "1 Zeile war nicht lesbar." else if (unread > 1) "$unread Zeilen waren nicht lesbar." else null))
    }

    private val REPS = setOf("WDH", "REPS")
    private val KNOWN = REPS + setOf("KG", "RIR")

    private fun lines(text: String) = text.removePrefix("\uFEFF").lineSequence().map { it.trim() }

    private fun session(m: MatchResult): RawSession? {
        val (title, year, month, day, hour, minute, duration) = m.destructured
        val start = try {
            LocalDateTime.of(year.toInt(), month.toInt(), day.toInt(), hour.toInt(), minute.toInt())
        } catch (_: DateTimeException) {
            return null
        }
        // Dahinter stehen nur Trainingstag, Woche und Plan.
        return RawSession(title.substringBefore(" · "), start, seconds(duration), emptyList())
    }

    /** "1:06 Std.", "1 Std.", "53 Min." oder "25 s". */
    private fun seconds(text: String): Long {
        val m = Regex("""^(\d+)(?::(\d{2}))?\s*(\p{L}*)""").find(text.trim()) ?: return 0
        val (whole, minutes, unit) = m.destructured
        val n = whole.toLong()
        return when {
            minutes.isNotEmpty() -> n * 3600 + minutes.toLong() * 60
            unit.startsWith("St", true) || unit.startsWith("h", true) -> n * 3600
            unit.startsWith("M", true) -> n * 60
            unit.startsWith("s", true) -> n
            else -> 0
        }
    }

    /** "Name · Gerät · 10 Wdh", bei Supersätzen folgt noch " · Superset 1". */
    private fun name(text: String): RawName {
        val parts = text.split(" · ")
        val end = parts.indexOfLast { target.matches(it) }.takeIf { it > 0 } ?: parts.size
        val named = parts.take(end)
        val gear = if (named.size > 1) ExerciseMatcher.equipment(named.last()) else null
        return RawName((if (gear != null) named.dropLast(1) else named).joinToString(" · "), gear)
    }

    /** "+75" ist Zusatzgewicht, "-45" Unterstützung. */
    private fun set(columns: List<String>, cells: List<String>): RawSet? {
        fun value(vararg names: String) = cells.getOrNull(columns.indexOfFirst { it in names })?.trim()?.removePrefix("+")?.replace(',', '.')?.toDoubleOrNull()
        val reps = value("WDH", "REPS") ?: return null
        val kg = if ("KG" in columns) value("KG") ?: return null else 0.0
        return RawSet(if (kg == 0.0) 0.0 else kg, reps.toInt(), value("RIR"))
    }

    private fun MutableList<RawSession>.addTo(e: RawLogged) {
        this[lastIndex] = last().let { it.copy(exercises = it.exercises + e) }
    }

    private fun MutableList<RawSession>.addTo(s: RawSet) {
        this[lastIndex] = last().let { it.copy(exercises = it.exercises.dropLast(1) + it.exercises.last().let { e -> e.copy(sets = e.sets + s) }) }
    }
}
