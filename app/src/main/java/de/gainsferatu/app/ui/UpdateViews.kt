package de.gainsferatu.app.ui

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.gainsferatu.app.AppViewModel
import de.gainsferatu.app.BuildConfig
import de.gainsferatu.app.Message
import de.gainsferatu.app.UpdateState
import de.gainsferatu.app.Updater
import de.gainsferatu.app.domain.Release
import de.gainsferatu.app.openPage

/** Leiste über den Reitern, sobald es eine neue Version gibt. */
@Composable
fun UpdateBar(vm: AppViewModel) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Updater.justUpdated(context)?.let { vm.message = Message("Gainsferatu ist jetzt auf Version $it") } }
    val state = Updater.state
    val release = when (state) {
        is UpdateState.Available -> state.release
        is UpdateState.Ready -> state.release
        is UpdateState.Installing -> state.release
        else -> return
    }
    Row(
        Modifier.fillMaxWidth().background(C.Knopf).heightIn(min = 68.dp).padding(start = 24.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            T("Version ${release.versionName} ist da", weight = FontWeight.SemiBold, maxLines = 1)
            T(release.notes.firstOrNull() ?: "Deine Daten bleiben", size = 14.sp, color = C.Leise, maxLines = 1)
        }
        InstallButton(vm, state, Modifier)
    }
}

@Composable
private fun InstallButton(vm: AppViewModel, state: UpdateState, modifier: Modifier) {
    val activity = LocalActivity.current
    if (state is UpdateState.Installing) {
        T("Wird installiert …", modifier, 15.sp, C.Leise)
    } else {
        SmallButton(if (state is UpdateState.Ready) "Installieren" else "Laden", modifier, color = C.Rot, height = 48.dp) {
            if (activity == null) return@SmallButton
            if (Updater.allowed(activity)) Updater.install(activity) else vm.sheet = { InstallAccessSheet(vm, activity) }
        }
    }
}

/** Einmal nötig, danach aktualisiert sich die App selbst. */
@Composable
private fun InstallAccessSheet(vm: AppViewModel, activity: Activity) {
    Heading("Darf Gainsferatu sich aktualisieren?")
    T("Android fragt das einmal. Schalte auf der nächsten Seite „Dieser Quelle vertrauen“ ein und komm zurück.", color = C.Leise)
    T("Danach installiert sich jede neue Version von selbst, im WLAN und nur, wenn du gerade nicht trainierst.", color = C.Leise)
    BigButton("Erlauben") {
        vm.sheet = null
        openPage(activity) { activity.startActivity(Updater.permissionPage(activity)) }
    }
    SmallButton("Nicht jetzt", Modifier.fillMaxWidth()) { vm.sheet = null }
}

@Composable
fun UpdateCard(vm: AppViewModel) = Card(gap = 12.dp) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var auto by remember { mutableStateOf(Updater.auto(context)) }
    // Die Erlaubnis kann sich ändern, während Android seine eigene Seite zeigt.
    var allowed by remember { mutableStateOf(Updater.allowed(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = Updater.allowed(context)
        onPauseOrDispose {}
    }
    SwitchRow("Automatisch aktualisieren", "Im WLAN, nie während eines Trainings", auto, {
        auto = it
        Updater.setAuto(context, it)
    })
    if (auto && !allowed) {
        T("Android muss das erst erlauben.", size = 15.sp, color = C.Lachs)
        SmallButton("Erlauben", Modifier.fillMaxWidth()) { activity?.let { a -> vm.sheet = { InstallAccessSheet(vm, a) } } }
    }
    val state = Updater.state
    val text = when (state) {
        is UpdateState.None -> if (state.checked) "Du hast die neueste Version, ${BuildConfig.VERSION_NAME}." else "Du hast Version ${BuildConfig.VERSION_NAME}."
        UpdateState.Checking -> "Sieht nach …"
        is UpdateState.Available -> "Version ${state.release.versionName} ist da."
        is UpdateState.Loading -> "Version ${state.release.versionName} lädt, ${state.percent} %"
        is UpdateState.Ready -> "Version ${state.release.versionName} ist geladen."
        is UpdateState.Installing -> "Version ${state.release.versionName} wird installiert."
        is UpdateState.Failed -> state.text
    }
    T(text, size = 15.sp, color = if (state is UpdateState.Failed) C.Lachs else C.Leise)
    when (state) {
        is UpdateState.Available -> Notes(vm, state, state.release)
        is UpdateState.Ready -> Notes(vm, state, state.release)
        is UpdateState.None, is UpdateState.Failed -> SmallButton("Jetzt nachsehen", Modifier.fillMaxWidth()) { Updater.check(context, byHand = true) }
        else -> {}
    }
}

@Composable
private fun Notes(vm: AppViewModel, state: UpdateState, release: Release) {
    release.notes.forEach { T("· $it", size = 15.sp) }
    // Mitten im Training würde die App sich selbst beenden.
    if (vm.running.any) T("Installieren kannst du nach dem Training.", size = 15.sp, color = C.Leise) else InstallButton(vm, state, Modifier.fillMaxWidth())
}

/** Adresse für den E-Mail-Knopf. Sie bleibt auf dem Gerät. */
@Composable
fun MailToSheet(vm: AppViewModel) {
    var address by remember { mutableStateOf(vm.data.settings.mailTo) }
    val valid = address.trim().let { it.indexOf('@') in 1 until it.length - 3 && ' ' !in it }
    Heading("Wohin sollen Problem-Mails gehen?")
    T("Die Adresse steht nicht mehr fest in der App, weil die jetzt öffentlich liegt. Trag sie einmal ein, sie bleibt auf deinem Handy.", size = 15.sp, color = C.Leise)
    Field("E-Mail-Adresse", address, keyboard = KeyboardType.Email) { address = it }
    BigButton("Speichern", enabled = valid) {
        vm.settings { it.copy(mailTo = address.trim()) }
        vm.sheet = null
        vm.message = Message("Gespeichert. Der E-Mail-Knopf schreibt jetzt dorthin.")
    }
}
