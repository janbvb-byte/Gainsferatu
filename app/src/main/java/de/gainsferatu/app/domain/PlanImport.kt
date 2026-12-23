package de.gainsferatu.app.domain

import de.gainsferatu.app.data.Equipment

/** Ein gelesener Plan, bevor die Übungen zugeordnet sind. */
data class RawPlan(val name: String?, val days: List<RawDay>, val notes: List<String> = emptyList())

data class RawDay(val name: String, val items: List<RawItem>)

data class RawItem(
    val name: String,
    val equipment: Equipment? = null,
    val sets: Int,
    val repMin: Int,
    val repMax: Int,
    val restSec: Int? = null,
    /** Bildet mit der nächsten Übung einen Supersatz. */
    val superset: Boolean = false,
)

class PlanImportException(message: String) : Exception(message)

/** Liest Trainingspläne aus CSV-Dateien und frei geschriebenem Text. */
object PlanImport {
    private const val MAX_SETS = 20
    private const val MAX_REPS = 600

    /** "4 x 8-10", "4×8", "4 Sätze à 8 bis 10", "3 sets of 12". */
    private val setsReps = Regex(
        """(\d{1,2})\s*(?:[x×*]|(?:sätze|satz|sets?)\s*(?:[x×*àa,:]|zu|je|mit|of)?)\s*(\d{1,3})(?:\s*(?:-|–|—|bis|to)\s*(\d{1,3}))?\s*(?:wdh\.?|wiederholungen|reps?|sekunden|sek\.?|sec\.?|s\b)?""",
        RegexOption.IGNORE_CASE,
    )
    private val rest = Regex(
        """(?:pause|rest)\s*:?\s*(\d{1,2}:\d{2}|\d{1,3})\s*(min\w*|m\b|s\w*)?|(\d{1,2}:\d{2}|\d{1,3})\s*(min\w*|s\w*)?\s*(?:pause|rest)|\b(\d{2,3})\s*(s|sek|sec|sekunden)\b\.?""",
        RegexOption.IGNORE_CASE,
    )
    private val gearInBrackets = Regex("""\(([^)]*)\)""")

    fun parse(text: String): RawPlan {
        val lines = text.replace("\uFEFF", "").replace("\u00AD", "").replace('\u00A0', ' ').lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) throw PlanImportException("Da steht noch nichts.")
        return csv(lines) ?: freeText(lines)
    }

    // ---- CSV ----

    private val columns = mapOf(
        "tag" to "day", "day" to "day", "einheit" to "day", "workout" to "day", "trainingstag" to "day",
        "übung" to "name", "uebung" to "name", "exercise" to "name", "name" to "name",
        "gerät" to "gear", "geraet" to "gear", "equipment" to "gear",
        "sätze" to "sets", "saetze" to "sets", "sets" to "sets", "satz" to "sets",
        "wiederholungen" to "reps", "wdh" to "reps", "reps" to "reps", "wdh." to "reps",
        "pause" to "rest", "rest" to "rest",
        "plan" to "plan",
    )

    private fun csv(lines: List<String>): RawPlan? {
        val separator = listOf(';', '\t', ',').firstOrNull { s ->
            val head = split(lines.first(), s).mapNotNull { column(it) }
            "name" in head && ("sets" in head || "reps" in head)
        } ?: return null
        val head = split(lines.first(), separator).map { column(it) }
        fun value(cells: List<String>, name: String) = head.indexOf(name).takeIf { it >= 0 }?.let { cells.getOrNull(it) }?.trim().orEmpty()

        val days = LinkedHashMap<String, MutableList<RawItem>>()
        val notes = mutableListOf<String>()
        var plan: String? = null
        var day = "Tag 1"
        lines.drop(1).forEachIndexed { i, line ->
            val cells = split(line, separator)
            value(cells, "day").ifEmpty { null }?.let { day = if (it.all(Char::isDigit)) "Tag $it" else it }
            if (plan == null) plan = value(cells, "plan").ifEmpty { null }
            val name = value(cells, "name")
            if (name.isEmpty()) return@forEachIndexed
            val reps = value(cells, "reps")
            val combined = setsReps.find(reps)
            val numbers = Regex("""\d+""").findAll(reps).map { it.value.toInt() }.toList()
            val sets = value(cells, "sets").toIntOrNull() ?: combined?.groupValues?.get(1)?.toInt()
            val range = if (combined != null) numbers.drop(1) else numbers
            if (sets == null || range.isEmpty()) {
                notes += "Zeile ${i + 2} übersprungen: $name ohne Sätze oder Wiederholungen."
                return@forEachIndexed
            }
            val gear = value(cells, "gear").takeIf { it.isNotEmpty() }?.let(ExerciseMatcher::equipment)
            days.getOrPut(day) { mutableListOf() } += item(name, gear, sets, range.first(), range.getOrNull(1), seconds(value(cells, "rest")))
        }
        return finish(plan, days.map { RawDay(it.key, it.value) }, notes)
    }

    private fun column(cell: String): String? = columns[cell.trim().lowercase()]

    private fun split(line: String, separator: Char): List<String> {
        val out = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        line.forEach { c ->
            when {
                c == '"' -> quoted = !quoted
                c == separator && !quoted -> {
                    out += cell.toString()
                    cell.clear()
                }
                else -> cell.append(c)
            }
        }
        return out + cell.toString()
    }

    // ---- Freier Text ----

    private fun freeText(lines: List<String>): RawPlan {
        val days = mutableListOf<Pair<String, MutableList<RawItem>>>()
        val loose = mutableListOf<String>()
        var plan: String? = null
        lines.forEach { raw ->
            val line = raw.trimStart('-', '•', '*', '#', ' ').replace(Regex("""^\d{1,2}[.)]\s+"""), "").trim('*', ' ')
            if (line.isEmpty()) return@forEach
            val found = setsReps.find(line)
            if (found == null) {
                loose += line.trimEnd(':').trim()
                return@forEach
            }
            if (loose.isNotEmpty() || days.isEmpty()) {
                // Stehen vor dem ersten Tag mehrere Zeilen, ist die erste der Name des Plans.
                if (days.isEmpty() && loose.size > 1) plan = loose.first()
                loose.firstOrNull { it.startsWith("plan:", true) }?.let { plan = it.substringAfter(':').trim() }
                val title = loose.lastOrNull { !it.startsWith("plan:", true) }
                days += (title ?: "Tag ${days.size + 1}") to mutableListOf()
                loose.clear()
            }
            val (_, sets, from, to) = found.groupValues
            val after = line.substring(found.range.last + 1)
            val pause = rest.find(after)
            val remaining = pause?.let { after.removeRange(it.range) } ?: after
            val name = (line.substring(0, found.range.first) + " " + remaining)
            days.last().second += named(name, sets.toInt(), from.toInt(), to.toIntOrNull(), pause?.let { restOf(it) })
        }
        if (days.isEmpty()) {
            throw PlanImportException("Ich finde keine Übungen. Schreib je Zeile eine, zum Beispiel: Bankdrücken 4 x 8-10")
        }
        return finish(plan, days.map { RawDay(it.first, it.second) }, emptyList())
    }

    private fun named(text: String, sets: Int, from: Int, to: Int?, restSec: Int?): RawItem {
        val brackets = gearInBrackets.find(text)
        val gear = brackets?.groupValues?.get(1)?.let(ExerciseMatcher::equipment)
        val name = (if (gear != null) text.removeRange(brackets.range) else text)
            .replace(Regex("""\s+"""), " ").trim(' ', ',', ':', ';', '-', '–', '|', '(', ')', '.')
        return item(name.ifEmpty { "Unbenannte Übung" }, gear, sets, from, to, restSec)
    }

    private fun restOf(m: MatchResult): Int? {
        val g = m.groupValues
        val (number, unit) = when {
            g[1].isNotEmpty() -> g[1] to g[2]
            g[3].isNotEmpty() -> g[3] to g[4]
            else -> g[5] to g[6]
        }
        return seconds("$number $unit")
    }

    /** "2:00", "90", "90 s", "2 min". Kleine Zahlen ohne Einheit sind Minuten. */
    fun seconds(text: String): Int? {
        Regex("""(\d{1,2}):(\d{2})""").find(text)?.let { return it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() }
        val number = Regex("""\d+(?:[.,]\d+)?""").find(text)?.value?.replace(',', '.')?.toDoubleOrNull() ?: return null
        val minutes = text.contains("m", true) || (number <= 10 && !text.contains("s", true))
        return (if (minutes) number * 60 else number).toInt().coerceIn(0, 900)
    }

    fun item(name: String, gear: Equipment?, sets: Int, from: Int, to: Int?, restSec: Int?): RawItem {
        val low = from.coerceIn(1, MAX_REPS)
        val high = (to ?: from).coerceIn(1, MAX_REPS)
        return RawItem(name, gear, sets.coerceIn(1, MAX_SETS), minOf(low, high), maxOf(low, high), restSec)
    }

    private fun finish(plan: String?, days: List<RawDay>, notes: List<String>): RawPlan {
        val filled = days.filter { it.items.isNotEmpty() }
        if (filled.isEmpty()) throw PlanImportException("Ich finde keine Übungen mit Sätzen und Wiederholungen.")
        return RawPlan(plan, filled, notes)
    }
}
