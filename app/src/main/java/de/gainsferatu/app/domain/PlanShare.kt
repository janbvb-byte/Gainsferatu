package de.gainsferatu.app.domain

import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Running
import de.gainsferatu.app.data.SessionKind
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Was Nomnomicron vom Training erfährt. Das Format wird nur ergänzt, damit beide Apps in jeder Version zueinander passen. */
@Serializable
data class SharedPlan(
    val plan: String? = null,
    /** Namen der Trainingstage in ihrer Reihenfolge. Feste Wochentage hat ein Plan nicht. */
    val days: List<String> = emptyList(),
    /** Der nächste Tag, der noch nicht begonnen ist. */
    val next: Int = 0,
    /** Montage der Deload-Wochen als Epoch-Tag, ab dieser Woche. */
    val deloadWeeks: List<Long> = emptyList(),
    /** Name der Einheit, die gerade läuft. */
    val running: String? = null,
    val done: List<SharedSession> = emptyList(),
)

@Serializable
data class SharedSession(val day: Long, val title: String, val strength: Boolean, val kcal: Int? = null)

object PlanShare {
    private const val HISTORY_DAYS = 28L
    private const val WEEKS_AHEAD = 8L

    fun of(data: AppData, running: Running, today: LocalDate): SharedPlan {
        val plan = data.standardPlan?.takeIf { it.days.isNotEmpty() }
        val live = running.session
        val liveDay = plan?.days?.indexOfFirst { it.id == live?.dayId } ?: -1
        val monday = Rules.monday(today)
        val first = today.minusDays(HISTORY_DAYS)
        return SharedPlan(
            plan = plan?.name,
            days = plan?.days.orEmpty().map { it.name },
            next = when {
                plan == null -> 0
                liveDay >= 0 -> (liveDay + 1) % plan.days.size
                else -> plan.nextDay.coerceIn(plan.days.indices)
            },
            deloadWeeks = plan?.let { p -> (0..WEEKS_AHEAD).map(monday::plusWeeks).filter { Rules.isDeloadWeek(p, it) }.map(LocalDate::toEpochDay) }.orEmpty(),
            running = live?.title ?: (running.hiit?.activity ?: running.live?.activity)?.let { data.activity(it).name },
            // Aufzeichnungen der Uhr fehlen hier, die liest Nomnomicron selbst aus Health Connect.
            done = data.sessions.filter { !it.skipped && it.kind != SessionKind.UHR && Rules.date(it.startedAt) >= first }
                .sortedBy { it.startedAt }
                .map { SharedSession(Rules.date(it.startedAt).toEpochDay(), it.title, Activities.of(it).id == Activities.STRENGTH, it.kcal) },
        )
    }
}
