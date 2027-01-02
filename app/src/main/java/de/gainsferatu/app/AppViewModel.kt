package de.gainsferatu.app

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.gainsferatu.app.data.ActiveItem
import de.gainsferatu.app.data.ActiveSession
import de.gainsferatu.app.data.ActiveSet
import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.Activity
import de.gainsferatu.app.data.AppData
import de.gainsferatu.app.data.Backup
import de.gainsferatu.app.data.BackupCodec
import de.gainsferatu.app.data.CoachEvent
import de.gainsferatu.app.data.CoachLevel
import de.gainsferatu.app.data.CustomActivity
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.Feedback
import de.gainsferatu.app.data.HiitMoves
import de.gainsferatu.app.data.HiitRun
import de.gainsferatu.app.data.HiitWorkout
import de.gainsferatu.app.data.Intensity
import de.gainsferatu.app.data.LiveActivity
import de.gainsferatu.app.data.LoggedExercise
import de.gainsferatu.app.data.LoggedSet
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.Place
import de.gainsferatu.app.data.Plan
import de.gainsferatu.app.data.PlanDay
import de.gainsferatu.app.data.PlanItem
import de.gainsferatu.app.data.Running
import de.gainsferatu.app.data.Say
import de.gainsferatu.app.data.SayKind
import de.gainsferatu.app.data.Session
import de.gainsferatu.app.data.SessionKind
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.data.SetState
import de.gainsferatu.app.data.Settings
import de.gainsferatu.app.data.StarterPlans
import de.gainsferatu.app.data.StatCard
import de.gainsferatu.app.data.StatSpan
import de.gainsferatu.app.data.Store
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.data.Template
import de.gainsferatu.app.data.Today
import de.gainsferatu.app.data.Warmup
import de.gainsferatu.app.data.WarmupKind
import de.gainsferatu.app.data.newId
import de.gainsferatu.app.data.possibleWith
import de.gainsferatu.app.domain.ActivityKcal
import de.gainsferatu.app.domain.Advice
import de.gainsferatu.app.domain.AlphaHistory
import de.gainsferatu.app.domain.AlphaProgression
import de.gainsferatu.app.domain.Alternatives
import de.gainsferatu.app.domain.Coach
import de.gainsferatu.app.domain.CycleStats
import de.gainsferatu.app.domain.ExerciseMatcher
import de.gainsferatu.app.domain.HealthFeed
import de.gainsferatu.app.domain.HealthMerge
import de.gainsferatu.app.domain.HiitMix
import de.gainsferatu.app.domain.HealthSnapshot
import de.gainsferatu.app.domain.HevyHistory
import de.gainsferatu.app.domain.HistoryImport
import de.gainsferatu.app.domain.HistorySpan
import de.gainsferatu.app.domain.Match
import de.gainsferatu.app.domain.PlanImport
import de.gainsferatu.app.domain.PlanImportException
import de.gainsferatu.app.domain.RawDay
import de.gainsferatu.app.domain.RawHistory
import de.gainsferatu.app.domain.RawItem
import de.gainsferatu.app.domain.RawName
import de.gainsferatu.app.domain.Rules
import de.gainsferatu.app.domain.ScaleTalk
import de.gainsferatu.app.domain.Spoken
import de.gainsferatu.app.domain.TrackCode
import de.gainsferatu.app.domain.TrackView
import de.gainsferatu.app.domain.TrainingStats
import de.gainsferatu.app.domain.WatchView
import de.gainsferatu.app.domain.WeekAdvice
import de.gainsferatu.app.health.HealthConnect
import de.gainsferatu.app.health.HealthGateway
import de.gainsferatu.app.health.HealthState
import de.gainsferatu.app.ui.LibraryMode
import de.gainsferatu.app.ui.HiitPhase
import de.gainsferatu.app.ui.Screen
import de.gainsferatu.app.ui.oneDigit
import de.gainsferatu.app.ui.setText
import de.gainsferatu.link.WatchAction
import de.gainsferatu.link.WatchCommand
import de.gainsferatu.link.WatchMessage
import de.gainsferatu.link.WatchTraining
import java.io.IOException
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Message(val text: String, val action: String? = null, val onAction: () -> Unit = {})

/** Ergebnis einer abgeschlossenen Einheit für den Abschluss-Bildschirm. */
data class Record(val exercise: String, val text: String)

data class ImportLine(val raw: RawItem, val match: Match, val include: Boolean = true)

data class ImportDay(val name: String, val lines: List<ImportLine>)

/** Vorschau eines gelesenen Plans, bis er gespeichert wird. */
data class ImportDraft(val name: String, val days: List<ImportDay>, val notes: List<String>, val standard: Boolean = true)

/** Eine Übung aus fremden Trainings mit der Übung, der sie zugeordnet ist. */
data class HistoryLine(val name: RawName, val match: Match, val include: Boolean = true)

/** Vorschau fremder Trainings, bis sie übernommen werden. */
data class HistoryDraft(val raw: RawHistory, val lines: List<HistoryLine>, val span: HistorySpan = HistorySpan.MONAT)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app.filesDir)

    var data by mutableStateOf(AppData())
        private set
    var running by mutableStateOf(Running())
        private set

    val backStack = mutableStateListOf<Screen>(Screen.Training)
    val screen: Screen get() = backStack.last()

    /** Einblendung von unten. Sie liegt im selben Fenster, damit der E-Mail-Knopf sie mitfotografiert. */
    var sheet by mutableStateOf<(@Composable () -> Unit)?>(null)
    var message by mutableStateOf<Message?>(null)

    /** Die Planauswahl auf der Startseite ist aufgeklappt. */
    var planMenu by mutableStateOf(false)

    /** Offene Auswahl der Trainingsart. Bekommt die Kennung der gewählten Art. */
    var picker by mutableStateOf<((String) -> Unit)?>(null)

    /** HIIT-Workout, das gerade angesehen und angepasst wird. */
    var hiitPlan by mutableStateOf<HiitWorkout?>(null)

    /** HIIT-Workout, das gerade bearbeitet wird. */
    var hiitEdit by mutableStateOf<HiitWorkout?>(null)

    /** Plan, der gerade bearbeitet wird. */
    var draft by mutableStateOf<Plan?>(null)

    private val watch = watchGateway(app)
    private var toWatch = false
    private var onWatch: WatchTraining? = null
    private var watchKnows = false

    init {
        Owner.take(this)
        val loaded = store.loadData()
        data = loaded ?: StarterPlans.create().let { AppData(plans = it, standardPlanId = it.first().id) }
        running = store.loadRunning()
        rememberCycle()
        if (loaded == null) store.saveData(data)
        if (store.damaged) {
            message = Message("Gespeicherte Daten waren beschädigt. Eine Kopie bleibt auf dem Gerät, bitte melde es per E-Mail.")
        }
        if (running.session != null) {
            backStack += Screen.Workout
        } else {
            data.sessions.firstOrNull { it.id == data.openSummary && now() - it.startedAt < Rules.DAY_MS }?.let { backStack += Screen.Summary(it.id, emptyList(), null) }
        }
        if (running.hiit != null) backStack += Screen.Cardio
        running.live?.let {
            follow(it)
            backStack += Screen.Live
        }
        tellWatch()
    }

    override fun onCleared() {
        scale.close()
        store.flush()
        Owner.release(this)
    }

    fun flush() = store.flush()

    // ---- Navigation ----

    fun open(screen: Screen) {
        sheet = null
        planMenu = false
        picker = null
        backStack += screen
    }

    fun back(): Boolean {
        if (sheet != null) {
            sheet = null
            return true
        }
        if (picker != null) {
            picker = null
            return true
        }
        if (planMenu) {
            planMenu = false
            return true
        }
        if (screen is Screen.Summary) {
            closeSummary()
            return true
        }
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
            return true
        }
        if (screen != Screen.Training) {
            tab(Screen.Training)
            return true
        }
        return false
    }

    fun tab(screen: Screen) {
        sheet = null
        planMenu = false
        picker = null
        backStack.clear()
        backStack += screen
    }

    fun replace(screen: Screen) {
        sheet = null
        backStack[backStack.lastIndex] = screen
    }

    // ---- Speichern ----

    fun update(change: (AppData) -> AppData) {
        data = change(data)
        store.saveData(data)
    }

    var muted by mutableStateOf(Sounds.muted(app))
        private set

    fun mute(on: Boolean) {
        muted = on
        Sounds.mute(getApplication(), on)
    }

    /** Führt aus jedem Bildschirm ins laufende Training. Zurück geht es von dort auf die Startseite. */
    fun openWorkout() {
        tab(Screen.Training)
        open(Screen.Workout)
    }

    fun settings(change: (Settings) -> Settings) = update { it.copy(settings = change(it.settings)) }

    /** Neue Pausenzeiten gelten auch für die offenen Sätze im laufenden Training, außer der Plan gibt selbst eine vor. */
    fun setRests(main: Int, isolation: Int) {
        val old = data.settings
        settings { it.copy(restMain = main.coerceIn(REST_RANGE), restIsolation = isolation.coerceIn(REST_RANGE)) }
        session { s ->
            s.copy(
                items = s.items.map { a ->
                    val exercise = data.exercise(a.exerciseId)
                    val before = Rules.defaultRest(exercise, old)
                    val now = Rules.defaultRest(exercise, data.settings)
                    if (a.restSec != before || before == now) return@map a
                    a.copy(
                        restSec = now,
                        sets = a.sets.map { if (it.state == SetState.OFFEN && (it.kind == SetKind.ARBEIT || it.kind == SetKind.DROP) && it.restSec == before) it.copy(restSec = now) else it },
                    )
                },
            )
        }
    }

    private fun storeRunning(value: Running) {
        val before = running.live
        running = value
        store.saveRunning(value)
        if (before?.id != value.live?.id || before?.pausedAt != value.live?.pausedAt) follow(value.live)
        tellWatch()
    }

    // ---- Uhr ----

    /** Mehrere Änderungen hintereinander ergeben eine Nachricht. */
    private fun tellWatch() {
        if (toWatch) return
        toWatch = true
        Handler(Looper.getMainLooper()).post {
            toWatch = false
            val training = running.session?.let { WatchView.of(data, it) }
            if (watchKnows && training == onWatch) return@post
            watchKnows = true
            onWatch = training
            watch.send(WatchMessage(training, now()))
        }
    }

    /** Eingabe von der Uhr. Was nicht mehr zum aktuellen Stand passt, gilt nicht, die Uhr bekommt dann den richtigen. */
    fun fromWatch(command: WatchCommand) {
        watchKnows = false
        tellWatch()
        val s = running.session ?: return
        if (s.id != command.session) return
        val index = s.items.indexOfFirst { it.id == command.item }
        when (command.action) {
            WatchAction.FERTIG -> {
                if (index < 0 || s.items[index].openIndex != command.set) return
                if (index != s.current) select(index)
                // Beim Wechseln wird ein zum Ändern geöffneter Satz gesichert, dann ist ein anderer dran.
                if (running.session?.items?.get(index)?.openIndex != command.set) return
                editFromWatch(index, command)
                finishSet(SetState.FERTIG)
            }
            WatchAction.AENDERN -> if (index >= 0 && s.items[index].openIndex == command.set) editFromWatch(index, command)
            WatchAction.UEBUNG -> if (index >= 0) select(index)
            WatchAction.PAUSE_AENDERN -> changeRest(command.seconds)
            WatchAction.PAUSE_BEENDEN -> if (s.restEndsAt != null) continueAfterRest()
            WatchAction.ABSCHLIESSEN -> if (s.items.all { it.done }) finishSession()
            WatchAction.AUFWAERMEN -> if (s.warmup != null) {
                if (command.seconds > 0) startWarmup() else skipWarmup()
            }
            WatchAction.STAND -> Unit
        }
    }

    private fun editFromWatch(index: Int, command: WatchCommand) = editSet(index, command.set) {
        val kg = command.kg.coerceIn(0.0, 999.0)
        val reps = command.reps.coerceIn(1, 999)
        if (it.kg == kg && it.reps == reps) it else it.copy(kg = kg, reps = reps, source = if (it.kind == SetKind.ARBEIT || it.kind == SetKind.DROP) CHANGED else it.source)
    }

    private fun session(change: (ActiveSession) -> ActiveSession) {
        val current = running.session ?: return
        storeRunning(running.copy(session = change(current)))
    }

    // ---- Pläne ----

    fun updatePlan(id: String, change: (Plan) -> Plan) =
        update { d -> d.copy(plans = d.plans.map { if (it.id == id) change(it) else it }) }

    fun makeStandard(id: String) = update { it.copy(standardPlanId = id) }

    fun savePlan(plan: Plan) = update { d ->
        val fixed = plan.copy(
            name = plan.name.trim().ifEmpty { "Neuer Plan" },
            nextDay = plan.nextDay.coerceIn(0, (plan.days.size - 1).coerceAtLeast(0)),
        )
        val exists = d.plans.any { it.id == plan.id }
        d.copy(
            plans = if (exists) d.plans.map { if (it.id == plan.id) fixed else it } else d.plans + fixed,
            standardPlanId = d.standardPlanId ?: plan.id,
        )
    }

    fun deletePlan(id: String) {
        val before = data
        update { d ->
            val rest = d.plans.filter { it.id != id }
            d.copy(plans = rest, standardPlanId = if (d.standardPlanId == id) rest.firstOrNull()?.id else d.standardPlanId)
        }
        message = Message("Plan gelöscht", "Rückgängig") {
            update { it.copy(plans = before.plans, standardPlanId = before.standardPlanId) }
        }
    }

    fun setWeek(plan: Plan, week: Int) = updatePlan(plan.id) { Rules.withWeek(it, week, LocalDate.now()) }

    /** Hält zu Beginn eines Zyklus das Soll fest, damit spätere Planänderungen den Vergleich nicht verfälschen. */
    private fun rememberCycle() {
        val known = CycleStats.remember(data, LocalDate.now())
        if (known !== data) update { known }
    }

    fun setSpan(span: StatSpan) = update { it.copy(settings = it.settings.copy(statSpan = span)) }

    fun changeCards(change: (List<StatCard>) -> List<StatCard>) =
        update { it.copy(settings = it.settings.copy(statCards = change(TrainingStats.cards(it, LocalDate.now())))) }

    /** Diese Woche wird Deload, danach beginnt der Zyklus neu. */
    fun acceptDeload(plan: Plan) = setWeek(plan, plan.loadWeeks)

    fun postponeDeload(plan: Plan) = updatePlan(plan.id) {
        if (Rules.isDeloadWeek(it, LocalDate.now())) {
            Rules.withWeek(it, (it.loadWeeks - 1).coerceAtLeast(0), LocalDate.now())
        } else {
            it.copy(deloadSnoozedUntil = LocalDate.now().toEpochDay() + 7)
        }
    }

    // ---- Trainingsort ----

    /** Der heutige Ort, falls er vom Plan abweicht. Er gilt nur an diesem Kalendertag. */
    fun todayAway(plan: Plan, day: PlanDay): Today? =
        data.today?.takeIf { it.day == LocalDate.now().toEpochDay() && it.place.id != data.planPlace(plan, day).id }

    fun trainAt(plan: Plan, day: PlanDay, place: Place) = update {
        it.copy(today = if (place.id == it.planPlace(plan, day).id) null else Today(LocalDate.now().toEpochDay(), place))
    }

    /** Wählt für heute einen anderen Ersatz. [Today.SKIP] lässt die Übung aus. */
    fun swapToday(planItemId: String, exerciseId: String) = update { d ->
        d.copy(today = d.today?.let { it.copy(swaps = it.swaps + (planItemId to exerciseId)) })
    }

    fun savePlace(place: Place) = update { d ->
        d.copy(
            places = if (d.places.any { it.id == place.id }) d.places.map { if (it.id == place.id) place else it } else d.places + place,
            today = d.today?.let { if (it.place.id == place.id) it.copy(place = place, swaps = emptyMap()) else it },
        )
    }

    /** Pläne an einem gelöschten Ort finden wieder im Studio statt. */
    fun deletePlace(id: String) {
        val before = data
        update { d ->
            d.copy(
                places = d.places.filter { it.id != id },
                today = d.today?.takeIf { it.place.id != id },
                plans = d.plans.map { p ->
                    p.copy(
                        placeId = if (p.placeId == id) Place.STUDIO else p.placeId,
                        days = p.days.map { if (it.placeId == id) it.copy(placeId = null) else it },
                    )
                },
            )
        }
        message = Message("Ort gelöscht", "Rückgängig") { update { it.copy(places = before.places, today = before.today, plans = before.plans) } }
    }

    // ---- Vor der Einheit ----

    /** Vorschau eines Trainingstags, so wie er starten würde. Woanders ist getauscht, was dort nicht geht. */
    fun buildItems(day: PlanDay, deload: Boolean, away: Today? = null): List<ActiveItem> {
        if (away == null) return day.items.map { buildItem(it, deload) }
        val gear = away.place.gear
        val taken = day.items.map { it.exerciseId }.toMutableSet()
        taken += away.swaps.values
        return day.items.map { item ->
            val exercise = data.exercise(item.exerciseId)
            val chosen = away.swaps[item.id]
            if (chosen == null && exercise.possibleWith(gear)) return@map buildItem(item, deload)
            val other = when (chosen) {
                null -> Alternatives.find(data, exercise, gear, taken).firstOrNull()
                Today.SKIP -> null
                else -> data.exercise(chosen)
            } ?: return@map buildItem(item, deload).copy(impossible = true)
            taken += other.id
            buildItem(Alternatives.adapt(item, exercise, other), deload).copy(insteadOf = exercise.id)
        }
    }

    private fun buildItem(item: PlanItem, deload: Boolean): ActiveItem {
        val rest = Rules.rest(item, data.exercise(item.exerciseId), data.settings)
        val count = if (deload) Rules.deloadSets(item.sets, data.settings) else item.sets
        return ActiveItem(
            planItemId = item.id,
            exerciseId = item.exerciseId,
            repMin = item.repMin,
            repMax = item.repMax,
            restSec = rest,
            superset = item.superset,
            sets = (0 until count).map { newSet(item.exerciseId, item.repMin, item.repMax, rest, it, deload, null, item.useTip) },
        )
    }

    private fun newSet(
        exerciseId: String,
        repMin: Int,
        repMax: Int,
        restSec: Int,
        index: Int,
        deload: Boolean,
        previous: ActiveSet?,
        useTip: Boolean = false,
    ): ActiveSet {
        val exercise = data.exercise(exerciseId)
        // Bänder zählen in Kilogramm. Alte Einträge mit leicht, mittel oder schwer gelten als Satz ohne Gewicht.
        val past = Rules.normalPast(data, exerciseId).map { p -> p.copy(log = p.log.copy(sets = p.log.sets.map { it.copy(band = null) })) }
        val logged = past.firstOrNull()?.log?.workSets
        val last = logged?.getOrNull(index) ?: logged?.last()
        if (last == null) {
            return ActiveSet(
                kg = previous?.kg ?: if (exercise.weightOptional) 0.0 else startKg(exercise),
                reps = previous?.reps ?: repMin,
                rpe = previous?.rpe ?: 8,
                source = if (previous == null) FIRST_TIME else AS_BEFORE,
                restSec = restSec,
            )
        }
        if (deload) {
            return ActiveSet(
                kg = Rules.deloadKg(last.kg, data.settings),
                reps = last.reps.coerceIn(repMin, repMax),
                rpe = 6,
                source = "Deload, ${data.settings.deloadKgPct} % leichter",
                restSec = restSec,
            )
        }
        val tip = Rules.suggest(exercise, repMin, repMax, index, past, data.settings)
        if (useTip && tip != null) {
            return ActiveSet(kg = tip.kg, reps = tip.reps, source = ADOPTED, restSec = restSec)
        }
        return ActiveSet(
            kg = last.kg,
            reps = last.reps,
            rpe = last.rpe.coerceIn(6, 10),
            source = LAST_TIME,
            tipKg = tip?.kg,
            tipReps = tip?.reps,
            tipReason = tip?.reason.orEmpty(),
            restSec = restSec,
        )
    }

    private fun startKg(exercise: Exercise): Double = when (exercise.equipment) {
        Equipment.LANGHANTEL -> 20.0
        Equipment.KURZHANTEL -> 10.0
        else -> 20.0
    }

    fun start(plan: Plan, day: PlanDay, deload: Boolean, recovery: Int?) {
        if (running.session != null || busy()) return
        if (plan.cycleStart == null) setWeek(plan, 0)
        rememberCycle()
        val away = todayAway(plan, day)
        val items = buildItems(day, deload, away).map { a ->
            if (a.impossible) a.copy(sets = a.sets.map { it.copy(state = SetState.AUSGELASSEN) }) else a
        }
        storeRunning(
            running.copy(
                session = ActiveSession(
                    planId = plan.id,
                    dayId = day.id,
                    title = day.name,
                    startedAt = now(),
                    deload = deload,
                    recovery = recovery,
                    items = items,
                    current = items.indexOfFirst { !it.impossible }.coerceAtLeast(0),
                    place = away?.place,
                    warmup = Warmup(),
                ),
            ),
        )
        openWorkout()
        watch.open()
    }

    fun skipDay(plan: Plan, day: PlanDay) {
        val skipped = Session(title = day.name, planId = plan.id, dayId = day.id, startedAt = now(), skipped = true)
        val index = plan.days.indexOf(day)
        tab(Screen.Training)
        update { it.copy(sessions = it.sessions + skipped) }
        updatePlan(plan.id) { it.copy(nextDay = (index + 1) % it.days.size) }
        message = Message("${day.name} für diese Woche ausgelassen", "Rückgängig") {
            update { d -> d.copy(sessions = d.sessions.filter { it.id != skipped.id }) }
            updatePlan(plan.id) { it.copy(nextDay = plan.nextDay) }
        }
    }

    // ---- Aufwärmen ----

    /** Die gerundeten Minuten bleiben für ältere Sicherungen und Uhren stehen. */
    fun setWarmup(seconds: Int) = settings {
        val length = seconds.coerceIn(WARMUP_SECONDS)
        it.copy(warmupLength = length, warmupMin = (length + 59) / 60)
    }

    /** Während die Zeit läuft, verschiebt sich auch ihr Ende. Gemerkt wird die neue Dauer. */
    fun changeWarmup(seconds: Int) {
        val before = data.settings.warmupSeconds
        setWarmup(before + seconds)
        changeRest(data.settings.warmupSeconds - before)
    }

    fun setWarmupKind(kind: WarmupKind) = settings { it.copy(warmupKind = kind) }

    fun startWarmup() {
        if (running.session?.warmup?.startedAt != null) return
        settings { it.copy(warmup = true) }
        session { it.copy(warmup = Warmup(now())) }
        startRest(data.settings.warmupSeconds)
    }

    fun skipWarmup() {
        if (running.session?.warmup?.startedAt == null) settings { it.copy(warmup = false) }
        endWarmup()
        RestAlarm.cancel(getApplication())
        consider()
    }

    /** Merkt sich die Zeit. Danach ist die erste Übung zu sehen. */
    private fun endWarmup() {
        val s = running.session ?: return
        val warmup = s.warmup ?: return
        val seconds = warmup.startedAt?.let { ((minOf(now(), s.restEndsAt ?: now()) - it) / 1000).toInt().coerceAtLeast(0) } ?: 0
        session { it.copy(warmup = null, warmupSec = seconds, restEndsAt = null, restStartedAt = null) }
    }

    // ---- Während der Einheit ----

    private fun item(index: Int, change: (ActiveItem) -> ActiveItem) =
        session { s -> s.copy(items = s.items.mapIndexed { i, it -> if (i == index) change(it) else it }) }

    fun select(index: Int) {
        saveReopened()
        session { it.copy(current = index.coerceIn(it.items.indices)) }
        consider()
    }

    // ---- Gainsferatu ----

    /** Vor dem ersten Satz einer Übung kann ein Vorschlag kommen. Was für eine andere Übung galt, ist dann vorbei. */
    private fun consider() {
        val s = running.session ?: return
        if (s.warmup != null) return
        val item = s.items.getOrNull(s.current) ?: return
        if (s.say != null && s.say.itemId == item.id) return
        // Im Supersatz geht es sofort beim Partner weiter, Lob und Hilfe bleiben dabei stehen.
        if (s.say?.kind?.proposal == false && s.supersetOf(s.current).any { s.items[it].id == s.say.itemId }) return
        // Auch in der Pause bleibt es stehen, obwohl schon die nächste Übung zu sehen ist.
        if (s.say?.kind?.proposal == false && s.restEndsAt != null) return
        if (s.say != null) session { it.copy(say = null) }
        speak(Coach.beforeExercise(data, running.session ?: return, s.current, now()))
    }

    private fun speak(spoken: Spoken?) {
        val say = spoken?.say
        session { it.copy(say = say, proposals = it.proposals + if (say?.kind?.proposal == true) 1 else 0) }
        if (say == null) return
        // Schon das Zeigen zählt. So kommt derselbe Vorschlag nicht bei jedem Training wieder.
        val event = if (say.kind.proposal) listOf(CoachEvent(say.kind, say.exerciseId, now())) else emptyList()
        update { it.copy(coach = spoken.memory.copy(events = (spoken.memory.events + event).takeLast(EVENTS))) }
    }

    /** Antwort auf die Blase. */
    fun answer(accept: Boolean) {
        val s = running.session ?: return
        val say = s.say ?: return
        session { it.copy(say = null) }
        if (say.kind.proposal) {
            update { d ->
                val at = d.coach.events.indexOfLast { it.kind == say.kind && it.exerciseId == say.exerciseId }
                d.copy(coach = d.coach.copy(events = d.coach.events.mapIndexed { i, e -> if (i == at) e.copy(accepted = accept) else e }))
            }
        }
        val index = s.items.indexOfFirst { it.id == say.itemId }
        // Der Vorschlag hat die nächste Übung aufgehalten.
        if (!accept && s.restEndsAt != null) advance()
        if (!accept || index < 0) return
        when (say.kind) {
            SayKind.HILFE, SayKind.MEHR -> nextWith(index, say.kg ?: return)
            SayKind.ZUSATZSATZ -> addExtraSet(index, say)
            SayKind.ZUSATZUEBUNG -> addExtraExercise(index, say)
            SayKind.ALTERNATIVE -> say.otherId?.let(::replaceExercise)
            SayKind.SUPERSATZ -> connect(index, say.partnerItemId ?: return)
            else -> Unit
        }
    }

    private fun nextWith(index: Int, kg: Double) = item(index) { a ->
        val open = a.openIndex
        a.copy(sets = a.sets.mapIndexed { i, set -> if (i == open) set.copy(kg = kg, source = ADOPTED, tipKg = null, tipReps = null) else set })
    }

    private fun addExtraSet(index: Int, say: Say) = item(index) { a ->
        a.copy(
            sets = a.sets + ActiveSet(
                kg = say.kg ?: 0.0, reps = say.reps ?: 8, kind = SetKind.ZUSATZ, source = ADOPTED, restSec = a.restSec, hint = say.hint,
            ),
        )
    }

    private fun addExtraExercise(index: Int, say: Say) {
        val id = say.otherId ?: return
        val reps = say.reps ?: 12
        val step = data.settings.roundTo
        val set = newSet(id, reps, reps, EXTRA_REST, 0, false, null).let {
            val known = it.source != FIRST_TIME
            it.copy(
                kg = if (known) Rules.round(it.kg * 0.8, step) else it.kg, reps = reps, rpe = 7, kind = SetKind.ZUSATZ,
                hint = say.hint, tipKg = null, tipReps = null,
            )
        }
        val new = ActiveItem(exerciseId = id, repMin = reps, repMax = reps, restSec = EXTRA_REST, sets = listOf(set))
        session { it.copy(items = it.items.take(index + 1) + new + it.items.drop(index + 1), current = index + 1) }
    }

    /** Holt den Partner direkt hinter die Übung und verbindet beide. */
    private fun connect(index: Int, partnerId: String) = session { s ->
        val partner = s.items.firstOrNull { it.id == partnerId } ?: return@session s
        val rest = s.items.filter { it.id != partnerId }
        s.copy(items = rest.take(index) + rest[index].copy(superset = true) + partner.copy(superset = false) + rest.drop(index + 1))
    }

    fun moreRest() {
        session { it.copy(say = null) }
        changeRest(30)
    }

    fun setCoach(level: CoachLevel) = settings { it.copy(coach = level) }

    fun editSet(itemIndex: Int, setIndex: Int, change: (ActiveSet) -> ActiveSet) = item(itemIndex) {
        it.copy(sets = it.sets.mapIndexed { i, set -> if (i == setIndex) change(set) else set })
    }

    fun finishSet(state: SetState) {
        // Eine ältere Uhr-App kennt das Aufwärmen nicht und zeigt schon den ersten Satz.
        if (running.session?.warmup != null) {
            endWarmup()
            RestAlarm.cancel(getApplication())
        }
        val s = running.session ?: return
        val index = s.current
        val item = s.items.getOrNull(index) ?: return
        val open = item.openIndex
        if (open < 0) return
        val changed = item.sets[open].before != null
        val done = item.sets[open].let { it.copy(state = state, doneAt = if (changed) it.doneAt else now(), before = null) }
        val drops = if (state == SetState.FERTIG) dropsAfter(item, open, done.kg) else emptyList()
        item(index) { a ->
            a.copy(
                sets = a.sets.mapIndexed { i, set ->
                    when {
                        i == open -> done
                        i in drops.indices && drops[i] != null -> set.copy(kg = drops[i]!!)
                        // Ohne Verlauf übernimmt der nächste Satz, was gerade geschafft wurde.
                        i == open + 1 && set.state == SetState.OFFEN && state == SetState.FERTIG && done.kind == SetKind.ARBEIT &&
                            (set.source == FIRST_TIME || set.source == AS_BEFORE) ->
                            set.copy(kg = done.kg, reps = done.reps, rpe = done.rpe, band = done.band, source = AS_BEFORE)
                        else -> set
                    }
                },
            )
        }
        session { it.copy(say = null) }
        if (changed) {
            // Eine Korrektur startet keine neue Pause. Nur zum letzten fertigen Satz sagt Gainsferatu noch etwas.
            val after = running.session ?: return
            if (state != SetState.AUSGELASSEN && after.items[index].sets.indexOfLast { it.state != SetState.OFFEN } == open) {
                speak(Coach.afterSet(data, after, index, open, now()))
            }
            return
        }
        // Mitten in der Runde eines Supersatzes geht es ohne Pause weiter.
        val partner = running.session?.partnerThisRound()
        if (state == SetState.AUSGELASSEN) {
            partner?.let(::select)
            return
        }
        val now = running.session ?: return
        if (state == SetState.FERTIG && !now.deload && Rules.beatsLast(now.items[index], open, Rules.normalPast(data, item.exerciseId), data.exercise(item.exerciseId).timed)) {
            Sounds.play(getApplication(), Sound.ERFOLG)
        }
        speak(Coach.afterSet(data, now, index, open, now()))
        when {
            nextOpen() == null || now.items[index].dropping -> stopRest()
            partner != null -> {
                stopRest()
                select(partner)
            }
            else -> {
                startRest(done.restSec)
                advance()
            }
        }
    }

    /** Zeigt schon in der Pause, was danach kommt. Ein offener Vorschlag bleibt stehen, bis er beantwortet ist. */
    private fun advance() {
        val s = running.session ?: return
        if (s.say?.kind?.proposal == true) return
        val next = s.nextInSuperset() ?: if (s.items.getOrNull(s.current)?.done == true) nextItem() else null
        if (next != null && next != s.current) select(next)
    }

    /** Öffnet einen erledigten Satz zum Ändern, die Pause läuft dabei weiter. Ein ausgelassener Satz wird wieder ein offener. */
    fun reopenSet(setIndex: Int) {
        saveReopened()
        val s = running.session ?: return
        editSet(s.current, setIndex) {
            it.copy(state = SetState.OFFEN, before = it.state.takeIf { state -> state == SetState.FERTIG || state == SetState.FEHLVERSUCH })
        }
        session { it.copy(say = null) }
    }

    /** Wer weitergeht, ohne den geöffneten Satz zu sichern, verliert ihn nicht. Die Änderungen gelten. */
    private fun saveReopened() {
        if (running.session?.items.orEmpty().none { i -> i.sets.any { it.before != null } }) return
        session { s ->
            s.copy(items = s.items.map { a -> a.copy(sets = a.sets.map { if (it.before == null) it else it.copy(state = it.before, before = null) }) })
        }
    }

    fun addSet() {
        val s = running.session ?: return
        val a = s.items.getOrNull(s.current) ?: return
        val new = newSet(a.exerciseId, a.repMin, a.repMax, a.restSec, a.workCount, s.deload, a.sets.lastOrNull { it.kind == SetKind.ARBEIT })
        item(s.current) { it.copy(sets = it.sets + new) }
    }

    /** Setzt leichtere Sätze vor den ersten offenen Arbeitssatz. */
    fun addWarmup() {
        saveReopened()
        val s = running.session ?: return
        val a = s.items.getOrNull(s.current) ?: return
        val at = a.sets.indexOfFirst { it.kind == SetKind.ARBEIT && it.state == SetState.OFFEN }
        if (at < 0) return
        val steps = Rules.warmup(data.exercise(a.exerciseId), a.sets[at].kg, data.settings)
        if (steps.isEmpty()) {
            message = Message("Das Gewicht ist so leicht, dafür brauchst du keine Aufwärmsätze.")
            return
        }
        val sets = steps.map { (kg, reps) -> ActiveSet(kg = kg, reps = reps, rpe = 6, kind = SetKind.AUFWAERMEN, source = "Zum Aufwärmen", restSec = WARMUP_REST) }
        item(s.current) { it.copy(sets = it.sets.take(at) + sets + it.sets.drop(at)) }
    }

    fun removeWarmup() {
        val s = running.session ?: return
        item(s.current) { a -> a.copy(sets = a.sets.filter { it.kind != SetKind.AUFWAERMEN || it.state != SetState.OFFEN }) }
    }

    // ---- Dropset ----

    /** Gewichte der folgenden Drops, ausgehend von dem, was gerade wirklich bewegt wurde. Selbst geänderte bleiben. */
    private fun dropsAfter(item: ActiveItem, open: Int, kg: Double): List<Double?> {
        var last: Double? = kg
        var following = true
        return item.sets.mapIndexed { i, set ->
            if (i <= open) return@mapIndexed null
            following = following && set.kind == SetKind.DROP && set.state == SetState.OFFEN && set.source == DROP
            if (!following) return@mapIndexed null
            last = last?.let { Rules.dropKg(data.exercise(item.exerciseId), it, data.settings) }
            last
        }
    }

    private fun drops(item: ActiveItem, start: ActiveSet): List<ActiveSet> {
        val exercise = data.exercise(item.exerciseId)
        val weights = generateSequence(Rules.dropKg(exercise, start.kg, data.settings)) { Rules.dropKg(exercise, it, data.settings) }.take(DROPS).toList()
        return weights.mapIndexed { i, kg ->
            ActiveSet(
                kg = kg, reps = start.reps, rpe = start.rpe, kind = SetKind.DROP, source = DROP, hint = "Ohne Pause, so viele wie gehen",
                restSec = if (i == weights.lastIndex) item.restSec else 0,
            )
        }
    }

    /** Macht aus den offenen Sätzen ein einziges Dropset. */
    fun switchToDropset() = dropset { a ->
        val at = a.sets.indexOfFirst { it.kind == SetKind.ARBEIT && it.state == SetState.OFFEN }
        if (at < 0) return@dropset null
        val rest = a.sets.drop(at + 1).filter { it.kind == SetKind.ARBEIT && it.state == SetState.OFFEN }
        val drops = drops(a, a.sets[at])
        if (drops.isEmpty()) null else a.copy(sets = a.sets.take(at) + a.sets[at].copy(restSec = 0) + drops, beforeDrop = rest)
    }

    /** Hängt an den letzten Satz ein Dropset an. */
    fun addDropset() = dropset { a ->
        val at = a.sets.indexOfLast { it.kind == SetKind.ARBEIT && it.state != SetState.AUSGELASSEN }
        if (at < 0) return@dropset null
        val drops = drops(a, a.sets[at])
        if (drops.isEmpty()) null else a.copy(sets = a.sets.mapIndexed { i, it -> if (i == at && it.state == SetState.OFFEN) it.copy(restSec = 0) else it }.let { sets -> sets.take(at + 1) + drops + sets.drop(at + 1) })
    }

    private fun dropset(change: (ActiveItem) -> ActiveItem?) {
        saveReopened()
        val s = running.session ?: return
        val new = change(s.items.getOrNull(s.current) ?: return)
        if (new == null) {
            message = Message("Leichter geht es hier nicht, ein Dropset braucht mehr Gewicht.")
            return
        }
        // Nach dem letzten Satz schließt es ohne Pause an.
        if (s.items[s.current].done) stopRest()
        session { it.copy(say = null) }
        item(s.current) { new }
    }

    /** Nimmt offene Drops zurück und holt die Sätze davor wieder. */
    fun removeDropset() {
        saveReopened()
        val s = running.session ?: return
        item(s.current) { a ->
            val kept = a.sets.filter { it.kind != SetKind.DROP || it.state != SetState.OFFEN }
                .map { if (it.kind == SetKind.ARBEIT && it.state == SetState.OFFEN && it.restSec == 0) it.copy(restSec = a.restSec) else it }
            a.copy(sets = kept + a.beforeDrop, beforeDrop = emptyList())
        }
    }

    fun setNote(text: String) {
        val s = running.session ?: return
        item(s.current) { it.copy(note = text.trim()) }
    }

    /** Tauscht die aktuelle Übung für heute. Fertige Sätze bleiben bei der alten Übung stehen. */
    fun replaceExercise(id: String) {
        saveReopened()
        val s = running.session ?: return
        val index = s.current
        val old = s.items.getOrNull(index) ?: return
        val sets = old.normalSets ?: old.sets
        val exercise = data.exercise(id)
        val sameUnit = exercise.timed == data.exercise(old.exerciseId).timed
        val left = sets.count { it.kind == SetKind.ARBEIT && it.state == SetState.OFFEN }.plus(old.beforeDrop.size).coerceAtLeast(1)
        val repMin = if (sameUnit) old.repMin else if (exercise.timed) 30 else 8
        val repMax = if (sameUnit) old.repMax else if (exercise.timed) 60 else 12
        val finished = sets.filter { it.state == SetState.FERTIG || it.state == SetState.FEHLVERSUCH }
        val new = ActiveItem(
            planItemId = old.planItemId,
            exerciseId = id,
            repMin = repMin,
            repMax = repMax,
            restSec = old.restSec,
            superset = old.superset,
            movedSets = old.movedSets + finished.count { it.kind == SetKind.ARBEIT },
            sets = (0 until left).map { newSet(id, repMin, repMax, old.restSec, it, s.deload, null) },
        )
        val kept = if (finished.isEmpty()) {
            emptyList()
        } else {
            val group = s.supersetOf(index)
            listOf(old.copy(sets = finished, beforeDrop = emptyList(), planItemId = null, replaced = true, superset = group.first != group.last))
        }
        stopRest()
        session { it.copy(items = it.items.take(index) + kept + new + it.items.drop(index + 1), current = index + kept.size) }
    }

    fun skipItem() {
        saveReopened()
        val s = running.session ?: return
        item(s.current) { a ->
            a.copy(sets = a.sets.map { if (it.state == SetState.OFFEN) it.copy(state = SetState.AUSGELASSEN) else it })
        }
        stopRest()
        nextItem()?.let(::select)
    }

    fun addExercise(id: String) {
        val s = running.session ?: return
        val timed = data.exercise(id).timed
        val last = Rules.normalPast(data, id).firstOrNull()?.log
        val new = buildItem(
            PlanItem(
                exerciseId = id,
                repMin = last?.repMin ?: if (timed) 30 else 8,
                repMax = last?.repMax ?: if (timed) 60 else 12,
                ownRest = false,
            ),
            s.deload,
        ).copy(planItemId = null)
        val at = if (s.items.isEmpty()) 0 else s.supersetOf(s.current).last + 1
        session { it.copy(items = it.items.take(at) + new + it.items.drop(at), current = at) }
    }

    /** Nächste Übung mit offenen Sätzen, nach der letzten geht es vorn weiter. */
    fun nextItem(): Int? {
        val s = running.session ?: return null
        val order = (1..s.items.size).map { (s.current + it) % s.items.size }
        return order.firstOrNull { !s.items[it].done && it != s.current }
    }

    private fun nextOpen(): Pair<Int, Int>? {
        val s = running.session ?: return null
        val current = s.items.getOrNull(s.current) ?: return null
        s.nextInSuperset()?.let { return it to s.items[it].openIndex }
        if (!current.done) return s.current to current.openIndex
        return nextItem()?.let { it to s.items[it].openIndex }
    }

    private fun nextLabel(): String {
        val s = running.session ?: return ""
        val (i, j) = nextOpen() ?: return ""
        val a = s.items[i]
        val exercise = data.exercise(a.exerciseId)
        return "${exercise.name}, ${a.setLabel(j)}: ${setText(exercise, a.sets[j].kg, a.sets[j].reps, a.sets[j].band)}"
    }

    private fun startRest(seconds: Int) {
        if (seconds <= 0) return stopRest()
        session { it.copy(restStartedAt = now()) }
        setRest(now() + seconds * 1000L)
    }

    private fun setRest(endsAt: Long) {
        session { it.copy(restEndsAt = endsAt) }
        if (endsAt > now()) {
            RestAlarm.schedule(getApplication(), endsAt, nextLabel(), warmup = running.session?.warmup != null)
        } else {
            RestAlarm.cancel(getApplication())
        }
    }

    fun changeRest(seconds: Int) {
        val ends = running.session?.restEndsAt ?: return
        val new = ends + seconds * 1000L
        if (new <= now()) continueAfterRest() else setRest(new)
    }

    /** Die Zeit ist abgelaufen. Den Wecker rührt das nicht an, er klingelt gerade. */
    fun restOver() {
        val s = running.session ?: return
        if ((s.restEndsAt ?: return) > now()) return
        if (s.warmup != null) {
            endWarmup()
            return consider()
        }
        // Hilfe mit einem neuen Gewicht bleibt bis zum nächsten Satz stehen, Lob macht Platz für den Gewichtstipp.
        val keep = s.say != null && (s.say.kind.proposal || (s.say.kg != null && s.items.getOrNull(s.current)?.id == s.say.itemId))
        session { it.copy(restEndsAt = null, restStartedAt = null, say = if (keep) it.say else null) }
        if (!keep) consider()
    }

    fun stopRest() {
        if (running.session?.restEndsAt != null) session { it.copy(restEndsAt = null, restStartedAt = null) }
        RestAlarm.cancel(getApplication())
    }

    /** Beendet die Pause und springt zur nächsten Übung, wenn die aktuelle fertig ist. */
    fun continueAfterRest() {
        if (running.session?.warmup != null) return skipWarmup()
        stopRest()
        val s = running.session ?: return
        if (s.say?.kind?.proposal == true) return
        advance()
        // Das Lob ist vorbei. Vor dem ersten Satz der nächsten Übung kann jetzt ein Vorschlag kommen.
        session { it.copy(say = null) }
        consider()
    }

    fun togglePause() = session { s ->
        val since = s.pausedAt
        if (since == null) s.copy(pausedAt = now()) else s.copy(pausedAt = null, pausedTotal = s.pausedTotal + now() - since)
    }

    fun startMax(itemIndex: Int, goal: Int, oneRepMax: Double) {
        item(itemIndex) { a ->
            a.copy(
                maxGoal = goal,
                normalSets = a.normalSets ?: a.sets,
                sets = Rules.maxSteps(oneRepMax, goal, data.settings).map {
                    ActiveSet(kg = it.kg, reps = it.reps, rpe = 8, kind = it.kind, source = it.label, restSec = it.restSec)
                },
            )
        }
        stopRest()
    }

    fun undoMax(itemIndex: Int) = item(itemIndex) { a ->
        if (a.normalSets == null) a else a.copy(maxGoal = null, sets = a.normalSets, normalSets = null)
    }

    fun discardSession() {
        stopRest()
        storeRunning(running.copy(session = null))
        tab(Screen.Training)
    }

    /** Vor der Frage nach dem Beenden zählt auch ein Satz mit, der gerade geändert wird. */
    fun askToEnd(sheet: @Composable () -> Unit) {
        saveReopened()
        this.sheet = sheet
    }

    fun hasResults(): Boolean = running.session?.items.orEmpty().any { i ->
        i.sets.any { it.state == SetState.FERTIG || it.state == SetState.FEHLVERSUCH }
    }

    fun finishSession() {
        saveReopened()
        val s = running.session ?: return
        stopRest()
        val exercises = s.items.mapNotNull { a ->
            val sets = a.sets.filter { it.state == SetState.FERTIG || it.state == SetState.FEHLVERSUCH }
            if (sets.isEmpty() && a.note.isEmpty()) return@mapNotNull null
            LoggedExercise(
                exerciseId = a.exerciseId,
                repMin = a.repMin,
                repMax = a.repMax,
                maxAttempt = a.maxGoal != null,
                sets = sets.map { LoggedSet(it.kg, it.reps, it.rpe, it.kind, failed = it.state == SetState.FEHLVERSUCH, band = it.band) },
                note = a.note,
            )
        }
        // Wurde das Beenden vergessen, zählt die Zeit nur bis zum letzten Satz.
        val lastDone = s.items.flatMap { it.sets }.mapNotNull { it.doneAt }.maxOrNull() ?: s.startedAt
        val end = if (now() - lastDone > 3_600_000L) lastDone else now()
        val seconds = s.elapsedMs(end) / 1000
        val session = Session(
            id = s.id,
            title = s.title,
            planId = s.planId,
            dayId = s.dayId,
            startedAt = s.startedAt,
            durationSec = seconds,
            deload = s.deload,
            exercises = exercises,
            recovery = s.recovery,
            kcal = Rules.strengthKcal(data, exercises, seconds),
            warmupSec = s.warmupSec,
            warmupKind = data.settings.warmupKind.takeIf { s.warmupSec > 0 },
        )
        val records = records(session)
        val changed = changedDay(s)
        update { d ->
            d.copy(
                sessions = d.sessions + session,
                today = null,
                openSummary = session.id.takeIf { d.settings.askAfter && exercises.any { it.sets.isNotEmpty() } },
                plans = d.plans.map { p ->
                    val index = p.days.indexOfFirst { it.id == s.dayId }
                    if (p.id != s.planId || index < 0) return@map p
                    val used = p.days[index].let { day ->
                        // Eine übernommene Empfehlung gilt genau einmal. Ein Deload verbraucht sie nicht.
                        val done = if (s.deload) emptySet() else exercises.filter { it.sets.isNotEmpty() }.map { it.exerciseId }.toSet()
                        day.copy(items = day.items.map { if (it.exerciseId in done) it.copy(useTip = false) else it })
                    }
                    p.copy(nextDay = (index + 1) % p.days.size, days = p.days.toMutableList().also { it[index] = used })
                },
            )
        }
        storeRunning(running.copy(session = null))
        backStack.clear()
        backStack += Screen.Training
        open(Screen.Summary(session.id, records, changed))
    }

    private fun records(session: Session): List<Record> = session.exercises.mapNotNull { e ->
        if (e.workSets.isEmpty() && !e.maxAttempt) return@mapNotNull null
        val exercise = data.exercise(e.exerciseId)
        val before = Rules.past(data, e.exerciseId)
        if (before.isEmpty()) return@mapNotNull null
        val best = Rules.bestMax(e)
        val old = before.mapNotNull { Rules.bestMax(it.log) }.maxOrNull()
        when {
            best != null && old != null && best > old + 0.01 ->
                Record(exercise.name, data.settings.repMax.let { "${it.label} ${oneDigit(it.of(best))} kg, vorher ${oneDigit(it.of(old))} kg" })
            best == null && e.sets.all { it.kg <= 0 } -> {
                val reps = e.sets.filter { !it.failed }.maxOfOrNull { it.reps } ?: 0
                val oldReps = before.flatMap { it.log.sets }.filter { !it.failed }.maxOfOrNull { it.reps } ?: 0
                if (reps > oldReps) Record(exercise.name, "$reps ${exercise.repUnit}, vorher $oldReps") else null
            }
            else -> null
        }
    }

    /** Der Trainingstag, wie er nach den Änderungen dieser Einheit aussähe, oder null ohne Änderung. */
    private fun changedDay(s: ActiveSession): PlanDay? {
        // Woanders ist alles nur für heute getauscht.
        if (s.deload || s.place != null) return null
        val day = data.plans.firstOrNull { it.id == s.planId }?.days?.firstOrNull { it.id == s.dayId }
            ?.let { d -> d.copy(items = d.items.map { it.copy(useTip = false) }) } ?: return null
        val items = s.items.mapIndexedNotNull { i, a ->
            if (a.replaced) return@mapIndexedNotNull null
            val planned = day.items.firstOrNull { it.id == a.planItemId }
            if (a.maxGoal != null) return@mapIndexedNotNull planned
            // Ein Dropset von heute kürzt nicht den Plan.
            val count = a.movedSets + a.beforeDrop.size + a.sets.count { it.kind == SetKind.ARBEIT && it.state != SetState.AUSGELASSEN }
            when {
                count == 0 -> null
                planned != null -> planned.copy(exerciseId = a.exerciseId, superset = if (joined(a, s.items.getOrNull(i + 1))) true else planned.superset && a.superset, sets = count, repMin = a.repMin, repMax = a.repMax)
                else -> PlanItem(exerciseId = a.exerciseId, sets = count, repMin = a.repMin, repMax = a.repMax, ownRest = false)
            }
        }
        return if (items.isEmpty() || items == day.items) null else day.copy(items = items)
    }

    /** Heute neu als Supersatz verbunden und beide Übungen trainiert. */
    private fun joined(a: ActiveItem, next: ActiveItem?) =
        a.superset && next != null && next.sets.any { it.kind == SetKind.ARBEIT && it.state == SetState.FERTIG }

    fun applyDay(day: PlanDay) = update { d ->
        d.copy(plans = d.plans.map { p -> p.copy(days = p.days.map { if (it.id == day.id) day else it }) })
    }

    // ---- Fragen nach dem Training ----

    fun answerQuestion(sessionId: String, change: (Feedback) -> Feedback) = update { d ->
        d.copy(sessions = d.sessions.map { s -> if (s.id == sessionId) s.copy(feedback = change(s.feedback ?: Feedback()).takeIf { !it.empty }) else s })
    }

    fun closeSummary() {
        if (data.openSummary != null) update { it.copy(openSummary = null) }
        tab(Screen.Training)
    }

    fun deleteSession(id: String) {
        val removed = data.sessions.firstOrNull { it.id == id } ?: return
        update { d -> d.copy(sessions = d.sessions.filter { it.id != id }, ignoredImports = ignore(d, id)) }
        message = Message("Einheit gelöscht", "Rückgängig") {
            update { it.copy(sessions = it.sessions + removed, ignoredImports = it.ignoredImports - id) }
        }
    }

    // ---- Intervalle ----

    fun startHiit(activity: String = Activities.HIIT) {
        if (busy()) return
        val c = data.settings
        storeRunning(
            running.copy(
                hiit = HiitRun(now() + HIIT_LEAD_MS, c.hiitRounds, c.hiitWork, c.hiitRest, c.hiitHard, c.hiitExercises, activity = activity),
            ),
        )
        open(Screen.Cardio)
    }

    fun toggleHiit() {
        val h = running.hiit ?: return
        val since = h.pausedAt
        storeRunning(
            running.copy(
                hiit = if (since == null) h.copy(pausedAt = now()) else h.copy(pausedAt = null, pausedTotal = h.pausedTotal + now() - since),
            ),
        )
    }

    /** Öffnet ein Workout zum Ansehen und Anpassen. */
    fun openHiit(workout: HiitWorkout) {
        hiitPlan = workout
        open(Screen.HiitPlan)
    }

    /** Mischt ein neues Workout. Was zuletzt dran war, kommt möglichst nicht gleich wieder. */
    fun mixHiit(level: Intensity) {
        val last = hiitPlan?.takeIf { it.random } ?: data.hiitLast
        hiitPlan = HiitMix.create(level, last?.exercises.orEmpty().toSet())
        if (screen != Screen.HiitPlan) open(Screen.HiitPlan)
    }

    fun startHiit(workout: HiitWorkout) {
        if (busy() || workout.exercises.isEmpty()) return
        update { it.copy(hiitLast = workout) }
        storeRunning(
            running.copy(
                hiit = HiitRun(
                    now() + HIIT_LEAD_MS, workout.intervals, workout.workSec, workout.restSec, workout.level == Intensity.HART,
                    List(workout.rounds) { workout.moves }.flatten(), name = workout.name, perRound = workout.exercises.size, intensity = workout.level,
                ),
            ),
        )
        open(Screen.Cardio)
    }

    /** Ein mitgeliefertes oder gemischtes Workout wird beim Bearbeiten zur eigenen Kopie. */
    fun editHiit(workout: HiitWorkout?) {
        hiitEdit = when {
            workout == null -> HiitWorkout(name = "", exercises = emptyList(), rounds = 3)
            data.hiitWorkouts.any { it.id == workout.id } -> workout
            else -> workout.copy(id = newId(), name = if (workout.random) "" else "Mein ${workout.name}", random = false)
        }
        open(Screen.HiitEdit)
    }

    fun saveHiit() {
        val edited = hiitEdit?.takeIf { it.exercises.isNotEmpty() } ?: return
        val saved = edited.copy(name = edited.name.trim().ifEmpty { "Eigenes HIIT" })
        update { d ->
            val known = d.hiitWorkouts.any { it.id == saved.id }
            d.copy(
                hiitWorkouts = if (known) d.hiitWorkouts.map { if (it.id == saved.id) saved else it } else d.hiitWorkouts + saved,
                hiitLast = if (d.hiitLast?.id == saved.id) saved else d.hiitLast,
            )
        }
        hiitPlan = saved
        back()
        if (screen != Screen.HiitPlan) open(Screen.HiitPlan)
        message = Message("${saved.name} gespeichert")
    }

    fun deleteHiit(id: String) {
        val before = data
        update { d -> d.copy(hiitWorkouts = d.hiitWorkouts.filter { it.id != id }, hiitLast = d.hiitLast?.takeIf { it.id != id }) }
        tab(Screen.Training)
        message = Message("Workout gelöscht", "Rückgängig") { update { it.copy(hiitWorkouts = before.hiitWorkouts, hiitLast = before.hiitLast) } }
    }

    private fun hiit(change: (HiitRun, HiitPhase) -> HiitRun) {
        val h = running.hiit ?: return
        storeRunning(running.copy(hiit = change(h, HiitPhase.at(h, now()))))
    }

    /** In der Übung geht es weiter zur Pause, in der Pause und vor dem Start gleich zur nächsten Übung. */
    fun skipHiit() = hiit { h, phase ->
        val target = when (phase.kind) {
            HiitPhase.Kind.VORLAUF -> 0
            HiitPhase.Kind.ARBEIT -> h.startOf(phase.round) + h.workSec * 1000L
            HiitPhase.Kind.PAUSE -> h.startOf(phase.round + 1)
            HiitPhase.Kind.FERTIG -> return@hiit h
        }
        h.copy(
            jumpedMs = h.jumpedMs + target - h.position(now()),
            skipped = if (phase.kind == HiitPhase.Kind.ARBEIT) h.skipped + phase.round else h.skipped,
        )
    }

    fun longerHiitRest() = hiit { h, phase ->
        if (phase.kind != HiitPhase.Kind.PAUSE) h else h.copy(extraRest = h.extraRest + (phase.round to (h.extraRest[phase.round] ?: 0) + 15))
    }

    /** Tauscht die nächste Übung gegen ihre leise Variante, auch in den folgenden Durchgängen. */
    fun quietHiit() = hiit { h, phase ->
        val from = if (phase.kind == HiitPhase.Kind.VORLAUF) 0 else phase.round + 1
        val loud = h.exercises.getOrNull(from)
        val quiet = HiitMoves.byId[loud]?.quiet
        if (h.perRound == 0 || quiet == null) h else h.copy(exercises = h.exercises.mapIndexed { i, id -> if (i >= from && id == loud) quiet else id })
    }

    fun finishHiit(save: Boolean) {
        val h = running.hiit ?: return
        // War der Bildschirm am Ende aus, zählt die Zeit danach nicht mit.
        val late = (h.position(now()) - h.totalMs).coerceAtLeast(0)
        val at = h.position(now()) - late
        val seconds = (h.elapsedMs(now()) - late).coerceAtLeast(0) / 1000
        storeRunning(running.copy(hiit = null))
        if (!save || seconds <= 0) {
            tab(Screen.Training)
            return
        }
        val done = (0 until h.rounds).filter { it !in h.skipped && h.startOf(it) + h.workSec * 1000L <= at }
        val activity = data.activity(h.activity)
        val session = Session(
            kind = SessionKind.HIIT,
            title = h.name ?: activity.name,
            startedAt = h.startedAt,
            durationSec = seconds,
            rounds = done.size.takeIf { h.perRound == 0 },
            activity = activity.id,
            intensity = h.intensity,
            kcal = ActivityKcal.of(activity, data.bodyKg, seconds, h.intensity),
            moves = done.mapNotNull(h::exerciseAt),
        )
        update { it.copy(sessions = it.sessions + session) }
        replace(Screen.Summary(session.id, emptyList(), null))
    }

    // ---- Alle Trainingsarten ----

    /** Es läuft immer nur ein Training. */
    private fun busy(): Boolean {
        if (!running.any) return false
        message = Message("Beende erst das laufende Training.")
        return true
    }

    /** Auswahl für den ersten Reiter. Die gewählte Art bleibt eingestellt. */
    fun chooseActivity() {
        if (busy()) return
        tab(Screen.Training)
        picker = ::showActivity
    }

    fun showActivity(id: String) {
        settings { it.copy(activity = id) }
        tab(Screen.Training)
    }

    /** Zuletzt genutzte Arten, aufgefüllt mit gängigen. */
    fun recentActivities(count: Int): List<Activity> {
        val used = data.sessions.filter { !it.skipped }.sortedByDescending { it.startedAt }.map { Activities.of(it).id }
        return (listOf(data.settings.activity) + used + listOf(Activities.STRENGTH, Activities.HIIT, "wandern", Activities.BOULDER, Activities.RUN, "yoga"))
            .distinct().filter { id -> id in Activities.byId || data.customActivities.any { it.id == id } }.take(count).map(data::activity)
    }

    fun addActivity(name: String, intensity: Intensity): String {
        val custom = CustomActivity(name = name.trim(), intensity = intensity)
        update { it.copy(customActivities = it.customActivities + custom) }
        return custom.id
    }

    fun deleteActivity(id: String) = update { d ->
        d.copy(
            customActivities = d.customActivities.filter { it.id != id },
            settings = if (d.settings.activity == id) d.settings.copy(activity = Activities.STRENGTH) else d.settings,
        )
    }

    /** Wie beim letzten Mal, sonst mittel oder wie bei der eigenen Art angelegt. */
    fun usualIntensity(id: String): Intensity =
        data.sessions.filter { it.activity == id && it.intensity != null }.maxByOrNull { it.startedAt }?.intensity
            ?: data.customActivities.firstOrNull { it.id == id }?.intensity ?: Intensity.MITTEL

    fun startLive(id: String, intensity: Intensity, goalKm: Double? = null, goalMin: Int? = null) {
        if (busy()) return
        val a = data.activity(id)
        val live = LiveActivity(
            activity = id, startedAt = now(), intensity = intensity, goalKm = goalKm, goalMin = goalMin,
            packKg = if (a.onFoot) data.settings.packKg else 0.0, laneM = data.settings.laneM,
        )
        storeRunning(running.copy(live = live))
        open(Screen.Live)
    }

    fun live(change: (LiveActivity) -> LiveActivity) {
        val current = running.live ?: return
        storeRunning(running.copy(live = change(current)))
    }

    fun toggleLive() = live {
        val since = it.pausedAt
        if (since == null) it.copy(pausedAt = now()) else it.copy(pausedAt = null, pausedTotal = it.pausedTotal + now() - since)
    }

    /** Führt aus jedem Bildschirm zurück ins laufende Training. */
    fun openRunning() {
        when {
            running.session != null -> openWorkout()
            running.live != null -> {
                tab(Screen.Training)
                open(Screen.Live)
            }
            running.hiit != null -> {
                tab(Screen.Training)
                open(Screen.Cardio)
            }
        }
    }

    /** Verbindet die Aufzeichnung mit dem laufenden Training oder beendet sie. */
    private fun follow(live: LiveActivity?) {
        val app = getApplication<Application>()
        if (live == null || !data.activity(live.activity).gps) {
            TrackService.stop(app)
            Tracker.forget()
            return
        }
        Tracker.open(app, live)
        if (live.pausedAt != null) Tracker.split()
        TrackService.start(app)
    }

    /** Nach einem Absturz oder einer neuen Erlaubnis geht die Aufzeichnung weiter, sobald die App sichtbar ist. */
    fun resumeTracking() {
        running.live?.let(::follow)
    }

    fun kcal(l: LiveActivity, seconds: Long, track: TrackView): Int? {
        val a = data.activity(l.activity)
        val km = if (a.template == Template.BAHNEN) l.laps * l.laneM / 1000.0 else track.meters / 1000
        return ActivityKcal.of(
            a, data.bodyKg, seconds, l.intensity, km, track.ascent.roundToInt(), l.packKg,
            track.downhillSec.takeIf { track.points.size > 1 },
        )
    }

    fun finishLive(save: Boolean) {
        val l = running.live ?: return
        val a = data.activity(l.activity)
        val seconds = l.elapsedMs(now()) / 1000
        val track = if (a.gps) Tracker.view else TrackView()
        val moved = track.points.size > 1
        val lanes = l.laps.takeIf { a.template == Template.BAHNEN && it > 0 }
        val session = Session(
            kind = kind(a),
            title = title(a),
            startedAt = l.startedAt,
            durationSec = seconds,
            distanceKm = lanes?.let { it * l.laneM / 1000.0 } ?: (track.meters / 1000).takeIf { moved && it >= 0.05 },
            kcal = kcal(l, seconds, track),
            activity = a.id,
            intensity = l.intensity,
            ascentM = track.ascent.roundToInt().takeIf { moved && track.alt != null },
            descentM = track.descent.roundToInt().takeIf { moved && track.alt != null },
            maxAltM = track.maxAlt?.roundToInt()?.takeIf { moved },
            packKg = l.packKg.takeIf { it > 0 },
            laneM = l.laneM.takeIf { lanes != null },
            laps = lanes,
            climbs = l.climbs,
            track = if (moved) TrackCode.encode(track.points) else null,
            downhillSec = track.downhillSec.takeIf { moved && a.id in Activities.DOWNHILL },
        )
        if (save) update { it.copy(sessions = it.sessions + session) }
        storeRunning(running.copy(live = null))
        Tracker.close(getApplication(), l.id)
        if (save) replace(Screen.Summary(session.id, emptyList(), null)) else tab(Screen.Training)
    }

    /** Läufe und Intervalle behalten ihre Art von früher, damit alle Auswertungen sie kennen. */
    private fun kind(a: Activity) = when {
        a.id == Activities.RUN -> SessionKind.LAUF
        a.template == Template.INTERVALLE -> SessionKind.HIIT
        else -> SessionKind.SPORT
    }

    private fun title(a: Activity) = if (a.id == Activities.RUN) "Lauf" else a.name

    /** Nachgetragene Einheit speichern oder eine selbst erfasste ändern. */
    fun saveEntry(entry: Session, activity: Activity): Session {
        val old = data.sessions.firstOrNull { it.id == entry.id }
        val same = old != null && Activities.of(old).id == activity.id
        val saved = calculate(
            entry.copy(
                kind = if (same) old.kind else kind(activity),
                title = if (same) old.title else title(activity),
                activity = activity.id,
                byHand = old?.byHand ?: true,
            ),
        )
        update { d -> d.copy(sessions = d.sessions.filter { it.id != saved.id } + saved) }
        return saved
    }

    fun setIntensity(id: String, intensity: Intensity) = update { d ->
        d.copy(sessions = d.sessions.map { if (it.id == id) calculate(it.copy(intensity = intensity)) else it })
    }

    /** Von Hand eingetragene und gemessene Kalorien bleiben, alles andere wird neu gerechnet. */
    private fun calculate(s: Session): Session {
        if (s.ownKcal || s.source != Source.MANUELL) return s
        val kcal = ActivityKcal.of(
            Activities.of(s), data.bodyKg, s.durationSec, s.intensity ?: Intensity.MITTEL, s.distanceKm, s.ascentM, s.packKg ?: 0.0, s.downhillSec,
        )
        return s.copy(kcal = kcal)
    }

    // ---- Übungen und Körper ----

    fun saveExercise(exercise: Exercise): Exercise {
        val saved = if (exercise.id.isEmpty()) exercise.copy(id = "eigene-${newId()}", custom = true) else exercise
        update { d -> d.copy(customExercises = d.customExercises.filter { it.id != saved.id } + saved) }
        return saved
    }

    fun saveMeasurement(measurement: Measurement) =
        update { d -> d.copy(measurements = d.measurements.filter { it.id != measurement.id } + measurement) }

    fun deleteMeasurement(measurement: Measurement) {
        update { d -> d.copy(measurements = d.measurements.filter { it.id != measurement.id }, ignoredImports = ignore(d, measurement.id)) }
        message = Message("Messung gelöscht", "Rückgängig") {
            update { it.copy(ignoredImports = it.ignoredImports - measurement.id) }
            saveMeasurement(measurement)
        }
    }

    private fun ignore(d: AppData, id: String): Set<String> =
        if (id.startsWith(HealthMerge.PREFIX) || id.startsWith(ScaleTalk.PREFIX)) d.ignoredImports + id else d.ignoredImports

    // ---- Empfehlungen für die nächste Woche ----

    fun applyAdvice(plan: Plan, chosen: List<Advice>) {
        updatePlan(plan.id) { WeekAdvice.apply(data, it, chosen, LocalDate.now()) }
        message = Message("In den Plan übernommen", "Rückgängig") { updatePlan(plan.id) { plan } }
    }

    // ---- Health Connect ----

    private val gateway: HealthGateway = healthGateway(app)
    var health by mutableStateOf<HealthState?>(null)
        private set
    var syncing by mutableStateOf(false)
        private set
    /** Zeit des letzten Abgleichs, 0 vor dem ersten. */
    var lastSync by mutableLongStateOf(0L)
        private set
    /** Welche App beim letzten Abgleich was geliefert hat. */
    var feed by mutableStateOf(HealthFeed())
        private set
    /** Health Connect ist verbunden, Schlaf, Grundumsatz oder VO₂max sind aber noch nicht erlaubt. */
    var accessMissing by mutableStateOf(false)
        private set

    /** Gleicht mit der Uhr ab. Ohne [force] höchstens alle fünf Minuten. */
    fun syncHealth(force: Boolean = false) {
        if (syncing || (!force && now() - lastSync < SYNC_PAUSE_MS)) return
        syncing = true
        viewModelScope.launch {
            try {
                val state = gateway.state()
                health = state
                if (state == HealthState.VERBUNDEN) {
                    val snapshot = gateway.read(SYNC_DAYS)
                    val before = data.sessions.map { it.id }.toSet()
                    val merged = HealthMerge.apply(data, snapshot)
                    if (merged != data) update { merged }
                    lastSync = now()
                    feed = snapshot.feed
                    accessMissing = !snapshot.mayReadBody
                    if (force) message = Message(syncResult(snapshot, before))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Health Connect meldet Fehler je nach Android-Version mit ganz verschiedenen Typen.
                Log.w("Gainsferatu", "Abgleich mit Health Connect fehlgeschlagen", e)
                if (force) message = Message("Health Connect antwortet nicht. Versuch es später noch einmal.")
            } finally {
                syncing = false
            }
        }
    }

    private fun syncResult(snapshot: HealthSnapshot, before: Set<String>): String {
        val new = data.sessions.count { it.id !in before }
        return when {
            !snapshot.mayReadWorkouts -> "Der Zugriff auf Trainings fehlt. Erlaube „Training“ in den Einstellungen unter Uhr."
            new == 1 -> "Abgeglichen, 1 neues Training"
            new > 1 -> "Abgeglichen, $new neue Trainings"
            snapshot.feed.samsungSilent(now()) -> "Abgeglichen, aber Samsung Health hat seit einem Tag nichts geliefert."
            snapshot.workouts.isEmpty() -> "Abgeglichen. In Health Connect liegt noch kein Training."
            else -> "Abgeglichen, nichts Neues"
        }
    }

    // ---- Waage ----

    val scale = ScaleControl(this, scaleGateway(app))

    // ---- Plan importieren ----

    var importDraft by mutableStateOf<ImportDraft?>(null)
    var importing by mutableStateOf(false)
        private set
    var importError by mutableStateOf<String?>(null)

    /** Nimmt die Übung an, die gerade in der Bibliothek zum Zuordnen gewählt wird. */
    private var onAssign: ((Exercise) -> Unit)? = null

    fun openImport(text: String = "") {
        importDraft = null
        importError = null
        open(Screen.PlanImport(text))
        if (AlphaProgression.code(text) != null) readPlan(text)
    }

    /** Liest einen Link von Alpha Progression, eine CSV-Tabelle oder freien Text. */
    fun readPlan(text: String) {
        if (importing) return
        importError = null
        importing = true
        viewModelScope.launch {
            try {
                val code = AlphaProgression.code(text)
                val raw = if (code == null) {
                    PlanImport.parse(text)
                } else {
                    val page = withContext(Dispatchers.IO) { download(AlphaProgression.url(code)) }
                    AlphaProgression.parse(page)
                }
                importDraft = ImportDraft(
                    name = raw.name ?: "Importierter Plan",
                    days = raw.days.map { d ->
                        ImportDay(d.name, d.items.map { ImportLine(it, ExerciseMatcher.match(it.name, it.equipment, data.customExercises)) })
                    },
                    notes = raw.notes,
                )
            } catch (e: PlanImportException) {
                importError = e.message
            } catch (e: IOException) {
                Log.w("Gainsferatu", "Plan nicht geladen", e)
                importError = "Der Plan lässt sich gerade nicht laden. Prüf deine Internetverbindung."
            } finally {
                importing = false
            }
        }
    }

    fun chooseImport(day: Int, line: Int) {
        onAssign = { e -> editImport(day, line) { it.copy(match = Match(e, true)) } }
        open(Screen.Library(LibraryMode.ZUORDNEN))
    }

    fun assignImport(exercise: Exercise) {
        onAssign?.invoke(exercise)
        onAssign = null
    }

    fun editImport(day: Int, line: Int, change: (ImportLine) -> ImportLine) {
        val draft = importDraft ?: return
        importDraft = draft.copy(
            days = draft.days.mapIndexed { i, d ->
                if (i != day) d else d.copy(lines = d.lines.mapIndexed { j, l -> if (j == line) change(l) else l })
            },
        )
    }

    fun saveImport() {
        val draft = importDraft ?: return
        val created = mutableMapOf<Pair<String, Equipment>, Exercise>()
        val plan = Plan(
            name = draft.name.trim().ifEmpty { "Importierter Plan" },
            days = draft.days.map { d ->
                PlanDay(
                    name = d.name,
                    items = d.lines.filter { it.include }.map { l ->
                        val found = l.match.exercise
                        val exercise = if (l.match.isNew) created.getOrPut(found.name to found.equipment) { saveExercise(found) } else found
                        PlanItem(
                            exerciseId = exercise.id,
                            sets = l.raw.sets,
                            repMin = l.raw.repMin,
                            repMax = l.raw.repMax,
                            restSec = l.raw.restSec ?: Rules.defaultRest(exercise, data.settings),
                            ownRest = l.raw.restSec != null,
                            superset = l.raw.superset,
                        )
                    },
                )
            }.filter { it.items.isNotEmpty() },
        )
        savePlan(plan)
        if (draft.standard) makeStandard(plan.id)
        importDraft = null
        message = Message("${plan.name} ist gespeichert")
        if (planFromHistory) {
            // Zurück zu den Trainings, die vielleicht noch zu übernehmen sind. Neue Übungen gibt es jetzt schon.
            historyDraft = historyDraft?.let { h ->
                h.copy(lines = h.lines.map { l -> created[l.match.exercise.name to l.match.exercise.equipment]?.takeIf { l.match.isNew }?.let { l.copy(match = Match(it, l.match.certain)) } ?: l })
            }
            back()
        } else if (draft.standard) {
            tab(Screen.Training)
        } else {
            tab(Screen.Training)
            planMenu = true
        }
    }

    // ---- Trainings aus einer anderen App ----

    var historyDraft by mutableStateOf<HistoryDraft?>(null)

    fun openHistory() {
        historyDraft = null
        importError = null
        if (screen != Screen.HistoryImport) open(Screen.HistoryImport)
    }

    /** Eine Datei kann einen Plan oder die Trainings aus Alpha Progression oder Hevy enthalten. */
    fun readFile(text: String) {
        if (importing) return
        if (AlphaHistory.matches(text) || HevyHistory.matches(text)) {
            openHistory()
            readHistory(text)
        } else if (screen == Screen.HistoryImport) {
            importError = "Das ist nicht die richtige Datei. Wähl beim Export in Alpha Progression oder Hevy die Workouts."
        } else {
            if (screen !is Screen.PlanImport) openImport()
            readPlan(text)
        }
    }

    private fun readHistory(text: String) {
        importing = true
        viewModelScope.launch {
            try {
                val custom = data.customExercises
                historyDraft = withContext(Dispatchers.Default) {
                    val raw = if (HevyHistory.matches(text)) HevyHistory.parse(text) else AlphaHistory.parse(text)
                    val names = raw.sessions.flatMap { s -> s.exercises.map { it.name } }.distinct()
                    val timed = raw.sessions.flatMap { it.exercises }.groupBy { it.name }.filterValues { all -> all.all { e -> e.sets.all { it.seconds } } }.keys
                    HistoryDraft(
                        raw,
                        names.map { name ->
                            val match = ExerciseMatcher.match(name.name, name.equipment, custom)
                            HistoryLine(name, if (match.isNew && name in timed) match.copy(exercise = match.exercise.copy(timed = true)) else match)
                        },
                    )
                }
            } catch (e: PlanImportException) {
                importError = e.message
            } finally {
                importing = false
            }
        }
    }

    fun chooseHistory(name: RawName) {
        onAssign = { e -> editHistory(name) { it.copy(match = Match(e, true)) } }
        open(Screen.Library(LibraryMode.ZUORDNEN))
    }

    fun editHistory(name: RawName, change: (HistoryLine) -> HistoryLine) {
        val draft = historyDraft ?: return
        historyDraft = draft.copy(lines = draft.lines.map { if (it.name == name) change(it) else it })
    }

    /** Der Plan entsteht gerade aus fremden Trainings, darunter liegt noch deren Vorschau. */
    val planFromHistory: Boolean get() = screen is Screen.PlanImport && backStack.getOrNull(backStack.size - 2) == Screen.HistoryImport

    fun historyPlan(): List<RawDay> {
        val draft = historyDraft ?: return emptyList()
        return HistoryImport.plan(draft.raw, draft.span, LocalDate.now(), draft.lines.filter { it.include }.associate { it.name to it.match.exercise })
    }

    /** Macht aus dem letzten Training jeder Einheit einen Plan zum Prüfen. */
    fun planFromHistory() {
        val lines = historyDraft?.lines.orEmpty().associateBy { it.name }
        val days = historyPlan()
        if (days.isEmpty()) return
        importError = null
        importDraft = ImportDraft(
            name = "Plan aus Hevy",
            days = days.map { d -> ImportDay(d.name, d.items.map { ImportLine(it, lines.getValue(RawName(it.name, it.equipment)).match) }) },
            notes = emptyList(),
            standard = data.standardPlan == null,
        )
        open(Screen.PlanImport(""))
    }

    fun saveHistory() {
        val draft = historyDraft ?: return
        val sessions = HistoryImport.fresh(data, draft.raw, draft.span, LocalDate.now())
        val used = sessions.flatMap { s -> s.exercises.map { it.name } }.toSet()
        val customBefore = data.customExercises.map { it.id }.toSet()
        val created = mutableMapOf<Pair<String, Equipment>, Exercise>()
        val ids = draft.lines.filter { it.include && it.name in used }.associate { l ->
            val found = l.match.exercise
            l.name to (if (l.match.isNew) created.getOrPut(found.name to found.equipment) { saveExercise(found) } else found).id
        }
        val result = HistoryImport.apply(data, sessions, ids)
        update { result.data }
        val newExercises = created.values.map { it.id }.toSet() - customBefore
        historyDraft = null
        tab(Screen.Statistics)
        message = Message(if (result.added.size == 1) "1 Einheit übernommen" else "${result.added.size} Einheiten übernommen", "Rückgängig") {
            update { d ->
                d.copy(
                    sessions = d.sessions.filter { it.id !in result.added } + result.replaced,
                    customExercises = d.customExercises.filter { it.id !in newExercises },
                )
            }
        }
    }

    // ---- Handywechsel ----

    fun exportJson(): String = BackupCodec.encode(Backup(exportedAt = now(), data = data, running = running))

    fun import(backup: Backup) {
        val oldData = data
        val oldRunning = running
        RestAlarm.cancel(getApplication())
        update { CycleStats.remember(backup.data, LocalDate.now()) }
        // Der aufgezeichnete Weg eines laufenden Trainings steht nicht in der Sicherung.
        storeRunning(backup.running.copy(live = null, session = backup.running.session?.copy(restEndsAt = null, restStartedAt = null, warmup = null)))
        tab(Screen.Training)
        message = Message("Alles übernommen", "Rückgängig") {
            update { oldData }
            storeRunning(oldRunning)
            tab(Screen.Training)
        }
    }

    private fun now() = System.currentTimeMillis()

    companion object {
        private const val SYNC_PAUSE_MS = 5 * 60_000L

        /** Ältere Daten gibt Health Connect ohne Sonderrecht nicht heraus. */
        private const val SYNC_DAYS = 30L

        /** Nur für Tests austauschbar. */
        var healthGateway: (Application) -> HealthGateway = { HealthConnect(it) }
        var download: (String) -> String = AlphaProgression::download
        var scaleGateway: (Application) -> ScaleGateway = { BluetoothScale(it) }
        var watchGateway: (Application) -> WatchGateway = { WearGateway(it) }

        const val WARMUP_REST = 60
        val WARMUP_SECONDS = 10..3600
        private const val DROPS = 2
        const val DROP = "Dropset"
        const val CHANGED = "Angepasst"
        private val REST_RANGE = 15..600
        private const val EXTRA_REST = 60
        private const val EVENTS = 300
        const val HIIT_LEAD_MS = 5_000L
        const val FIRST_TIME = "Zum ersten Mal"
        const val ADOPTED = "Empfehlung übernommen"
        const val AS_BEFORE = "Wie der Satz davor"
        const val LAST_TIME = "Stand vom letzten Mal"
    }
}
