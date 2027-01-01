package de.gainsferatu.app.domain

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Catalog
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.Gear
import de.gainsferatu.app.data.HiitMoves
import de.gainsferatu.app.data.Move
import de.gainsferatu.app.data.PlanItem
import de.gainsferatu.app.data.move
import de.gainsferatu.app.data.possibleWith

/** Sucht Übungen für denselben Muskel und dieselbe Bewegung, die mit dem vorhandenen Equipment gehen. */
object Alternatives {
    /** Verwandte Bewegung, falls die gleiche am Ort nicht geht. */
    private val related = mapOf(
        Move.ZIEHEN to listOf(Move.RUDERN),
        Move.RUDERN to listOf(Move.ZIEHEN),
        Move.FLIEGENDE to listOf(Move.DRUECKEN),
        Move.BEINSTRECKEN to listOf(Move.KNIEBEUGE),
        Move.BEINBEUGEN to listOf(Move.HUEFTBEUGE, Move.HUEFTE),
        Move.HUEFTBEUGE to listOf(Move.HUEFTE),
        Move.ABDUKTION to listOf(Move.HUEFTE),
    )

    /** Übliche Bereiche ohne Hantel. Wer mit 85 kg sechsmal drückt, braucht mehr als sechs Liegestütze. */
    private val ownRange = mapOf(
        "liegestuetz" to (12 to 20),
        "liegestuetz_eng" to (10 to 15),
        "pike_liegestuetz" to (8 to 12),
        "bankdips" to (10 to 15),
        "dips" to (6 to 12),
        "klimmzug" to (5 to 10),
        "chin_up" to (5 to 10),
        "nordic" to (4 to 8),
    )

    /** Passender Ersatz, bester zuerst. */
    fun find(data: AppData, exercise: Exercise, gear: Set<Gear>, taken: Set<String>): List<Exercise> {
        val muscle = exercise.primary.firstOrNull() ?: return emptyList()
        val options = data.allExercises().filter { it.id != exercise.id && it.id !in taken && it.id !in HiitMoves.hiitOnly && it.possibleWith(gear) }
        val move = exercise.move
        val same = if (move == null) {
            options.filter { muscle in it.primary && it.move != Move.GANZKOERPER }
        } else {
            options.filter { it.move == move && (muscle in it.primary || muscle in it.secondary) }
        }
        val near = related[move].orEmpty().flatMap { r ->
            ranked(data, exercise, options.filter { it.move == r && (muscle in it.primary || muscle in it.secondary) })
        }
        return ranked(data, exercise, same) + near
    }

    private fun ranked(data: AppData, exercise: Exercise, options: List<Exercise>): List<Exercise> {
        val word = exercise.name.substringBefore(' ')
        val order = options.associate { it.id to position(it) }
        return options.sortedWith(
            compareBy(
                { score(exercise, it, word) },
                { if (Rules.past(data, it.id).isEmpty()) 1 else 0 },
                { order.getValue(it.id) },
            ),
        )
    }

    private fun position(exercise: Exercise) = Catalog.all.indexOfFirst { it.id == exercise.id }

    /** Kleiner ist besser. */
    private fun score(exercise: Exercise, other: Exercise, word: String): Int {
        var score = when (other.equipment) {
            Equipment.KOERPERGEWICHT -> if (exercise.bodyweight) 0 else 6
            Equipment.BAND -> if (exercise.equipment == Equipment.BAND) 0 else 9
            else -> if (exercise.bodyweight) 3 else 0
        }
        // "Bankdrücken Kurzhantel" ist näher an "Bankdrücken" als eine andere Übung für die Brust.
        if (other.name.substringBefore(' ') != word) score += 2
        if (exercise.primary.first() !in other.primary) score += 2
        if (other.main != exercise.main) score += 1
        if (other.timed != exercise.timed) score += 20
        return score
    }

    /** Sätze und Bereich des Ersatzes. */
    fun adapt(item: PlanItem, from: Exercise, to: Exercise): PlanItem {
        val (min, max) = when {
            to.timed != from.timed -> if (to.timed) 30 to 60 else 10 to 15
            to.timed || from.weightOptional || !to.weightOptional -> item.repMin to item.repMax
            else -> ownRange[to.id] ?: if (item.repMax < 12) 12 to 20 else item.repMin to item.repMax
        }
        return item.copy(exerciseId = to.id, repMin = min, repMax = max, useTip = false)
    }
}
