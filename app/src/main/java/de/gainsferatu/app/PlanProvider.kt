package de.gainsferatu.app

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import de.gainsferatu.app.data.AppJson
import de.gainsferatu.app.data.Store
import de.gainsferatu.app.domain.PlanShare
import de.gainsferatu.app.domain.SharedPlan
import java.time.LocalDate

/**
 * Gibt Nomnomicron den Trainingsplan, nur zum Lesen. Android lässt über die Berechtigung TRAININGSPLAN_LESEN nur Apps herein,
 * die mit demselben Schlüssel signiert sind. Die Antwort ist eine Zeile mit einer Spalte: [SharedPlan] als JSON.
 */
class PlanProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val store = Store(context!!.filesDir)
        val shared = store.peekData()?.let { PlanShare.of(it, store.peekRunning(), LocalDate.now()) } ?: SharedPlan()
        return MatrixCursor(arrayOf(COLUMN)).apply { addRow(arrayOf(AppJson.encodeToString(SharedPlan.serializer(), shared))) }
    }

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        const val COLUMN = "json"
    }
}
