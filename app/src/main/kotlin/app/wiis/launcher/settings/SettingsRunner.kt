package app.wiis.launcher.settings

import app.wiis.designsystem.title
import app.wiis.emulator.isNoConnection
import app.wiis.emulator.NO_INTERNET
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import app.wiis.emulator.ra.RaCredentials
import app.wiis.launcher.AppGraph
import app.wiis.launcher.SaveFailedException
import app.wiis.launcher.graph
import app.wiis.launcher.settings.rows.EVENT_LABELS
import app.wiis.system.controls.AndroidScreen
import app.wiis.system.controls.SystemControls
import app.wiis.system.controls.WifiNetwork
import app.wiis.system.controls.WifiSecurity
import app.wiis.system.controls.isAcceptableWifiPassword
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs what only the top screen's Activity can do: Android's screens and panels, permission
 * questions, file and folder pickers, the browser and the share sheet. Every Android screen comes
 * back through an activity result, and the device's values are read again then.
 */
class SettingsRunner internal constructor(
    private val graph: AppGraph,
    private val controls: SystemControls,
    private val context: android.content.Context,
    private val scope: CoroutineScope,
    private val onPickRomFolder: () -> Unit,
) {
    internal lateinit var startForResult: (Intent) -> Unit
    internal lateinit var askPermissions: (Array<String>) -> Unit
    internal lateinit var pickFolder: () -> Unit
    internal lateinit var pickFile: (Array<String>) -> Unit
    internal var pendingFolder: String? = null
    internal var pendingFile: String? = null

    private val session get() = graph.settingsSession

    fun run(command: SettingsCommand) {
        when (command) {
            is SettingsCommand.OpenAndroid -> openAndroid(command.screen)
            is SettingsCommand.JoinWifi -> {
                val known = controls.wifiScan.value.networks.firstOrNull { it.ssid == command.ssid }
                val network = known ?: WifiNetwork(command.ssid, 0, if (command.password == null) WifiSecurity.Open else WifiSecurity.Personal, null)
                wifiPasswordProblem(network.security, command.password)?.let { say("wifi", it); return }
                val intent = controls.joinWifiIntent(network, command.password)
                if (intent != null) {
                    session.joining.value = network.ssid
                    launch(intent, "wifi")
                } else {
                    say("wifi", "This Android can't add networks for Wii-s: pick ${network.ssid} in Android's Wi-Fi panel.")
                    openAndroid(AndroidScreen.WifiPanel)
                }
            }
            SettingsCommand.TurnOnBluetooth -> launch(controls.bluetoothOnIntent(), "bluetooth")
            SettingsCommand.AskNearby -> {
                val permissions = controls.nearbyPermissions
                if (permissions.isEmpty()) controls.refresh() else runCatching { askPermissions(permissions.toTypedArray()) }
            }
            is SettingsCommand.PickFolder -> {
                if (command.what == "roms") { onPickRomFolder(); return }
                pendingFolder = command.what
                runCatching { pickFolder() }.onFailure { say(command.what, "Android couldn't open the folder picker.") }
            }
            is SettingsCommand.PickFile -> {
                pendingFile = command.what
                val types = if (command.what == "theme") arrayOf("application/json", "text/plain", "application/octet-stream") else arrayOf("audio/*")
                runCatching { pickFile(types) }.onFailure { say(rowOf(command.what), "Android couldn't open the file picker.") }
            }
            SettingsCommand.OpenLocation -> launch(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS), "wifi")
            is SettingsCommand.OpenUrl -> runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, command.url.toUri()))
            // The message goes to the row the link was opened from.
            }.onFailure { say(graph.shared.settings.value?.row ?: "ra", "No browser could open ${command.url}.") }
            is SettingsCommand.Share -> runCatching {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, command.text)
                context.startActivity(Intent.createChooser(send, "Share Wii-s report"))
            }.onFailure { say("report", "Android couldn't share it.") }
        }
    }

    private fun openAndroid(screen: AndroidScreen) {
        val intent = controls.androidScreen(screen)
            ?: if (screen == AndroidScreen.HomeRole) controls.androidScreen(AndroidScreen.HomeApp) else null
        if (intent == null) { say(rowFor(screen), "This Thor doesn't have that screen."); return }
        launch(intent, rowFor(screen))
    }

    private fun launch(intent: Intent, row: String) {
        runCatching { startForResult(intent) }.onFailure { say(row, "Android couldn't open that here.") }
    }

    internal fun onReturned(resultCode: Int = android.app.Activity.RESULT_OK) {
        // Android's "Save this network?" sheet was closed without saving: nothing is connecting.
        val joining = session.joining.value
        if (joining != null && resultCode != android.app.Activity.RESULT_OK && controls.wifi.value.connection?.ssid != joining) {
            session.joining.value = null
        }
        controls.refresh()
        graph.themes.refreshDeviceClock()
    }

    internal fun onPermissions(granted: Boolean) {
        if (!granted) session.nearbyRefusals.value++
        controls.refresh()
    }

    internal fun onFolder(uri: Uri?) {
        val what = pendingFolder ?: return
        pendingFolder = null
        uri ?: return
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        when (what) {
            "art" -> {
                graph.artFolder = uri
                graph.art.prefetch(graph.currentGames(), force = true)
                say("art", "Art folder set. Looking for covers in it…")
            }
            "widgets" -> {
                graph.widgetsFolder = uri
                say("widgets", "Widgets folder set.")
            }
        }
    }

    internal fun onFile(uri: Uri?) {
        val what = pendingFile ?: return
        pendingFile = null
        uri ?: return
        if (what == "theme") {
            say("theme", graph.themes.import(uri).fold({ "Applied \"${it.title}\"." }, { if (it is SaveFailedException) it.message.orEmpty() else "That file isn't a Wii-s theme: ${it.message}" }))
        } else {
            val event = what.removePrefix("sound:")
            say("sounds", graph.sounds.importCustom(event, uri).fold({ "\"$it\" now plays for ${EVENT_LABELS[event] ?: event}." }, { if (it is SaveFailedException) it.message.orEmpty() else "Couldn't use that file: ${it.message}" }))
        }
    }

    /** Done was pressed on a Text popup (on either screen): act on what was typed. */
    fun onText(entry: TextEntry) {
        val text = entry.text
        val id = entry.id
        when {
            id.startsWith("wifi.password:") -> run(SettingsCommand.JoinWifi(id.removePrefix("wifi.password:"), text))
            id == "art.key" -> {
                val key = text.trim()
                if (key.isEmpty()) { say("art", "Paste your API key first."); return }
                session.setBusy("art.key", true)
                // On the app's scope: closing Settings mid-test must not leave the row on "Checking…".
                graph.scope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) { graph.steamGrid.test(key) }
                        say("art", result.fold(
                            onSuccess = {
                                graph.steamGridKey = key
                                graph.art.prefetch(graph.currentGames(), force = true)
                                "SteamGridDB is on. Fetching art for games that have none…"
                            },
                            onFailure = { if (isNoConnection(it)) NO_INTERNET else "Couldn't connect. Check the key and the Wi-Fi." },
                        ))
                    } finally {
                        session.setBusy("art.key", false)
                    }
                }
            }
            id == "ra.user" -> {
                val user = text.trim()
                if (user.isEmpty()) { say("ra", "Type your username first."); return }
                session.raUser = user
                graph.shared.setText(TextEntry("ra.key", "Web API key for $user", masked = true, action = "Save and test"))
                graph.shared.moveSettings { it.copy(popup = SettingsPopup.Text("ra.key"), by = SettingsScreenSide.Top) }
            }
            id == "ra.key" -> {
                val creds = RaCredentials(session.raUser.orEmpty(), text.trim())
                if (creds.user.isEmpty() || creds.key.isEmpty()) { say("ra", "Enter both the username and the Web API key."); return }
                say("ra", "Checking…")
                session.setBusy("ra", true)
                graph.scope.launch {
                    try {
                        say("ra", graph.ra.test(creds).fold(
                            onSuccess = { profile -> graph.raCredentials = creds; "Signed in as ${profile.user.ifEmpty { creds.user }} · ${profile.totalPoints} points." },
                            onFailure = { if (isNoConnection(it)) NO_INTERNET else "Couldn't sign in. Check the username, the key and the Wi-Fi." },
                        ))
                    } finally {
                        session.setBusy("ra", false)
                    }
                }
            }
        }
    }

    private fun say(row: String, message: String) = session.say(row, message)

    private fun rowOf(what: String) = if (what == "theme") "theme" else "sounds"

    private fun rowFor(screen: AndroidScreen): String = when (screen) {
        AndroidScreen.WifiPanel, AndroidScreen.InternetPanel, AndroidScreen.Wifi, AndroidScreen.Airplane -> "wifi"
        AndroidScreen.Bluetooth -> "bluetooth"
        AndroidScreen.VolumePanel, AndroidScreen.Sound -> "sound"
        AndroidScreen.Display, AndroidScreen.WriteSettings -> "screen"
        AndroidScreen.Battery, AndroidScreen.BatterySaver -> "battery"
        AndroidScreen.Storage -> "storage"
        AndroidScreen.DateTime -> "time"
        AndroidScreen.HomeApp, AndroidScreen.HomeRole -> "homeapp"
        AndroidScreen.Handheld, AndroidScreen.Accessibility -> "controllers"
        // App info is opened from several rows: the message goes to the one showing.
        AndroidScreen.AppDetails -> graph.shared.settings.value?.row ?: "android"
        AndroidScreen.SystemUpdate -> "about"
        else -> "android"
    }
}

/** The top screen's runner, with its activity-result launchers. */
@Composable
fun rememberSettingsRunner(controls: SystemControls, onPickRomFolder: () -> Unit): SettingsRunner {
    val context = LocalContext.current
    val graph = context.graph
    val scope = rememberCoroutineScope()
    val runner = remember(controls) { SettingsRunner(graph, controls, context, scope, onPickRomFolder) }
    val android = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { runner.onReturned(it.resultCode) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> runner.onPermissions(r.values.all { it }) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { runner.onFolder(it) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { runner.onFile(it) }
    runner.startForResult = { android.launch(it) }
    runner.askPermissions = { permissions.launch(it) }
    runner.pickFolder = { folder.launch(null) }
    runner.pickFile = { file.launch(it) }
    return runner
}

/**
 * Why Android would refuse [password] for a network with [security], or null when it is fine. It
 * agrees with [isAcceptableWifiPassword] for WPA2/WPA3 personal: 8 to 63 printable ASCII characters.
 */
fun wifiPasswordProblem(security: WifiSecurity, password: String?): String? {
    if (security != WifiSecurity.Personal && security != WifiSecurity.Wpa3) return null
    if (isAcceptableWifiPassword(security, password)) return null
    val p = password.orEmpty()
    return when {
        p.isEmpty() -> "Type the network's password first."
        p.length < 8 -> "That password is too short: Wi-Fi passwords have at least 8 characters."
        p.length > 63 -> "That password is too long: Wi-Fi passwords have at most 63 characters."
        else -> "Wi-Fi passwords use plain letters, digits and symbols only (no accents or emoji)."
    }
}
