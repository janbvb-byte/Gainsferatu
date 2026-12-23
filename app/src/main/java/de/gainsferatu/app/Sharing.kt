package de.gainsferatu.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.core.content.FileProvider
import java.io.File

private const val FEEDBACK_MAIL = "Jan.b.v.b@googlemail.com"

/** Legt eine Datei zum Teilen an. Ältere Dateien mit gleichem Zweck werden vorher entfernt. */
private fun shareFile(context: Context, prefix: String, name: String, write: (File) -> Unit): Uri {
    val dir = File(context.cacheDir, "teilen").apply { mkdirs() }
    dir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { it.delete() }
    val file = File(dir, name)
    write(file)
    return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}

object Feedback {
    /** Fotografiert das App-Fenster und öffnet eine fertige E-Mail mit dem Bild im Anhang. */
    fun send(activity: Activity, screenName: String, onNoMailApp: () -> Unit) {
        val view = activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        PixelCopy.request(activity.window, bitmap, { result ->
            val image = bitmap.takeIf { result == PixelCopy.SUCCESS }
            open(activity, screenName, image, onNoMailApp)
        }, Handler(Looper.getMainLooper()))
    }

    internal fun intent(context: Context, screenName: String, screenshot: Bitmap?): Intent {
        val body = buildString {
            append("Was ist das Problem?\n\n\n\n")
            append("---\n")
            append("Bildschirm: $screenName\n")
            append("App-Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
            append("Gerät: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n")
            if (screenshot == null) append("Der Screenshot hat nicht geklappt.\n")
        }
        return Intent(Intent.ACTION_SEND).apply {
            // Der Selector beschränkt die Auswahl auf E-Mail-Apps, ACTION_SEND erlaubt den Anhang.
            selector = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_MAIL))
            putExtra(Intent.EXTRA_SUBJECT, "Gainsferatu: Problem in „$screenName“")
            putExtra(Intent.EXTRA_TEXT, body)
            if (screenshot != null) {
                val uri = shareFile(context, "screenshot", "screenshot-${System.currentTimeMillis()}.png") { file ->
                    file.outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("Screenshot", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    private fun open(activity: Activity, screenName: String, screenshot: Bitmap?, onNoMailApp: () -> Unit) {
        try {
            activity.startActivity(intent(activity, screenName, screenshot))
        } catch (_: ActivityNotFoundException) {
            onNoMailApp()
        }
    }
}

object BackupShare {
    /** Öffnet das Teilen-Menü mit der Umzugsdatei, zum Beispiel für Quick Share, Drive oder E-Mail. */
    fun share(context: Context, fileName: String, json: String) {
        val uri = shareFile(context, "gainsferatu", fileName) { it.writeText(json) }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            clipData = ClipData.newRawUri(fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Gainsferatu-Daten sichern"))
    }
}
