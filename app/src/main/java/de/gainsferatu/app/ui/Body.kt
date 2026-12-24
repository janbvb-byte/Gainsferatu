package de.gainsferatu.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.Muscle

private class Part(val muscle: Muscle?, d: String) {
    val path: Path = PathParser().parsePathString(d).toPath()
}

/** Rechte Körperhälfte, Koordinaten im Feld 100 × 208. Die linke Hälfte wird gespiegelt. */
private val front = listOf(
    Part(Muscle.SCHULTER, "M66 33C74 33 78 39 77 48C73 47 69 43 65 36z"),
    Part(Muscle.NACKEN, "M55.5 27L66 33L57 34z"),
    Part(Muscle.BRUST, "M51 36L64 35C69 41 70 47 67 52C61 57 54 56 51 52z"),
    Part(Muscle.BIZEPS, "M70 48C75 49 78 52 78 60C78 67 76 72 73 73C70 68 68 58 70 48z"),
    Part(Muscle.UNTERARM, "M73 75C78 72 80 77 81 85L83 101L78 102C74 93 71 84 73 75z"),
    Part(null, "M78 103L83 102L85 111L80 114z"),
    Part(Muscle.BAUCH, "M51 57L59 58L59 88C57 95 54 99 51 100z"),
    Part(Muscle.SCHRAEGER_BAUCH, "M60.5 57L67 54C67 64 65 74 67 88L60.5 92z"),
    Part(Muscle.QUADRIZEPS, "M51.5 104L68 92C73 108 72 128 66 146L57 146C53 132 51 118 51.5 104z"),
    Part(null, "M58 150L66 150C70 162 68 178 64 194L59 194C57 180 56 164 58 150z"),
    Part(null, "M58 196L65 196L69 205L58 205z"),
)

private val back = listOf(
    Part(Muscle.HINTERE_SCHULTER, "M66 33C74 33 78 39 77 48C73 47 69 43 65 36z"),
    Part(Muscle.NACKEN, "M50.5 26L55 26L66 33L58 46L50.5 66z"),
    Part(Muscle.TRIZEPS, "M70 48C75 49 78 52 78 60C78 67 76 72 73 73C70 68 68 58 70 48z"),
    Part(Muscle.UNTERARM, "M73 75C78 72 80 77 81 85L83 101L78 102C74 93 71 84 73 75z"),
    Part(null, "M78 103L83 102L85 111L80 114z"),
    Part(Muscle.LAT, "M59 47L66 44C69 54 66 68 58 80L51 84L51 67z"),
    Part(Muscle.UNTERER_RUECKEN, "M51 86L60 80L66 88L66 93L51 100z"),
    Part(Muscle.GESAESS, "M51 101L67 94C72 104 70 116 62 120C56 121 51 117 51 111z"),
    Part(Muscle.BEINBEUGER, "M52 122C60 123 67 120 70 114C71 128 69 138 66 148L57 148C54 140 52 132 52 122z"),
    Part(Muscle.WADEN, "M58 150L66 150C70 162 68 178 64 194L59 194C57 180 56 164 58 150z"),
    Part(null, "M58 196L65 196L69 205L58 205z"),
)

private val backMuscles = setOf(
    Muscle.HINTERE_SCHULTER, Muscle.NACKEN, Muscle.TRIZEPS, Muscle.LAT,
    Muscle.UNTERER_RUECKEN, Muscle.GESAESS, Muscle.BEINBEUGER, Muscle.WADEN,
)

@Composable
private fun BodyCanvas(showBack: Boolean, view: Rect, modifier: Modifier, colorOf: (Muscle) -> Color) {
    Canvas(modifier) {
        val scale = minOf(size.width / view.width, size.height / view.height)
        clipRect {
            withTransform({
                scale(scale, scale, Offset.Zero)
                translate(-view.left, -view.top)
            }) {
                drawOval(C.Muskel, Offset(42f, 2.5f), Size(16f, 21f))
                (if (showBack) back else front).forEach { part ->
                    val color = part.muscle?.let(colorOf) ?: C.Muskel
                    drawPath(part.path, color)
                    withTransform({
                        translate(100f, 0f)
                        scale(-1f, 1f, Offset.Zero)
                    }) { drawPath(part.path, color) }
                }
            }
        }
    }
}

private fun roleColor(exercise: Exercise): (Muscle) -> Color = {
    when (it) {
        in exercise.primary -> C.Rot
        in exercise.secondary -> C.Lachs
        else -> C.Muskel
    }
}

/** Vorder- oder Rückseite, jeder Muskel in eigener Farbe. */
@Composable
fun MuscleMap(showBack: Boolean, modifier: Modifier, colorOf: (Muscle) -> Color) =
    BodyCanvas(showBack, Rect(14f, 0f, 86f, 208f), modifier.semantics { contentDescription = if (showBack) "Rückseite" else "Vorderseite" }, colorOf)

@Composable
fun BodyView(exercise: Exercise, showBack: Boolean, size: DpSize = DpSize(92.dp, 264.dp), modifier: Modifier = Modifier) {
    val label = (if (showBack) "Rückseite" else "Vorderseite") + ", Hauptmuskeln: " +
        exercise.primary.joinToString { it.label }
    BodyCanvas(
        showBack, Rect(14f, 0f, 86f, 208f),
        modifier.size(size).semantics { contentDescription = label },
        roleColor(exercise),
    )
}

/** Symbol einer Übung: Ausschnitt der Körperansicht rund um den Hauptmuskel. */
@Composable
fun ExerciseThumb(exercise: Exercise, size: Dp = 48.dp, background: Color = C.Bedien) {
    val main = exercise.primary.firstOrNull() ?: Muscle.BRUST
    MuscleThumb(main, size, background, roleColor(exercise))
}

@Composable
fun MuscleThumb(main: Muscle, size: Dp, background: Color = C.Bedien, colorOf: (Muscle) -> Color = { if (it == main) C.Rot else C.Muskel }) {
    val top = when (main) {
        Muscle.WADEN -> 136f
        Muscle.QUADRIZEPS, Muscle.BEINBEUGER, Muscle.GESAESS -> 88f
        Muscle.UNTERER_RUECKEN, Muscle.UNTERARM, Muscle.BAUCH, Muscle.SCHRAEGER_BAUCH -> 42f
        else -> 20f
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(background), Alignment.Center) {
        BodyCanvas(main in backMuscles, Rect(14f, top, 86f, top + 72f), Modifier.size(size), colorOf)
    }
}
