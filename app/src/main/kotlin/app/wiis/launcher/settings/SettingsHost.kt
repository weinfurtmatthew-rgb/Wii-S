package app.wiis.launcher.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import app.wiis.launcher.AppGraph
import app.wiis.launcher.graph
import app.wiis.system.controls.SystemControls
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update


/**
 * Settings' memory for this session, shared by both screens (one per process, in AppGraph): each
 * card's last row, a message per row ("Connected as …"), the report, and the steps of a sign-in.
 */
class SettingsSession {
    /** card id → its last highlighted row. */
    val lastRow = mutableMapOf<String, String>()

    private val _messages = MutableStateFlow<Map<String, String>>(emptyMap())
    val messages: StateFlow<Map<String, String>> = _messages.asStateFlow()
    fun say(rowId: String, message: String?) {
        _messages.update { if (message == null) it - rowId else it + (rowId to message) }
        _said.update { it + 1 }
    }

    /** What was said under [rowId] is over: unlike [say], nothing was done. */
    fun forget(rowId: String) = _messages.update { it - rowId }

    /** How often [say] has been called: something was done, even when it is said in the same words as before. */
    private val _said = MutableStateFlow(0)
    val said: StateFlow<Int> = _said.asStateFlow()

    /** Focus is on the buttons beside a page's list: B leaves them for the list, and A is "OK" there. */
    private val _inPane = MutableStateFlow(false)
    val inPane: StateFlow<Boolean> = _inPane.asStateFlow()
    fun setInPane(on: Boolean) { _inPane.value = on }

    /** Something in a row is working ("Checking…"). */
    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    val busy: StateFlow<Set<String>> = _busy.asStateFlow()
    fun setBusy(id: String, on: Boolean) = _busy.update { if (on) it + id else it - id }

    /** "Look for new games" just found nothing new: said on the Games folder page until it is left. */
    val nothingNew = MutableStateFlow(false)

    /** The report made by "Create the report" (null until then). */
    val report = MutableStateFlow<String?>(null)

    /** RetroAchievements sign-in: the username typed first, while the key is asked for. */
    var raUser: String? = null

    /** How many times "Nearby devices" was refused: after two, Android won't ask again. */
    val nearbyRefusals = MutableStateFlow(0)

    /** The controller test's presses and sticks (both screens draw them). */
    val test = app.wiis.launcher.settings.rows.ControllerTestState()

    /** The network Android's "Save this network?" sheet was opened for: "Connecting…" until it is the one connected. */
    val joining = MutableStateFlow<String?>(null)

    /** "This one": the controller that last rumbled. */
    val rumbled = MutableStateFlow<Int?>(null)
}

/**
 * What a settings screen does for the rows: where to go ([move], marked with the screen that moved
 * it) and what only the top screen's Activity can do ([command]: run there at once on the top
 * screen, sent there from the bottom screen).
 */
class SettingsHost(
    val graph: AppGraph,
    val controls: SystemControls,
    val side: SettingsScreenSide,
    private val run: (SettingsCommand) -> Unit,
    /** Before a popup opens (the top screen remembers which control opened it). */
    private val beforePopup: () -> Unit = {},
) {
    val session: SettingsSession get() = graph.settingsSession
    val touch: Boolean get() = side == SettingsScreenSide.Bottom

    fun move(change: (SettingsRoute) -> SettingsRoute) = graph.shared.moveSettings { change(it).copy(by = side) }

    fun command(command: SettingsCommand) = run(command)

    fun android(screen: app.wiis.system.controls.AndroidScreen) = run(SettingsCommand.OpenAndroid(screen))

    fun openPage(page: String, item: String? = null) = move { it.copy(page = page, item = item, popup = null) }

    fun popup(popup: SettingsPopup) {
        beforePopup()
        move { it.copy(popup = popup) }
    }

    fun closePopup() = move { it.copy(popup = null) }

    /** A Text popup: the field goes to SharedState.text so the bottom screen's keyboard can type it. */
    fun askText(id: String, label: String, masked: Boolean, action: String, initial: String = "") {
        graph.shared.setText(TextEntry(id, label, initial, masked = masked, action = action))
        popup(SettingsPopup.Text(id))
    }

    fun say(rowId: String, message: String?) = session.say(rowId, message)
}

val LocalSettingsHost = staticCompositionLocalOf<SettingsHost> { error("No SettingsHost: draw rows inside SettingsScreen ") }
