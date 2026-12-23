package de.gainsferatu.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// ---- Text ----

@Composable
fun T(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 16.sp,
    color: Color = C.Text,
    weight: FontWeight = FontWeight.Normal,
    family: FontFamily = Barlow,
    align: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
) = Text(
    text,
    modifier,
    color = color,
    fontSize = size,
    fontWeight = weight,
    fontFamily = family,
    textAlign = align,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
    lineHeight = size * 1.25f,
)

/** Schmale Schrift für Zahlen. */
@Composable
fun Num(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 19.sp,
    color: Color = C.Text,
    weight: FontWeight = FontWeight.Medium,
    align: TextAlign? = null,
    maxLines: Int = 1,
) = T(text, modifier, size, color, weight, BarlowCondensed, align, maxLines)

@Composable
fun Title(text: String, modifier: Modifier = Modifier, size: TextUnit = 46.sp) = Text(
    text,
    modifier.semantics { heading() },
    color = C.Text,
    fontSize = size,
    fontWeight = FontWeight.SemiBold,
    fontFamily = Grenze,
    lineHeight = size * 1.05f,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) =
    T(text, modifier.semantics { heading() }, 17.sp, weight = FontWeight.SemiBold)

// ---- Symbole ----

object Icons {
    const val BACK = "M15 5l-7 7 7 7"
    const val NEXT = "M9 5l7 7-7 7"
    const val DOWN = "M6 9l6 6 6-6"
    const val UP = "M6 15l6-6 6 6"
    const val PLUS = "M12 5v14M5 12h14"
    const val MINUS = "M5 12h14"
    const val CLOSE = "M6 6l12 12M18 6L6 18"
    const val CHECK = "M5 13l5 5L20 7"
    const val BOOK = "M5 4h14v16H5zM9 4v16"
    const val DUMBBELL = "M3 9v6M6 6v12M18 6v12M21 9v6M6 12h12"
    const val CHART = "M4 20V11M10 20V4M16 20v-7M22 20H2"
    const val BODY = "M9.5 5a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0M5 10h14M9 10v11M15 10v11M9 15h6"
    const val MAIL = "M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V7a2 2 0 0 1 2 -2zM4 7l8 6 8-6"
    const val SEARCH = "M5 11a6 6 0 1 0 12 0a6 6 0 1 0 -12 0M15.5 15.5L20 20"
    const val PAUSE = "M9 6v12M15 6v12"
    const val PLAY = "M8 5l11 7-11 7z"
    const val TRASH = "M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13"
    const val SETTINGS = "M4 7h9M17 7h3M13 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0M4 17h3M11 17h9M7 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0"
    const val SHARE = "M12 15V4M8 8l4-4 4 4M5 13v7h14v-7"
    const val IMPORT = "M12 4v11M8 11l4 4 4-4M5 20h14"
}

@Composable
fun LineIcon(d: String, size: Dp = 22.dp, color: Color = C.Text, modifier: Modifier = Modifier) {
    val path = remember(d) { PathParser().parsePathString(d).toPath() }
    Canvas(modifier.size(size)) {
        val scale = this.size.width / 24f
        withTransform({ scale(scale, scale, Offset.Zero) }) {
            drawPath(path, color, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

// ---- Knöpfe ----

@Composable
fun BigButton(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = C.Rot,
    textColor: Color = Color.White,
    enabled: Boolean = true,
    onClick: () -> Unit,
) = Box(
    modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp))
        .background(if (enabled) color else C.Knopf)
        .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
    Alignment.Center,
) { Num(text, size = 24.sp, color = if (enabled) textColor else C.Leise, weight = FontWeight.SemiBold) }

@Composable
fun SmallButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: String? = null,
    color: Color = C.Knopf,
    textColor: Color = C.Text,
    size: TextUnit = 15.sp,
    height: Dp = 48.dp,
    padding: Dp = 16.dp,
    onClick: () -> Unit,
) = Row(
    modifier.heightIn(min = height).clip(RoundedCornerShape(12.dp)).background(color)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = padding),
    Arrangement.Center,
    Alignment.CenterVertically,
) {
    if (icon != null) {
        LineIcon(icon, 20.dp, textColor)
        Spacer(Modifier.width(8.dp))
    }
    T(text, size = size, color = textColor, weight = FontWeight.Medium, align = TextAlign.Center, maxLines = 2)
}

@Composable
fun IconButton(
    icon: String,
    label: String,
    modifier: Modifier = Modifier,
    color: Color = C.Karte,
    tint: Color = C.Text,
    size: Dp = 48.dp,
    onClick: () -> Unit,
) = Box(
    modifier.size(size).clip(RoundedCornerShape(12.dp)).background(color)
        .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    Alignment.Center,
) { LineIcon(icon, color = tint) }

@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    activeColor: Color = C.Text,
    onSelect: (Int) -> Unit,
) = Row(
    modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Karte).padding(4.dp),
    Arrangement.spacedBy(4.dp),
) {
    options.forEachIndexed { i, label ->
        val on = i == selected
        Box(
            Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
                .background(if (on) activeColor else Color.Transparent)
                .clickable(role = Role.Tab) { onSelect(i) }.semantics { this.selected = on },
            Alignment.Center,
        ) { T(label, color = if (on) C.Nacht else C.Leise, weight = FontWeight.SemiBold, maxLines = 1) }
    }
}

@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit) = Box(
    Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(if (on) C.Text else C.Karte)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp).semantics { selected = on },
    Alignment.Center,
) { T(text, size = 15.sp, color = if (on) C.Nacht else C.Text, weight = FontWeight.Medium, maxLines = 1) }

@Composable
fun ChipRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), content = content)

/** Zahl mit Minus und Plus. Ein Druck auf die Zahl öffnet die Eingabe. */
@Composable
fun Stepper(
    value: String,
    unit: String,
    label: String,
    modifier: Modifier = Modifier,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onType: (() -> Unit)? = null,
) = Row(
    modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(C.Knopf),
    verticalAlignment = Alignment.CenterVertically,
) {
    IconButton(Icons.MINUS, "$label verringern", color = Color.Transparent, size = 46.dp, onClick = onMinus)
    Row(
        Modifier.weight(1f).heightIn(min = 56.dp)
            .then(if (onType != null) Modifier.clickable(onClickLabel = "$label eintippen", onClick = onType) else Modifier),
        Arrangement.Center,
        Alignment.CenterVertically,
    ) {
        Num(value, size = 30.sp, weight = FontWeight.SemiBold)
        if (unit.isNotEmpty()) Num(" $unit", Modifier.padding(top = 8.dp), 15.sp, C.Leise)
    }
    IconButton(Icons.PLUS, "$label erhöhen", color = Color.Transparent, size = 46.dp, onClick = onPlus)
}

/** Zeile mit Beschriftung links und kleinem Zähler rechts. */
@Composable
fun CountRow(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) = Row(
    Modifier.fillMaxWidth(),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically,
) {
    T(label, Modifier.weight(1f))
    IconButton(Icons.MINUS, "$label verringern", color = C.Knopf, onClick = onMinus)
    Num(value, Modifier.width(56.dp), 24.sp, weight = FontWeight.SemiBold, align = TextAlign.Center)
    IconButton(Icons.PLUS, "$label erhöhen", color = C.Knopf, onClick = onPlus)
}

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Karte)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = 14.dp, vertical = 12.dp),
    content = content,
)

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(C.Linie))

@Composable
fun Field(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    placeholder: String = "",
    lines: Int = 1,
    onChange: (String) -> Unit,
) = Column(modifier, Arrangement.spacedBy(6.dp)) {
    T(label, size = 14.sp, color = C.Leise)
    BasicTextField(
        value,
        onChange,
        Modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = TextStyle(color = C.Text, fontSize = 17.sp, fontFamily = Barlow),
        singleLine = lines == 1,
        minLines = lines,
        maxLines = if (lines == 1) 1 else lines * 2,
        cursorBrush = SolidColor(C.Lachs),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, keyboardType = keyboard, imeAction = if (lines == 1) ImeAction.Done else ImeAction.Default),
        decorationBox = { inner ->
            Box(
                Modifier.heightIn(min = 48.dp).border(1.dp, C.Linie, RoundedCornerShape(12.dp))
                    .background(C.Karte, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = if (lines == 1) 0.dp else 12.dp),
                if (lines == 1) Alignment.CenterStart else Alignment.TopStart,
            ) {
                if (value.isEmpty()) T(placeholder, size = 17.sp, color = C.Leise)
                inner()
            }
        },
    )
}

// ---- Seitenaufbau ----

/** Seite mit Kopf, scrollbarem Inhalt und festem Bereich unten. */
@Composable
fun Page(
    title: String,
    onBack: () -> Unit,
    action: @Composable (() -> Unit)? = null,
    bottom: @Composable (ColumnScope.() -> Unit)? = null,
    gap: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) = Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
    Row(Modifier.padding(top = 12.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        IconButton(Icons.BACK, "Zurück", onClick = onBack)
        Title(title, Modifier.weight(1f), 32.sp)
        action?.invoke()
    }
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        Arrangement.spacedBy(gap),
    ) {
        content()
        Spacer(Modifier.height(4.dp))
    }
    if (bottom != null) {
        Column(Modifier.padding(top = 10.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp), content = bottom)
    }
}

// ---- Der Graf ----

private val armPath = PathParser().parsePathString(GrafPfade.ARM).toPath()
private val fistPath = PathParser().parsePathString(GrafPfade.FAUST).toPath()
private val barPath = PathParser().parsePathString(GrafPfade.HANTEL).toPath()
private val bodyPaths: List<Path> = GrafPfade.KOERPER.map { PathParser().parsePathString(it).toPath() }

@Composable
fun Graf(width: Dp = 68.dp, color: Color = Color.White) = Canvas(Modifier.size(width, width * 470f / 546f)) {
    val k = size.width / 546f
    withTransform({
        scale(k, k, Offset.Zero)
        translate(-4f, 0f)
        // Der Graf schaut zur Sprechblase.
        translate(512f, 0f)
        scale(-1f, 1f, Offset.Zero)
        clipRect(-60f, 0f, 560f, 470f)
    }) {
        withTransform({
            translate(512f, 0f)
            scale(-1f, 1f, Offset.Zero)
        }) {
            drawPath(armPath, color)
            drawPath(fistPath, color)
            withTransform({ rotate(8f, Offset(456f, 76f)) }) { drawPath(barPath, color) }
        }
        bodyPaths.forEach { drawPath(it, color) }
    }
}

/** Tipp vom Grafen in der Sprechblase. */
@Composable
fun Tip(modifier: Modifier = Modifier, grafWidth: Dp = 68.dp, padding: Dp = 14.dp, content: @Composable ColumnScope.() -> Unit) = Row(
    modifier.fillMaxWidth(),
    verticalAlignment = Alignment.Bottom,
) {
    Graf(grafWidth)
    Canvas(Modifier.padding(start = 1.dp, bottom = 16.dp).size(12.dp, 18.dp)) {
        val p = Path().apply {
            moveTo(size.width, 0f)
            lineTo(0f, size.height * 14 / 18)
            lineTo(size.width, size.height)
            close()
        }
        drawPath(p, Color.White)
    }
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(padding, 10.dp),
        content = content,
    )
}

@Composable
fun Tip(text: String, modifier: Modifier = Modifier) = Tip(modifier) { T(text, size = 15.sp, color = C.Nacht) }

// ---- Einblendungen ----

@Composable
fun SheetHost(onDismiss: () -> Unit, content: @Composable () -> Unit) = Box(
    Modifier.fillMaxSize().background(Color(0xB3000000))
        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Schließen", onClick = onDismiss)
        .imePadding(),
    Alignment.BottomCenter,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(C.Karte)
            .clickable(remember { MutableInteractionSource() }, null) {}
            .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        Arrangement.spacedBy(12.dp),
    ) { content() }
}

/** Zahleneingabe als Einblendung. */
@Composable
fun NumberSheet(title: String, unit: String, start: String, onSave: (Double) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    val focus = remember { FocusRequester() }
    val parsed = parseNumber(value.text)
    LaunchedEffect(Unit) { focus.requestFocus() }
    Heading(title)
    BasicTextField(
        value,
        { value = it },
        Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = title },
        textStyle = TextStyle(C.Text, 40.sp, FontWeight.SemiBold, fontFamily = BarlowCondensed, textAlign = TextAlign.Center),
        singleLine = true,
        cursorBrush = SolidColor(C.Lachs),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { parsed?.let(onSave) }),
        decorationBox = { inner ->
            Box(Modifier.background(C.Knopf, RoundedCornerShape(12.dp)).padding(vertical = 12.dp), Alignment.Center) { inner() }
        },
    )
    BigButton("Übernehmen" + if (parsed != null) ": ${value.text} $unit" else "", enabled = parsed != null) { parsed?.let(onSave) }
}

/** Aktuelle Zeit, die sich regelmäßig aktualisiert. */
@Composable
fun rememberNow(periodMs: Long = 250): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(periodMs)
        }
    }
    return now
}
