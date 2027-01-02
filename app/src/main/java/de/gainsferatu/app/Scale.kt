package de.gainsferatu.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.content.edit
import de.gainsferatu.app.data.ScaleProfile
import de.gainsferatu.app.domain.ScaleGuest
import de.gainsferatu.app.domain.ScaleId
import de.gainsferatu.app.domain.ScaleListener
import de.gainsferatu.app.domain.ScaleProblem
import de.gainsferatu.app.domain.ScaleReading
import de.gainsferatu.app.domain.ScaleTalk
import de.gainsferatu.app.domain.ScaleUser
import de.gainsferatu.app.domain.ScaleWire
import java.util.UUID

enum class ScaleState {
    AUS,

    /** Sucht eine neue Waage oder wartet auf die bekannte. */
    SUCHT,
    VERBINDET,

    /** Wartet auf die Auswahl, wer du auf der Waage bist. */
    AUSWAHL,
    BEREIT,
}

/** Meldungen der Waage, immer im Hauptthread. */
interface ScaleEvents {
    fun state(state: ScaleState)
    fun choose(guests: List<ScaleGuest>)
    fun measured(reading: ScaleReading)
    fun failed(text: String)
}

/** Zugang zur Waage. In Tests steht dahinter eine Attrappe. */
interface ScaleGateway {
    /** Eine Waage ist eingerichtet. */
    val paired: Boolean

    /** Dein Platz auf der Waage. Er bleibt auch nach dem Trennen bekannt, sonst käme niemand mehr an die PIN. */
    val user: ScaleUser?
    fun allowed(): Boolean
    fun bluetoothOn(): Boolean

    /** Verbindet sich. Ohne eingerichtete Waage wird erst eine gesucht. */
    fun connect(profile: ScaleProfile, events: ScaleEvents)
    fun register()
    fun login(user: ScaleUser)
    fun measure()
    fun close()
    fun forget()
}

/** Rechte, die Android vor der Suche verlangt. Bis Android 11 zählt die Suche nach Geräten als Standort. */
val SCALE_PERMISSIONS: Array<String> =
    if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

/** Beurer BF 720 über Bluetooth. Läuft nur, solange die App offen ist. Bis dahin merkt sich die Waage 30 Messungen. */
@SuppressLint("MissingPermission") // [allowed] wird vor jedem Verbinden geprüft.
class BluetoothScale(private val app: Application) : ScaleGateway {
    private val main = Handler(Looper.getMainLooper())
    private val prefs = app.getSharedPreferences("waage", Context.MODE_PRIVATE)
    private val adapter get() = app.getSystemService(BluetoothManager::class.java)?.adapter
    private var link: Link? = null

    override val paired get() = prefs.contains(ADDRESS)
    override val user get() = if (prefs.contains(SLOT)) ScaleUser(prefs.getInt(SLOT, 0), prefs.getInt(PIN, 0)) else null

    override fun allowed() = SCALE_PERMISSIONS.all { ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED }

    override fun bluetoothOn() = adapter?.isEnabled == true

    override fun connect(profile: ScaleProfile, events: ScaleEvents) {
        close()
        if (!allowed() || !bluetoothOn()) return
        link = Link(profile, events).also { it.begin() }
    }

    override fun register() = link?.talk?.register() ?: Unit
    override fun login(user: ScaleUser) = link?.talk?.login(user) ?: Unit
    override fun measure() = link?.talk?.measure() ?: Unit

    override fun close() {
        link?.end()
        link = null
    }

    override fun forget() {
        close()
        prefs.edit { remove(ADDRESS) }
    }

    private sealed interface Job {
        val service: Int
        val characteristic: Int

        data class Listen(override val service: Int, override val characteristic: Int) : Job
        class Send(override val service: Int, override val characteristic: Int, val bytes: ByteArray) : Job
    }

    /** Eine Verbindung von der Suche bis zum Ende. Alles läuft im Hauptthread, Android kann nur einen Auftrag auf einmal. */
    private inner class Link(private val profile: ScaleProfile, private val events: ScaleEvents) : ScaleWire, ScaleListener {
        val talk: ScaleTalk = ScaleTalk(this, this, profile, user.takeIf { paired })
        private var device: BluetoothDevice? = null
        private var gatt: BluetoothGatt? = null
        private var ended = false
        private var tries = 0
        private var talking = false

        /** Der laufende Auftrag scheiterte nur an der fehlenden Kopplung. */
        private var needsBond = false
        private val jobs = ArrayDeque<Job>()
        private var running: Job? = null
        private val settle = Runnable { talk.settle() }
        private val listOver = Runnable { talk.listOver() }
        private val stuck: Runnable = Runnable {
            // Während der Kopplung wartet der Auftrag auf deine Bestätigung.
            if (device?.bondState == BluetoothDevice.BOND_BONDING) waitFor(JOB_MS) else finish(false)
        }
        private val idle = Runnable { stop(ScaleState.AUS) }
        private val notFound = Runnable {
            stop(ScaleState.AUS)
            events.failed("Keine Waage gefunden. Stell dich kurz darauf, damit sie aufwacht, und versuch es noch einmal.")
        }

        private val scan = object : ScanCallback() {
            override fun onScanResult(type: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: result.device.name ?: return
                if (NAMES.none { name.contains(it, ignoreCase = true) }) return
                main.post { found(result.device) }
            }

            override fun onScanFailed(code: Int) {
                Log.w(TAG, "Suche fehlgeschlagen: $code")
            }
        }

        /** Die Waage verlangt beim ersten Mal eine Kopplung. Danach läuft der unterbrochene Auftrag noch einmal. */
        private val bond = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val which = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                if (ended || which?.address != device?.address) return
                when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)) {
                    BluetoothDevice.BOND_BONDED -> main.postDelayed({ retry() }, 500)
                    BluetoothDevice.BOND_NONE -> if (intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, 0) == BluetoothDevice.BOND_BONDING) {
                        stop(ScaleState.AUS)
                        events.failed("Die Kopplung mit der Waage wurde abgebrochen.")
                    }
                }
            }
        }

        fun begin() {
            ContextCompat.registerReceiver(app, bond, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
            events.state(ScaleState.SUCHT)
            val known = prefs.getString(ADDRESS, null)
            if (known != null) {
                device = adapter?.getRemoteDevice(known)
                open(auto = true)
            } else {
                val scanner = adapter?.bluetoothLeScanner
                if (scanner == null) {
                    notFound.run()
                    return
                }
                scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan)
                main.postDelayed(notFound, SEARCH_MS)
            }
        }

        private fun found(which: BluetoothDevice) {
            if (ended || device != null) return
            main.removeCallbacks(notFound)
            stopScan()
            device = which
            events.state(ScaleState.VERBINDET)
            open(auto = false)
        }

        private fun stopScan() {
            if (bluetoothOn()) adapter?.bluetoothLeScanner?.stopScan(scan)
        }

        /** Mit [auto] wartet Android stromsparend, bis die Waage aufwacht. */
        private fun open(auto: Boolean) {
            gatt?.close()
            gatt = device?.connectGatt(app, auto, callback, BluetoothDevice.TRANSPORT_LE)
        }

        fun end() {
            if (ended) return
            ended = true
            talk.settle()
            main.removeCallbacksAndMessages(null)
            stopScan()
            app.unregisterReceiver(bond)
            gatt?.disconnect()
            gatt?.close()
            gatt = null
        }

        private fun stop(state: ScaleState) {
            if (link === this) link = null
            end()
            events.state(state)
        }

        // ---- Aufträge ----

        override fun listen(service: Int, characteristic: Int) = add(Job.Listen(service, characteristic))
        override fun send(service: Int, characteristic: Int, bytes: ByteArray) = add(Job.Send(service, characteristic, bytes))

        private fun add(job: Job) {
            jobs += job
            next()
        }

        private fun next() {
            if (ended || running != null) return
            running = jobs.removeFirstOrNull() ?: return
            work()
        }

        private fun work() {
            val job = running ?: return
            val g = gatt ?: return
            waitFor(JOB_MS)
            val target = g.getService(uuid(job.service))?.getCharacteristic(uuid(job.characteristic))
            val started = target != null && when (job) {
                is Job.Listen -> listen(g, target)
                is Job.Send -> write(g, target, job.bytes)
            }
            if (!started) finish(false)
        }

        private fun waitFor(ms: Long) {
            main.removeCallbacks(stuck)
            main.postDelayed(stuck, ms)
        }

        private fun listen(g: BluetoothGatt, c: BluetoothGattCharacteristic): Boolean {
            val descriptor = c.getDescriptor(uuid(CLIENT_CONFIG)) ?: return false
            val value = if (c.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) BluetoothGattDescriptor.ENABLE_INDICATION_VALUE else BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (!g.setCharacteristicNotification(c, true)) return false
            return if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                descriptor.setValue(value) && g.writeDescriptor(descriptor)
            }
        }

        private fun write(g: BluetoothGatt, c: BluetoothGattCharacteristic, bytes: ByteArray): Boolean {
            val answered = c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0
            val type = if (answered) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            return if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, bytes, type) == BluetoothStatusCodes.SUCCESS
            } else {
                c.writeType = type
                @Suppress("DEPRECATION")
                c.setValue(bytes) && g.writeCharacteristic(c)
            }
        }

        private fun done(status: Int) {
            if (running == null) return
            if (status in NEEDS_BOND && device?.bondState != BluetoothDevice.BOND_BONDED) {
                needsBond = true
                waitFor(BOND_MS)
                if (device?.bondState == BluetoothDevice.BOND_NONE) device?.createBond()
                return
            }
            finish(status == BluetoothGatt.GATT_SUCCESS)
        }

        private fun retry() {
            // Hat Android den Auftrag schon selbst wiederholt, darf er nicht doppelt laufen.
            if (ended || !needsBond) return
            needsBond = false
            work()
        }

        private fun finish(ok: Boolean) {
            main.removeCallbacks(stuck)
            val job = running ?: return
            running = null
            needsBond = false
            if (!ok) Log.w(TAG, "Auftrag nicht erledigt: %04x %04x".format(job.service, job.characteristic))
            if (job is Job.Send && job.characteristic == ScaleId.USER_LIST) main.postDelayed(listOver, LIST_MS)
            // Ohne Antwort auf die Anmeldung ginge es nie weiter.
            if (!ok && job is Job.Send && job.characteristic == ScaleId.USER_CONTROL) {
                failed(ScaleProblem.ABGELEHNT)
                return
            }
            next()
        }

        // ---- Android meldet sich auf eigenen Threads ----

        private fun on(g: BluetoothGatt, block: () -> Unit) {
            main.post { if (!ended && g === gatt) block() }
        }

        private val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) = on(g) {
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    events.state(ScaleState.VERBINDET)
                    // Direkt nach dem Verbinden verschluckt Android die Suche nach Diensten manchmal.
                    main.postDelayed({ if (!ended) gatt?.discoverServices() }, 300)
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    lost()
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = on(g) {
                if (talking) return@on
                if (status != BluetoothGatt.GATT_SUCCESS || g.getService(uuid(ScaleId.WEIGHT)) == null) {
                    g.disconnect()
                    lost()
                    return@on
                }
                talking = true
                talk.start()
            }

            override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = on(g) { done(status) }

            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = on(g) { done(status) }

            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
                val copy = value.copyOf()
                on(g) { received(c, copy) }
            }

            @Deprecated("Bis Android 12")
            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
                if (Build.VERSION.SDK_INT < 33) onCharacteristicChanged(g, c, c.value ?: return)
            }
        }

        private fun received(c: BluetoothGattCharacteristic, bytes: ByteArray) {
            val short = (c.uuid.mostSignificantBits ushr 32).toInt()
            talk.received(short, bytes)
            main.removeCallbacks(settle)
            main.postDelayed(settle, SETTLE_MS)
            if (talk.open) rest()
        }

        /** Nach einer Weile ohne Messung trennen, sonst bleibt die Waage wach und leert ihre Batterien. */
        private fun rest() {
            main.removeCallbacks(idle)
            main.postDelayed(idle, IDLE_MS)
        }

        /** Die Waage ist eingeschlafen oder außer Reichweite. */
        private fun lost() {
            talk.settle()
            val wasOpen = talk.open
            val setup = !paired
            if (setup && !wasOpen && tries++ < 2) {
                // Der erste Versuch scheitert bei Bluetooth oft grundlos.
                running = null
                jobs.clear()
                if (!talking) {
                    open(auto = false)
                    return
                }
            }
            if (setup) {
                stop(ScaleState.AUS)
                events.failed("Die Verbindung zur Waage ist abgebrochen. Versuch es noch einmal.")
                return
            }
            // Bekannte Waage: ein neues Gespräch, das wartet, bis sie wieder aufwacht.
            end()
            events.state(ScaleState.SUCHT)
            main.postDelayed({
                if (link === this && allowed() && bluetoothOn()) link = Link(profile, events).also { it.begin() }
            }, AGAIN_MS)
        }

        // ---- Antworten der Waage ----

        override fun choose(guests: List<ScaleGuest>) {
            events.state(ScaleState.AUSWAHL)
            events.choose(guests)
        }

        override fun ready(user: ScaleUser) {
            prefs.edit {
                putString(ADDRESS, device?.address)
                putInt(SLOT, user.slot)
                putInt(PIN, user.pin)
            }
            rest()
            events.state(ScaleState.BEREIT)
        }

        override fun measured(reading: ScaleReading) = events.measured(reading)

        override fun failed(problem: ScaleProblem) {
            if (problem == ScaleProblem.PIN && !paired) {
                // Falsch getippt, die Auswahl steht noch da.
                events.state(ScaleState.AUSWAHL)
                events.failed(problem.text)
                return
            }
            stop(ScaleState.AUS)
            events.failed(if (paired) "${problem.text} Trenne die Waage und richte sie neu ein." else problem.text)
        }
    }

    private companion object {
        const val TAG = "Waage"
        const val ADDRESS = "adresse"
        const val SLOT = "platz"
        const val PIN = "pin"
        const val CLIENT_CONFIG = 0x2902

        /** Die BF 105 spricht dieselbe Sprache. */
        val NAMES = listOf("BF720", "BF105")
        val NEEDS_BOND = setOf(BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION, BluetoothGatt.GATT_INSUFFICIENT_ENCRYPTION, 137)

        const val SEARCH_MS = 60_000L
        const val JOB_MS = 8_000L
        const val BOND_MS = 60_000L
        const val LIST_MS = 5_000L
        const val SETTLE_MS = 4_000L
        const val AGAIN_MS = 3_000L
        const val IDLE_MS = 90_000L

        fun uuid(short: Int): UUID = UUID.fromString("%08x-0000-1000-8000-00805f9b34fb".format(short))
    }
}
