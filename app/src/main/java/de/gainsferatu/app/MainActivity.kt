package de.gainsferatu.app

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import de.gainsferatu.app.data.ActiveSession
import de.gainsferatu.app.data.Activities
import de.gainsferatu.app.data.LiveActivity
import de.gainsferatu.app.data.Template
import de.gainsferatu.app.data.BackupCodec
import de.gainsferatu.app.data.BackupException
import de.gainsferatu.app.data.SetKind
import de.gainsferatu.app.health.HealthConnect
import de.gainsferatu.app.health.HealthState
import de.gainsferatu.app.ui.*
import kotlinx.coroutines.delay
import java.io.IOException
import java.time.LocalDate
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val vm by viewModels<AppViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        setContent { GainsferatuTheme { App(vm, this) } }
        if (savedInstanceState == null) openShared(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openShared(intent)
    }

    /** Was eine andere App teilt, öffnet gleich den passenden Import: ein Plan als Text oder eine Datei. */
    private fun openShared(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        val file = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.takeIf { it.scheme == "content" }
        if (file != null) {
            openFile(vm, this, file)
        } else {
            vm.openImport(intent.getStringExtra(Intent.EXTRA_TEXT) ?: return)
        }
    }

    override fun onStart() {
        super.onStart()
        RestAlarm.appVisible = true
        FloatingTimer.hide()
        vm.resumeTracking()
        vm.syncHealth()
        vm.scale.listen()
        Updater.appShown(this)
    }

    override fun onStop() {
        RestAlarm.appVisible = false
        Updater.appHidden()
        vm.scale.close()
        vm.running.session?.let { s ->
            val ends = s.restEndsAt ?: return@let
            FloatingTimer.show(this, s.restStartedAt ?: ends, ends)
        }
        vm.flush()
        super.onStop()
    }
}

@Composable
fun App(vm: AppViewModel, activity: ComponentActivity) {
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.message = Message(if (write(activity, uri, vm.exportJson())) "Sicherung gespeichert" else "Speichern hat nicht geklappt")
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openBackup(vm, activity, uri)
    }
    val askHealth = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        vm.syncHealth(force = true)
    }
    val connect = {
        if (vm.health == HealthState.UPDATE) openHealthConnectStore(activity) else askHealth.launch(HealthConnect.PERMISSIONS)
    }
    val turnOnBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.scale.connect()
    }
    val askScale = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        when {
            !vm.scale.allowed -> vm.scale.error = "Ohne die Erlaubnis für Geräte in der Nähe findet die App die Waage nicht. Du kannst sie in den Android-Einstellungen der App nachholen."
            !vm.scale.bluetoothOn -> openPage(activity) { turnOnBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
            else -> vm.scale.connect()
        }
    }
    val floatAccess = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (FloatingTimer.allowed(activity)) {
            vm.sheet = null
            vm.message = Message("Der schwebende Timer ist an")
        } else {
            vm.sheet = { FloatBlockedSheet(vm, activity) }
        }
    }
    val allowFloat = { openPage(activity) { floatAccess.launch(FloatingTimer.permissionPage(activity)) } }
    val pickPlan = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openFile(vm, activity, uri)
    }
    val fileName = "gainsferatu-${LocalDate.now()}.json"
    val screen = vm.screen
    val isTab = screen == Screen.Training || screen == Screen.Statistics || screen == Screen.Body

    KeepScreenOn(activity, screen == Screen.Workout || (screen == Screen.Cardio && vm.running.hiit != null))
    // Bei 0 verschwindet die Zeit. Lief sie ab, während die App zu war, räumt das hier beim Öffnen auf.
    val restEndsAt = vm.running.session?.restEndsAt
    LaunchedEffect(restEndsAt) {
        while (restEndsAt != null && vm.running.session?.restEndsAt == restEndsAt) {
            val left = restEndsAt - System.currentTimeMillis()
            if (left <= 0) vm.restOver() else delay(left)
        }
    }
    BackHandler(vm.sheet != null || vm.picker != null || vm.planMenu || vm.backStack.size > 1 || screen != Screen.Training) {
        if (screen == Screen.PlanEdit && vm.sheet == null) leavePlanEditor(vm) else vm.back()
    }

    Box(Modifier.fillMaxSize().nightLight()) {
        Column(Modifier.fillMaxSize()) {
            // Auf den drei Bereichen reicht die Leiste unten bis an den Rand, sonst hält der Inhalt selbst Abstand.
            val edges = WindowInsets.safeDrawing.let { if (isTab) it.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal) else it }
            Box(Modifier.weight(1f).windowInsetsPadding(edges)) {
                key(screen) {
                    when (screen) {
                        Screen.Training -> TrainingScreen(vm)
                        is Screen.Day -> DayScreen(
                            vm, screen.id,
                            askNotifications = {
                                if (Build.VERSION.SDK_INT >= 33 && !RestAlarm.canNotify(activity)) {
                                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onStarted = {
                                if (FloatingTimer.shouldExplain(activity)) {
                                    FloatingTimer.explained(activity)
                                    vm.sheet = { FloatSheet(vm, allowFloat) }
                                }
                            },
                        )
                        Screen.Statistics -> StatisticsScreen(vm)
                        is Screen.StatExercise -> StatExerciseScreen(vm, screen)
                        Screen.StatMuscles -> StatMusclesScreen(vm)
                        is Screen.StatMuscle -> StatMuscleScreen(vm, screen.muscle)
                        Screen.Cycles -> CyclesScreen(vm)
                        Screen.Bests -> BestsScreen(vm)
                        Screen.NextWeek -> NextWeekScreen(vm)
                        Screen.CardNew -> CardNewScreen(vm)
                        Screen.CardOrder -> CardOrderScreen(vm)
                        Screen.Body -> BodyScreen(vm, connect)
                        Screen.Energy -> EnergyScreen(vm)
                        Screen.Steps -> StepsScreen(vm)
                        Screen.Sport -> SportScreen(vm)
                        Screen.BodyData -> BodyDataScreen(vm)
                        Screen.Scale -> ScaleScreen(vm) { askScale.launch(SCALE_PERMISSIONS) }
                        is Screen.Measure -> MeasureScreen(vm, screen.id)
                        is Screen.PlanImport -> PlanImportScreen(vm, screen.text) { pickPlan.launch(arrayOf("*/*")) }
                        Screen.HistoryImport -> HistoryImportScreen(vm) { pickPlan.launch(arrayOf("*/*")) }
                        Screen.PlanEdit -> PlanEditScreen(vm)
                        is Screen.DayEdit -> DayEditScreen(vm, screen.dayId)
                        is Screen.Library -> LibraryScreen(vm, screen)
                        is Screen.ExerciseInfo -> ExerciseInfoScreen(vm, screen)
                        is Screen.ExerciseEdit -> ExerciseEditScreen(vm, screen.id)
                        Screen.Workout -> WorkoutScreen(vm)
                        is Screen.MaxAttempt -> MaxScreen(vm, screen.item)
                        is Screen.Summary -> SummaryScreen(vm, screen)
                        is Screen.SessionInfo -> SessionInfoScreen(vm, screen.sessionId)
                        Screen.Cardio -> CardioScreen(vm)
                        Screen.HiitFree -> HiitFreeScreen(vm)
                        Screen.HiitPlan -> HiitPlanScreen(vm)
                        Screen.HiitEdit -> HiitEditScreen(vm)
                        is Screen.HiitPick -> HiitPickScreen(vm, screen.free)
                        Screen.Live -> LiveScreen(vm)
                        is Screen.Entry -> EntryScreen(vm, screen)
                        is Screen.StatActivity -> StatActivityScreen(vm, screen.id)
                        Screen.Coach -> CoachScreen(vm)
                        is Screen.PlaceEdit -> PlaceEditScreen(vm, screen)
                        Screen.ImageSources -> ImageSourcesScreen(vm)
                        Screen.Options -> OptionsScreen(
                            vm,
                            onExport = { BackupShare.share(activity, fileName, vm.exportJson()) },
                            onSaveFile = { saveFile.launch(fileName) },
                            // Manche Dateimanager melden JSON-Dateien mit einem anderen Typ, deshalb sind alle wählbar.
                            onConnect = connect,
                            onManageHealth = { if (vm.accessMissing || !openHealthAccess(activity)) connect() },
                            onImport = { pickFile.launch(arrayOf("*/*")) },
                            onAllowFloat = allowFloat,
                        )
                    }
                }
                MessageBar(vm, Modifier.align(Alignment.BottomCenter))
            }
            if (isTab) {
                if (!vm.running.any) UpdateBar(vm)
                vm.running.session?.let { RunningBar(vm, it) }
                vm.running.live?.let { LiveBar(vm, it) }
                TabBar(vm, screen)
            }
        }
        if (vm.planMenu && screen == Screen.Training) PlanMenu(vm)
        vm.picker?.let { ActivityPicker(vm, it) }
        vm.sheet?.let { sheet -> SheetHost({ vm.sheet = null }) { sheet() } }
        if (vm.data.settings.mailButton) {
            MailButton(vm) {
                val to = vm.data.settings.mailTo
                if (to.isEmpty()) {
                    vm.sheet = { MailToSheet(vm) }
                } else {
                    Feedback.send(activity, to, screen.title) {
                        vm.message = Message("Keine E-Mail-App gefunden. Richte zum Beispiel Gmail ein.")
                    }
                }
            }
        }
    }
}

private fun write(activity: ComponentActivity, uri: Uri, text: String): Boolean = try {
    val stream = activity.contentResolver.openOutputStream(uri, "wt")
    stream?.use { it.write(text.encodeToByteArray()) } != null
} catch (_: IOException) {
    false
}

/** Liest eine Textdatei. Excel speichert CSV auf Deutsch oft nicht als UTF-8, sondern als Windows-1252. */
private fun openFile(vm: AppViewModel, activity: ComponentActivity, uri: Uri) {
    val text = read(activity, uri)
    when {
        text != null -> vm.readFile(text)
        vm.screen is Screen.PlanImport || vm.screen == Screen.HistoryImport -> vm.importError = "Die Datei lässt sich nicht lesen."
        else -> vm.message = Message("Die Datei lässt sich nicht lesen.")
    }
}

private fun read(activity: ComponentActivity, uri: Uri): String? = try {
    activity.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { bytes ->
        val text = bytes.decodeToString()
        if ('\uFFFD' in text) String(bytes, charset("windows-1252")) else text
    }
} catch (_: IOException) {
    null
}

/** Öffnet in Health Connect die Rechte von Gainsferatu. Das geht auch, wenn die App dort in der Liste fehlt. */
private fun openHealthAccess(activity: ComponentActivity): Boolean = try {
    val page = if (Build.VERSION.SDK_INT >= 34) {
        Intent("android.health.connect.action.MANAGE_HEALTH_PERMISSIONS").putExtra(Intent.EXTRA_PACKAGE_NAME, activity.packageName)
    } else {
        Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
    }
    activity.startActivity(page)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

/** Manche Hersteller bieten eine Einstellungsseite nicht an. Dann passiert einfach nichts. */
internal fun openPage(activity: android.app.Activity, open: () -> Unit) {
    try {
        open()
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(activity, "Dein Handy hat diese Seite nicht.", Toast.LENGTH_LONG).show()
    }
}

private fun openHealthConnectStore(activity: ComponentActivity) {
    val page = "market://details?id=com.google.android.apps.healthdata".toUri()
    try {
        activity.startActivity(Intent(Intent.ACTION_VIEW, page))
    } catch (_: ActivityNotFoundException) {
        // Ohne Play Store gibt es hier nichts zu öffnen.
    }
}

private fun openBackup(vm: AppViewModel, activity: ComponentActivity, uri: Uri) {
    try {
        val text = activity.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: throw IOException("Datei nicht lesbar")
        val backup = BackupCodec.decode(text)
        vm.sheet = { ImportSheet(vm, backup) }
    } catch (e: BackupException) {
        vm.message = Message(e.message.orEmpty())
    } catch (_: IOException) {
        vm.message = Message("Die Datei lässt sich nicht lesen.")
    }
}

@Composable
private fun KeepScreenOn(activity: ComponentActivity, on: Boolean) = DisposableEffect(on) {
    if (on) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
}

/** Zeigt auf den drei Bereichen, dass noch ein Training läuft. Antippen führt zurück. */
@Composable
private fun RunningBar(vm: AppViewModel, s: ActiveSession) {
    val now = rememberNow()
    val item = s.items.getOrNull(s.current)
    val open = item?.openIndex ?: -1
    val detail = when {
        s.warmup != null -> if (s.warmup.startedAt == null) "Aufwärmen?" else "Aufwärmen, ${vm.data.settings.warmupKind.label}"
        item == null -> "Noch keine Übung"
        open < 0 -> "Fertig: ${vm.data.exercise(item.exerciseId).name}"
        item.sets[open].kind == SetKind.ARBEIT -> "${item.setLabel(open)} von ${item.workCount}, ${vm.data.exercise(item.exerciseId).name}"
        else -> "${item.setLabel(open)}, ${vm.data.exercise(item.exerciseId).name}"
    }
    val rest = s.restEndsAt?.takeIf { it > now }
    Row(
        Modifier.fillMaxWidth().background(C.Knopf).clickable(onClickLabel = "Zurück zum Training", role = Role.Button) { vm.openWorkout() }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .heightIn(min = 68.dp).padding(horizontal = 24.dp, vertical = 8.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            T("${s.title} läuft", weight = FontWeight.SemiBold, maxLines = 1)
            T(detail, size = 14.sp, color = C.Leise, maxLines = 1)
        }
        if (rest != null && s.warmup == null) T("Pause", size = 14.sp, color = C.Lachs)
        Num(clock(if (rest != null) restSeconds(rest, now) else s.elapsedMs(now) / 1000), size = 28.sp, weight = FontWeight.SemiBold)
        LineIcon(Icons.UP, 20.dp)
    }
}

/** Dasselbe für alle anderen Trainingsarten. */
@Composable
private fun LiveBar(vm: AppViewModel, l: LiveActivity) {
    val a = vm.data.activity(l.activity)
    val seconds = l.elapsedMs(rememberNow()) / 1000
    val detail = when {
        l.pausedAt != null -> "Angehalten"
        a.gps -> "${oneDigit(Tracker.view.meters / 1000)} km"
        a.template == Template.KLETTERN -> "${l.climbs.count { it.done }} geschafft"
        a.template == Template.BAHNEN -> "${l.laps * l.laneM} m"
        else -> l.intensity.label
    }
    Row(
        Modifier.fillMaxWidth().background(C.Knopf).clickable(onClickLabel = "Zurück zum Training", role = Role.Button) { vm.openRunning() }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .heightIn(min = 68.dp).padding(horizontal = 24.dp, vertical = 8.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            T("${a.name} läuft", weight = FontWeight.SemiBold, maxLines = 1)
            T(detail, size = 14.sp, color = C.Leise, maxLines = 1)
        }
        Num(clock(seconds), size = 28.sp, weight = FontWeight.SemiBold)
        LineIcon(Icons.UP, 20.dp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabBar(vm: AppViewModel, current: Screen) = Row(
    Modifier.fillMaxWidth().background(C.Karte).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
        .padding(horizontal = 16.dp),
) {
    val a = vm.data.activity(vm.data.settings.activity)
    listOf(
        Triple(Screen.Training, activityIcon(a), if (a.id == Activities.STRENGTH) "Training" else a.name),
        Triple(Screen.Statistics, Icons.CHART, "Statistik"),
        Triple(Screen.Body, Icons.BODY, "Körper"),
    ).forEach { (screen, icon, label) ->
        val on = screen == current
        Column(
            Modifier.weight(1f).combinedClickable(
                role = Role.Tab,
                onLongClickLabel = if (screen == Screen.Training) "Trainingsart wählen" else null,
                onLongClick = if (screen == Screen.Training) ({ vm.chooseActivity() }) else null,
            ) { vm.tab(screen) }.semantics { selected = on }.padding(top = 12.dp, bottom = 12.dp),
            Arrangement.spacedBy(4.dp),
            Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(60.dp, 32.dp).background(if (on) C.Bedien else Color.Transparent, RoundedCornerShape(16.dp)), Alignment.Center) {
                LineIcon(icon, color = if (on) C.Text else C.Leise)
            }
            T(label, size = 13.sp, maxLines = 1, color = if (on) C.Text else C.Leise, weight = if (on) FontWeight.SemiBold else FontWeight.Medium)
        }
    }
}

@Composable
private fun MessageBar(vm: AppViewModel, modifier: Modifier) {
    val message = vm.message ?: return
    LaunchedEffect(message) {
        delay(if (message.action == null) 5_000 else 8_000)
        if (vm.message === message) vm.message = null
    }
    Row(
        // Der Hauptknopf unten bleibt frei. Die drei Bereiche haben dort keinen, solange es einen Plan gibt.
        modifier.padding(start = 24.dp, end = 24.dp, bottom = if (vm.screen == Screen.Statistics || vm.screen == Screen.Body || (vm.screen == Screen.Training && vm.data.settings.activity == Activities.STRENGTH && vm.data.standardPlan?.days?.isNotEmpty() == true)) 16.dp else 104.dp).fillMaxWidth().shadow(8.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp))
            .background(C.Text).padding(start = 18.dp, end = 6.dp).heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(message.text, Modifier.weight(1f).padding(vertical = 8.dp), 15.sp, C.Nacht)
        if (message.action != null) {
            SmallButton(message.action, color = C.Nacht, height = 48.dp, padding = 14.dp, size = 15.sp, radius = 12.dp) {
                vm.message = null
                message.onAction()
            }
        }
    }
}

/** Weißer Knopf am rechten Rand, senkrecht verschiebbar. Schickt einen Screenshot per E-Mail. */
@Composable
private fun MailButton(vm: AppViewModel, onClick: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
    val range = with(LocalDensity.current) { (maxHeight - 64.dp).toPx() }.coerceAtLeast(1f)
    var pos by remember { mutableFloatStateOf(vm.data.settings.mailButtonPos) }
    val drag = rememberDraggableState { delta -> pos = (pos + delta / range).coerceIn(0f, 1f) }
    Box(
        Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (pos * range).roundToInt()) }
            // Genau so breit wie der Seitenrand, damit er nichts verdeckt.
            .size(24.dp, 64.dp)
            .draggable(drag, Orientation.Vertical, onDragStopped = { vm.settings { it.copy(mailButtonPos = pos) } })
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Problem per E-Mail melden" },
    ) {
        val shape = RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)
        Box(Modifier.fillMaxSize().shadow(6.dp, shape).background(Color.White, shape), Alignment.Center) {
            LineIcon(Icons.MAIL, 14.dp, Color.Black)
        }
    }
}
