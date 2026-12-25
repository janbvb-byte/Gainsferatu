package de.gainsferatu.uhr

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.wear.ambient.AmbientLifecycleObserver
import kotlinx.coroutines.delay

class UhrActivity : ComponentActivity() {
    private var dark by mutableStateOf(false)

    /** Im abgedunkelten Zustand meldet sich die Uhr nur einmal pro Minute. */
    private var minute by mutableLongStateOf(0L)

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Mit der Erlaubnis erscheint das Symbol fürs laufende Training sofort.
        Training.now?.let { running -> Meldungen.running(this, running) }
    }

    private val ambient = object : AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
            minute = System.currentTimeMillis()
            dark = true
        }

        override fun onUpdateAmbient() {
            minute = System.currentTimeMillis()
        }

        override fun onExitAmbient() {
            dark = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)) {
            setContent { WrongDevice() }
            return
        }
        // Die Bibliothek dafür bringt die Uhr selbst mit. Fehlt sie, bleibt es bei der normalen Anzeige.
        if ("com.google.android.wearable" in packageManager.systemSharedLibraryNames.orEmpty()) {
            lifecycle.addObserver(AmbientLifecycleObserver(this, ambient))
        }
        if (savedInstanceState == null && !Meldungen.allowed(this) && Build.VERSION.SDK_INT >= 33) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            val training = Training.now
            var seen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            // Am Handy beendet oder hier abgeschlossen: Die Uhr macht wieder Platz.
            LaunchedEffect(training == null) { if (training != null) seen = true else if (seen) finish() }
            val rest = training?.restEndsAt
            LaunchedEffect(rest) {
                val left = (rest ?: 0) - System.currentTimeMillis()
                if (left > 0) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    delay(left + 5_000)
                }
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            Uhr(dark, minute)
        }
    }

    override fun onStart() {
        super.onStart()
        Training.visible = true
        Meldungen.opened(this)
        Training.refresh(applicationContext)
    }

    override fun onStop() {
        Training.visible = false
        super.onStop()
    }
}
