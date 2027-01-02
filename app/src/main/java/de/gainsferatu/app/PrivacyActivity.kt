package de.gainsferatu.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import de.gainsferatu.app.ui.C
import de.gainsferatu.app.ui.GainsferatuTheme
import de.gainsferatu.app.ui.Page
import de.gainsferatu.app.ui.T

/** Erklärt, wofür Gainsferatu die Gesundheitsdaten liest. Health Connect verlangt so eine Seite. */
class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        setContent {
            GainsferatuTheme {
                Box(Modifier.fillMaxSize().background(C.Nacht).safeDrawingPadding()) {
                    Page("Deine Daten", onBack = ::finish) {
                        T("Gainsferatu liest Schritte, Kalorien, Trainings, Strecke, Puls, Schlaf, Grundumsatz, VO₂max, Gewicht und Körperfett aus Health Connect. Daraus entstehen dein Tagesverbrauch, deine Trainings und dein Körperverlauf.")
                        T("Alles bleibt auf diesem Handy. Gainsferatu schickt deine Gesundheitsdaten nirgendwohin und schreibt nichts in Health Connect.")
                        T("Startest du ein Training mit Strecke, zeichnet Gainsferatu deinen Weg und die Höhe auf, wenn du den Standort erlaubst. Auch das bleibt auf diesem Handy.")
                        T("Hast du Nomnomicron installiert, darf es deinen Trainingsplan und die Trainings der letzten vier Wochen samt Kalorien lesen. Andere Apps dürfen das nicht.")
                        T("In der Sicherungsdatei für den Handywechsel sind die Werte enthalten. Du entscheidest selbst, wohin du sie teilst.")
                        T("Den Zugriff kannst du in Health Connect jederzeit entziehen.")
                    }
                }
            }
        }
    }
}
