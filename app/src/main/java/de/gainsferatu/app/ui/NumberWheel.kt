package de.gainsferatu.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** So viele Raster hat der Regler für TalkBack. Eins davon ist genau ein Schritt. */
private const val NOTCHES = 400

/**
 * Drei Zahlen nebeneinander: in der Mitte der Wert, links und rechts die Nachbarn.
 * Wischen oder ein Nachbar ändert ihn schrittweise, ein Druck auf die Mitte öffnet die Zahlentastatur.
 *
 * [onStep] bekommt Schritte statt eines Werts, damit bei schnellem Wischen keiner verloren geht.
 */
@Composable
fun NumberWheel(
    value: Double,
    step: Double,
    min: Double,
    unit: String,
    label: String,
    modifier: Modifier = Modifier,
    onStep: (Int) -> Unit,
    onType: (Double) -> Unit,
) = Column(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
    T(unit, size = 14.sp, color = C.Leise, maxLines = 1)
    val haptic = LocalHapticFeedback.current
    val notch = with(LocalDensity.current) { 40.dp.toPx() }
    var typing by remember { mutableStateOf(false) }
    var pull by remember { mutableFloatStateOf(0f) }
    fun go(n: Int) {
        if (n == 0 || (n < 0 && value <= min)) return
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onStep(n)
    }
    val drag = rememberDraggableState { delta ->
        pull += delta
        // Nach links gezogen rückt die größere Zahl in die Mitte.
        val n = (-pull / notch).roundToInt()
        if (n != 0) {
            pull += n * notch
            go(n)
        }
        if (value <= min) pull = pull.coerceAtMost(0f)
    }
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp)).background(C.Karte)
            .draggable(drag, Orientation.Horizontal, enabled = !typing, onDragStopped = { pull = 0f }),
    ) {
        val shift = Modifier.graphicsLayer { translationX = pull * 0.4f }
        Neighbour(if (value > min) kgText((value - step).coerceAtLeast(min)) else "", "$label verringern", shift) { go(-1) }
        if (typing) {
            Typing(value, min, label, onType) { typing = false }
        } else {
            Box(
                Modifier.weight(1.45f).fillMaxHeight().clip(RoundedCornerShape(28.dp)).background(C.Text)
                    .clickable(role = Role.Button, onClickLabel = "eintippen") { typing = true }
                    .semantics {
                        contentDescription = label
                        stateDescription = "${kgText(value)} $unit"
                        progressBarRangeInfo = ProgressBarRangeInfo(((value - min) / step).toFloat(), 0f..NOTCHES.toFloat(), NOTCHES - 1)
                        setProgress { target ->
                            go((target - (value - min) / step).roundToInt())
                            true
                        }
                    },
                Alignment.Center,
            ) { Digits(kgText(value), C.Nacht, 26, shift) }
        }
        Neighbour(kgText(value + step), "$label erhöhen", shift) { go(1) }
    }
}

@Composable
private fun RowScope.Neighbour(text: String, label: String, shift: Modifier, onClick: () -> Unit) = Box(
    Modifier.weight(1f).fillMaxHeight()
        .then(if (text.isEmpty()) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }),
    Alignment.Center,
) { if (text.isNotEmpty()) Digits(text, C.Leise, 18, shift) }

/** Lange Zahlen werden kleiner, statt abgeschnitten zu werden. */
@Composable
private fun Digits(text: String, color: Color, size: Int, modifier: Modifier) = BasicText(
    text,
    modifier.padding(horizontal = 3.dp),
    TextStyle(color, fontWeight = FontWeight.SemiBold, fontFamily = BarlowCondensed, textAlign = TextAlign.Center),
    maxLines = 1,
    autoSize = TextAutoSize.StepBased(10.sp, size.sp, 1.sp),
)

/** Jede gültige Zahl gilt sofort. So zählt sie auch, wenn man gleich auf "Satz fertig" tippt. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RowScope.Typing(value: Double, min: Double, label: String, onType: (Double) -> Unit, onDone: () -> Unit) {
    val start = remember { kgText(value) }
    var text by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    var keyboardSeen by remember { mutableStateOf(false) }
    val keyboard = WindowInsets.isImeVisible
    LaunchedEffect(Unit) { focus.requestFocus() }
    // Wer die Tastatur zuklappt, ist fertig.
    LaunchedEffect(keyboard) { if (keyboard) keyboardSeen = true else if (keyboardSeen) onDone() }
    // Feste Größe: Die Zahl muss auch bei großer Schrift in die Mitte passen.
    val size = with(LocalDensity.current) { 24.dp.toSp() }
    BasicTextField(
        text,
        { new ->
            val changed = new.text != text.text
            text = new
            if (changed) parseNumber(new.text)?.let { onType(it.coerceIn(min, 999.0)) }
        },
        Modifier.weight(1.45f).fillMaxHeight().focusRequester(focus).semantics { contentDescription = "$label eintippen" }
            .onFocusChanged {
                if (focused && !it.isFocused) onDone()
                focused = it.isFocused
            },
        textStyle = TextStyle(C.Nacht, size, FontWeight.SemiBold, fontFamily = BarlowCondensed, textAlign = TextAlign.Center),
        singleLine = true,
        cursorBrush = SolidColor(C.Rot),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxHeight().background(C.Text, RoundedCornerShape(28.dp)).border(3.dp, C.Lachs, RoundedCornerShape(28.dp)).padding(horizontal = 5.dp),
                Alignment.Center,
            ) { inner() }
        },
    )
}
