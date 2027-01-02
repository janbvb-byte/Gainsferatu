package de.gainsferatu.app.data

import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

enum class MuscleGroup(val label: String) {
    RUECKEN("Rücken"),
    BRUST("Brust"),
    SCHULTERN("Schultern"),
    ARME("Arme"),
    BEINE("Beine"),
    BAUCH("Bauch"),
}

enum class Muscle(val label: String, val group: MuscleGroup) {
    BRUST("Brust", MuscleGroup.BRUST),
    SCHULTER("Schulter", MuscleGroup.SCHULTERN),
    HINTERE_SCHULTER("Hintere Schulter", MuscleGroup.SCHULTERN),
    NACKEN("Nacken", MuscleGroup.RUECKEN),
    LAT("Oberer Rücken", MuscleGroup.RUECKEN),
    UNTERER_RUECKEN("Unterer Rücken", MuscleGroup.RUECKEN),
    BIZEPS("Bizeps", MuscleGroup.ARME),
    TRIZEPS("Trizeps", MuscleGroup.ARME),
    UNTERARM("Unterarm", MuscleGroup.ARME),
    BAUCH("Bauch", MuscleGroup.BAUCH),
    SCHRAEGER_BAUCH("Seitlicher Bauch", MuscleGroup.BAUCH),
    QUADRIZEPS("Vorderer Oberschenkel", MuscleGroup.BEINE),
    BEINBEUGER("Hinterer Oberschenkel", MuscleGroup.BEINE),
    GESAESS("Gesäß", MuscleGroup.BEINE),
    WADEN("Waden", MuscleGroup.BEINE),
}

enum class Equipment(val label: String) {
    LANGHANTEL("Langhantel"),
    KURZHANTEL("Kurzhantel"),
    KETTLEBELL("Kettlebell"),
    GERAET("Gerät"),
    KABEL("Kabel"),
    KOERPERGEWICHT("Körpergewicht"),
    BAND("Widerstandsband"),
}

/** Was eine eingetragene Zahl bedeutet und wie oft sie deshalb zum bewegten Gewicht zählt. */
enum class Load(val label: String, val times: Int, val perWeight: Boolean = false, val perSide: Boolean = false) {
    GESAMT("Alles zusammen", 1),
    HANTEL("Je Hantel", 2, perWeight = true),
    SEITE("Je Seite", 2, perSide = true),
    HANTEL_SEITE("Je Hantel und Seite", 4, perWeight = true, perSide = true),
}

@Serializable
data class Exercise(
    val id: String,
    val name: String,
    val equipment: Equipment,
    val primary: List<Muscle>,
    val secondary: List<Muscle> = emptyList(),
    val steps: List<String> = emptyList(),
    val mistakes: List<String> = emptyList(),
    /** Mehrgelenkige Hauptübung, zählt für die Deload-Erkennung. */
    val main: Boolean = false,
    /** Liegt bei einem Fehlversuch eine Last über dem Körper? Dann gibt es den Sicherungshinweis. */
    val spotter: Boolean = false,
    /** Wird in Sekunden statt Wiederholungen gezählt, zum Beispiel Unterarmstütz. */
    val timed: Boolean = false,
    /** Kniebeugen und Kreuzheben haben einen höheren Energiewert. */
    val heavyLegs: Boolean = false,
    val custom: Boolean = false,
    /** Nur bei eigenen Übungen selbst gewählt, sonst ergibt es sich in [load]. */
    val ownLoad: Load? = null,
) {
    val lowerBody: Boolean get() = primary.firstOrNull()?.group == MuscleGroup.BEINE
    val bodyweight: Boolean get() = equipment == Equipment.KOERPERGEWICHT

    /** Bänder haben meist keine Kiloangabe, dann zählen nur die Wiederholungen. */
    val weightOptional: Boolean get() = bodyweight || equipment == Equipment.BAND
    val repUnit: String get() = if (timed) "Sek." else "Wdh."

    /** Einheiten beim Eintragen. Sie sagen dazu, ob eine Hantel oder eine Seite gemeint ist. */
    val kgEntry: String get() = if (bodyweight) "kg extra" else if (load.perWeight) "kg je Hantel" else "kg"
    val repEntry: String get() = if (load.perSide) "$repUnit je Seite" else repUnit
}

@Serializable
data class PlanItem(
    val id: String = newId(),
    val exerciseId: String,
    val sets: Int = 3,
    val repMin: Int = 8,
    val repMax: Int = 12,
    /** Gilt nur mit [ownRest], sonst zählen die Einstellungen für Grund- und Isolationsübungen. */
    val restSec: Int = 120,
    /** Für diese Übung selbst gewählt. Bis 0.9.0 gab es das Feld nicht, dann verrät es der Wert: Diese vier hat die App vergeben. */
    val ownRest: Boolean = restSec !in setOf(60, 75, 90, 120, 150, 180),
    /** Die Empfehlung für diese Woche ist übernommen: Beim nächsten Mal ist gleich der Vorschlag vorausgefüllt. */
    val useTip: Boolean = false,
    /** Supersatz: Die Sätze wechseln sich mit der nächsten Übung ab, Pause ist erst nach der letzten. */
    val superset: Boolean = false,
) {
    val reps: String get() = repRange(repMin, repMax)
}

/** "8–10" oder bei fester Vorgabe nur "8". */
fun repRange(min: Int, max: Int): String = if (min == max) "$min" else "$min–$max"

@Serializable
data class PlanDay(
    val id: String = newId(),
    val name: String,
    val items: List<PlanItem> = emptyList(),
    /** Nur gesetzt, wenn dieser Tag woanders stattfindet als der übrige Plan. */
    val placeId: String? = null,
)

@Serializable
data class Plan(
    val id: String = newId(),
    val name: String,
    val loadWeeks: Int = 4,
    val days: List<PlanDay> = emptyList(),
    /** Wo der Plan normalerweise stattfindet. */
    val placeId: String = Place.STUDIO,
    val nextDay: Int = 0,
    /** Montag der ersten Zykluswoche als Epoch-Tag. Leer, bis mit dem Plan trainiert wird. */
    val cycleStart: Long? = null,
    /** Bis zu diesem Epoch-Tag erscheint kein vorgezogener Deload-Vorschlag. */
    val deloadSnoozedUntil: Long = 0,
)

/** Woher ein Wert stammt. */
enum class Source(val label: String) {
    MANUELL("Manuell"),
    UHR("Uhr"),
    WAAGE("Waage"),
    HEALTH("Health Connect"),
}

enum class SetKind {
    ARBEIT,
    AUFWAERMEN,
    VERSUCH,

    /** Vorschlag von Gainsferatu nach dem letzten Satz. Zählt zum Wochenvolumen, aber nicht für Bestwerte und Steigerung. */
    ZUSATZ,

    /** Leichterer Satz ohne Pause direkt nach einem Arbeitssatz. Zählt wie [ZUSATZ]. */
    DROP,
    ;

    /** Zählt zum Umfang, aber nicht für Bestwerte. */
    val extra: Boolean get() = this == ZUSATZ || this == DROP
}

/** Bandstärke statt Kilogramm. */
enum class Band(val label: String) { LEICHT("leicht"), MITTEL("mittel"), SCHWER("schwer") }

enum class SetState { OFFEN, FERTIG, AUSGELASSEN, FEHLVERSUCH }

@Serializable
data class LoggedSet(
    val kg: Double,
    val reps: Int,
    val rpe: Int,
    val kind: SetKind = SetKind.ARBEIT,
    val failed: Boolean = false,
    val band: Band? = null,
)

@Serializable
data class LoggedExercise(
    val exerciseId: String,
    val repMin: Int,
    val repMax: Int,
    val sets: List<LoggedSet>,
    val maxAttempt: Boolean = false,
    /** Eigene Notiz aus dieser Einheit. Sie erscheint beim nächsten Mal wieder. */
    val note: String = "",
) {
    val workSets: List<LoggedSet> get() = sets.filter { it.kind == SetKind.ARBEIT && !it.failed }
}

enum class WarmupKind(val label: String) {
    LAUFEN("Laufen"),
    RAD("Fahrradfahren"),
    STEPPER("Stepper"),
    RUDERN("Rudermaschine"),
}

/** Antworten auf die Fragen nach dem Training. Null heißt nicht beantwortet. */
@Serializable
data class Feedback(
    val effort: Effort? = null,
    val energy: Energy? = null,
    val rest: RestFeel? = null,
    /** Leer, wenn nichts wehgetan hat. */
    val pain: List<String>? = null,
) {
    val empty: Boolean get() = effort == null && energy == null && rest == null && pain == null
}

enum class Effort(val label: String) { LEICHT("Zu leicht"), PASST("Passt"), SCHWER("Zu schwer") }

enum class Energy(val label: String) { MUEDE("Müde"), NORMAL("Normal"), VOLL("Voll da") }

enum class RestFeel(val label: String) { KURZ("Zu kurz"), PASST("Passt"), LANG("Zu lang") }

enum class SessionKind {
    KRAFT,
    HIIT,
    LAUF,

    /** Training, das nur die Uhr aufgezeichnet hat. Es hat keine Sätze und zählt deshalb nicht für Steigerung und Deload. */
    UHR,

    /** Selbst aufgezeichnet oder nachgetragen, alles außer Sätzen, HIIT und Laufen. Die Art steht in [Session.activity]. */
    SPORT,
}

@Serializable
data class Session(
    val id: String = newId(),
    val kind: SessionKind = SessionKind.KRAFT,
    val title: String,
    val planId: String? = null,
    val dayId: String? = null,
    val startedAt: Long,
    val durationSec: Long = 0,
    val deload: Boolean = false,
    val skipped: Boolean = false,
    val exercises: List<LoggedExercise> = emptyList(),
    /** Selbst bewertete Erholung vor dem Start, 1 bis 5. */
    val recovery: Int? = null,
    val kcal: Int? = null,
    val distanceKm: Double? = null,
    val rounds: Int? = null,
    /** Bei UHR sind die Kalorien gemessen statt geschätzt. */
    val source: Source = Source.MANUELL,
    val avgPulse: Int? = null,
    val maxPulse: Int? = null,
    /** Aufwärmen vor der ersten Übung. Es steckt schon in [durationSec]. */
    val warmupSec: Int = 0,
    val warmupKind: WarmupKind? = null,
    val feedback: Feedback? = null,
    /** Trainingsart aus [Activities]. Null bei alten Einheiten und solchen von der Uhr, dann zählen [kind] und [title]. */
    val activity: String? = null,
    val intensity: Intensity? = null,
    /** Kalorien von Hand eingetragen. Dann ersetzt sie weder die Rechnung noch die Uhr. */
    val ownKcal: Boolean = false,
    val byHand: Boolean = false,
    val ascentM: Int? = null,
    val descentM: Int? = null,
    val maxAltM: Int? = null,
    val packKg: Double? = null,
    val laneM: Int? = null,
    val laps: Int? = null,
    val climbs: List<Climb> = emptyList(),
    /** Der Weg, siehe TrackCode. */
    val track: String? = null,
    val downhillSec: Long? = null,
    val note: String = "",
    /** Gemachte Übungen eines HIIT in ihrer Reihenfolge, eine je Intervall. */
    val moves: List<String> = emptyList(),
)

@Serializable
data class Measurement(
    val id: String = newId(),
    val at: Long,
    val kg: Double? = null,
    val muscleKg: Double? = null,
    val fatPct: Double? = null,
    val source: Source = Source.MANUELL,
    /** Umfänge in Zentimetern. */
    val belly: Double? = null,
    val chest: Double? = null,
    val arm: Double? = null,
    val thigh: Double? = null,
    val waterPct: Double? = null,
)

/** Tageswerte aus Health Connect. */
@Serializable
data class DayStat(
    val day: Long,
    val steps: Int? = null,
    val kcal: Int? = null,
    /** Grundumsatz für den ganzen Tag. */
    val basal: Int? = null,
    /** Schlaf der Nacht, die an diesem Tag endet. */
    val sleepMin: Int? = null,
    val sleepPulse: Int? = null,
    val vo2max: Double? = null,
)

/** Womit die App Kraft vergleicht: das geschätzte Gewicht für so viele Wiederholungen. */
enum class RepMax(val label: String, private val reps: Int) {
    EINS("1RM", 1),
    FUENF("5RM", 5),
    ZEHN("10RM", 10),
    ;

    /** Umkehrung der Schätzung in Rules.oneRepMax. */
    fun of(oneRepMax: Double): Double = if (reps == 1) oneRepMax else oneRepMax / (1 + reps / 30.0)
}

/** Was die Waage über dich wissen muss, sonst rechnet sie Fett und Muskeln falsch aus. */
@Serializable
data class ScaleProfile(
    /** Geburtstag als Epoch-Tag. */
    val birth: Long,
    val heightCm: Int,
    val male: Boolean,
    /** 1 (gar nicht) bis 5 (täglich mindestens eine Stunde), so zählt die Waage. */
    val activity: Int = 4,
)

@Serializable
data class Settings(
    val incUpper: Double = 2.5,
    val incLower: Double = 5.0,
    val failDropPct: Int = 5,
    val deloadSetsPct: Int = 40,
    val deloadKgPct: Int = 10,
    val roundTo: Double = 2.5,
    val restMain: Int = 150,
    val restIsolation: Int = 90,
    val repMax: RepMax = RepMax.EINS,
    /** Fragen nach dem Training, aus denen Tipps fürs nächste Mal werden. */
    val askAfter: Boolean = true,
    /** Was beim Aufwärmen zuletzt gewählt war. */
    val warmup: Boolean = true,
    val warmupMin: Int = 10,
    /** Genaue Dauer in Sekunden. Bis 1.6.0 gab es nur ganze Minuten, dann ist das Feld leer. */
    val warmupLength: Int? = null,
    val warmupKind: WarmupKind = WarmupKind.LAUFEN,
    val mailButton: Boolean = true,
    /** Wohin der E-Mail-Knopf schreibt. Steht nur hier und nicht im Code, weil die APK öffentlich ist. */
    val mailTo: String = "",
    /** Senkrechte Position des E-Mail-Knopfs, 0 oben bis 1 unten. */
    val mailButtonPos: Float = 0.24f,
    val coach: CoachLevel = CoachLevel.NORMAL,
    /** Hinweis auf fehlende Rechte in Health Connect weggetippt. */
    val accessHintOff: Boolean = false,
    val statSpan: StatSpan = StatSpan.MONATE,
    /** Karten der Statistik in ihrer Reihenfolge. Null, solange nichts geändert ist: Dann gelten die Startkarten. */
    val statCards: List<StatCard>? = null,
    val hiitRounds: Int = 8,
    val hiitWork: Int = 40,
    val hiitRest: Int = 20,
    val hiitHard: Boolean = false,
    val hiitExercises: List<String> = listOf("burpees", "kniebeugensprung", "bergsteiger", "liegestuetz"),
    /** Trainingsart, die der erste Reiter zeigt. */
    val activity: String = Activities.STRENGTH,
    /** Die Statistik zeigt alle Trainings statt der Kraftwerte. */
    val statActivity: Boolean = false,
    /** Klettern am Seil nach der französischen Skala statt UIAA. */
    val frenchGrades: Boolean = false,
    val laneM: Int = 25,
    val packKg: Double = 0.0,
    val scale: ScaleProfile? = null,
) {
    val warmupSeconds: Int get() = warmupLength ?: (warmupMin * 60)
}

@Serializable
data class AppData(
    val plans: List<Plan> = emptyList(),
    val standardPlanId: String? = null,
    val customExercises: List<Exercise> = emptyList(),
    val sessions: List<Session> = emptyList(),
    val measurements: List<Measurement> = emptyList(),
    val settings: Settings = Settings(),
    val days: List<DayStat> = emptyList(),
    /** Gelöschte Einträge aus Health Connect. Sie kommen beim nächsten Abgleich nicht wieder. */
    val ignoredImports: Set<String> = emptySet(),
    val places: List<Place> = Place.defaults,
    val today: Today? = null,
    val coach: CoachMemory = CoachMemory(),
    val cycles: List<Cycle> = emptyList(),
    /** Einheit, deren Abschluss noch offen ist. So kommen die Fragen auch, wenn auf der Uhr abgeschlossen wurde. */
    val openSummary: String? = null,
    val customActivities: List<CustomActivity> = emptyList(),
    /** Eigene HIIT-Workouts. Die mitgelieferten stehen in [HiitWorkouts]. */
    val hiitWorkouts: List<HiitWorkout> = emptyList(),
    /** Zuletzt gestartetes HIIT-Workout samt Anpassungen. */
    val hiitLast: HiitWorkout? = null,
) {
    val standardPlan: Plan? get() = plans.firstOrNull { it.id == standardPlanId } ?: plans.firstOrNull()
    val bodyKg: Double? get() = measurements.filter { it.kg != null }.maxByOrNull { it.at }?.kg

    fun exercise(id: String): Exercise =
        customExercises.firstOrNull { it.id == id }
            ?: Catalog.byId[id]
            ?: Exercise(id, "Unbekannte Übung", Equipment.GERAET, listOf(Muscle.BRUST))

    fun activity(id: String): Activity =
        Activities.byId[id] ?: customActivities.firstOrNull { it.id == id }?.let(Activities::of) ?: Activities.byId.getValue(Activities.STRENGTH)

    /** Der Ort, an dem ein Trainingstag laut Plan stattfindet. */
    fun planPlace(plan: Plan, day: PlanDay? = null): Place =
        places.firstOrNull { it.id == day?.placeId } ?: places.firstOrNull { it.id == plan.placeId } ?: Place.defaults.first()

    fun allExercises(): List<Exercise> = (customExercises + Catalog.all).sortedBy { it.name.lowercase() }
}

@Serializable
data class ActiveSet(
    val kg: Double,
    val reps: Int,
    val rpe: Int = 8,
    val kind: SetKind = SetKind.ARBEIT,
    val state: SetState = SetState.OFFEN,
    /** Woher die Vorbelegung stammt, zum Beispiel "Stand vom letzten Mal". */
    val source: String = "",
    val tipKg: Double? = null,
    val tipReps: Int? = null,
    val tipReason: String = "",
    val restSec: Int,
    val doneAt: Long? = null,
    val band: Band? = null,
    /** Worauf es bei einem Zusatzsatz ankommt. */
    val hint: String = "",
    /** Wie der Satz ausging, bevor er zum Ändern geöffnet wurde. Null, wenn er gerade nicht geändert wird. */
    val before: SetState? = null,
)

@Serializable
data class ActiveItem(
    val id: String = newId(),
    val planItemId: String? = null,
    val exerciseId: String,
    val repMin: Int,
    val repMax: Int,
    val restSec: Int,
    val sets: List<ActiveSet>,
    val maxGoal: Int? = null,
    /** Normale Sätze, falls der Max-Versuch vor dem ersten Satz zurückgenommen wird. */
    val normalSets: List<ActiveSet>? = null,
    val superset: Boolean = false,
    val note: String = "",
    /** Die Übung wurde mittendrin ersetzt, hier liegen nur noch ihre fertigen Sätze. */
    val replaced: Boolean = false,
    /** Arbeitssätze, die vor dem Ersetzen schon mit der alten Übung geschafft waren. */
    val movedSets: Int = 0,
    /** Übung aus dem Plan, die am heutigen Ort nicht geht. */
    val insteadOf: String? = null,
    /** Geht am heutigen Ort nicht, und es gibt keinen passenden Ersatz. */
    val impossible: Boolean = false,
    /** Offene Sätze, an deren Stelle ein Dropset getreten ist. */
    val beforeDrop: List<ActiveSet> = emptyList(),
) {
    val openIndex: Int get() = sets.indexOfFirst { it.state == SetState.OFFEN }
    val done: Boolean get() = openIndex < 0
    val skipped: Boolean get() = sets.isNotEmpty() && sets.all { it.state == SetState.AUSGELASSEN }
    val untouched: Boolean get() = sets.all { it.state == SetState.OFFEN && it.before == null }

    /** Runden im Supersatz. Was vor dem Ersetzen mit der alten Übung geschafft war, zählt mit. */
    val rounds: Int get() = movedSets + sets.count { it.kind == SetKind.ARBEIT && (it.state != SetState.OFFEN || it.before != null) }
    val workCount: Int get() = sets.count { it.kind == SetKind.ARBEIT }

    /** Mitten im Dropset: Es geht ohne Pause und ohne Wechsel weiter. */
    val dropping: Boolean get() = openIndex > 0 && sets[openIndex].kind == SetKind.DROP && sets[openIndex - 1].state == SetState.FERTIG

    /** Wievielter Satz seiner Art, ab 1. Aufwärmsätze zählen getrennt. */
    fun setNumber(index: Int): Int = sets.take(index + 1).count { it.kind == sets[index].kind }

    fun setLabel(index: Int): String = when (sets[index].kind) {
        SetKind.ARBEIT -> "Satz ${setNumber(index)}"
        SetKind.AUFWAERMEN -> "Aufw. ${setNumber(index)}"
        SetKind.VERSUCH -> "Versuch ${setNumber(index)}"
        SetKind.ZUSATZ -> "Zusatzsatz"
        SetKind.DROP -> "Drop ${setNumber(index)}"
    }
}

/** Aufwärmen vor der ersten Übung. Solange [startedAt] leer ist, steht noch die Frage da. Die Zeit läuft als Pause der Einheit. */
@Serializable
data class Warmup(val startedAt: Long? = null)

@Serializable
data class ActiveSession(
    val id: String = newId(),
    val planId: String?,
    val dayId: String?,
    val title: String,
    val startedAt: Long,
    val deload: Boolean,
    val recovery: Int? = null,
    val items: List<ActiveItem>,
    val current: Int = 0,
    val pausedAt: Long? = null,
    val pausedTotal: Long = 0,
    /** Ende der laufenden Pause. Ist die Zeit schon vorbei, gilt sie als beendet. */
    val restEndsAt: Long? = null,
    val restStartedAt: Long? = null,
    /** Nur gesetzt, wenn diese Einheit nicht am Ort des Plans stattfindet. */
    val place: Place? = null,
    val say: Say? = null,
    /** Vorschläge, die Gainsferatu in dieser Einheit schon gemacht hat. */
    val proposals: Int = 0,
    val warmup: Warmup? = null,
    val warmupSec: Int = 0,
) {
    fun elapsedMs(now: Long): Long = ((pausedAt ?: now) - startedAt - pausedTotal).coerceAtLeast(0)

    /** Alle Übungen des Supersatzes, zu dem die Übung gehört. Ohne Supersatz nur sie selbst. */
    fun supersetOf(index: Int): IntRange {
        var first = index
        while (first > 0 && linked(first - 1)) first--
        var last = index
        while (last < items.lastIndex && linked(last)) last++
        return first..last
    }

    /** Ein Max-Versuch braucht volle Pausen und löst den Supersatz deshalb auf. */
    private fun linked(index: Int) = items[index].superset && items[index].maxGoal == null && items[index + 1].maxGoal == null

    /** Die Übung im Supersatz, die als Nächstes dran ist: die mit den wenigsten erledigten Sätzen. */
    fun nextInSuperset(): Int? {
        if (current !in items.indices) return null
        val group = supersetOf(current)
        if (group.first == group.last) return null
        if (items[current].dropping) return current
        return group.filter { !items[it].done }.minByOrNull { items[it].rounds }
    }

    /** Partner, der in dieser Runde noch fehlt. Dorthin geht es ohne Pause, egal mit welcher Übung die Runde begann. */
    fun partnerThisRound(): Int? = nextInSuperset()?.takeIf { items[it].rounds < items[current].rounds }
}

@Serializable
data class HiitRun(
    val startedAt: Long,
    /** Anzahl aller Intervalle. */
    val rounds: Int,
    val workSec: Int,
    val restSec: Int,
    val hard: Boolean,
    val exercises: List<String>,
    val pausedAt: Long? = null,
    val pausedTotal: Long = 0,
    val activity: String = Activities.HIIT,
    /** Name des Workouts. Null bei freien Intervallen. */
    val name: String? = null,
    /** Übungen je Durchgang, 0 bei freien Intervallen. */
    val perRound: Int = 0,
    val intensity: Intensity = if (hard) Intensity.HART else Intensity.MITTEL,
    /** Übersprungene Zeit. Sie schiebt den Ablauf vor, zählt aber nicht als Training. */
    val jumpedMs: Long = 0,
    /** Übersprungene Intervalle. */
    val skipped: Set<Int> = emptySet(),
    /** Verlängerte Pausen in Sekunden, nach dem Intervall davor. */
    val extraRest: Map<Int, Int> = emptyMap(),
) {
    /** Trainierte Zeit. */
    fun elapsedMs(now: Long): Long = ((pausedAt ?: now) - startedAt - pausedTotal).coerceAtLeast(0)

    /** Stelle im Ablauf. Vor dem Start negativ. */
    fun position(now: Long): Long = (pausedAt ?: now) - startedAt - pausedTotal + jumpedMs

    fun restAfter(round: Int): Int = if (round >= rounds - 1) 0 else restSec + (extraRest[round] ?: 0)

    /** Beginn eines Intervalls im Ablauf, in Millisekunden. */
    fun startOf(round: Int): Long = (0 until round).sumOf { workSec + restAfter(it) } * 1000L

    val totalMs: Long get() = startOf(rounds - 1) + workSec * 1000L

    fun exerciseAt(round: Int): String? = if (exercises.isEmpty()) null else exercises[round % exercises.size]
}

/** Alles, was gerade läuft. Liegt in einer eigenen kleinen Datei und wird nach jedem Satz gesichert. */
@Serializable
data class Running(val session: ActiveSession? = null, val hiit: HiitRun? = null, val live: LiveActivity? = null) {
    val any: Boolean get() = session != null || hiit != null || live != null
}

/** Inhalt der Umzugsdatei: Pläne, Verlauf, Übungen, Körperdaten, Einstellungen und laufende Einheit. */
@Serializable
data class Backup(
    val app: String = APP,
    val version: Int = VERSION,
    val exportedAt: Long = 0,
    val data: AppData,
    val running: Running = Running(),
) {
    companion object {
        const val APP = "gainsferatu"
        const val VERSION = 11
    }
}
