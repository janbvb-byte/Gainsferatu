package de.gainsferatu.uhr

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import de.gainsferatu.link.WatchTraining

/** Symbol auf dem Zifferblatt, das ins laufende Training zurückführt, und die Meldung, falls die App nicht von selbst aufging. */
object Meldungen {
    private const val RUNNING = "laeuft"
    private const val STARTED = "gestartet"
    private const val ID_RUNNING = 1
    private const val ID_STARTED = 2

    fun createChannels(context: Context) = NotificationManagerCompat.from(context).createNotificationChannels(
        listOf(
            NotificationChannel(RUNNING, "Laufendes Training", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(STARTED, "Training gestartet", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) },
        ),
    )

    fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // allowed() prüft.
    fun running(context: Context, training: WatchTraining) {
        if (!allowed(context)) return
        val text = training.set?.let { set -> training.exercises.firstOrNull { it.item == set.item }?.name } ?: "Alles geschafft"
        val builder = NotificationCompat.Builder(context, RUNNING)
            .setSmallIcon(R.drawable.ic_graf_klein)
            .setContentTitle(training.title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(open(context))
        OngoingActivity.Builder(context, ID_RUNNING, builder)
            .setStaticIcon(R.drawable.ic_graf_klein)
            .setTouchIntent(open(context))
            .setStatus(Status.Builder().addTemplate(text).build())
            .build()
            .apply(context)
        NotificationManagerCompat.from(context).notify(ID_RUNNING, builder.build())
    }

    @SuppressLint("MissingPermission") // allowed() prüft.
    fun started(context: Context) {
        if (!allowed(context)) return
        val notification = NotificationCompat.Builder(context, STARTED)
            .setSmallIcon(R.drawable.ic_graf_klein)
            .setContentTitle("Training gestartet")
            .setContentText("Antippen zum Öffnen")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setAutoCancel(true)
            .setContentIntent(open(context))
            .build()
        NotificationManagerCompat.from(context).notify(ID_STARTED, notification)
    }

    fun opened(context: Context) = NotificationManagerCompat.from(context).cancel(ID_STARTED)

    fun clear(context: Context) = NotificationManagerCompat.from(context).cancelAll()

    private fun open(context: Context) = PendingIntent.getActivity(
        context,
        0,
        Intent(context, UhrActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
