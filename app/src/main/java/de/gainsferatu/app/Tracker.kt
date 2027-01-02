package de.gainsferatu.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.OnNmeaMessageListener
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import de.gainsferatu.app.data.LiveActivity
import de.gainsferatu.app.domain.Fix
import de.gainsferatu.app.domain.TrackEngine
import de.gainsferatu.app.domain.TrackView
import de.gainsferatu.app.ui.oneDigit
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Der Weg des laufenden Trainings. Jeder Punkt steht sofort in einer Datei, damit nach einem Absturz nichts fehlt.
 * Alle Aufrufe kommen vom Hauptthread.
 */
object Tracker {
    private const val SPLIT = "P"
    private val writer = Executors.newSingleThreadExecutor()
    private var id: String? = null
    private var file: File? = null
    private var engine = TrackEngine()

    var view by mutableStateOf(TrackView())
        private set

    /** Genauigkeit des letzten Standorts in Metern, null ohne Empfang. */
    var accuracy by mutableStateOf<Float?>(null)

    private fun file(context: Context, id: String) = File(context.filesDir, "weg-$id.txt")

    /** Beginnt oder setzt nach einem Neustart fort. */
    fun open(context: Context, live: LiveActivity) {
        if (id == live.id) return
        id = live.id
        engine = TrackEngine()
        accuracy = null
        val f = file(context, live.id)
        file = f
        writer.submit {}.get()
        if (f.exists()) {
            f.forEachLine { line -> if (line == SPLIT) engine.split() else Fix.read(line)?.let(engine::add) }
            // Was seit dem Absturz an Weg fehlt, ist keine gerade Linie.
            engine.split()
        }
        view = engine.view()
    }

    fun add(fix: Fix) {
        accuracy = fix.acc
        if (id == null || !engine.add(fix)) return
        append(fix.line())
        view = engine.view()
    }

    fun split() {
        if (id == null) return
        engine.split()
        append(SPLIT)
        view = engine.view()
    }

    /** Beendet die Aufzeichnung. Die Punkte stecken dann verdichtet in der Einheit. */
    fun close(context: Context, id: String) {
        val old = file(context, id)
        if (this.id == id) forget()
        writer.execute { old.delete() }
    }

    /** Lässt die Datei liegen, falls das Training noch zurückkommt. */
    fun forget() {
        id = null
        file = null
        view = TrackView()
        accuracy = null
    }

    private fun append(line: String) {
        val f = file ?: return
        writer.execute {
            try {
                f.appendText(line + "\n")
            } catch (e: IOException) {
                Log.w("Gainsferatu", "Punkt nicht gespeichert", e)
            }
        }
    }
}

object Gps {
    fun allowed(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun on(context: Context): Boolean =
        context.getSystemService(LocationManager::class.java).let { LocationManager.GPS_PROVIDER in it.allProviders && it.isProviderEnabled(LocationManager.GPS_PROVIDER) }

    /** Falsch, wenn das Handy keinen Standort liefert. */
    @SuppressLint("MissingPermission")
    fun listen(context: Context, everyMs: Long, listener: LocationListener): Boolean {
        val manager = context.getSystemService(LocationManager::class.java)
        if (!allowed(context) || LocationManager.GPS_PROVIDER !in manager.allProviders) return false
        return try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, everyMs, 0f, listener, Looper.getMainLooper())
            true
        } catch (_: SecurityException) {
            false // Das Recht kann zwischen Prüfung und Aufruf entzogen werden.
        }
    }

    fun stop(context: Context, listener: LocationListener) = context.getSystemService(LocationManager::class.java).removeUpdates(listener)
}

object Nmea {
    /** Höhe des Meeresspiegels über dem Ellipsoid aus einer GGA-Zeile des Empfängers. */
    fun geoid(line: String): Double? {
        val p = line.split(',')
        return if (p.size > 12 && p[0].endsWith("GGA") && p[12] == "M") p[11].toDoubleOrNull() else null
    }
}

/** Vor Android 11 sind die übrigen Methoden abstrakt und müssen da sein. */
class OnLocation(private val use: (Location) -> Unit) : LocationListener {
    override fun onLocationChanged(location: Location) = use(location)
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) {
        Tracker.accuracy = null
    }

    @Deprecated("Nur für ältere Android-Versionen")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
}

/** Zeichnet den Weg auf, auch bei gesperrtem Bildschirm. Läuft nur, solange ein Training mit Strecke läuft. */
class TrackService : Service() {
    private var listening = false
    private var baro: Double? = null
    private var lock: PowerManager.WakeLock? = null
    private var shownAt = 0L
    private var geoid: Double? = null
    private var fixes = 0

    private val onNmea = OnNmeaMessageListener { text, _ -> Nmea.geoid(text)?.let { geoid = it } }

    /** GPS misst über einem gedachten Ellipsoid, in Deutschland knapp 50 m zu viel. Der Empfänger meldet den Unterschied zum Meer. */
    private fun altitude(l: Location): Double? {
        fixes++
        val off = geoid ?: if (fixes > WAIT_FOR_GEOID) 0.0 else return null
        return if (l.hasAltitude()) l.altitude - off else null
    }

    private val onLocation = OnLocation { l ->
        Tracker.add(
            Fix(
                // Die Uhrzeit des Handys, weil auch die Dauer danach geht.
                System.currentTimeMillis(), l.latitude, l.longitude, altitude(l), baro,
                if (l.hasAccuracy()) l.accuracy else Float.MAX_VALUE,
            ),
        )
        val now = System.currentTimeMillis()
        if (now - shownAt >= NOTIFY_MS) {
            live()?.let { show(it) }
            shownAt = now
        }
    }

    private val onPressure = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val h = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, event.values[0]).toDouble()
            baro = baro?.let { it + 0.2 * (h - it) } ?: h
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun live(): LiveActivity? = Owner.get(application).running.live

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val live = live()
        try {
            ServiceCompat.startForeground(this, ID, notification(live), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (e: RuntimeException) {
            // Android verbietet den Start, wenn die App nicht sichtbar oder das Recht weg ist. Die Zeit läuft trotzdem weiter.
            Log.w("Gainsferatu", "Aufzeichnung nicht gestartet", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (live == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        Tracker.open(this, live)
        if (live.pausedAt == null) listen() else rest()
        return START_NOT_STICKY
    }

    @SuppressLint("WakelockTimeout", "MissingPermission")
    private fun listen() {
        if (listening) return
        listening = Gps.listen(this, EVERY_MS, onLocation)
        if (listening) {
            try {
                getSystemService(LocationManager::class.java).addNmeaListener(onNmea, Handler(Looper.getMainLooper()))
            } catch (_: SecurityException) {
                // Ohne den Unterschied stimmt nur die Höhe über dem Meer nicht ganz.
            }
        }
        val sensors = getSystemService(SensorManager::class.java)
        sensors.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { sensors.registerListener(onPressure, it, SensorManager.SENSOR_DELAY_NORMAL) }
        // Ohne wachen Prozessor bleibt der Luftdruck bei gesperrtem Bildschirm stehen.
        lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gainsferatu:weg").apply { acquire() }
    }

    private fun rest() {
        if (listening) {
            Gps.stop(this, onLocation)
            getSystemService(LocationManager::class.java).removeNmeaListener(onNmea)
        }
        listening = false
        getSystemService(SensorManager::class.java).unregisterListener(onPressure)
        baro = null
        lock?.takeIf { it.isHeld }?.release()
        lock = null
    }

    override fun onDestroy() {
        rest()
        super.onDestroy()
    }

    private fun show(live: LiveActivity) {
        if (!RestAlarm.canNotify(this)) return
        try {
            NotificationManagerCompat.from(this).notify(ID, notification(live))
        } catch (_: SecurityException) {
            // Die Erlaubnis kann zwischen Prüfung und Anzeige entzogen werden.
        }
    }

    private fun notification(live: LiveActivity?): Notification {
        val now = System.currentTimeMillis()
        val km = "${oneDigit(Tracker.view.meters / 1000)} km"
        val open = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_graf_klein)
            .setContentTitle(live?.let { Owner.get(application).data.activity(it.activity).name } ?: "Training")
            .setContentText(if (live?.pausedAt != null) "$km, angehalten" else km)
            .setWhen(now - (live?.elapsedMs(now) ?: 0))
            .setUsesChronometer(live != null && live.pausedAt == null)
            .setShowWhen(live != null && live.pausedAt == null)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val CHANNEL = "aufzeichnung"
        private const val ID = 3
        private const val WAIT_FOR_GEOID = 15
        private const val EVERY_MS = 2_000L
        private const val NOTIFY_MS = 10_000L

        fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL, "Laufende Aufzeichnung", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Zeigt Zeit und Strecke, solange dein Weg aufgezeichnet wird"
                setShowBadge(false)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
            NotificationManagerCompat.from(context).createNotificationChannel(channel)
        }

        /** Startet die Aufzeichnung oder teilt ihr Anhalten und Weitermachen mit. */
        fun start(context: Context) {
            if (!Gps.allowed(context)) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, TrackService::class.java))
            } catch (e: IllegalStateException) {
                Log.w("Gainsferatu", "Aufzeichnung nicht gestartet", e)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TrackService::class.java))
        }
    }
}
