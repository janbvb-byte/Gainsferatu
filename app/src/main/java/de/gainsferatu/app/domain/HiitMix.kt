package de.gainsferatu.app.domain

import de.gainsferatu.app.data.HiitMove
import de.gainsferatu.app.data.HiitMoves
import de.gainsferatu.app.data.HiitWorkout
import de.gainsferatu.app.data.HiitZone
import de.gainsferatu.app.data.Intensity
import kotlin.math.ceil
import kotlin.random.Random

/** Stellt ein zufälliges HIIT zusammen, das zur gewählten Schwierigkeit passt. */
object HiitMix {
    private class Shape(val levels: IntRange, val target: Int, val count: Int, val rounds: Int, val work: Int, val rest: Int)

    private fun shape(level: Intensity) = when (level) {
        Intensity.LOCKER -> Shape(1..1, 1, 6, 2, 30, 30)
        Intensity.MITTEL -> Shape(1..2, 2, 8, 2, 40, 20)
        Intensity.HART -> Shape(2..3, 3, 10, 2, 40, 20)
    }

    fun name(level: Intensity) = when (level) {
        Intensity.LOCKER -> "leicht"
        Intensity.MITTEL -> "mittel"
        Intensity.HART -> "schwer"
    }

    /** [avoid] sind die Übungen der letzten Mischung. Sie kommen nur wieder, wenn es sonst nichts Passendes gibt. */
    fun create(level: Intensity, avoid: Set<String> = emptySet(), random: Random = Random): HiitWorkout {
        val shape = shape(level)
        val pool = HiitMoves.all.filter { it.level in shape.levels && !it.needsWall }.shuffled(random)
        // Mindestens sechs von zehn Übungen haben genau die gewählte Stufe, der Rest liegt eine darunter.
        val exact = ceil(shape.count * 0.6).toInt()
        val onTarget = List(shape.count) { it < exact }.shuffled(random)
        val zones = HiitZone.entries.shuffled(random)
        val picked = mutableListOf<HiitMove>()
        onTarget.forEachIndexed { i, hit ->
            val zone = zones[i % zones.size]
            val free = pool.filter { it !in picked }
            val fitting = if (hit) free.filter { it.level == shape.target } else free
            val apart = fitting.filter { it.zone != picked.lastOrNull()?.zone }
            picked += listOf(
                apart.filter { it.zone == zone && it.id !in avoid },
                apart.filter { it.zone == zone },
                apart.filter { it.id !in avoid },
                apart, fitting, free,
            ).first { it.isNotEmpty() }.first()
        }
        return HiitWorkout(
            id = "random", name = "Random ${name(level)}", exercises = picked.map { it.id },
            workSec = shape.work, restSec = shape.rest, rounds = shape.rounds, level = level, random = true,
        )
    }
}
