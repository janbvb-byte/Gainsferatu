package de.gainsferatu.app.data

import android.util.AtomicFile
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** Speichert alles als JSON auf dem Gerät. Jede Datei wird vollständig ersetzt, nie halb geschrieben. */
class Store(private val dir: File) {
    private val dataFile = File(dir, "daten.json")
    private val runningFile = File(dir, "laufend.json")
    private val writer by lazy { Executors.newSingleThreadExecutor() }

    /** Wahr, wenn eine vorhandene Datei nicht lesbar war. Sie bleibt als Kopie erhalten. */
    var damaged = false
        private set

    fun loadData(): AppData? = load(dataFile, AppData.serializer())

    fun loadRunning(): Running = load(runningFile, Running.serializer()) ?: Running()

    /** Nur lesen, für den [de.gainsferatu.app.PlanProvider]. Eine unlesbare Datei gilt als leer und bleibt unangetastet. */
    fun peekData(): AppData? = peek(dataFile, AppData.serializer())

    fun peekRunning(): Running = peek(runningFile, Running.serializer()) ?: Running()

    fun saveData(data: AppData) = save(dataFile, AppData.serializer(), data)

    fun saveRunning(running: Running) = save(runningFile, Running.serializer(), running)

    /** Wartet, bis alle Schreibvorgänge fertig sind. */
    fun flush() {
        writer.submit {}.get(10, TimeUnit.SECONDS)
    }

    private fun <T> load(file: File, serializer: DeserializationStrategy<T>): T? {
        val text = text(file) ?: return null
        return try {
            AppJson.decodeFromString(serializer, text)
        } catch (_: IllegalArgumentException) {
            damaged = true
            file.copyTo(File(dir, "${file.nameWithoutExtension}-defekt-${System.currentTimeMillis()}.json"), true)
            null
        }
    }

    private fun <T> peek(file: File, serializer: DeserializationStrategy<T>): T? = try {
        text(file)?.let { AppJson.decodeFromString(serializer, it) }
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun text(file: File): String? = synchronized(lock) {
        try {
            AtomicFile(file).readFully().decodeToString()
        } catch (_: java.io.FileNotFoundException) {
            null
        }
    }

    private fun <T> save(file: File, serializer: SerializationStrategy<T>, value: T) {
        writer.execute {
            val bytes = AppJson.encodeToString(serializer, value).encodeToByteArray()
            synchronized(lock) {
                val atomic = AtomicFile(file)
                val out = atomic.startWrite()
                try {
                    out.write(bytes)
                    atomic.finishWrite(out)
                } catch (e: Exception) {
                    atomic.failWrite(out)
                    throw e
                }
            }
        }
    }

    private companion object {
        /** Gilt für alle Stores der App: Lesen mitten im Schreiben würde die neue Datei verwerfen. */
        val lock = Any()
    }
}

class BackupException(message: String) : Exception(message)

object BackupCodec {
    fun encode(backup: Backup): String = AppJson.encodeToString(Backup.serializer(), backup)

    fun decode(text: String): Backup {
        val backup = try {
            AppJson.decodeFromString(Backup.serializer(), text)
        } catch (_: IllegalArgumentException) {
            throw BackupException("Das ist keine Gainsferatu-Sicherung oder die Datei ist beschädigt.")
        }
        if (backup.app != Backup.APP) throw BackupException("Das ist keine Gainsferatu-Sicherung.")
        if (backup.version > Backup.VERSION) {
            throw BackupException("Die Sicherung stammt aus einer neueren App-Version. Aktualisiere zuerst die App.")
        }
        return backup
    }
}
