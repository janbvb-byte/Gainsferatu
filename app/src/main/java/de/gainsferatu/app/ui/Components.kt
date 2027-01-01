package de.gainsferatu.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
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
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.R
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
    // Zahl und Prozentzeichen bleiben in einer Zeile.
    text.replace(" %", "\u00A0%"),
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

/** Lange Namen wie Negativbankdrücken trennt Android an der Silbe. */
@Composable
fun ExerciseName(text: String, size: TextUnit, weight: FontWeight, modifier: Modifier = Modifier) = Text(
    text,
    modifier,
    style = TextStyle(
        C.Text, size, weight, fontFamily = Barlow, lineHeight = size * 1.2f,
        localeList = LocaleList("de"), hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph,
    ),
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
fun Title(text: String, modifier: Modifier = Modifier, size: TextUnit = 52.sp) = Text(
    text,
    modifier.semantics { heading() },
    color = C.Text,
    fontSize = size,
    fontWeight = FontWeight.SemiBold,
    fontFamily = Grenze,
    lineHeight = size * 1.05f,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
)

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) =
    T(text, modifier.semantics { heading() }, 18.sp, weight = FontWeight.SemiBold)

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
    const val MORE = "M4.5 12a.7 .7 0 1 0 1.4 0a.7 .7 0 1 0 -1.4 0M11.3 12a.7 .7 0 1 0 1.4 0a.7 .7 0 1 0 -1.4 0M18.1 12a.7 .7 0 1 0 1.4 0a.7 .7 0 1 0 -1.4 0"
    const val MENU = "M11.3 5a.7 .7 0 1 0 1.4 0a.7 .7 0 1 0 -1.4 0M11.3 12a.7 .7 0 1 0 1.4 0a.7 .7 0 1 0 -1.4 0M11.3 19a.7 .7 0 1 0 1.4 0a.7 .7 0 1 0 -1.4 0"
    const val SOUND = "M4 9.5v5h3.5L12 18.5v-13L7.5 9.5zM15.5 9a4.2 4.2 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11"
    const val MUTED = "M4 9.5v5h3.5L12 18.5v-13L7.5 9.5zM16 9.5l5 5M21 9.5l-5 5"
    const val DROP = "M3 6h18M6 12h12M9 18h6"
    const val STOP = "M8 6h8a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2H8a2 2 0 0 1 -2 -2V8a2 2 0 0 1 2 -2z"
    const val TROPHY = "M8 4h8v6a4 4 0 0 1 -8 0zM8 6H4c0 3 1 5 4 5M16 6h4c0 3 -1 5 -4 5M12 14v4M8 20h8"
    const val SWAP = "M4 8h15M15 4l4 4-4 4M20 16H5M9 12l-4 4 4 4"
    const val NOTE = "M5 4h14v11l-5 5H5zM9 9h6M9 13h3"
    const val SKIP = "M5 5l9 7-9 7zM19 5v14"
    const val SKIP_ALL = "M4 5l7 7-7 7zM12 5l7 7-7 7zM21 5v14"
    const val WATCH = "M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M9.5 8l.5-5h4l.5 5M9.5 16l.5 5h4l.5-5"
    const val LINK = "M10 5H5v14h14v-5M13 4h7v7M20 4l-9 9"
    const val HISTORY = "M4 4v16h16M7 15l4-5 3 3 5-7"
    const val INFO = "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M12 11v5M12 7.5v.5"
    const val PIN = "M12 21c-4.5-5 -7-8.3 -7-11.5a7 7 0 0 1 14 0c0 3.2 -2.5 6.5 -7 11.5zM9.5 9.5a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0"
    const val CHAIN = "M10 14l4-4M11 7l2-2a4.2 4.2 0 0 1 6 6l-2 2M13 17l-2 2a4.2 4.2 0 0 1 -6 -6l2-2"
    const val EDIT = "M4 20l1-4L16 5l3 3L8 19zM13.5 7.5l3 3"
    const val IMPORT = "M12 4v11M8 11l4 4 4-4M5 20h14"
    const val SYNC = "M19 8a8 8 0 0 0 -14 2M5 16a8 8 0 0 0 14 -2M19 4v4h-4M5 20v-4h4"
    const val HEART = "M12 20s-7.5-4.6 -7.5-10A4.2 4.2 0 0 1 12 7.5 4.2 4.2 0 0 1 19.5 10c0 5.4 -7.5 10 -7.5 10z"
    const val FLAME = "M12 3c1 4 6 6 6 11a6 6 0 0 1 -12 0c0-3 2-4 2.5-6.5C10 9 11 10 11 11c1.5-2 1.5-5 1-8z"
    const val CLOCK = "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0M12 7v5l3.5 2"
    const val BOLT = "M13 3L6 13.5h5L10 21l7.5-11H12z"
    const val MOON = "M19.5 14.5A8 8 0 0 1 9.5 4.5a8 8 0 1 0 10 10z"
    const val RUNNER = "M13.2 4.5a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0M5 11l3.5-3L13 9l-2.5 5 3.5 2.5V21M10 15l-2 3H4M13 9l2.5 3H19"
    const val STEPS = "M8 4c2 0 3 2 3 4.5S10 13 8.5 13 6 11 6 8.5 6.5 4 8 4zM7 16h3v1.5a1.5 1.5 0 0 1 -3 0zM16 7c1.5 0 2 2 2 4.5S17 16 15.5 16 13 14 13 11.5 14.5 7 16 7zM14 19h3v.5a1.5 1.5 0 0 1 -3 0z"
    const val TAPE = "M3.5 11a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0 -11 0M7.5 11a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0M9 16.5h12v-4M13 16.5v-2M17 16.5v-2"
    const val SCALE = "M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1 -1 1H5a1 1 0 0 1 -1 -1V5a1 1 0 0 1 1 -1zM8.5 11a4 4 0 0 1 7 0zM12 11l1-2"
    const val HIKE = "M2 20l7-13 4.5 8L16 11l6 9zM6.8 11.2l2.2 1.6 2-1.8"
    const val CLIMB = "M4 21l3-8-1-5 5-5 5 3 1 6 3 3v6M9.7 9a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0M12.2 15a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0M7.7 18.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0"
    const val BIKE = "M2.2 16a3.8 3.8 0 1 0 7.6 0a3.8 3.8 0 1 0 -7.6 0M14.2 16a3.8 3.8 0 1 0 7.6 0a3.8 3.8 0 1 0 -7.6 0M6 16l4-8h5l3 8M10 8l3.5 8H6M14.5 5H17"
    const val SWIM = "M2 19c2 0 2-1.5 4-1.5S8 19 10 19s2-1.5 4-1.5S16 19 18 19s2-1.5 4-1.5M5 14l6-4-3-3 5-2 5 8M16.7 8a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0"
    const val YOGA = "M10 5a2 2 0 1 0 4 0a2 2 0 1 0 -4 0M12 9v6M12 10l-6 5M12 10l6 5M4 20c4 0 6-2 8-5 2 3 4 5 8 5-5 1-11 1-16 0z"
    const val BALL = "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M12 8l4 3-1.5 4.5h-5L8 11zM12 3v5M20.5 10L16 11M17 19l-2.5-3.5M7 19l2.5-3.5M3.5 10L8 11"
    const val SNOW = "M12 3v18M4.2 7.5l15.6 9M19.8 7.5l-15.6 9M9.5 4.5L12 7l2.5-2.5M9.5 19.5L12 17l2.5 2.5"
    const val BOX = "M7 20v-5c-2-1-3-3-3-5 0-4 3-6 7-6h3c3 0 5 2 5 5v2c0 2-1 3-2 4v5zM7 15h10M10 10h5"
    const val WALK = "M11.2 4.5a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0M12 8l-1 6 3 3 1 4M11 14l-2 7M12 8l-4 2-1 4M12 8l3 4 3 1"
    const val RACKET = "M4 8.5a5.5 6 0 1 0 11 0a5.5 6 0 1 0 -11 0M13 13.5L20 21M5 6.5h9M5 10.5h9M8 3v11.5M11.5 3v11.5"
    const val ROW = "M3 17c3 2.5 15 2.5 18 0M8 5l8 11M6 4.5L9 6M12 10a2 2 0 1 0-.1 0"
    const val TIMER = "M4 13a8 8 0 1 0 16 0a8 8 0 1 0 -16 0M12 9v4l2.5 2M9 2h6"
    const val STAR = "M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.9L12 16.9l-5.2 2.8 1-5.9L3.5 9.7l5.9-.8z"
    const val GPS = "M6 12a6 6 0 1 0 12 0a6 6 0 1 0 -12 0M10.5 12a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0M12 2v4M12 18v4M2 12h4M18 12h4"
    const val DRAG = "M5 9h14M5 15h14"
    const val PULSE = "M3 12h4l3-7 4 14 3-7h4"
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

// ---- Flächen ----

/** Farbe für Knöpfe und Felder. Auf hellerem Grund rückt sie eine Stufe nach oben, damit sie sich abhebt. */
val LocalButtonColor = compositionLocalOf { C.Knopf }

/** Leichter Lichtschein hinter dem Kopf jeder Seite. */
fun Modifier.nightLight(): Modifier = drawBehind {
    drawRect(C.Nacht)
    val rx = size.width * 1.3f
    val ry = size.height * 0.46f
    val center = Offset(size.width / 2, 0f)
    withTransform({ scale(1f, ry / rx, center) }) {
        drawCircle(Brush.radialGradient(0f to Color(0xFF1D1A17), 0.55f to Color(0xFF110F0E), 1f to C.Nacht, center = center, radius = rx), rx, center)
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
    modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp))
        .background(if (enabled) color else LocalButtonColor.current)
        .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
    Alignment.Center,
) { T(text, size = 18.sp, color = if (enabled) textColor else C.Leise, weight = FontWeight.SemiBold, align = TextAlign.Center, maxLines = 2) }

@Composable
fun SmallButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: String? = null,
    color: Color = LocalButtonColor.current,
    textColor: Color = C.Text,
    size: TextUnit = 16.sp,
    height: Dp = 52.dp,
    padding: Dp = 16.dp,
    radius: Dp = 16.dp,
    onClick: () -> Unit,
) = Row(
    modifier.heightIn(min = height).clip(RoundedCornerShape(radius)).background(color)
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
    color: Color = LocalButtonColor.current,
    tint: Color = C.Text,
    size: Dp = 48.dp,
    onClick: () -> Unit,
) = Box(
    modifier.size(size).clip(CircleShape).background(color)
        .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    Alignment.Center,
) { LineIcon(icon, color = tint) }

@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    activeColor: Color = C.Bedien,
    background: Color = C.Karte,
    onSelect: (Int) -> Unit,
) = Row(
    modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(background).padding(4.dp),
    Arrangement.spacedBy(4.dp),
) {
    options.forEachIndexed { i, label ->
        val on = i == selected
        Box(
            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                .background(if (on) activeColor else Color.Transparent)
                .clickable(role = Role.Tab) { onSelect(i) }.semantics { this.selected = on },
            Alignment.Center,
        ) {
            val color = if (!on) C.Leise else if (activeColor == C.Bedien) C.Text else C.Nacht
            T(label, color = color, weight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(if (on) C.Text else LocalButtonColor.current)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp).semantics { selected = on },
    Alignment.Center,
) { T(text, size = 15.sp, color = if (on) C.Nacht else C.Text, weight = FontWeight.Medium, maxLines = 1) }

/** Leiser Umschalter innerhalb einer Karte. */
@Composable
fun QuietChip(text: String, on: Boolean, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) C.Bedien else Color.Transparent)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp).semantics { selected = on },
    Alignment.Center,
) { T(text, size = 14.sp, color = if (on) C.Text else C.Leise, weight = FontWeight.SemiBold, maxLines = 1) }

@Composable
fun ChipRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp), content = content)

/** Große Zahl mit Minus und Plus darunter. Ein Druck auf die Zahl öffnet die Eingabe. */
@Composable
fun Stepper(
    value: String,
    unit: String,
    label: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 44.sp,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onType: () -> Unit,
) = Column(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "$label eintippen", onClick = onType).padding(bottom = 2.dp),
        Arrangement.Center,
        Alignment.Bottom,
    ) {
        Num(
            value,
            Modifier.alignByBaseline().drawBehind {
                // Gepunktet wie ein Eingabefeld, damit man sieht, dass die Zahl antippbar ist.
                val y = this.size.height - 1.dp.toPx()
                drawLine(C.Leise, Offset(0f, y), Offset(this.size.width, y), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx())))
            },
            size, weight = FontWeight.SemiBold,
        )
        if (unit.isNotEmpty()) Num(unit, Modifier.padding(start = 5.dp).alignByBaseline(), 17.sp, C.Leise)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        listOf(Triple(Icons.MINUS, "$label verringern", onMinus), Triple(Icons.PLUS, "$label erhöhen", onPlus)).forEach { (icon, text, click) ->
            Box(
                Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(16.dp)).background(C.Bedien)
                    .clickable(role = Role.Button, onClick = click).semantics { contentDescription = text },
                Alignment.Center,
            ) { LineIcon(icon, 20.dp) }
        }
    }
}

/** Zeile mit Beschriftung links und kleinem Zähler rechts. */
@Composable
fun CountRow(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit, detail: String = "") = Row(
    Modifier.fillMaxWidth(),
    Arrangement.spacedBy(4.dp),
    Alignment.CenterVertically,
) {
    LabelDetail(label, detail)
    IconButton(Icons.MINUS, "$label verringern", color = C.Bedien, onClick = onMinus)
    Num(value, Modifier.width(54.dp), 26.sp, weight = FontWeight.SemiBold, align = TextAlign.Center)
    IconButton(Icons.PLUS, "$label erhöhen", color = C.Bedien, onClick = onPlus)
}

@Composable
private fun RowScope.LabelDetail(label: String, detail: String) = Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
    T(label)
    if (detail.isNotEmpty()) T(detail, size = 14.sp, color = C.Leise)
}

/** Zeile mit Schalter rechts, davor bei Bedarf ein weiterer Knopf. */
@Composable
fun SwitchRow(label: String, detail: String = "", on: Boolean, onChange: (Boolean) -> Unit, extra: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp),
    Arrangement.spacedBy(4.dp),
    Alignment.CenterVertically,
) {
    LabelDetail(label, detail)
    extra()
    Box(
        Modifier.size(56.dp, 48.dp).toggleable(on, role = Role.Switch, onValueChange = onChange).semantics { contentDescription = label },
        Alignment.Center,
    ) {
        Box(
            Modifier.size(52.dp, 30.dp).background(if (on) C.Text else C.Bedien, CircleShape).padding(4.dp),
            if (on) Alignment.CenterEnd else Alignment.CenterStart,
        ) { Box(Modifier.size(22.dp).background(if (on) C.Nacht else C.Leise, CircleShape)) }
    }
}

@Composable
fun Card(
    modifier: Modifier = Modifier,
    color: Color = C.Karte,
    gap: Dp = 0.dp,
    vertical: Dp = 20.dp,
    bottom: Dp = vertical,
    side: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Column(
    modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(color)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(start = side, end = side, top = vertical, bottom = bottom),
    Arrangement.spacedBy(gap),
    content = content,
)

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(C.Bedien))

@Composable
fun Field(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    placeholder: String = "",
    lines: Int = 1,
    icon: String? = null,
    onChange: (String) -> Unit,
) = Column(modifier, Arrangement.spacedBy(8.dp)) {
    if (icon == null) T(label, size = 14.sp, color = C.Leise)
    val background = LocalButtonColor.current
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
            Row(
                Modifier.heightIn(min = 56.dp).background(background, RoundedCornerShape(if (icon == null) 16.dp else 28.dp))
                    .padding(horizontal = 18.dp, vertical = if (lines == 1) 0.dp else 16.dp),
                Arrangement.spacedBy(14.dp),
                if (lines == 1) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (icon != null) LineIcon(icon, 20.dp, C.Leise)
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) T(placeholder, size = 17.sp, color = C.Leise)
                    inner()
                }
            }
        },
    )
}

// ---- Seitenaufbau ----

/** Scrollbarer Inhalt, der unten weich ins Schwarz ausläuft. */
@Composable
fun ColumnScope.ScrollArea(gap: Dp = 24.dp, state: ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit) =
    Box(Modifier.weight(1f).fillMaxWidth()) {
        Column(Modifier.fillMaxSize().verticalScroll(state), Arrangement.spacedBy(gap)) {
            content()
            Spacer(Modifier.height(4.dp))
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp).background(Brush.verticalGradient(listOf(C.Nacht.copy(alpha = 0f), C.Nacht))))
    }

/** Seite mit Kopf, scrollbarem Inhalt und festem Bereich unten. */
@Composable
fun Page(
    title: String,
    onBack: () -> Unit,
    action: @Composable (() -> Unit)? = null,
    bottom: @Composable (ColumnScope.() -> Unit)? = null,
    gap: Dp = 24.dp,
    content: @Composable ColumnScope.() -> Unit,
) = Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
    Row(Modifier.padding(top = 16.dp, bottom = 24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        IconButton(Icons.BACK, "Zurück", onClick = onBack)
        // Neben Knöpfen ist es eng, da bricht ein langes Wort sonst mitten durch.
        val long = action != null && title.split(' ', '-').any { it.length > 9 }
        Title(title, Modifier.weight(1f), if (long) 26.sp else 34.sp)
        action?.invoke()
    }
    ScrollArea(gap, content = content)
    if (bottom != null) {
        Column(Modifier.padding(top = 12.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp), content = bottom)
    }
}

// ---- Der Graf ----

/** Der Graf schaut nach rechts, zur Sprechblase. */
@Composable
fun Graf(width: Dp = 68.dp) = Image(painterResource(R.drawable.ic_graf_figur), null, Modifier.size(width, width * 680f / 828f))

/** Tipp vom Grafen in der Sprechblase. */
@Composable
fun Tip(
    modifier: Modifier = Modifier,
    grafWidth: Dp = 72.dp,
    horizontal: Dp = 18.dp,
    vertical: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) = Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
    Graf(grafWidth)
    Canvas(Modifier.padding(start = 3.dp, bottom = 16.dp).size(12.dp, 18.dp)) {
        val p = Path().apply {
            moveTo(size.width, 0f)
            lineTo(0f, size.height * 14 / 18)
            lineTo(size.width, size.height)
            close()
        }
        drawPath(p, Color.White)
    }
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(horizontal, vertical),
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
        .statusBarsPadding().imePadding(),
    Alignment.BottomCenter,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(C.Knopf)
            .clickable(remember { MutableInteractionSource() }, null) {}
            .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
        Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 4.dp).size(36.dp, 4.dp).background(C.Leise, CircleShape))
        CompositionLocalProvider(LocalButtonColor provides C.Bedien, content = content)
    }
}

/** Zeile in einem Menü von unten. */
@Composable
fun MenuRow(icon: String, text: String, color: Color = C.Text, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp),
    Arrangement.spacedBy(16.dp),
    Alignment.CenterVertically,
) {
    LineIcon(icon, color = color)
    T(text, Modifier.weight(1f), 17.sp, color, FontWeight.Medium)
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
            Box(Modifier.background(C.Bedien, RoundedCornerShape(16.dp)).padding(vertical = 12.dp), Alignment.Center) { inner() }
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
