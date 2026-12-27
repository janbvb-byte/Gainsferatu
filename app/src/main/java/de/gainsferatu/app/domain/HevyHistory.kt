package de.gainsferatu.app.domain

import de.gainsferatu.app.data.Equipment
import java.time.DateTimeException
import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Liest die Datei, die Hevy unter Einstellungen, Export & Import Data, Export Workouts erzeugt.
 *
 * Jede Zeile ist ein Satz. Name, Beginn und Ende des Trainings stehen in jeder Zeile wieder.
 */
object HevyHistory {
    private const val KG_PER_LB = 0.45359237
    private val required = setOf("title", "start_time", "exercise_title", "reps")

    /** Zählt Hevy als Übung, hier ist es Ausdauer und kein Satz. */
    private val cardio = setOf(
        "treadmill", "running", "cycling", "walking", "hiking", "swimming", "rowing machine", "elliptical trainer", "elliptical",
        "stair machine", "stair machine (steps)", "stair machine (floors)", "air bike", "spinning", "skating", "skiing", "snowboarding",
        "climbing", "hiit", "aerobics", "yoga", "pilates", "boxing", "jump rope", "stretching", "warm up",
    )

    /** Falsch zum Beispiel bei der Datei mit den Körpermaßen. */
    fun matches(text: String): Boolean {
        val head = text.removePrefix("\uFEFF").lineSequence().firstOrNull().orEmpty()
        return header(rows(head, separator(head)).firstOrNull().orEmpty()).containsAll(required)
    }

    fun parse(text: String): RawHistory {
        if (!matches(text)) throw PlanImportException("Das ist keine Workouts-Datei aus Hevy.")
        val clean = text.removePrefix("\uFEFF")
        val rows = rows(clean, separator(clean.lineSequence().first()))
        val head = header(rows.first())
        val sessions = LinkedHashMap<Pair<String, String>, RawSession>()
        var unread = 0
        var endurance = 0
        rows.drop(1).filter { row -> row.any { it.isNotBlank() } }.forEach { row ->
            fun text(name: String) = row.getOrNull(head.indexOf(name))?.trim().orEmpty()
            fun number(name: String) = text(name).replace(',', '.').toDoubleOrNull()
            val title = text("title")
            val exercise = text("exercise_title")
            val start = date(text("start_time"))
            if (exercise.isEmpty() || start == null) {
                unread++
                return@forEach
            }
            val key = title to text("start_time")
            val session = sessions.getOrPut(key) {
                val seconds = date(text("end_time"))?.let { Duration.between(start, it).seconds } ?: 0
                RawSession(title, start, seconds.coerceAtLeast(0), emptyList(), HistoryImport.HEVY)
            }
            val reps = number("reps")?.toInt()?.takeIf { it > 0 }
            val seconds = number("duration_seconds")?.roundToInt()?.takeIf { it > 0 }
            val far = (number("distance_km") ?: number("distance_miles") ?: 0.0) > 0
            if (exercise.lowercase() in cardio || (reps == null && far)) {
                endurance++
                return@forEach
            }
            // Ohne beides ist der Satz in Hevy nur leer abgehakt.
            val count = reps ?: seconds ?: return@forEach
            val weight = number("weight_kg") ?: number("weight_lbs")?.let { (it * KG_PER_LB * 100).roundToInt() / 100.0 } ?: 0.0
            val kind = text("set_type").lowercase()
            val set = RawSet(
                // Bei Übungen mit Unterstützung steht in Hevy, wie viel die Maschine abnimmt.
                kg = if (assisted.containsMatchIn(exercise) && weight != 0.0) -abs(weight) else weight,
                reps = count,
                rir = number("rpe")?.let { 10 - it } ?: if (kind == "failure") 0.0 else null,
                warmup = kind == "warmup",
                drop = kind == "dropset" || kind == "drop_set",
                seconds = reps == null,
            )
            sessions[key] = session.plus(name(exercise), text("superset_id").ifEmpty { null }, set)
        }
        val notes = listOfNotNull(
            when (endurance) {
                0 -> null
                1 -> "1 Ausdauer-Eintrag fällt weg, hier kommen nur Kraftübungen an."
                else -> "$endurance Ausdauer-Einträge fallen weg, hier kommen nur Kraftübungen an."
            },
            if (unread == 1) "1 Zeile war nicht lesbar." else if (unread > 1) "$unread Zeilen waren nicht lesbar." else null,
        )
        val kept = sessions.values.filter { it.exercises.isNotEmpty() }
        if (kept.isEmpty() && unread > 0) throw PlanImportException("Die Datei aus Hevy ist nicht lesbar. Exportier sie neu und öffne sie vorher nicht in Excel.")
        return RawHistory(kept, notes)
    }

    private fun RawSession.plus(name: RawName, superset: String?, set: RawSet): RawSession {
        val last = exercises.lastOrNull()
        return copy(
            exercises = if (last?.name == name) exercises.dropLast(1) + last.copy(sets = last.sets + set) else exercises + RawLogged(name, listOf(set), superset),
        )
    }

    // ---- Übungsnamen ----

    private val brackets = Regex("""^(.+?)\s*\(([^()]*)\)$""")
    private val assisted = Regex("""\((?:assisted|unterstützt|mit unterstützung)\)""", RegexOption.IGNORE_CASE)
    private val plain = setOf("assisted", "weighted", "unterstützt", "mit unterstützung", "gewichtet", "mit gewicht")

    /** "Bench Press (Barbell)": Das Gerät steht am Ende in Klammern. */
    fun name(title: String): RawName {
        val (name, inside) = brackets.find(title.trim())?.destructured ?: return RawName(title.trim())
        if (inside.trim().lowercase() in plain) return RawName(name, Equipment.KOERPERGEWICHT)
        val gear = ExerciseMatcher.equipment(inside) ?: return RawName(title.trim())
        return RawName(name, gear)
    }

    // ---- Datum ----

    private val months = listOf("jan", "feb", "mar|mär|mrz", "apr", "may|mai", "jun", "jul", "aug", "sep", "oct|okt", "nov", "dec|dez").map { it.split('|') }
    private val dayFirst = Regex("""^(\d{1,2})\.? (\p{L}+)\.? (\d{4}),? (\d{1,2}):(\d{2})(?::\d{2})?\s*([AaPp][Mm])?$""")
    private val monthFirst = Regex("""^(\p{L}+)\.? (\d{1,2}),? (\d{4}),? (\d{1,2}):(\d{2})(?::\d{2})?\s*([AaPp][Mm])?$""")
    private val iso = Regex("""^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})""")

    /** "5 Jan 2026, 17:00", bei englischen Einstellungen "Jan 5, 2026, 5:00 PM", in älteren Dateien "2026-01-05 17:00:00". */
    fun date(raw: String): LocalDateTime? {
        val text = raw.trim().replace(Regex("[\\s\u00A0\u202F]+"), " ")
        iso.find(text)?.destructured?.let { (y, mo, d, h, mi) -> return at(y, mo.toInt(), d, h, mi, "") }
        dayFirst.find(text)?.destructured?.let { (d, mo, y, h, mi, half) -> return at(y, month(mo), d, h, mi, half) }
        monthFirst.find(text)?.destructured?.let { (mo, d, y, h, mi, half) -> return at(y, month(mo), d, h, mi, half) }
        return null
    }

    private fun month(name: String): Int = months.indexOfFirst { m -> m.any { name.lowercase().startsWith(it) } } + 1

    private fun at(year: String, month: Int, day: String, hour: String, minute: String, half: String): LocalDateTime? = try {
        val h = hour.toInt()
        LocalDateTime.of(year.toInt(), month, day.toInt(), if (half.isEmpty()) h else h % 12 + if (half.equals("pm", true)) 12 else 0, minute.toInt())
    } catch (_: DateTimeException) {
        null
    }

    // ---- CSV ----

    private fun header(cells: List<String>) = cells.map { it.trim().lowercase() }

    private fun separator(head: String): Char = listOf('\t', ';').firstOrNull { it in head } ?: ','

    /** Notizen dürfen Zeilenumbrüche und doppelte Anführungszeichen enthalten. */
    private fun rows(text: String, separator: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> {
                    cell.append('"')
                    i++
                }
                c == '"' -> quoted = !quoted
                quoted -> cell.append(c)
                c == separator || c == '\n' -> {
                    row += cell.toString()
                    cell.clear()
                    if (c == '\n') {
                        rows += row
                        row = mutableListOf()
                    }
                }
                c != '\r' -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) rows += row + cell.toString()
        return rows
    }
}
