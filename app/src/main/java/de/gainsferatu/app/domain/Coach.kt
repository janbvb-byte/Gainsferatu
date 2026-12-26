package de.gainsferatu.app.domain

import de.gainsferatu.app.data.ActiveItem
import de.gainsferatu.app.data.ActiveSession
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Band
import de.gainsferatu.app.data.CoachLevel
import de.gainsferatu.app.data.CoachMemory
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.Gear
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.Move
import de.gainsferatu.app.data.Muscle
import de.gainsferatu.app.data.Place
import de.gainsferatu.app.data.Say
import de.gainsferatu.app.data.SayKind
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.SetState
import de.gainsferatu.app.data.move
import de.gainsferatu.app.data.possibleWith
import de.gainsferatu.app.ui.kgText
import de.gainsferatu.app.ui.oneDigit
import de.gainsferatu.app.ui.setText
import java.time.LocalDate

/** Aussage plus fortgeschriebenes Gedächtnis, damit sich Sprüche und Lob nicht wiederholen. */
data class Spoken(val say: Say, val memory: CoachMemory)

/** Was Gainsferatu sagt und wann. Reihenfolge: Hilfe, Bestwert, Vorschlag, Lob, Tipp. */
object Coach {
    enum class Joke(val lines: List<String>) {
        BESTWERT(
            listOf(
                "Dein Sarg braucht Übergröße.",
                "Sogar mein Schatten ist beeindruckt.",
                "Dafür stehe ich gern vor Mitternacht auf.",
                "Das Schlosstor hebst du nächste Woche aus.",
            ),
        ),
        LOB(listOf("Blutrünstig sauber.", "Die Hantel hat jetzt Angst vor dir.", "Selbst die Fledermäuse klatschen.")),
        HILFE(
            listOf(
                "Ich hatte auch mal ein schlechtes Jahrhundert.",
                "Selbst ich stehe nicht jede Nacht gleich gut auf.",
                "Morgen ist auch noch eine Nacht.",
            ),
        ),
        ZUSATZ(listOf("Einer geht noch, die Sonne ist weit weg.", "Nur ein kleiner Biss mehr.")),
        ALTERNATIVE(listOf("Nach 300 Jahren im selben Sarg weiß ich: Abwechslung hilft.")),
        SUPERSATZ(listOf("Zwei auf einen Streich, wie bei mir zum Abendessen.")),
        DELOAD(listOf("Diese Woche wird im Sarg geblieben.", "Auch Untote müssen ruhen.")),
        ORT(listOf("Neues Revier. Gefällt mir.")),
        HOTEL(listOf("Hotel? Hauptsache, die Vorhänge sind dicht.")),
        PAUSE(listOf("Trink was. Ich habe schon.")),
        BEINE(listOf("Lauf ruhig weg. Morgen kannst du es nicht mehr.")),
    }

    private const val DAY = Rules.DAY_MS
    private const val STUCK = 3
    private const val GOOD = "lob"
    private const val BEST = "bestwert"
    private val praise = listOf("Sauber durchgezogen.", "Genau so.", "Das saß.")
    private val best = listOf("Neuer Bestwert!", "Rekord!", "So stark wie nie!")
    private val stations = setOf(Equipment.LANGHANTEL, Equipment.GERAET, Equipment.KABEL)
    private val opposite = listOf(
        Move.CURLS to Move.TRIZEPS,
        Move.DRUECKEN to Move.RUDERN,
        Move.UEBERKOPF to Move.ZIEHEN,
        Move.FLIEGENDE to Move.HINTEN,
        Move.BEINSTRECKEN to Move.BEINBEUGEN,
    )

    // ---- Sprüche ----

    private class Voice(val level: CoachLevel, var memory: CoachMemory) {
        fun next(key: String, lines: List<String>): String {
            val n = memory.used[key] ?: 0
            memory = memory.copy(used = memory.used + (key to n + 1))
            return lines[n % lines.size]
        }

        /** Hängt nur in der Stufe Viel einen Spruch an. Die Aussage steht immer zuerst. */
        fun joke(text: String, joke: Joke): String = if (level == CoachLevel.VIEL) "$text ${next(joke.name, joke.lines)}".trim() else text
    }

    /** Spruch für Seiten, die sich ständig neu zeichnen. Er wechselt täglich statt bei jedem Zeichnen. */
    fun daily(level: CoachLevel, text: String, joke: Joke, day: LocalDate): String =
        if (level != CoachLevel.VIEL) text else "$text ${joke.lines[(day.toEpochDay() % joke.lines.size).toInt()]}"

    fun placeText(level: CoachLevel, place: Place, items: List<ActiveItem>, day: LocalDate): String {
        val swapped = items.count { it.insteadOf != null }
        val gone = items.count { it.impossible }
        val left = items.size - swapped - gone
        val text = when {
            items.isEmpty() -> ""
            swapped == items.size -> "Alles getauscht. Dein Plan bleibt, wie er ist."
            swapped == 0 && gone == 0 -> "Hier geht alles wie im Plan."
            else -> {
                val parts = listOfNotNull(
                    if (swapped > 0) "${count(swapped)} getauscht" else null,
                    if (left > 0) (if (swapped > 0) "$left" else count(left)) + if (left == 1) " bleibt" else " bleiben" else null,
                    if (gone > 0) "$gone ${if (gone == 1) "geht" else "gehen"} hier nicht" else null,
                )
                parts.joinToString(", ") + "."
            }
        }
        return daily(level, text, if (place.id == Place.HOTEL) Joke.HOTEL else Joke.ORT, day).trim()
    }

    private fun count(n: Int) = if (n == 1) "1 Übung" else "$n Übungen"

    // ---- Nach einem Satz ----

    /** [s] ist die Einheit, nachdem der Satz [setIndex] der Übung [itemIndex] abgehakt wurde. */
    fun afterSet(data: AppData, s: ActiveSession, itemIndex: Int, setIndex: Int, now: Long): Spoken? {
        val level = data.settings.coach
        if (level == CoachLevel.GEWICHTE) return null
        val item = s.items[itemIndex]
        val set = item.sets[setIndex]
        if (set.state != SetState.FERTIG || set.kind == SetKind.AUFWAERMEN || set.kind.extra) return null
        val exercise = data.exercise(item.exerciseId)
        val voice = Voice(level, data.coach)
        // Im Dropset geht es sofort weiter, da ist nur Zeit für einen Bestwert.
        if (item.dropping) return record(data, item, setIndex, exercise, voice)?.let { Spoken(it, voice.memory) }
        val say = help(data, s, item, setIndex, exercise, voice)
            ?: record(data, item, setIndex, exercise, voice)
            ?: moreWeight(data, s, item, setIndex, exercise)
            ?: (if (item.done) extra(data, s, itemIndex, exercise, voice, now) else null)
            ?: goodJob(data, s, item, exercise, voice)
            ?: restTip(s, item, voice)
        return say?.let { Spoken(it, voice.memory) }
    }

    private fun help(data: AppData, s: ActiveSession, item: ActiveItem, index: Int, exercise: Exercise, voice: Voice): Say? {
        val set = item.sets[index]
        if (set.kind != SetKind.ARBEIT || s.deload) return null
        val below = set.reps < item.repMin
        if (!below && (set.rpe < 10 || isRecord(data, item, index, exercise))) return null
        val title = if (below) "${set.reps} statt ${item.repMin}, kein Problem." else "Das war dein Limit, stark."
        val done = item.sets.count { it.kind == SetKind.ARBEIT && it.state == SetState.FERTIG } + item.movedSets
        val next = item.sets.getOrNull(index + 1)?.takeIf { it.kind == SetKind.ARBEIT && it.state == SetState.OFFEN }
        val lower = if (next != null && set.kg > 0) lower(set.kg, 0.95, data) else null
        val fact = when {
            next == null -> "Alles gegeben. Erhol dich, dann klappt es nächstes Mal."
            done == 1 -> "Der erste harte Satz steckt schon drin."
            else -> "${numberWord(done)} harte Sätze stecken schon drin."
        }
        return Say(
            SayKind.HILFE, title, voice.joke(if (voice.level == CoachLevel.VIEL && next != null) "" else fact, Joke.HILFE),
            item.id, exercise.id,
            kg = lower?.takeIf { it > 0 && it < next!!.kg },
            moreRest = next != null,
        )
    }

    private fun lower(kg: Double, factor: Double, data: AppData): Double {
        val step = data.settings.roundTo.takeIf { it > 0 } ?: 0.5
        val rounded = Rules.round(kg * factor, step)
        return if (rounded >= kg) (kg - step).coerceAtLeast(0.0) else rounded
    }

    /** Größtes 1RM oder, ohne Gewicht, die meisten Wiederholungen vor diesem Satz. */
    private fun previousBest(data: AppData, item: ActiveItem, index: Int, exercise: Exercise, reps: Boolean): Double? {
        val old = Rules.past(data, exercise.id).map { it.log }
        val today = item.sets.take(index).filter { it.state == SetState.FERTIG && (it.kind == SetKind.ARBEIT || it.kind == SetKind.VERSUCH) }
        if (reps) {
            val before = old.flatMap { it.sets }.filter { !it.failed && it.kind != SetKind.AUFWAERMEN && !it.kind.extra && it.kg <= 0 && it.band == item.sets[index].band }
            val best = before.maxOfOrNull { it.reps } ?: return null
            return maxOf(best, today.maxOfOrNull { it.reps } ?: 0).toDouble()
        }
        val best = old.mapNotNull(Rules::bestMax).maxOrNull() ?: return null
        return maxOf(best, today.mapNotNull { Rules.oneRepMax(it.kg, it.reps) }.maxOrNull() ?: 0.0)
    }

    private fun isRecord(data: AppData, item: ActiveItem, index: Int, exercise: Exercise): Boolean = gain(data, item, index, exercise) != null

    private fun gain(data: AppData, item: ActiveItem, index: Int, exercise: Exercise): Double? {
        val set = item.sets[index]
        val reps = set.kg <= 0
        if (exercise.timed && !reps) return null
        val value = if (reps) set.reps.toDouble() else Rules.oneRepMax(set.kg, set.reps) ?: return null
        val before = previousBest(data, item, index, exercise, reps) ?: return null
        return (value - before).takeIf { it >= if (reps) 1.0 else 0.05 }
    }

    private fun record(data: AppData, item: ActiveItem, index: Int, exercise: Exercise, voice: Voice): Say? {
        val more = gain(data, item, index, exercise) ?: return null
        val set = item.sets[index]
        val rm = data.settings.repMax
        val fact = if (set.kg <= 0) "${set.reps} ${exercise.repUnit}" else "${rm.label} ${oneDigit(rm.of(Rules.oneRepMax(set.kg, set.reps)!!))}"
        val text = when {
            voice.level == CoachLevel.VIEL -> voice.joke("$fact.", Joke.BESTWERT)
            set.kg <= 0 -> "$fact, das sind ${more.toInt()} mehr."
            else -> "$fact, das sind ${oneDigit(rm.of(more))} kg mehr."
        }
        return Say(SayKind.BESTWERT, voice.next(BEST, best), text, item.id, exercise.id)
    }

    /** Der Satz war viel zu leicht. */
    private fun moreWeight(data: AppData, s: ActiveSession, item: ActiveItem, index: Int, exercise: Exercise): Say? {
        val set = item.sets[index]
        val next = item.sets.getOrNull(index + 1) ?: return null
        if (data.settings.coach < CoachLevel.NORMAL || s.deload || tired(s) || set.kind != SetKind.ARBEIT || next.kind != SetKind.ARBEIT || next.state != SetState.OFFEN) return null
        if (set.kg <= 0 || set.rpe > 6 || set.reps < item.repMax) return null
        val kg = set.kg + if (exercise.lowerBody) data.settings.incLower else data.settings.incUpper
        if (next.kg >= kg) return null
        return Say(SayKind.MEHR, "Das ging leicht.", "${set.reps} Wdh. und noch Luft.", item.id, exercise.id, kg = kg)
    }

    private fun goodJob(data: AppData, s: ActiveSession, item: ActiveItem, exercise: Exercise, voice: Voice): Say? {
        if (voice.level < CoachLevel.NORMAL || !item.done || item.maxGoal != null) return null
        val sets = item.sets.filter { it.kind == SetKind.ARBEIT }
        if (sets.size < 2 || sets.any { it.state != SetState.FERTIG || it.reps < item.repMin }) return null
        val all = "Alle ${sets.size} Sätze"
        val text = when {
            s.deload -> "$all erledigt."
            sets.all { it.reps >= item.repMax && it.rpe <= 9 } && sets.first().kg > 0 -> {
                val step = if (exercise.lowerBody) data.settings.incLower else data.settings.incUpper
                "$all am oberen Ende. Nächstes Mal ${kgText(sets.first().kg + step)} kg."
            }
            else -> "$all im Bereich."
        }
        return Say(SayKind.LOB, voice.next(GOOD, praise), voice.joke(text, Joke.LOB), item.id, exercise.id)
    }

    /** Einmal je Einheit, nach dem ersten Satz. */
    private fun restTip(s: ActiveSession, item: ActiveItem, voice: Voice): Say? {
        if (voice.level != CoachLevel.VIEL || s.items.sumOf { i -> i.sets.count { it.state == SetState.FERTIG && it.kind == SetKind.ARBEIT } } != 1) return null
        return Say(SayKind.TIPP, "Der erste Satz steht.", voice.joke("", Joke.PAUSE), item.id, item.exerciseId)
    }

    // ---- Vorschläge ----

    private fun tired(s: ActiveSession) = (s.recovery ?: 5) <= 2

    private fun allowed(data: AppData, s: ActiveSession) =
        !s.deload && !tired(s) && s.proposals < data.settings.coach.proposals

    /** Abgelehntes kommt frühestens nach zwei Wochen wieder, eine Alternative höchstens alle vier. */
    private fun rested(data: AppData, kind: SayKind, exerciseId: String, now: Long): Boolean {
        val last = data.coach.events.filter { it.kind == kind && it.exerciseId == exerciseId }.maxByOrNull { it.at } ?: return true
        val days = when {
            kind == SayKind.ALTERNATIVE -> 28
            kind != SayKind.SUPERSATZ && last.accepted == true -> 6
            else -> 14
        }
        return now - last.at >= days * DAY
    }

    /** Was am Ort der laufenden Einheit da ist. */
    fun gear(data: AppData, s: ActiveSession): Set<Gear> {
        s.place?.let { return it.gear }
        val plan = data.plans.firstOrNull { it.id == s.planId } ?: return Gear.entries.toSet()
        return data.planPlace(plan, plan.days.firstOrNull { it.id == s.dayId }).gear
    }

    /** Vor dem ersten Satz einer Übung: eine Alternative oder ein Supersatz. */
    fun beforeExercise(data: AppData, s: ActiveSession, itemIndex: Int, now: Long): Spoken? {
        val item = s.items.getOrNull(itemIndex) ?: return null
        // Schmerzen gehen vor, in jeder Stufe.
        if (item.untouched && !item.replaced && NextTime.hurt(data, item.exerciseId)) {
            return Spoken(Say(SayKind.TIPP, "Letztes Mal hat es hier wehgetan.", "Fang leichter an oder tausch die Übung.", item.id, item.exerciseId), data.coach)
        }
        if (!allowed(data, s) || !item.untouched || item.maxGoal != null || item.replaced) return null
        if (s.supersetOf(itemIndex).let { it.first != it.last }) return null
        val voice = Voice(data.settings.coach, data.coach)
        val say = alternative(data, s, item, voice, now) ?: superset(data, s, itemIndex, voice, now)
        return say?.let { Spoken(it, voice.memory) }
    }

    /** Steht die Übung seit drei Einheiten auf der Stelle? */
    fun stuck(data: AppData, exerciseId: String): Boolean {
        val logs = Rules.normalPast(data, exerciseId).take(STUCK).map { it.log }
        if (logs.size < STUCK) return false
        fun value(log: LoggedExercise): Double =
            if (log.workSets.all { it.kg <= 0 }) log.workSets.maxOf { it.reps + (it.band?.ordinal ?: 0) * 100.0 } else Rules.bestMax(log) ?: log.workSets.maxOf { it.kg * (100 + it.reps) }
        val oldest = value(logs.last())
        return logs.dropLast(1).all { value(it) <= oldest + 0.01 }
    }

    private fun alternative(data: AppData, s: ActiveSession, item: ActiveItem, voice: Voice, now: Long): Say? {
        if (item.insteadOf != null || !rested(data, SayKind.ALTERNATIVE, item.exerciseId, now) || !stuck(data, item.exerciseId)) return null
        val exercise = data.exercise(item.exerciseId)
        val options = Alternatives.find(data, exercise, gear(data, s), s.items.map { it.exerciseId }.toSet())
            .filter { it.move == exercise.move && it.timed == exercise.timed && exercise.primary.first() in it.primary }
        // Ein neuer Reiz ist eine andere Übung, nicht dieselbe mit einem anderen Gerät.
        val other = options.firstOrNull { it.name.commonPrefixWith(exercise.name).length < 6 } ?: options.firstOrNull() ?: return null
        return Say(
            SayKind.ALTERNATIVE, "Mal ${other.name}?",
            voice.joke("${exercise.name} steht seit $STUCK Einheiten. Gleiche Muskeln, neuer Reiz.", Joke.ALTERNATIVE),
            item.id, exercise.id, otherId = other.id,
        )
    }

    private fun superset(data: AppData, s: ActiveSession, index: Int, voice: Voice, now: Long): Say? {
        val item = s.items[index]
        if (!rested(data, SayKind.SUPERSATZ, item.exerciseId, now) || item.workCount < 2) return null
        val exercise = data.exercise(item.exerciseId)
        val move = exercise.move ?: return null
        val wanted = opposite.mapNotNull { (a, b) -> if (a == move) b else if (b == move) a else null }
        val partnerIndex = (index + 1..s.items.lastIndex).firstOrNull { i ->
            val p = s.items[i]
            val other = data.exercise(p.exerciseId)
            other.move in wanted && p.untouched && p.maxGoal == null && !p.replaced && p.workCount >= 2 &&
                s.supersetOf(i).let { it.first == it.last } &&
                // Zwei Stationen gleichzeitig zu belegen geht im Studio selten gut.
                !(exercise.equipment in stations && other.equipment in stations)
        } ?: return null
        val partner = s.items[partnerIndex]
        val minutes = (minOf(item.workCount, partner.workCount) * minOf(item.restSec, partner.restSec) + 30) / 60
        if (minutes < 1) return null
        val names = "${shortName(exercise)} und ${shortName(data.exercise(partner.exerciseId))} im Wechsel."
        return Say(
            SayKind.SUPERSATZ, "Als Supersatz?",
            voice.joke("$names Spart etwa ${if (minutes == 1) "1 Minute" else "$minutes Minuten"}.", Joke.SUPERSATZ),
            item.id, exercise.id, otherId = partner.exerciseId, partnerItemId = partner.id,
        )
    }

    private fun shortName(exercise: Exercise) = exercise.name.substringBefore(" am ").substringBefore(" Kurzhantel")

    private fun extra(data: AppData, s: ActiveSession, index: Int, exercise: Exercise, voice: Voice, now: Long): Say? {
        val item = s.items[index]
        val sets = item.sets.filter { it.kind == SetKind.ARBEIT }
        if (!allowed(data, s) || exercise.timed || item.maxGoal != null || item.replaced || sets.size < 2) return null
        if (s.supersetOf(index).let { it.first != it.last }) return null
        if (sets.any { it.state != SetState.FERTIG || it.reps < item.repMin } || sets.last().rpe > 8) return null
        if (item.sets.any { it.kind.extra } || weekSets(data, s, exercise, now) >= WeekAdvice.MANY_SETS) return null
        val before = data.coach.events.any { it.kind == SayKind.ZUSATZSATZ && it.exerciseId == exercise.id }
        return (if (before) extraExercise(data, s, item, exercise, voice, now) else null) ?: extraSet(data, item, exercise, voice, now)
    }

    /** Sätze dieser Woche für den Hauptmuskel, die laufende Einheit eingeschlossen. Helfer zählen halb. */
    private fun weekSets(data: AppData, s: ActiveSession, exercise: Exercise, now: Long): Double {
        val muscle = exercise.primary.first()
        val before = TrainingStats.muscleSets(data, Rules.weekSessions(data, Rules.monday(Rules.date(now))))[muscle] ?: 0.0
        return before + s.items.sumOf { i ->
            TrainingStats.share(data.exercise(i.exerciseId), muscle) * i.sets.count { it.kind != SetKind.AUFWAERMEN && it.state == SetState.FERTIG }
        }
    }

    private fun extraSet(data: AppData, item: ActiveItem, exercise: Exercise, voice: Voice, now: Long): Say? {
        if (!rested(data, SayKind.ZUSATZSATZ, exercise.id, now)) return null
        val last = item.sets.last { it.kind == SetKind.ARBEIT }
        val kg = if (last.kg > 0) lower(last.kg, 0.8, data) else 0.0
        val reps = if (last.kg > 0) item.repMax.coerceIn(8, 10) else (last.reps * 0.7).toInt().coerceAtLeast(3)
        val hint = hint(exercise)
        val what = setText(exercise, kg, reps)
        return Say(
            SayKind.ZUSATZSATZ, "Noch ein Satz?", voice.joke("$what, ${hint.replaceFirstChar { it.lowercase() }}.", Joke.ZUSATZ),
            item.id, exercise.id, kg = kg, reps = reps, hint = hint,
        )
    }

    private fun hint(exercise: Exercise): String = when (exercise.move) {
        Move.DRUECKEN, Move.UEBERKOPF, Move.KNIEBEUGE, Move.WADEN -> "Unten 2 Sekunden halten"
        Move.RUDERN, Move.ZIEHEN -> "Am Körper 2 Sekunden halten"
        Move.HEBEN, Move.HINTEN, Move.SHRUGS, Move.CURLS, Move.HUEFTE -> "Oben 2 Sekunden halten"
        else -> "3 Sekunden lang ablassen"
    }

    /** Ein einzelner Satz einer anderen Übung für denselben Muskel. */
    private fun extraExercise(data: AppData, s: ActiveSession, item: ActiveItem, exercise: Exercise, voice: Voice, now: Long): Say? {
        if (!rested(data, SayKind.ZUSATZUEBUNG, exercise.id, now)) return null
        val muscle: Muscle = exercise.primary.first()
        val taken = s.items.map { it.exerciseId }.toSet()
        val gear = gear(data, s)
        val other = data.allExercises()
            .filter { it.id !in taken && !it.main && !it.timed && it.primary.first() == muscle && it.move != null && it.move != Move.GANZKOERPER && it.possibleWith(gear) }
            .sortedWith(compareBy({ if (it.move == exercise.move) 1 else 0 }, { if (it.weightOptional) 1 else 0 }, { if (Rules.past(data, it.id).isEmpty()) 0 else 1 }))
            .firstOrNull() ?: return null
        return Say(
            SayKind.ZUSATZUEBUNG, "Ein Satz ${other.name}?", voice.joke("Zum Ausklang, etwa 12 Wdh. und leicht.", Joke.ZUSATZ),
            item.id, exercise.id, otherId = other.id, reps = 12, hint = "Leicht und sauber",
        )
    }

    // ---- Nach der Einheit ----

    /** Kurzes Fazit im Abschluss. */
    fun summary(data: AppData, session: Session): String {
        val level = data.settings.coach
        if (level < CoachLevel.NORMAL) return "Gut gemacht. Alles gespeichert."
        val day = Rules.date(session.startedAt)
        val weeks = streak(data, day)
        val sets = session.exercises.sumOf { e -> e.sets.count { it.kind != SetKind.AUFWAERMEN && !it.failed } }
        val legs = session.exercises.count { data.exercise(it.exerciseId).lowerBody } * 2 > session.exercises.size
        val text = when {
            session.kind != SessionKind.KRAFT -> "Gut gemacht."
            weeks >= 3 -> "$weeks Wochen in Folge trainiert. Stark."
            sets == 1 -> "1 Satz geschafft."
            else -> "$sets Sätze geschafft. Stark."
        }
        return daily(level, text, if (session.deload) Joke.DELOAD else if (legs) Joke.BEINE else Joke.LOB, day)
    }

    /** Wochen in Folge mit mindestens einer Einheit, bis einschließlich dieser Woche. */
    fun streak(data: AppData, day: LocalDate): Int {
        val weeks = data.sessions.filter { !it.skipped }.map { Rules.monday(Rules.date(it.startedAt)) }.toSet()
        return generateSequence(Rules.monday(day)) { it.minusWeeks(1) }.takeWhile { it in weeks }.count()
    }

    private fun numberWord(n: Int) = listOf("Null", "Ein", "Zwei", "Drei", "Vier", "Fünf", "Sechs").getOrNull(n) ?: "$n"
}
