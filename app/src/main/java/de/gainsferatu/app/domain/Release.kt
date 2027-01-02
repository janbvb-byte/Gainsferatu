package de.gainsferatu.app.domain

import de.gainsferatu.app.UpdateException
import java.io.File
import java.net.URI
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Inhalt von version.json im öffentlichen Repo. Neue Felder dürfen dazukommen, ältere Apps übergehen sie. */
@Serializable
data class Release(
    val versionCode: Int,
    val versionName: String,
    /** Adresse der APK, auch relativ zu version.json. */
    val apk: String,
    val size: Long,
    val sha256: String,
    val notes: List<String> = emptyList(),
) {
    fun matches(file: File): Boolean = file.length() == size && hash(file).equals(sha256, ignoreCase = true)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String, base: String): Release = try {
            json.decodeFromString(serializer(), text).let { it.copy(apk = URI(base).resolve(it.apk).toString()) }
        } catch (_: IllegalArgumentException) {
            throw UpdateException("Die Angaben zur neuen Version sind nicht lesbar.")
        }

        fun hash(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
