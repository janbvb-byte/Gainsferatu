package de.gainsferatu.app

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import de.gainsferatu.app.data.Store
import de.gainsferatu.app.domain.Release
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface UpdateState {
    /** [checked]: Es wurde gerade nachgesehen, und die App ist aktuell. */
    data class None(val checked: Boolean = false) : UpdateState
    data object Checking : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Loading(val release: Release, val percent: Int) : UpdateState
    data class Ready(val release: Release, val file: File) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val text: String) : UpdateState
}

/** Zugang zum Netz, im Test austauschbar. */
interface UpdateSource {
    fun text(url: String): String

    /** Lädt [url] nach [file] und meldet die geladenen Bytes. */
    fun file(url: String, file: File, progress: (Long) -> Unit)
}

/**
 * Hält die App aktuell: Im öffentlichen Repo liegen version.json und die APK. Geladen wird von selbst, installiert
 * entweder auf Knopfdruck oder nachts und nebenbei durch [UpdateJob], nie während eines Trainings.
 * Dass die APK echt ist, prüft Android: Nur eine mit demselben Schlüssel ersetzt diese App.
 */
object Updater {
    private const val PREFS = "updates"
    private const val AUTO = "automatisch"
    private const val VERSION = "version"
    private const val CHECK_PAUSE_MS = 60 * 60_000L

    /** So lange muss die App zu sein, bevor sie sich nebenbei ersetzt. Sonst ginge Angefangenes verloren. */
    private const val QUIET_MS = 30 * 60_000L

    var state by mutableStateOf<UpdateState>(UpdateState.None())
        internal set

    /** Nur für Tests austauschbar. */
    var source: UpdateSource = WebSource
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    @Volatile
    private var hiddenAt: Long? = null

    /** Gilt nur, solange die App im Speicher ist. Nach einem Neustart sieht sie gleich wieder nach. */
    @Volatile
    private var checkedAt: Long? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun auto(context: Context): Boolean = prefs(context).getBoolean(AUTO, true)

    fun setAuto(context: Context, on: Boolean) = prefs(context).edit { putBoolean(AUTO, on) }

    fun allowed(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun permissionPage(context: Context) =
        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())

    /** Nach einem Update einmal die neue Version, sonst null. */
    fun justUpdated(context: Context): String? {
        val before = prefs(context).getInt(VERSION, 0)
        if (before != BuildConfig.VERSION_CODE) prefs(context).edit { putInt(VERSION, BuildConfig.VERSION_CODE) }
        return BuildConfig.VERSION_NAME.takeIf { before in 1 until BuildConfig.VERSION_CODE }
    }

    fun appShown(context: Context) {
        hiddenAt = null
        if (!auto(context) || checkedAt?.let { SystemClock.elapsedRealtime() - it < CHECK_PAUSE_MS } == true) return
        check(context, byHand = false)
    }

    fun appHidden() {
        hiddenAt = SystemClock.elapsedRealtime()
    }

    /** Sieht nach und lädt die neue Version gleich mit, im Mobilfunknetz nur auf Knopfdruck. */
    fun check(context: Context, byHand: Boolean): Job {
        val app = context.applicationContext
        return scope.launch { lock.withLock { find(app, byHand, load = !metered(app)) } }
    }

    /** Auf Knopfdruck: laden, falls nötig, und installieren. */
    fun install(context: Context): Job {
        val app = context.applicationContext
        return scope.launch {
            lock.withLock {
                if (state !is UpdateState.Ready) find(app, byHand = true, load = true)
                (state as? UpdateState.Ready)?.let { commit(app, it) }
            }
        }
    }

    /** Für [UpdateJob]. Falsch, wenn es gerade nicht passt und später noch einmal versucht werden soll. */
    internal suspend fun background(context: Context): Boolean = lock.withLock {
        if (!auto(context)) return true
        if (state !is UpdateState.Ready) find(context, byHand = false, load = true)
        val ready = state as? UpdateState.Ready ?: return true
        if (!allowed(context) || Build.VERSION.SDK_INT < 31) return true
        if (!quiet(context)) return false
        commit(context, ready)
        true
    }

    internal fun quiet(context: Context): Boolean {
        if (RestAlarm.appVisible) return false
        if (hiddenAt?.let { SystemClock.elapsedRealtime() - it < QUIET_MS } == true) return false
        return !Store(context.filesDir).peekRunning().any
    }

    private fun metered(context: Context) = context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    private fun find(context: Context, byHand: Boolean, load: Boolean) {
        val before = state
        try {
            if (byHand) state = UpdateState.Checking
            val release = Release.parse(source.text(BuildConfig.UPDATE_URL), BuildConfig.UPDATE_URL)
            checkedAt = SystemClock.elapsedRealtime()
            val dir = File(context.filesDir, "update")
            val file = File(dir, "${release.versionCode}.apk")
            dir.listFiles()?.filter { it != file || release.versionCode <= BuildConfig.VERSION_CODE }?.forEach { it.delete() }
            if (release.versionCode <= BuildConfig.VERSION_CODE) {
                state = UpdateState.None(checked = byHand)
                return
            }
            if (!release.matches(file)) {
                state = UpdateState.Available(release)
                if (!load) return
                fetch(release, dir, file)
            }
            state = UpdateState.Ready(release, file)
        } catch (e: IOException) {
            Log.w("Gainsferatu", "Update nicht geladen", e)
            // Ohne Netz bleibt es still, außer man hat selbst nachgesehen.
            state = if (byHand) UpdateState.Failed(e.message?.takeIf { e is UpdateException } ?: "Keine Verbindung. Versuch es später noch einmal.") else if (before is UpdateState.Ready) before else UpdateState.None()
        }
    }

    private fun fetch(release: Release, dir: File, file: File) {
        dir.mkdirs()
        val part = File(dir, "laden.tmp")
        try {
            state = UpdateState.Loading(release, 0)
            source.file(release.apk, part) { bytes ->
                val percent = (bytes * 100 / release.size.coerceAtLeast(1)).toInt().coerceIn(0, 100)
                if (percent != (state as? UpdateState.Loading)?.percent) state = UpdateState.Loading(release, percent)
            }
            if (!release.matches(part)) throw UpdateException("Die neue Version ist beschädigt angekommen. Versuch es später noch einmal.")
            if (!part.renameTo(file)) throw IOException("Umbenennen fehlgeschlagen")
        } finally {
            part.delete()
        }
    }

    private fun commit(context: Context, ready: UpdateState.Ready) {
        state = UpdateState.Installing(ready.release)
        val installer = context.packageManager.packageInstaller
        try {
            installer.mySessions.forEach { installer.abandonSession(it.sessionId) }
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(ready.file.length())
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("gainsferatu.apk", 0, ready.file.length()).use { out ->
                    ready.file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                // Android ergänzt das Ergebnis, deshalb muss der Auftrag veränderbar sein.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val result = PendingIntent.getBroadcast(context, id, Intent(context, UpdateReceiver::class.java), flags)
                session.commit(result.intentSender)
            }
        } catch (e: Exception) {
            if (e !is IOException && e !is SecurityException && e !is IllegalStateException) throw e
            Log.w("Gainsferatu", "Update nicht installiert", e)
            state = UpdateState.Failed("Das Installieren hat nicht geklappt. Versuch es noch einmal.")
        }
    }

    /** Ergebnis von Android. Bei Erfolg kommt hier nichts mehr an, dann ist schon die neue Version da. */
    internal fun result(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> state = UpdateState.None()
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (RestAlarm.appVisible && confirm != null) {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                // Abgebrochen oder gerade nicht offen: Die Datei ist noch da, der Knopf kommt beim nächsten Nachsehen wieder.
                state = UpdateState.None()
                check(context, byHand = false)
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                state = UpdateState.None()
                check(context, byHand = false)
            }
            else -> {
                Log.w("Gainsferatu", "Update abgelehnt: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                state = UpdateState.Failed(
                    when (status) {
                        PackageInstaller.STATUS_FAILURE_STORAGE -> "Auf dem Handy ist zu wenig Platz für das Update."
                        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Das Handy blockiert das Update. Auf Samsung-Geräten liegt das oft an „Automatische Sperre“ in den Einstellungen unter Sicherheit."
                        else -> "Android hat das Update abgelehnt (Fehler $status)."
                    },
                )
            }
        }
    }
}

/** Fehler mit einem Text, der so angezeigt werden kann. */
class UpdateException(message: String) : IOException(message)

private object WebSource : UpdateSource {
    override fun text(url: String): String = open(url) { it.inputStream.readBytes().decodeToString() }

    override fun file(url: String, file: File, progress: (Long) -> Unit) = open(url) { connection ->
        file.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = connection.inputStream.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                total += n
                progress(total)
            }
        }
    }

    private fun <T> open(url: String, read: (HttpURLConnection) -> T): T {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.useCaches = false
            if (connection.responseCode != 200) throw IOException("Antwort ${connection.responseCode}")
            return read(connection)
        } finally {
            connection.disconnect()
        }
    }
}

/** Sieht im WLAN ein paarmal am Tag nach und installiert, wenn die App zu ist und kein Training läuft. */
class UpdateJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = scope.launch {
            val done = Updater.background(applicationContext)
            jobFinished(params, !done)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }

    companion object {
        private const val ID = 1
        private const val PERIOD_MS = 6 * 60 * 60_000L

        fun schedule(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (jobs.getPendingJob(ID) != null) return
            jobs.schedule(
                JobInfo.Builder(ID, ComponentName(context, UpdateJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                    .setPeriodic(PERIOD_MS)
                    .setBackoffCriteria(30 * 60_000L, JobInfo.BACKOFF_POLICY_LINEAR)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.result(context.applicationContext, intent)
}
