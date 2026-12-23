package de.gainsferatu.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import de.gainsferatu.app.R

/** Farben aus dem freigegebenen Design. */
object C {
    val Nacht = Color(0xFF12110F)
    val Karte = Color(0xFF1E1C19)
    val Knopf = Color(0xFF2B2824)
    val Linie = Color(0xFF403B34)
    val Text = Color(0xFFEFE9DC)
    val Leise = Color(0xFFB0A898)
    val Rot = Color(0xFFC4282D)
    val DunkelRot = Color(0xFF8F1B20)
    val Lachs = Color(0xFFFF8A7E)
    val Blau = Color(0xFF9CC1EE)
    val Bernstein = Color(0xFFF2B950)
    val Muskel = Color(0xFF5A544B)
}

val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)

val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
)

val Grenze = FontFamily(Font(R.font.grenze_gotisch_semibold, FontWeight.SemiBold))

@Composable
fun GainsferatuTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Lachs,
            background = C.Nacht,
            surface = C.Karte,
            onBackground = C.Text,
            onSurface = C.Text,
        ),
        content = content,
    )
}
