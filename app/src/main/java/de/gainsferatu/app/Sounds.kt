package de.gainsferatu.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.annotation.RawRes
import androidx.core.content.edit

/** Töne der App. Je Anlass spielt zufällig eine der Dateien aus res/raw. Für einen weiteren Ton genügt ein Eintrag hier. */
enum class Sound(val label: String, @param:RawRes private vararg val files: Int) {
    PAUSE_ENDE("Pause zu Ende", R.raw.wecker_1, R.raw.wecker_2, R.raw.wecker_3, R.raw.wecker_4),

    /** Steigerung gegenüber dem letzten Mal. */
    ERFOLG("Steigerung geschafft", R.raw.lob_1, R.raw.lob_2, R.raw.lob_3, R.raw.lob_4, R.raw.lob_5),
    ;

    private var last = 0

    /** Zufällig, aber nie zweimal hintereinander derselbe. */
    @RawRes
    @Synchronized
    fun pick(): Int = files.filter { it != last }.random().also { last = it }
}

/** Spielt Töne über laufende Musik, ohne sie leiser zu stellen oder anzuhalten. Dafür wird bewusst kein Audiofokus angefragt. */
object Sounds {
    private const val PREFS = "toene"
    private const val MUTED = "stumm"

    /** Ohne diese Liste kann die Speicherbereinigung einen Ton mittendrin oder schon vor dem Start beenden. */
    private val playing = mutableSetOf<MediaPlayer>()

    /** Liegt außerhalb der Trainingsdaten, damit der Wecker es auch ohne geöffnete App weiß. */
    fun muted(context: Context): Boolean = prefs(context).getBoolean(MUTED, false)

    fun mute(context: Context, on: Boolean) = prefs(context).edit { putBoolean(MUTED, on) }

    /** Einzeln abgeschaltete Töne. Der Lautsprecher im Training schaltet zusätzlich alle stumm. */
    fun enabled(context: Context, sound: Sound): Boolean = prefs(context).getBoolean(sound.name, true)

    fun enable(context: Context, sound: Sound, on: Boolean) = prefs(context).edit { putBoolean(sound.name, on) }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun play(context: Context, sound: Sound, force: Boolean = false, finished: () -> Unit = {}) {
        if (!force && (muted(context) || !enabled(context, sound))) return finished()
        val player = MediaPlayer.create(context, sound.pick(), attributes(context, sound), AudioManager.AUDIO_SESSION_ID_GENERATE) ?: return finished()
        synchronized(playing) { playing += player }
        fun end() {
            val first = synchronized(playing) { playing.remove(player) }
            if (!first) return
            player.release()
            finished()
        }
        player.setOnCompletionListener { end() }
        player.setOnErrorListener { _, _, _ ->
            end()
            true
        }
        player.start()
    }

    /** Läuft Musik, kommt der Ton dort, wo sie läuft, also auch im Kopfhörer. Sonst klingelt das Pausenende so laut wie ein Wecker. */
    private fun attributes(context: Context, sound: Sound): AudioAttributes {
        val audio = context.getSystemService(AudioManager::class.java)
        val alarm = sound == Sound.PAUSE_ENDE && (!audio.isMusicActive || audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0)
        return AudioAttributes.Builder()
            .setUsage(if (alarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}
