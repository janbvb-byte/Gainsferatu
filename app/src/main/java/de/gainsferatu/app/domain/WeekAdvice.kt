package de.gainsferatu.app.domain

import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Muscle
import de.gainsferatu.app.data.MuscleGroup
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.PlanItem
import de.gainsferatu.app.ui.kgText
import de.gainsferatu.app.ui.setText
import java.time.LocalDate
import kotlin.math.roundToInt

enum class AdviceKind(val label: String) {
    DELOAD("Deload"),
    REDUZIEREN("Reduzieren"),
    STEIGERN("Steigern"),
    HALTEN("Halten"),
}

/** Eine Empfehlung für die nächste Woche. */
data class Advice(
    val kind: AdviceKind,
    val title: String,
    val change: String,
    val reason: String,
    val exerciseId: String? = null,
    val group: MuscleGroup? = null,
    val sets: Int = 0,
    /** Falsch, wenn es nichts zu ändern gibt, zum Beispiel beim Halten. */
    val applicable: Boolean = true,
    val applied: Boolean = false,
)

object WeekAdvice {
    private const val RECENT_DAYS = 21L
    const val FEW_SETS = 10
    const val MANY_SETS = 20
    private const val STEP = 2

    fun forNextWeek(data: AppData, plan: Plan, now: Long): List<Advice> {
        val today = Rules.date(now)
        val ids = plan.days.flatMap { it.items }.map { it.exerciseId }.distinct()
        val recent = ids.associateWith { Rules.normalPast(data, it) }
            .filterValues { p -> p.isNotEmpty() && now - p.first().session.startedAt < RECENT_DAYS * Rules.DAY_MS }
        if (recent.isEmpty()) return emptyList()
        return (listOfNotNull(deload(data, plan, today, now)) + exercises(data, plan, recent) + volume(data, plan)).sortedBy { it.kind }
    }

    private fun deload(data: AppData, plan: Plan, today: LocalDate, now: Long): Advice? {
        if (plan.cycleStart != null && Rules.weekIndex(plan, today) == plan.loadWeeks - 1) {
            return Advice(AdviceKind.DELOAD, "Deload-Woche", "leichter", "${plan.loadWeeks} harte Wochen sind voll.", applicable = false)
        }
        val hint = Rules.deloadHint(data, plan, now) ?: return null
        return Advice(AdviceKind.DELOAD, "Deload vorziehen", "nächste Woche", hint.reasons.joinToString(" "))
    }

    private fun exercises(data: AppData, plan: Plan, recent: Map<String, List<Past>>): List<Advice> = recent.mapNotNull { (id, past) ->
        val item = plan.days.flatMap { it.items }.first { it.exerciseId == id }
        val exercise = data.exercise(id)
        val last = past.first().log.workSets.first()
        val tip = Rules.suggest(exercise, item.repMin, item.repMax, 0, past, data.settings) ?: return@mapNotNull null
        val kind = when {
            tip.kg < last.kg -> AdviceKind.REDUZIEREN
            tip.kg > last.kg || tip.reps > last.reps || tip.band != last.band -> AdviceKind.STEIGERN
            else -> AdviceKind.HALTEN
        }
        val change = when {
            kind == AdviceKind.HALTEN -> setText(exercise, last.kg, last.reps, last.band)
            tip.band != null && tip.band != last.band -> "Band ${last.band?.label} → ${tip.band.label}"
            tip.kg != last.kg -> "${kgText(last.kg)} → ${kgText(tip.kg)} kg"
            else -> "${last.reps} → ${tip.reps} ${exercise.repUnit}"
        }
        Advice(kind, exercise.name, change, tip.reason, exerciseId = id, applicable = kind != AdviceKind.HALTEN, applied = item.useTip)
    }

    /**
     * Vergleicht die Sätze eines ganzen Plandurchgangs mit dem üblichen Rahmen von 10 bis 20 Sätzen. Helfer zählen halb.
     * Zu wenig ist es erst, wenn die ganze Gruppe unter 10 bleibt, zu viel, wenn ein einzelner Muskel über 20 kommt.
     */
    private fun volume(data: AppData, plan: Plan): List<Advice> {
        val items = plan.days.flatMap { it.items }.map { data.exercise(it.exerciseId) to it.sets }
        return MuscleGroup.entries.filter { group -> items.any { (e, _) -> e.primary.any { it.group == group } } }.mapNotNull { group ->
            val few = items.sumOf { (e, n) -> Rules.groupShare(e, group) * n }.roundToInt()
            val many = Muscle.entries.filter { it.group == group }.maxOf { m -> items.sumOf { (e, n) -> TrainingStats.share(e, m) * n } }.roundToInt()
            when {
                few < FEW_SETS -> minOf(STEP, FEW_SETS - few).let {
                    Advice(AdviceKind.STEIGERN, group.label, sets(it, "mehr"), "Dein Plan hat nur ${sets(few)}. Ab etwa $FEW_SETS wächst mehr.", group = group, sets = it)
                }
                many > MANY_SETS -> minOf(STEP, many - MANY_SETS).let {
                    Advice(AdviceKind.REDUZIEREN, group.label, sets(it, "weniger"), "Dein Plan hat ${sets(many)}. Mehr als $MANY_SETS bringen kaum noch etwas.", group = group, sets = -it)
                }
                else -> null
            }
        }
    }

    private fun sets(n: Int, more: String = "") = "$n ${if (n == 1) "Satz" else "Sätze"} $more".trim()

    private fun hits(data: AppData, item: PlanItem, group: MuscleGroup) = data.exercise(item.exerciseId).primary.any { it.group == group }

    fun apply(data: AppData, plan: Plan, chosen: List<Advice>, today: LocalDate): Plan {
        val tips = chosen.mapNotNull { it.exerciseId }.toSet()
        var days = plan.days.map { d -> d.copy(items = d.items.map { if (it.exerciseId in tips) it.copy(useTip = true) else it }) }
        chosen.filter { it.group != null }.forEach { a ->
            repeat(kotlin.math.abs(a.sets)) {
                val items = days.flatMap { it.items }.filter { hits(data, it, a.group!!) }
                val target = if (a.sets > 0) items.minByOrNull { it.sets } else items.filter { it.sets > 1 }.maxByOrNull { it.sets }
                val change = if (a.sets > 0) 1 else -1
                days = days.map { d -> d.copy(items = d.items.map { if (it.id == target?.id) it.copy(sets = it.sets + change) else it }) }
            }
        }
        val changed = plan.copy(days = days)
        // Der Deload beginnt nächste Woche, also ist diese Woche die letzte harte.
        val early = chosen.any { it.kind == AdviceKind.DELOAD && it.applicable }
        return if (early) Rules.withWeek(changed, plan.loadWeeks - 1, today) else changed
    }
}
