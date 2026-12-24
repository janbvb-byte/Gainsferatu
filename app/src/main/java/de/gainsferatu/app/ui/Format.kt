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
