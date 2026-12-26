package de.gainsferatu.app.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.Message
import de.gainsferatu.app.data.Exercise
import java.io.IOException

/** Zeichnungen aus assets/uebungen: `<ID>_1` ist die Startposition, `<ID>_2` die Gegenposition. */
object ExerciseImages {
    private val cache = object : LruCache<String, ImageBitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    /** Halteübungen haben nur eine Position, eigene Übungen gar kein Bild. */
    fun load(context: Context, id: String, position: Int, small: Boolean = false): ImageBitmap? {
        val key = "${id}_$position"
        val cacheKey = if (small) "$key-klein" else key
        cache.get(cacheKey)?.let { return it }
        val options = BitmapFactory.Options().apply { inSampleSize = if (small) 2 else 1 }
        val image = try {
            context.assets.open("uebungen/$key.webp").use { BitmapFactory.decodeStream(it, null, options) }
        } catch (_: IOException) {
            null
        }
        return image?.asImageBitmap()?.also { cache.put(cacheKey, it) }
    }
}

/** Kachel für Listen. Ohne Zeichnung bleibt es beim Muskelbild. */
@Composable
fun ExercisePicture(exercise: Exercise, size: Dp = 72.dp, inset: Dp = 4.dp, background: Color = C.Knopf) {
    val context = LocalContext.current
    val image = remember(exercise.id) {
        ExerciseImages.load(context, exercise.id, 2, small = true) ?: ExerciseImages.load(context, exercise.id, 1, small = true)
    }
    if (image == null) {
        ExerciseThumb(exercise, size)
    } else {
        Box(Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(background), Alignment.Center) {
            Image(image, null, Modifier.size(size - inset * 2))
        }
    }
}

/** Beide Positionen nebeneinander auf der Übungsseite. */
@Composable
fun ExercisePositions(exercise: Exercise) {
    val context = LocalContext.current
    val images = remember(exercise.id) { listOfNotNull(ExerciseImages.load(context, exercise.id, 1), ExerciseImages.load(context, exercise.id, 2)) }
    if (images.isEmpty()) return
    Card {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            images.forEachIndexed { i, image ->
                Image(
                    image,
                    if (images.size == 1) "${exercise.name}, Haltung" else "${exercise.name}, Position ${i + 1} von 2",
                    Modifier.weight(1f, fill = false).widthIn(max = 200.dp).aspectRatio(1f),
                )
            }
        }
    }
}

private val sources = listOf(
    "Everkinetic" to "https://github.com/everkinetic/data",
    "Workout Guide von Bryl Lim" to "https://github.com/bryllim/workout-guide",
    "Lizenz CC BY-SA 4.0" to "https://creativecommons.org/licenses/by-sa/4.0/",
)

/** Die Lizenz der Zeichnungen verlangt Namen, Lizenz und den Hinweis auf Änderungen. */
@Composable
fun ImageSourcesScreen(vm: AppViewModel) {
    val links = LocalUriHandler.current
    Page("Bildquellen", onBack = { vm.back() }) {
        T("Übungsbilder: Everkinetic und Workout Guide (Bryl Lim), CC BY-SA 4.0, bearbeitet.")
        Card(gap = 4.dp) {
            sources.forEach { (name, url) ->
                MenuRow(Icons.LINK, name) {
                    try {
                        links.openUri(url)
                    } catch (_: IllegalArgumentException) {
                        vm.message = Message("Kein Browser gefunden. Die Adresse ist $url")
                    }
                }
            }
        }
        T(
            "Geändert wurden Strichstärke, Farbe und Zuschnitt. Thruster und Umsetzen sind aus Bildern anderer Übungen zusammengesetzt. " +
                "Du darfst die Bilder unter derselben Lizenz weitergeben.",
            size = 15.sp, color = C.Leise,
        )
    }
}
