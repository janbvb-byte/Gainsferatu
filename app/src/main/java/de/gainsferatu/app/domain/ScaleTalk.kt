package de.gainsferatu.app.domain

import de.gainsferatu.app.data.ScaleProfile
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt

/** Platz auf der Waage und die PIN dazu. */
data class ScaleUser(val slot: Int, val pin: Int)

/** Jemand, der auf der Waage schon angelegt ist. */
data class ScaleGuest(val slot: Int, val initials: String, val birth: LocalDate?)

/** Eine Messung, wie die Waage sie meldet. Ohne nackte Füße fehlt alles außer dem Gewicht. */
data class ScaleReading(
    val id: String,
    val at: Long,
    val kg: Double,
    val fatPct: Double? = null,
    val muscleKg: Double? = null,
    val waterPct: Double? = null,
)

/** Bluetooth-Dienste und Merkmale, jeweils die kurze Nummer. */
object ScaleId {
    const val TIME = 0x1805
    const val WEIGHT = 0x181D
    const val COMPOSITION = 0x181B
    const val USER = 0x181C
    const val BEURER = 0xFFFF

    const val CURRENT_TIME = 0x2A2B
    const val WEIGHT_VALUE = 0x2A9D
    const val COMPOSITION_VALUE = 0x2A9C
    const val USER_CONTROL = 0x2A9F
    const val USER_CHANGED = 0x2A99
    const val BIRTH = 0x2A85
    const val GENDER = 0x2A8C
    const val HEIGHT = 0x2A8E

    /** Eigene Merkmale von Beurer: Liste der Benutzer, Aktivität, Messung starten. */
    const val USER_LIST = 0x0001
    const val ACTIVITY = 0x0004
    const val MEASURE = 0x0006
}

/** Leitung zur Waage. Die Aufträge werden der Reihe nach erledigt. */
interface ScaleWire {
    fun listen(service: Int, characteristic: Int)
    fun send(service: Int, characteristic: Int, bytes: ByteArray)
}

interface ScaleListener {
    /** Es sind schon Leute angelegt. Weiter geht es mit [ScaleTalk.register] oder [ScaleTalk.login]. */
    fun choose(guests: List<ScaleGuest>)

    /** Angemeldet. Ab jetzt schickt die Waage Messungen. */
    fun ready(user: ScaleUser)

    fun measured(reading: ScaleReading)

    fun failed(problem: ScaleProblem)
}

enum class ScaleProblem(val text: String) {
    PIN("Die Waage nimmt die PIN nicht an."),
    VOLL("Auf der Waage sind alle acht Plätze belegt. Lösch dort einen Benutzer."),
    ABGELEHNT("Die Waage hat die Anmeldung abgelehnt."),
}

/**
 * Gespräch mit der Beurer BF 720 nach den Bluetooth-Standards für Waagen (Weight Scale, Body Composition, User Data).
 * Hier steckt kein Android drin, damit es sich ohne Waage testen lässt.
 */
class ScaleTalk(
    private val wire: ScaleWire,
    private val listener: ScaleListener,
    private val profile: ScaleProfile,
    private var user: ScaleUser?,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val now: () -> Long = System::currentTimeMillis,
    private val newPin: () -> Int = { (1000..9999).random() },
) {
    private class Weight(val kg: Double, val time: LocalDateTime?, val raw: String)
    private class Composition(val fatPct: Double, val musclePct: Double?, val waterKg: Double?)

    private val guests = mutableListOf<ScaleGuest>()
    private var weight: Weight? = null
    private var composition: Composition? = null
    private var fresh = false
    private var pin = 0
    private var listed = false

    /** Angemeldet, die Waage darf Messungen schicken. */
    var open = false
        private set

    fun start() {
        wire.listen(ScaleId.WEIGHT, ScaleId.WEIGHT_VALUE)
        wire.listen(ScaleId.COMPOSITION, ScaleId.COMPOSITION_VALUE)
        wire.listen(ScaleId.USER, ScaleId.USER_CONTROL)
        wire.send(ScaleId.TIME, ScaleId.CURRENT_TIME, time())
        val known = user
        if (known != null) {
            login(known)
        } else {
            wire.listen(ScaleId.BEURER, ScaleId.USER_LIST)
            wire.send(ScaleId.BEURER, ScaleId.USER_LIST, byteArrayOf(0))
        }
    }

    /** Neuen Platz auf der Waage anlegen. */
    fun register() {
        listed = true
        fresh = true
        pin = newPin()
        wire.send(ScaleId.USER, ScaleId.USER_CONTROL, byteArrayOf(REGISTER, pin.toByte(), (pin shr 8).toByte()))
    }

    fun login(known: ScaleUser) {
        listed = true
        user = known
        wire.send(ScaleId.USER, ScaleId.USER_CONTROL, byteArrayOf(CONSENT, known.slot.toByte(), known.pin.toByte(), (known.pin shr 8).toByte()))
    }

    /** Bittet die Waage, sofort zu messen. */
    fun measure() {
        if (open) wire.send(ScaleId.BEURER, ScaleId.MEASURE, byteArrayOf(0))
    }

    /** Die Waage hat die Liste der Benutzer nicht beendet. Dann gilt, was bis dahin da ist. */
    fun listOver() {
        if (listed || user != null) return
        listed = true
        if (guests.isEmpty()) register() else listener.choose(guests.toList())
    }

    fun received(characteristic: Int, bytes: ByteArray) {
        try {
            when (characteristic) {
                ScaleId.USER_LIST -> list(bytes)
                ScaleId.USER_CONTROL -> answer(bytes)
                ScaleId.WEIGHT_VALUE -> weight(Reader(bytes), bytes)
                ScaleId.COMPOSITION_VALUE -> composition(Reader(bytes))
            }
        } catch (_: IndexOutOfBoundsException) {
            // Ein abgeschnittenes Paket ist wertlos, das nächste kommt vollständig.
        }
    }

    /** Ein Gewicht ohne Körperwerte abschließen, wenn nichts mehr kommt. */
    fun settle() {
        val w = weight ?: return
        val c = composition
        weight = null
        composition = null
        // Mit Socken misst die Waage nur das Gewicht und meldet für alles andere null.
        val body = c?.takeIf { it.fatPct > 0 }
        val at = w.time?.atZone(zone)?.toInstant()?.toEpochMilli()?.takeIf { it > OLDEST && it < now() + SKEW_MS } ?: now()
        listener.measured(
            ScaleReading(
                id = PREFIX + w.raw,
                at = at,
                kg = tenth(w.kg),
                fatPct = body?.fatPct?.let(::tenth),
                muscleKg = body?.musclePct?.takeIf { it > 0 }?.let { tenth(w.kg * it / 100) },
                waterPct = body?.waterKg?.takeIf { it > 0 && w.kg > 0 }?.let { tenth(it / w.kg * 100) },
            ),
        )
    }

    private fun list(bytes: ByteArray) {
        if (listed) return
        when (bytes[0].toInt()) {
            LIST_END, LIST_EMPTY -> listOver()
            else -> {
                val r = Reader(bytes, 1)
                val slot = r.u8()
                val initials = String(ByteArray(3) { r.u8().toByte() }, Charsets.ISO_8859_1).filter { it.code in 33..126 }
                guests += ScaleGuest(slot, initials, r.date())
            }
        }
    }

    private fun answer(bytes: ByteArray) {
        if (bytes[0] != RESPONSE) return
        val ok = bytes[2].toInt() == SUCCESS
        when (bytes[1]) {
            REGISTER -> if (ok) login(ScaleUser(bytes[3].toInt() and 0xFF, pin)) else {
                fresh = false
                listener.failed(if (bytes[2].toInt() == OPERATION_FAILED) ScaleProblem.VOLL else ScaleProblem.ABGELEHNT)
            }
            CONSENT -> if (ok) signedIn() else {
                user = null
                listener.failed(if (bytes[2].toInt() == NOT_AUTHORIZED) ScaleProblem.PIN else ScaleProblem.ABGELEHNT)
            }
        }
    }

    private fun signedIn() {
        val me = user ?: return
        open = true
        if (fresh) {
            val birth = LocalDate.ofEpochDay(profile.birth)
            wire.send(ScaleId.USER, ScaleId.BIRTH, byteArrayOf(birth.year.toByte(), (birth.year shr 8).toByte(), birth.monthValue.toByte(), birth.dayOfMonth.toByte()))
            wire.send(ScaleId.USER, ScaleId.GENDER, byteArrayOf(if (profile.male) 0 else 1))
            wire.send(ScaleId.USER, ScaleId.HEIGHT, byteArrayOf(profile.heightCm.toByte(), (profile.heightCm shr 8).toByte()))
            wire.send(ScaleId.BEURER, ScaleId.ACTIVITY, byteArrayOf(profile.activity.coerceIn(1, 5).toByte()))
            wire.send(ScaleId.USER, ScaleId.USER_CHANGED, byteArrayOf(1, 0, 0, 0))
        }
        listener.ready(me)
        // Die erste Messung ordnet dir die Waage zu. Danach erkennt sie dich am Gewicht.
        if (fresh) measure()
        fresh = false
    }

    private fun weight(r: Reader, bytes: ByteArray) {
        val flags = r.u8()
        val kg = r.mass(flags and 1 == 0)
        val time = if (flags and 2 != 0) r.dateTime() else null
        if (flags and 4 != 0 && !mine(r.u8())) return
        // Vor der neuen Messung die vorige abschließen. Kam ihr Körperteil zuerst, gehört er zu dieser.
        settle()
        weight = Weight(kg, time, bytes.joinToString("") { "%02x".format(it) })
        if (composition != null) settle()
    }

    private fun composition(r: Reader) {
        val flags = r.u16()
        val metric = flags and 1 == 0
        val fat = r.u16() * 0.1
        if (flags and 0x02 != 0) r.dateTime()
        if (flags and 0x04 != 0 && !mine(r.u8())) return
        if (flags and 0x08 != 0) r.u16() // Grundumsatz: den rechnet Gainsferatu selbst.
        val muscle = if (flags and 0x10 != 0) r.u16() * 0.1 else null
        if (flags and 0x20 != 0) r.u16()
        if (flags and 0x40 != 0) r.u16()
        if (flags and 0x80 != 0) r.u16()
        val water = if (flags and 0x100 != 0) r.mass(metric) else null
        composition = Composition(fat, muscle, water)
        if (weight != null) settle()
    }

    private fun mine(slot: Int) = slot == user?.slot

    private fun time(): ByteArray {
        val t = java.time.Instant.ofEpochMilli(now()).atZone(zone)
        return byteArrayOf(
            t.year.toByte(), (t.year shr 8).toByte(), t.monthValue.toByte(), t.dayOfMonth.toByte(),
            t.hour.toByte(), t.minute.toByte(), t.second.toByte(), t.dayOfWeek.value.toByte(), 0, 0,
        )
    }

    private fun tenth(v: Double) = (v * 10).roundToInt() / 10.0

    private class Reader(private val b: ByteArray, private var at: Int = 0) {
        fun u8(): Int = b[at++].toInt() and 0xFF
        fun u16(): Int = u8() or (u8() shl 8)
        fun mass(metric: Boolean): Double = if (metric) u16() * 0.005 else u16() * 0.01 * 0.45359237

        fun date(): LocalDate? {
            val (year, month, day) = Triple(u16(), u8(), u8())
            return valid { LocalDate.of(year, month, day) }
        }

        fun dateTime(): LocalDateTime? {
            val date = date()
            val (hour, minute, second) = Triple(u8(), u8(), u8())
            return valid { date?.atTime(hour, minute, second) }
        }

        private fun <T> valid(make: () -> T?): T? = try {
            make()
        } catch (_: DateTimeException) {
            null
        }
    }

    companion object {
        /** Beginn der Kennung aller Messungen von der Waage. Dieselbe Messung bekommt immer dieselbe Kennung. */
        const val PREFIX = "waage-"

        private const val REGISTER: Byte = 1
        private const val CONSENT: Byte = 2
        private const val RESPONSE: Byte = 0x20
        private const val SUCCESS = 1
        private const val OPERATION_FAILED = 4
        private const val NOT_AUTHORIZED = 5
        private const val LIST_END = 1
        private const val LIST_EMPTY = 2

        /** Davor lief die Uhr der Waage falsch, zum Beispiel nach einem Batteriewechsel: 1. Januar 2024. */
        private const val OLDEST = 1_704_067_200_000L
        private const val SKEW_MS = 10 * 60_000L
    }
}
