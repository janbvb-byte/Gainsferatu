package de.gainsferatu.app.domain

import de.gainsferatu.app.data.ActiveItem
import de.gainsferatu.app.data.ActiveSession
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.SetState
import de.gainsferatu.app.ui.setText
import de.gainsferatu.link.WatchExercise
import de.gainsferatu.link.WatchSet
import de.gainsferatu.link.WatchTraining
import de.gainsferatu.link.WatchWarmup

/** Das laufende Training, so wie es die Uhr zeigt. */
object WatchView {
    fun of(data: AppData, s: ActiveSession): WatchTraining {
        val item = target(s)
        return WatchTraining(
            session = s.id,
            title = s.title,
            startedAt = s.startedAt + s.pausedTotal,
            pausedAt = s.pausedAt,
            exercises = s.items.filter { !it.replaced }.map { a ->
                val counted = a.sets.filter { it.kind != SetKind.AUFWAERMEN }
                WatchExercise(
                    item = a.id,
                    exercise = a.exerciseId,
                    name = data.exercise(a.exerciseId).name,
                    done = counted.count { it.state == SetState.FERTIG || it.state == SetState.FEHLVERSUCH },
                    total = counted.size,
                    finished = a.done,
                    skipped = a.skipped,
                )
            },
            set = item?.let { set(data, it) },
            restStartedAt = s.restStartedAt,
            restEndsAt = s.restEndsAt,
            warmup = s.warmup?.let { WatchWarmup(it.startedAt != null, data.settings.warmupMin, data.settings.warmupKind.label, data.settings.warmupSeconds) },
        )
    }

    /** Die gewählte Übung, oder die nächste offene, falls die gewählte schon fertig ist. */
    private fun target(s: ActiveSession): ActiveItem? =
        s.items.indices.map { s.items[(s.current + it) % s.items.size] }.firstOrNull { !it.done }

    private fun set(data: AppData, a: ActiveItem): WatchSet {
        val exercise = data.exercise(a.exerciseId)
        val index = a.openIndex
        val set = a.sets[index]
        return WatchSet(
            item = a.id,
            index = index,
            label = a.setLabel(index) + if (set.kind == SetKind.ARBEIT) " von ${a.workCount}" else "",
            kg = set.kg,
            reps = set.reps,
            kgStep = data.settings.incUpper.coerceAtLeast(0.25),
            repStep = if (exercise.timed) 5 else 1,
            kgUnit = exercise.kgEntry,
            repUnit = exercise.repEntry,
            band = set.band?.label,
            text = setText(exercise, set.kg, set.reps, set.band),
        )
    }
}
