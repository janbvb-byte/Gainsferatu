package de.gainsferatu.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.gainsferatu.app.data.Measurement
import de.gainsferatu.app.data.ScaleProfile
import de.gainsferatu.app.data.Source
import de.gainsferatu.app.domain.ScaleGuest
import de.gainsferatu.app.domain.ScaleReading
import de.gainsferatu.app.domain.ScaleUser
import de.gainsferatu.app.ui.Screen
import de.gainsferatu.app.ui.oneDigit

/** Zustand der Waage für die Bildschirme. Speichert, was sie misst. */
class ScaleControl(private val vm: AppViewModel, private val gateway: ScaleGateway) : ScaleEvents {
    var state by mutableStateOf(ScaleState.AUS)
        private set
    var guests by mutableStateOf<List<ScaleGuest>>(emptyList())
        private set
    var error by mutableStateOf<String?>(null)
    var paired by mutableStateOf(gateway.paired)
        private set

    val user get() = gateway.user
    val allowed get() = gateway.allowed()
    val bluetoothOn get() = gateway.bluetoothOn()

    /** Beim Öffnen der App: Eine eingerichtete Waage liefert dann nach, was sie sich gemerkt hat. */
    fun listen() {
        if (paired && state == ScaleState.AUS && allowed && bluetoothOn) connect()
    }

    fun connect() {
        val profile = vm.data.settings.scale ?: return
        error = null
        if (!bluetoothOn) {
            error = "Schalte zuerst Bluetooth ein."
            return
        }
        gateway.connect(profile, this)
    }

    fun save(profile: ScaleProfile) = vm.settings { it.copy(scale = profile) }

    fun register() {
        error = null
        state = ScaleState.VERBINDET
        gateway.register()
    }

    fun login(guest: ScaleGuest, pin: Int) {
        error = null
        state = ScaleState.VERBINDET
        gateway.login(ScaleUser(guest.slot, pin))
    }

    fun measure() = gateway.measure()

    fun close() {
        gateway.close()
        state = ScaleState.AUS
    }

    fun forget() {
        gateway.forget()
        paired = false
        state = ScaleState.AUS
        error = null
    }

    override fun state(state: ScaleState) {
        this.state = state
        if (state == ScaleState.BEREIT) {
            error = null
            paired = true
        }
    }

    override fun choose(guests: List<ScaleGuest>) {
        this.guests = guests
    }

    override fun measured(reading: ScaleReading) {
        val d = vm.data
        // Gespeicherte Messungen kann die Waage mehrmals schicken. Gelöschte und geänderte bleiben, wie sie sind.
        if (reading.id in d.ignoredImports || d.measurements.any { it.id == reading.id }) return
        vm.saveMeasurement(
            Measurement(reading.id, reading.at, kg = reading.kg, muscleKg = reading.muscleKg, fatPct = reading.fatPct, waterPct = reading.waterPct, source = Source.WAAGE),
        )
        if (vm.screen != Screen.Scale) vm.message = Message("Von der Waage: ${oneDigit(reading.kg)} kg")
    }

    override fun failed(text: String) {
        error = text
    }
}
