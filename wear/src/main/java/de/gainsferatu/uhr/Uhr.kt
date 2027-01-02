package de.gainsferatu.uhr

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import de.gainsferatu.link.WatchExercise
import de.gainsferatu.link.WatchSet
import de.gainsferatu.link.WatchTraining
import de.gainsferatu.link.WatchWarmup
import kotlinx.coroutines.delay
import java.io.IOException
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

private object F {
    val Karte = Color(0xFF1E1B19)
    val Knopf = Color(0xFF2D2925)
    val Bedien = Color(0xFF443F39)
    val Text = Color(0xFFF3EEE3)
    val Leise = Color(0xFFABA395)
    val Grund = Color(0xFF7A7269)
    val Rot = Color(0xFFC4282D)
    val Lachs = Color(0xFFFF8A7E)
    val Nacht = Color(0xFF0B0A09)
}

private val Barlow = FontFamily(Font(R.font.barlow_medium, FontWeight.Medium), Font(R.font.barlow_semibold, FontWeight.SemiBold))
private val Schmal = FontFamily(
    Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
)

/** Der Entwurf ist auf einen Kreis mit diesem Durchmesser gezeichnet und wächst oder schrumpft mit der Uhr. */
private const val DESIGN = 240f

private enum class Field { KG, REPS }

fun kgText(value: Double): String = DecimalFormat("0.##", DecimalFormatSymbols(Locale.GERMANY)).format(value)

fun clock(ms: Long): String = ceil(ms / 1000.0).toLong().coerceAtLeast(0).let { "%d:%02d".format(it / 60, it % 60) }

private fun minutes(training: WatchTraining, now: Long) = (((training.pausedAt ?: now) - training.startedAt) / 60_000).coerceAtLeast(0)

@Composable
fun Uhr(dark: Boolean = false, minute: Long = 0) = BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
    val side = minOf(constraints.maxWidth, constraints.maxHeight)
    CompositionLocalProvider(LocalDensity provides Density(side / DESIGN, 1f)) {
        Box(Modifier.size(DESIGN.dp)) {
            val training = Training.now
            val set = training?.set
            when {
                training == null -> if (Training.known) NoTraining()
                dark -> Dark(training, minute)
                training.warmup != null && !training.warmup.running -> AskWarmup(training.warmup)
                set == null -> Finished(training)
                else -> Running(training, set)
            }
            if (Training.unreachable && !dark) Unreachable()
        }
    }
}

/** Die Uhr-App wurde am Handy installiert und hat dort die Handy-App ersetzt. */
@Composable
fun WrongDevice() = Box(Modifier.fillMaxSize().background(Color.Black).padding(32.dp), Alignment.Center) {
    T(
        "Das ist die Uhr-App.\n\nInstalliere hier die Handy-App einfach darüber, ohne etwas zu deinstallieren. Deine Trainings bleiben erhalten.",
        size = 18f, lines = 12,
    )
}

/** Aktuelle Uhrzeit, solange [until] nicht erreicht ist. */
@Composable
private fun ticking(until: Long?): Long {
    var now by remember(until) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(until) {
        while (until != null && now < until) {
            delay(200)
            now = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
private fun BoxScope.Running(training: WatchTraining, set: WatchSet) {
    val ends = training.restEndsAt
    val now = ticking(ends)
    val left = if (ends == null) 0 else (ends - now).coerceAtLeast(0)
    val part = if (ends == null || left == 0L) 0f else left.toFloat() / (ends - (training.restStartedAt ?: now)).coerceAtLeast(left)
    // Jede neue Pause beginnt mit der großen Zeit. Verlängern zählt nicht als neue.
    var editing by remember(training.restStartedAt) { mutableStateOf(false) }
    var list by remember { mutableStateOf(false) }
    when {
        list -> Exercises(training, set) { list = false }
        left > 0 && (!editing || training.warmup != null) -> Rest(training, set, left, part) { editing = true }
        else -> CurrentSet(training, set, left, part) { list = true }
    }
}

@Composable
private fun BoxScope.CurrentSet(training: WatchTraining, set: WatchSet, left: Long, part: Float, openList: () -> Unit) {
    val exercise = training.exercises.firstOrNull { it.item == set.item }
    val shown = Training.shown(set)
    val fixed = set.band != null
    var field by remember(set.item, set.index) { mutableStateOf(if (fixed || (set.kgUnit != "kg" && set.kg <= 0)) Field.REPS else Field.KG) }
    val haptic = LocalHapticFeedback.current
    fun turn(n: Int) {
        if (n == 0) return
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        if (field == Field.KG) Training.turn(kg = n) else Training.turn(reps = n)
    }
    // Erst wenn die Finger ruhen, sonst ginge jede einzelne Raste zum Handy.
    val draft = Training.draft
    LaunchedEffect(draft) {
        if (draft != null) {
            delay(700)
            Training.sendDraft()
        }
    }

    val context = LocalContext.current
    val single = remember { context.packageManager.hasSystemFeature("android.hardware.rotaryencoder.lowres") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    var rolled by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier.fillMaxSize()
            .onRotaryScrollEvent {
                // Der Rand der Galaxy Watch meldet jede Raste einzeln, eine Krone dagegen feine Pixel.
                if (single) {
                    turn(if (it.verticalScrollPixels > 0) 1 else if (it.verticalScrollPixels < 0) -1 else 0)
                } else {
                    rolled += it.verticalScrollPixels
                    val n = (rolled / ROLL).toInt()
                    rolled -= n * ROLL
                    turn(n)
                }
                true
            }
            .focusRequester(focus).focusTarget(),
    ) {
        T(
            if (left > 0) "Pause ${clock(left)}" else set.label,
            Modifier.align(Alignment.TopCenter).offset(y = 17.dp), 14f, if (left > 0) F.Lachs else F.Leise,
        )
        Box(
            Modifier.align(Alignment.TopCenter).offset(y = 33.dp).width(182.dp).height(32.dp)
                .clickable(role = Role.Button, onClickLabel = "Übungen zeigen", onClick = openList),
            Alignment.Center,
        ) { T(exercise?.name.orEmpty(), size = 17f, weight = FontWeight.SemiBold, min = 11f, lines = 2) }

        if (fixed) {
            Pill(set.band.orEmpty(), "Band", "", "", false, Modifier.offset(31.dp, 64.dp), {}, {})
        } else {
            Pill(
                kgText(shown.kg), set.kgUnit, kgText(shown.kg + set.kgStep), if (shown.kg > 0) kgText((shown.kg - set.kgStep).coerceAtLeast(0.0)) else "",
                field == Field.KG, Modifier.offset(31.dp, 64.dp), { field = Field.KG }, ::turn,
            )
        }
        Pill(
            "${shown.reps}", set.repUnit, "${shown.reps + set.repStep}", if (shown.reps > 1) "${(shown.reps - set.repStep).coerceAtLeast(1)}" else "",
            field == Field.REPS, Modifier.offset(123.dp, 64.dp), { field = Field.REPS }, ::turn,
        )
        EdgeButton(if (Training.waiting) "…" else "Fertig") { Training.finishSet() }
        if (left > 0) Ring(part)
    }
}

private const val ROLL = 60f

/** Eine Zahl. Die gewählte ist hell, zeigt ihre Nachbarn und lässt sich am Rand der Uhr oder durch Wischen drehen. */
@Composable
private fun Pill(value: String, unit: String, up: String, down: String, on: Boolean, modifier: Modifier, choose: () -> Unit, turn: (Int) -> Unit) =
    Column(modifier.width(86.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        T(unit, Modifier.height(18.dp), 13f, F.Leise)
        val chooseNow by rememberUpdatedState(choose)
        val turnNow by rememberUpdatedState(turn)
        Column(
            Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(26.dp)).background(if (on) F.Text else F.Karte)
                .then(
                    if (up.isEmpty()) {
                        Modifier
                    } else {
                        Modifier.clickable(role = Role.Button, onClickLabel = "ändern", onClick = choose).pointerInput(Unit) {
                            var pulled = 0f
                            detectVerticalDragGestures(onDragStart = {
                                pulled = 0f
                                chooseNow()
                            }) { change, by ->
                                change.consume()
                                pulled -= by
                                val step = 24.dp.toPx()
                                val n = (pulled / step).toInt()
                                pulled -= n * step
                                turnNow(n)
                            }
                        }
                    },
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = unit
                    stateDescription = value
                },
            Arrangement.Center,
            Alignment.CenterHorizontally,
        ) {
            if (on) T(up, Modifier.height(16.dp), 14f, F.Grund, font = Schmal)
            T(value, Modifier.height(46.dp).padding(horizontal = 6.dp), 38f, if (on) F.Nacht else F.Text, FontWeight.SemiBold, Schmal, min = 20f)
            if (on) T(down, Modifier.height(17.dp), 14f, F.Grund, font = Schmal)
        }
    }

@Composable
private fun BoxScope.Rest(training: WatchTraining, set: WatchSet, left: Long, part: Float, edit: () -> Unit) {
    Ring(part)
    val warmup = training.warmup
    T(if (warmup != null) "Aufwärmen" else "Pause", Modifier.align(Alignment.TopCenter).offset(y = 25.dp), 14f, F.Leise)
    T(clock(left), Modifier.align(Alignment.TopCenter).offset(y = 41.dp), 72f, weight = FontWeight.SemiBold, font = Schmal)
    // Nach dem letzten Satz einer Übung ist wichtiger, wie die nächste heißt.
    val first = training.exercises.firstOrNull { it.item == set.item }?.takeIf { it.done == 0 }
    Column(
        Modifier.align(Alignment.TopCenter).offset(y = 115.dp).width(172.dp).height(42.dp)
            .clickable(warmup == null, role = Role.Button, onClickLabel = "Satz ändern", onClick = edit),
        Arrangement.Center,
        Alignment.CenterHorizontally,
    ) {
        if (warmup != null) {
            T(warmup.kind, size = 16f, weight = FontWeight.SemiBold, min = 11f)
            T("Danach ${first?.name.orEmpty()}", size = 14f, min = 11f)
        } else {
            T(first?.name ?: set.label, size = 14f, min = 11f)
            T(set.text, size = 16f, weight = FontWeight.SemiBold, min = 11f)
        }
    }
    Round("−15", "15 Sekunden kürzer", Modifier.offset(41.dp, 157.dp).size(44.dp, 40.dp), F.Knopf) { Training.changeRest(-15) }
    Round("Weiter", if (warmup != null) "Aufwärmen beenden" else "Pause beenden", Modifier.offset(89.dp, 172.dp).size(62.dp, 46.dp), F.Rot) { Training.endRest() }
    Round("+15", "15 Sekunden länger", Modifier.offset(155.dp, 157.dp).size(44.dp, 40.dp), F.Knopf) { Training.changeRest(15) }
}

/** Dauer und Gerät kommen vom Handy, dort lassen sie sich ändern. */
@Composable
private fun BoxScope.AskWarmup(warmup: WatchWarmup) {
    val top = Modifier.align(Alignment.TopCenter)
    T("Aufwärmen?", top.offset(y = 40.dp), 24f, weight = FontWeight.SemiBold)
    T(warmup.kind, top.offset(y = 78.dp).width(190.dp), 16f, F.Leise, min = 12f)
    T(warmup.seconds?.takeIf { it % 60 != 0 }?.let { clock(it * 1000L) } ?: "${warmup.minutes} min", top.offset(y = 98.dp), 16f, F.Leise)
    Round(if (Training.waiting) "…" else "Nein", "Nicht aufwärmen", Modifier.offset(32.dp, 134.dp).size(84.dp, 60.dp), F.Knopf) { Training.warmup(0) }
    Round(if (Training.waiting) "…" else "Ja", "Aufwärmen starten", Modifier.offset(124.dp, 134.dp).size(84.dp, 60.dp), F.Rot) { Training.warmup(warmup.seconds ?: (warmup.minutes * 60)) }
}

@Composable
private fun Round(text: String, label: String, modifier: Modifier, color: Color, onClick: () -> Unit) = Box(
    modifier.clip(CircleShape).background(color).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    Alignment.Center,
) { T(text, size = 14f, weight = FontWeight.SemiBold) }

@Composable
private fun Exercises(training: WatchTraining, set: WatchSet, close: () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    BasicSwipeToDismissBox(onDismissed = close, state = state) { background ->
        if (background) {
            Box(Modifier.fillMaxSize().background(Color.Black))
        } else {
            val scroll = rememberScrollState()
            val focus = remember { FocusRequester() }
            Column(
                Modifier.fillMaxSize().background(Color.Black)
                    .requestFocusOnHierarchyActive().rotaryScrollable(RotaryScrollableDefaults.behavior(scroll), focus)
                    .verticalScroll(scroll).padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 64.dp),
                Arrangement.spacedBy(6.dp),
                Alignment.CenterHorizontally,
            ) {
                T(training.title, Modifier.width(130.dp).padding(bottom = 4.dp), 14f, F.Leise, min = 11f)
                training.exercises.forEach { e ->
                    ExerciseRow(e, e.item == set.item) {
                        if (e.item != set.item && !e.finished) Training.select(e.item)
                        if (!e.finished) close()
                    }
                }
            }
        }
    }
}

@Composable
private fun ExerciseRow(e: WatchExercise, on: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().height(52.dp).clip(CircleShape).background(if (on) F.Bedien else F.Karte)
        .clickable(role = Role.Button, enabled = !e.finished, onClick = onClick).padding(start = 10.dp, end = 14.dp),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically,
) {
    val context = LocalContext.current
    val image = remember(e.exercise) { picture(context, e.exercise) }
    if (image != null) Image(image, null, Modifier.size(38.dp))
    Column(Modifier.weight(1f)) {
        T(e.name, size = 14f, weight = FontWeight.SemiBold, min = 11f, align = TextAlign.Start)
        val progress = if (e.skipped) "ausgelassen" else if (e.finished) "✓ fertig" else "${e.done} von ${e.total} Sätzen"
        T(progress, size = 12f, color = F.Leise, align = TextAlign.Start)
    }
}

/** Eigene Übungen haben kein Bild. */
private fun picture(context: Context, id: String): ImageBitmap? {
    val small = BitmapFactory.Options().apply { inSampleSize = 4 }
    for (position in listOf(2, 1)) {
        try {
            return context.assets.open("uebungen/${id}_$position.webp").use { BitmapFactory.decodeStream(it, null, small) }?.asImageBitmap()
        } catch (_: IOException) {
            // Halteübungen haben nur die erste Position.
        }
    }
    return null
}

@Composable
private fun BoxScope.Dark(training: WatchTraining, minute: Long) {
    val set = training.set
    val rest = training.restEndsAt?.takeIf { it > minute }
    val name = training.exercises.firstOrNull { it.item == set?.item }?.name ?: training.title
    val top = Modifier.align(Alignment.TopCenter)
    val head = when {
        training.warmup?.running == false -> "Aufwärmen?"
        rest != null -> "${if (training.warmup != null) "Aufwärmen" else "Pause"} bis ${SimpleDateFormat("HH:mm:ss", Locale.GERMANY).format(Date(rest))}"
        else -> set?.label ?: "Alles geschafft"
    }
    T(head, top.offset(y = 46.dp), 14f, F.Leise)
    T(name, top.offset(y = 66.dp).width(200.dp), 17f, F.Leise, FontWeight.SemiBold, min = 12f)
    T(set?.text.orEmpty(), top.offset(y = 98.dp).width(210.dp).height(60.dp), 44f, F.Leise, font = Schmal, min = 20f)
    T("${minutes(training, minute)} min", top.offset(y = 176.dp), 13f, F.Leise)
}

@Composable
private fun BoxScope.Finished(training: WatchTraining) {
    val top = Modifier.align(Alignment.TopCenter)
    Figure(top.offset(y = 12.dp))
    T("Alles geschafft!", top.offset(y = 107.dp), 17f, weight = FontWeight.SemiBold)
    val sets = training.exercises.sumOf { it.done }
    T("${if (sets == 1) "1 Satz" else "$sets Sätze"} in ${minutes(training, System.currentTimeMillis())} min", top.offset(y = 131.dp), 14f, F.Leise)
    EdgeButton(if (Training.waiting) "…" else "Abschließen") { Training.finish() }
}

@Composable
private fun BoxScope.NoTraining() {
    val top = Modifier.align(Alignment.TopCenter)
    Figure(top.offset(y = 28.dp))
    T("Kein Training", top.offset(y = 126.dp), 17f, weight = FontWeight.SemiBold)
    T("Starte es am Handy,\ndann geht es hier weiter.", top.offset(y = 150.dp), 14f, F.Leise, lines = 2)
}

@Composable
private fun Figure(modifier: Modifier) = Image(painterResource(R.drawable.ic_graf_figur), null, modifier.size(96.dp).padding(horizontal = 8.dp))

@Composable
private fun BoxScope.Unreachable() = Column(
    Modifier.align(Alignment.Center).width(190.dp).clip(RoundedCornerShape(24.dp)).background(F.Text).clickable { Training.dismiss() }.padding(14.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    T("Handy nicht erreichbar", size = 15f, color = F.Nacht, weight = FontWeight.SemiBold)
    T("Hol es näher heran und tippe noch einmal.", size = 13f, color = F.Nacht, lines = 3)
}

/** Schließt unten mit dem Rand der Uhr ab. */
@Composable
private fun BoxScope.EdgeButton(text: String, onClick: () -> Unit) = Box(
    Modifier.align(Alignment.BottomCenter).size(180.dp, 64.dp).clip(Edge).background(F.Rot).clickable(role = Role.Button, onClick = onClick),
    Alignment.TopCenter,
) { T(text, Modifier.offset(y = 15.dp), 18f, weight = FontWeight.SemiBold) }

private val Edge = GenericShape { size, _ ->
    val x = size.width / 180
    val y = size.height / 64
    moveTo(8 * x, 0f)
    lineTo(172 * x, 0f)
    quadraticTo(182 * x, 0f, 178 * x, 10 * y)
    quadraticTo(142 * x, 64 * y, 90 * x, 64 * y)
    quadraticTo(38 * x, 64 * y, 2 * x, 10 * y)
    quadraticTo(-2 * x, 0f, 8 * x, 0f)
    close()
}

@Composable
private fun Ring(part: Float) = Canvas(Modifier.fillMaxSize()) {
    val r = 115.dp.toPx()
    drawCircle(Color.Black, r, style = Stroke(16.dp.toPx()))
    drawCircle(F.Bedien, r, style = Stroke(6.dp.toPx()))
    val at = Offset(center.x - r, center.y - r)
    drawArc(F.Lachs, -90f, 360 * part.coerceIn(0f, 1f), false, at, Size(2 * r, 2 * r), style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
}

/** Text, der erst kleiner wird und dann mit … endet. */
@Composable
private fun T(
    text: String,
    modifier: Modifier = Modifier,
    size: Float,
    color: Color = F.Text,
    weight: FontWeight = FontWeight.Medium,
    font: FontFamily = Barlow,
    min: Float = size,
    lines: Int = 1,
    align: TextAlign = TextAlign.Center,
) = BasicText(
    text,
    modifier,
    TextStyle(color, size.sp, weight, fontFamily = font, textAlign = align),
    maxLines = lines,
    overflow = TextOverflow.Ellipsis,
    autoSize = if (min < size) TextAutoSize.StepBased(min.sp, size.sp, 1.sp) else null,
)
