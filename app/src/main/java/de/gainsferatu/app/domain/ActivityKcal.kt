package de.gainsferatu.app.domain

import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.Activity
import de.gainsferatu.app.data.Intensity
import kotlin.math.roundToInt

/** Geschätzte Kalorien jeder Trainingsart: MET mal Körpergewicht mal Stunden. Pausen zählen nicht. */
object ActivityKcal {
    private const val KCAL_PER_LITRE = 5.0
    private const val REST_MET = 1.5

    /** Unter so viel Strecke sagt das Tempo noch nichts. */
    private const val MIN_KM = 0.05

    fun of(
        activity: Activity,
        bodyKg: Double?,
        seconds: Long,
        intensity: Intensity = Intensity.MITTEL,
        km: Double? = null,
        ascentM: Int? = null,
        packKg: Double = 0.0,
        /** Reine Abfahrtszeit, wenn sie bekannt ist. Im Lift zählt nur Ruhe. */
        downhillSec: Long? = null,
    ): Int? {
        if (bodyKg == null) return null
        if (seconds <= 0) return 0
        val kg = bodyKg + packKg
        val hours = seconds / 3600.0
        val far = km?.takeIf { it >= MIN_KM }
        val up = (ascentM ?: 0).toDouble()
        val kcal = when {
            far != null && activity.onFoot -> walkMet(far, up, seconds) * kg * hours
            // 1 kcal je Kilogramm und Kilometer, dazu nach der Laufformel des ACSM 0,9 ml Sauerstoff je Meter Anstieg.
            far != null && (activity.id == Activities.RUN || activity.id == "trailrunning") -> kg * (far + 0.9 * up / 1000 * KCAL_PER_LITRE)
            far != null && activity.id == "rad" -> bikeMet(far / hours) * kg * hours
            downhillSec != null && activity.id in Activities.DOWNHILL -> {
                val active = downhillSec.coerceAtMost(seconds)
                kg * (activity.met(intensity) * active + REST_MET * (seconds - active)) / 3600
            }
            else -> activity.met(intensity) * kg * hours
        }
        return kcal.roundToInt()
    }

    /** Gehformel des ACSM: 3,5 + 0,1 × Tempo + 1,8 × Anstieg, beides in Metern pro Minute. Bergab zählt wie flach. */
    private fun walkMet(km: Double, ascentM: Double, seconds: Long): Double {
        val minutes = seconds / 60.0
        return (3.5 + 0.1 * km * 1000 / minutes + 1.8 * ascentM / minutes) / 3.5
    }

    private fun bikeMet(kmh: Double): Double = when {
        kmh < 16 -> 5.8
        kmh < 19.3 -> 6.8
        kmh < 22.5 -> 8.0
        kmh < 25.7 -> 10.0
        kmh < 32.2 -> 12.0
        else -> 16.8
    }
}
