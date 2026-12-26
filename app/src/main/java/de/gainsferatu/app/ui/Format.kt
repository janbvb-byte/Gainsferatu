package de.gainsferatu.app.ui

import de.gainsferatu.app.data.Band
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.domain.Rules
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val symbols = DecimalFormatSymbols(Locale.GERMANY)

/** 82.5 wird "82,5", 100.0 wird "100". */
fun kgText(value: Double): String = DecimalFormat("0.##", symbols).format(value)

fun oneDigit(value: Double): String = DecimalFormat("0.#", symbols).format(value)

/** Änderung mit Vorzeichen, leer bei gerundet null. */
fun signed(value: Double): String {
    val text = oneDigit(kotlin.math.abs(value))
    return if (text == "0") "" else (if (value < 0) "−" else "+") + text
}

fun thousands(value: Number): String = DecimalFormat("#,##0", symbols).format(value)

fun parseNumber(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

/** Gewicht einer Übung, bei Bändern die Stärke. Ohne Gewicht heißt es bei Körpergewicht und Bändern "ohne Gewicht". */
fun weightText(exercise: Exercise, kg: Double, band: Band? = null): String = when {
    band != null -> band.label
    exercise.weightOptional && kg <= 0 -> "ohne Gewicht"
    exercise.bodyweight -> "+${kgText(kg)} kg"
    else -> "${kgText(kg)} kg"
}

fun setText(exercise: Exercise, kg: Double, reps: Int, band: Band? = null): String = when {
    band != null -> "Band ${band.label} × $reps" + if (exercise.timed) " Sek." else ""
    exercise.weightOptional && kg <= 0 -> "$reps ${exercise.repUnit}"
    exercise.timed -> "${weightText(exercise, kg)}, $reps Sek."
    else -> "${weightText(exercise, kg)} × $reps"
}

fun clock(seconds: Long): String {
    val s = kotlin.math.abs(seconds)
    val sign = if (seconds < 0) "−" else ""
    return if (s >= 3600) {
        sign + "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
    } else {
        sign + "%d:%02d".format(s / 60, s % 60)
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("EEE, d. MMM", Locale.GERMANY)
private val longFormat = DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMANY)
private val monthFormat = DateTimeFormatter.ofPattern("MMMM", Locale.GERMANY)

/** "Mi, 16. Dez" */
fun dayText(ms: Long): String = Rules.date(ms).format(dayFormat).replace(".,", ",").removeSuffix(".")

fun longDate(day: LocalDate): String = day.format(longFormat)

fun monthText(ms: Long): String = Rules.date(ms).format(monthFormat)

/** Stunden und Minuten, zum Beispiel "5:39". */
fun clockHours(seconds: Long): String = "%d:%02d".format(seconds / 3600, seconds / 60 % 60)

/** Dauer einer Einheit: "32 min" oder "1:04 h". */
fun duration(seconds: Long): String = ((seconds + 30) / 60).let { min -> if (min < 60) "$min min" else "${clockHours(min * 60)} h" }

private val weekdayFormat = DateTimeFormatter.ofPattern("EEE", Locale.GERMANY)
private val dateFormat = DateTimeFormatter.ofPattern("d. MMM", Locale.GERMANY)
private val monthYearFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.GERMANY)

/** "Fr" */
fun weekday(day: LocalDate): String = day.format(weekdayFormat).removeSuffix(".")

fun monthName(day: LocalDate): String = day.format(if (day.year == LocalDate.now().year) monthFormat else monthYearFormat)

/** "Heute", "Gestern", in der letzten Woche "Di", sonst "3. Dez". */
fun nearDay(day: LocalDate, today: LocalDate = LocalDate.now()): String = when (val back = today.toEpochDay() - day.toEpochDay()) {
    0L -> "Heute"
    1L -> "Gestern"
    in 2..6 -> weekday(day)
    else -> day.format(dateFormat).removeSuffix(".") + if (back > 300) " ${day.year}" else ""
}

/** "heute", "gestern", "vor 6 Tagen", "vor 4 Wochen" */
fun ago(day: LocalDate, today: LocalDate = LocalDate.now()): String = when (val back = today.toEpochDay() - day.toEpochDay()) {
    in Long.MIN_VALUE..0 -> "heute"
    1L -> "gestern"
    in 2..13 -> "vor $back Tagen"
    in 14..69 -> "vor ${back / 7} Wochen"
    else -> "vor ${back / 30} Monaten"
}
