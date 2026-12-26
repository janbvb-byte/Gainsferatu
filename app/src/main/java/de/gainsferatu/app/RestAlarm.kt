package de.gainsferatu.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Wecker für das Pausenende. Läuft über den AlarmManager und klingelt deshalb auch bei
 * gesperrtem Bildschirm oder wenn Android die App inzwischen beendet hat.
 */
object RestAlarm {
    private const val CHANNEL_ALARM = "pause_ende_2"

    /** Klingelte bis 0.9.0 selbst. Android lässt den Ton eines Kanals nicht nachträglich ändern. */
    private const val OLD_CHANNEL_ALARM = "pause_ende"
    private const val CHANNEL_COUNTDOWN = "pause_laeuft"
    private const val ID_ALARM = 1
    private const val ID_COUNTDOWN = 2
    private const val EXTRA_NEXT = "next"
    private const val EXTRA_WARMUP = "warmup"
    private val VIBRATION = longArrayOf(0, 400, 250, 400, 250, 600)

    /** Wahr, solange die App sichtbar ist. Dann klingelt es ohne Benachrichtigung. */
    @Volatile
    var appVisible = false

    fun createChannels(context: Context) {
        // Ohne Ton: Android würde dafür die Musik leiser stellen oder anhalten. Es klingelt [Sounds].
        val alarm = NotificationChannel(CHANNEL_ALARM, "Pausenende", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Klingelt, wenn die Satzpause vorbei ist"
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = VIBRATION
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }
        val countdown = NotificationChannel(CHANNEL_COUNTDOWN, "Laufende Pause", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Zeigt die Restzeit der Satzpause"
            setShowBadge(false)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }
        NotificationManagerCompat.from(context).apply {
            createNotificationChannels(listOf(alarm, countdown))
            deleteNotificationChannel(OLD_CHANNEL_ALARM)
        }
    }

    fun schedule(context: Context, endsAt: Long, next: String, warmup: Boolean = false) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val ring = ringIntent(context, next, warmup)
        NotificationManagerCompat.from(context).cancel(ID_ALARM)
        if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(endsAt, openApp(context)), ring)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAt, ring)
        }
        showCountdown(context, endsAt, next, warmup)
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(ringIntent(context, ""))
        NotificationManagerCompat.from(context).apply {
            cancel(ID_ALARM)
            cancel(ID_COUNTDOWN)
        }
    }

    fun canNotify(context: Context): Boolean {
        val granted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun showCountdown(context: Context, endsAt: Long, next: String, warmup: Boolean) {
        if (!canNotify(context)) return
        val left = endsAt - System.currentTimeMillis()
        if (left <= 0) return
        val notification = NotificationCompat.Builder(context, CHANNEL_COUNTDOWN)
            .setSmallIcon(R.drawable.ic_graf_klein)
            .setContentTitle(if (warmup) "Aufwärmen" else "Pause")
            .setContentText(next)
            .setWhen(endsAt)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setSilent(true)
            .setTimeoutAfter(left)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(context))
            .build()
        notifySafely(context, ID_COUNTDOWN, notification)
    }

    internal fun ring(context: Context, next: String, warmup: Boolean = false, finished: () -> Unit) {
        NotificationManagerCompat.from(context).cancel(ID_COUNTDOWN)
        FloatingTimer.hide()
        if (appVisible || !canNotify(context)) {
            vibrate(context)
            Sounds.play(context, Sound.PAUSE_ENDE, finished = finished)
            return
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_graf_klein)
            .setContentTitle(if (warmup) "Aufgewärmt" else "Pause vorbei")
            .setContentText(next)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60_000L)
            .setContentIntent(openApp(context))
            .build()
        notifySafely(context, ID_ALARM, notification)
        Sounds.play(context, Sound.PAUSE_ENDE, finished = finished)
    }

    private fun vibrate(context: Context) {
        context.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(VIBRATION, -1))
    }

    private fun notifySafely(context: Context, id: Int, notification: android.app.Notification) {
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Die Erlaubnis kann zwischen Prüfung und Anzeige entzogen werden.
        }
    }

    private fun ringIntent(context: Context, next: String, warmup: Boolean = false): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, RestAlarmReceiver::class.java).putExtra(EXTRA_NEXT, next).putExtra(EXTRA_WARMUP, warmup),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        1,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    internal fun isWarmup(intent: Intent): Boolean = intent.getBooleanExtra(EXTRA_WARMUP, false)

    internal fun nextLabel(intent: Intent): String = intent.getStringExtra(EXTRA_NEXT).orEmpty()
}

class RestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        RestAlarm.ring(context.applicationContext, RestAlarm.nextLabel(intent), RestAlarm.isWarmup(intent)) { pending?.finish() }
    }
}
