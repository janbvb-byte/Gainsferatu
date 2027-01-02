package de.gainsferatu.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.domain.TrackEngine
import de.gainsferatu.app.domain.TrackPoint
import kotlin.math.cos

/** Der Weg als Linie, Norden ist oben. Der Ring ist der Start, der Punkt das Ende. */
@Composable
internal fun TrackLine(points: List<TrackPoint>, height: Dp = 150.dp) = Canvas(
    Modifier.fillMaxWidth().height(height).semantics { contentDescription = "Dein Weg als Linie" },
) {
    if (points.size < 2) return@Canvas
    val shrink = cos(Math.toRadians(points.first().lat))
    val xs = points.map { it.lon * shrink }
    val ys = points.map { -it.lat }
    val pad = 10.dp.toPx()
    val wide = (xs.max() - xs.min()).coerceAtLeast(1e-6)
    val high = (ys.max() - ys.min()).coerceAtLeast(1e-6)
    val scale = minOf((size.width - 2 * pad) / wide, (size.height - 2 * pad) / high)
    val left = (size.width - wide * scale) / 2
    val top = (size.height - high * scale) / 2
    val at = points.indices.map { Offset((left + (xs[it] - xs.min()) * scale).toFloat(), (top + (ys[it] - ys.min()) * scale).toFloat()) }
    val path = Path().apply {
        moveTo(at[0].x, at[0].y)
        at.drop(1).forEach { lineTo(it.x, it.y) }
    }
    drawPath(path, C.Lachs, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(C.Karte, 5.dp.toPx(), at.first())
    drawCircle(C.Text, 5.dp.toPx(), at.first(), style = Stroke(2.dp.toPx()))
    drawCircle(C.Text, 6.dp.toPx(), at.last())
}

/** Höhe über die Strecke. */
@Composable
internal fun AltitudeProfile(points: List<TrackPoint>, height: Dp = 84.dp) {
    val profile = remember(points) {
        var way = 0.0
        points.mapIndexed { i, p ->
            if (i > 0) way += TrackEngine.distance(points[i - 1].lat, points[i - 1].lon, p.lat, p.lon)
            way to p.alt
        }.mapNotNull { (x, alt) -> alt?.let { x to it } }
    }
    if (profile.size < 2 || profile.last().first <= 0) return
    val low = profile.minOf { it.second }
    val high = profile.maxOf { it.second }
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "Höhenprofil von ${thousands(low)} bis ${thousands(high)} m" },
        Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Canvas(Modifier.fillMaxWidth().height(height)) {
                val total = profile.last().first
                // Unter 20 m Unterschied sähe sonst jedes Rauschen wie ein Berg aus.
                val range = (high - low).coerceAtLeast(20.0)
                val pad = 2.dp.toPx()
                fun at(p: Pair<Double, Double>) = Offset((p.first / total * size.width).toFloat(), (size.height - pad - (p.second - low) / range * (size.height - 2 * pad)).toFloat())
                val line = Path().apply {
                    at(profile[0]).let { moveTo(it.x, it.y) }
                    profile.drop(1).forEach { p -> at(p).let { lineTo(it.x, it.y) } }
                }
                val area = Path().apply {
                    addPath(line)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(area, C.Bedien)
                drawPath(line, C.Lachs, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                T("Start", size = 13.sp, color = C.Leise)
                T("Ziel", size = 13.sp, color = C.Leise)
            }
        }
        Column(Modifier.height(height), Arrangement.SpaceBetween, Alignment.Start) {
            T("${thousands(high)} m", size = 13.sp, color = C.Leise)
            T("${thousands(low)} m", size = 13.sp, color = C.Leise)
        }
    }
}

/** Beschriftung über der Zahl, drei oder zwei nebeneinander. */
@Composable
internal fun Values(list: List<Triple<String, String, String>>, columns: Int, big: Boolean = false) = Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
    list.chunked(if (largeText()) 2 else columns).forEach { row ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            row.forEach { (label, value, unit) ->
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    T(label, size = 14.sp, color = C.Leise, maxLines = 1)
                    Amount(value, unit, if (big) 38.sp else 28.sp)
                }
            }
            repeat((if (largeText()) 2 else columns) - row.size) { Column(Modifier.weight(1f).padding(0.dp)) {} }
        }
    }
}
