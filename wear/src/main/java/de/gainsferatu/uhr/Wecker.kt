package de.gainsferatu.uhr

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator

/** Vibriert am Pausenende, auch bei dunkler Uhr oder in einer anderen App. */
object Wecker {
    private const val REST = 1
    private const val CHECK = 2
    private const val CHECK_MS = 6_000L
    internal const val EXTRA_KIND = "art"

    fun plan(context: Context, endsAt: Long?) {
        if (endsAt != null && endsAt > System.currentTimeMillis()) set(context, REST, endsAt) else manager(context).cancel(intent(context, REST))
    }

    /** Ist die App nach dem Start des Trainings nicht von selbst aufgegangen, meldet sich die Uhr. */
    fun planCheck(context: Context) = set(context, CHECK, System.currentTimeMillis() + CHECK_MS)

    @SuppressLint("MissingPermission")
    private fun set(context: Context, kind: Int, at: Long) {
        val manager = manager(context)
        if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(context, kind))
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(context, kind))
        }
    }

    fun ring(context: Context, kind: Int) {
        if (kind == CHECK) {
            if (!Training.visible) Meldungen.started(context)
            return
        }
        val vibrator = context.getSystemService(Vibrator::class.java) ?: return
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 200, 600), -1)
        // Nur als Wecker darf eine App vibrieren, die gerade nicht zu sehen ist.
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    private fun manager(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun intent(context: Context, kind: Int) = PendingIntent.getBroadcast(
        context,
        kind,
        Intent(context, WeckerReceiver::class.java).putExtra(EXTRA_KIND, kind),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class WeckerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Wecker.ring(context.applicationContext, intent.getIntExtra(Wecker.EXTRA_KIND, 0))
}
