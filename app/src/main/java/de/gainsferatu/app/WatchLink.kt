package de.gainsferatu.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import de.gainsferatu.link.WatchMessage
import de.gainsferatu.link.WatchProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/** Verbindung zur Uhr. Tests setzen eine eigene ein. */
interface WatchGateway {
    fun send(message: WatchMessage)

    /** Öffnet die Uhr-App auf jeder verbundenen Uhr, auf der sie installiert ist. */
    fun open()
}

/** Ohne Uhr oder ohne Google-Dienste schlägt alles still fehl, das Training am Handy läuft davon unberührt weiter. */
class WearGateway(private val context: Context) : WatchGateway {
    override fun send(message: WatchMessage) {
        val request = PutDataRequest.create(WatchProtocol.STATE_PATH).setData(WatchProtocol.encode(message)).setUrgent()
        quietly { Tasks.await(Wearable.getDataClient(context).putDataItem(request)) }
    }

    override fun open() = quietly {
        val watches = Tasks.await(
            Wearable.getCapabilityClient(context).getCapability(WatchProtocol.CAPABILITY, CapabilityClient.FILTER_REACHABLE),
        ).nodes
        val intent = Intent(Intent.ACTION_VIEW, WatchProtocol.START_URI.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        val helper = RemoteActivityHelper(context, worker)
        watches.forEach { helper.startRemoteActivity(intent, it.id) }
    }

    private fun quietly(work: () -> Unit) = worker.execute {
        try {
            work()
        } catch (e: Exception) {
            Log.i("Gainsferatu", "Uhr nicht erreichbar: ${e.message}")
        }
    }

    private companion object {
        /** Ein Faden für alles, damit ein älterer Stand nie einen neueren überholt. */
        val worker = Executors.newSingleThreadExecutor()
    }
}

/**
 * Das ViewModel, das gerade die Daten hält. Es darf immer nur eines geben: Zwei würden sich beim Speichern überschreiben.
 * Ist die Oberfläche weg, legt der Dienst für die Uhr selbst eines an, und die nächste Oberfläche löst es ab.
 */
@SuppressLint("StaticFieldLeak") // Hält nur die Application.
object Owner {
    private var vm: AppViewModel? = null

    /** Vor dem Laden aufrufen: Der Vorgänger schreibt erst alles zu Ende. */
    fun take(next: AppViewModel) {
        vm?.flush()
        vm = next
    }

    fun release(old: AppViewModel) {
        if (vm === old) vm = null
    }

    fun get(app: android.app.Application): AppViewModel = vm ?: AppViewModel(app)
}

/** Nimmt Eingaben der Uhr an, auch wenn die App am Handy geschlossen ist. */
class WatchCommandService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WatchProtocol.COMMAND_PATH) return
        val command = WatchProtocol.command(event.data) ?: return
        runBlocking {
            val vm = withContext(Dispatchers.Main) { Owner.get(application).also { it.fromWatch(command) } }
            vm.flush()
        }
    }
}
