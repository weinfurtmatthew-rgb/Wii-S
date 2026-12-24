package app.wiis.launcher.settings.rows

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import app.wiis.launcher.settings.SettingsCommand
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.folderName
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.launcher.controller.HOME_MODE_HOLD
import app.wiis.launcher.controller.HOME_MODE_PRESS
import app.wiis.launcher.settings.LocalSettingsHost
import app.wiis.launcher.theme.DeviceLook
import app.wiis.launcher.launch.LaunchSetting
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.AndroidScreen
import app.wiis.system.controls.BtKind

/** A small picture of what an option does, drawn on its card instead of an icon (the popup draws them). */
enum class ChoicePreview { Light, Dark, LightAndDark, MotionOff, MotionCalm, MotionNormal }

/** One option of a choice: [short] is its chip label on the bottom screen; [preview] replaces the icon on the top screen's cards. */
data class ChoiceOption(
    val id: String,
    val title: String,
    val line: String = "",
    val icon: String? = null,
    val short: String = title,
    val preview: ChoicePreview? = null,
)

/** A choice popup's contents: its title, options, the current one, and what picking does. */
class Choice(val title: String, val options: List<ChoiceOption>, val current: String?, val pick: (String) -> Unit)

/** The choices Settings has (SettingsPopup.Choice ids). Null for an unknown id. */
@Composable
fun rememberChoice(id: String): Choice? {
    val host = LocalSettingsHost.current
    val graph = host.graph
    return when (id) {
        "theme.appearance" -> {
            val appearance by graph.appearance.collectAsStateWithLifecycle()
            val theme by graph.themes.theme.collectAsStateWithLifecycle()
            val says = when (theme.appearance) { "light" -> "Light"; "dark" -> "Dark"; else -> "Follows Android" }
            val android = if (isSystemInDarkTheme()) "Dark" else "Light"
            Choice(
                "Appearance",
                listOf(
                    ChoiceOption("theme", "As the theme says", says, "palette", short = "Theme", preview = ChoicePreview.LightAndDark),
                    ChoiceOption("system", "Follow Android", "Now $android", "settings", short = "Android", preview = ChoicePreview.LightAndDark),
                    ChoiceOption("light", "Light", "Always light", "sun", preview = ChoicePreview.Light),
                    ChoiceOption("dark", "Dark", "Always dark", "moon", preview = ChoicePreview.Dark),
                ),
                appearance,
            ) { graph.setAppearance(it) }
        }
        "time.clock" -> {
            val look by graph.themes.look.collectAsStateWithLifecycle()
            val android = if (graph.themes.androidUses24Hour()) "Now 24-hour" else "Now 12-hour"
            Choice(
                "Wii-S clock",
                listOf(
                    ChoiceOption(DeviceLook.CLOCK_ANDROID, "Follow Android", android, "settings", short = "Android"),
                    ChoiceOption("12", "12-hour", "9:41 PM", "clock"),
                    ChoiceOption("24", "24-hour", "21:41", "clock"),
                ),
                look.clock,
            ) { v -> graph.themes.setLook { it.copy(clock = v) } }
        }
        "motion.level" -> {
            val level by graph.themes.motion.collectAsStateWithLifecycle()
            Choice(
                "Motion",
                listOf(
                    ChoiceOption("off", "Off", "No animation, everything is instant", "moon", preview = ChoicePreview.MotionOff),
                    ChoiceOption("calm", "Calm", "A short, soft fade", "clock", preview = ChoicePreview.MotionCalm),
                    ChoiceOption("normal", "Normal", "Grows out of the status pill, pages slide", "play", preview = ChoicePreview.MotionNormal),
                ),
                level.id,
            ) { v -> graph.themes.setLook { it.copy(motion = MotionLevel.of(v)) } }
        }
        "launch.anim" -> {
            // The choice, else On unless Android removes animations; independent of Motion.
            val chosen by graph.launchAnimation.collectAsStateWithLifecycle()
            val level = LaunchSetting.effective(chosen, graph.themes.systemAnimationsOff)
            Choice(
                "Launch animation",
                listOf(
                    ChoiceOption("on", "On", "Cartridge flies to the middle, drops into the slot, then a glow. About 2 seconds", "gamepad"),
                    ChoiceOption("short", "Short", "Straight to the slot, then the glow. About 1 second", "play"),
                    ChoiceOption("off", "Off", "Instant, as before", "moon"),
                ),
                level.id,
            ) { graph.setLaunchAnimation(it) }
        }
        "screen.timeout" -> {
            val screen by host.controls.screen.collectAsStateWithLifecycle()
            val options = listOf(30_000L, 60_000L, 120_000L, 300_000L, 600_000L, 1_800_000L)
            Choice(
                "Screen off after",
                options.map { ChoiceOption(it.toString(), timeoutLabel(it)) },
                options.minByOrNull { kotlin.math.abs(it - screen.timeoutMillis) }?.toString(),
            ) { v ->
                if (!host.controls.setScreenTimeout(v.toLong())) host.say("screen", "Allow Wii-S to change system settings first.")
            }
        }
        "bottom.method" -> {
            val method by graph.bottomMethod.collectAsStateWithLifecycle()
            Choice(
                "Drawn by",
                listOf(
                    ChoiceOption("window", "Wii-S", "Recommended", "screens"),
                    ChoiceOption("app", "A separate app", "Try this if the bottom screen stays empty", "external"),
                ),
                method,
            ) { graph.setBottomMethod(it) }
        }
        "home.mode" -> {
            val mode by graph.homeButtonMode.collectAsStateWithLifecycle()
            Choice(
                "Go Home on",
                listOf(
                    ChoiceOption(HOME_MODE_HOLD, "Hold", "A quick tap still reaches the game. Holding goes Home", "clock"),
                    ChoiceOption(HOME_MODE_PRESS, "Press", "Goes Home at once. The game never sees the button", "gamepad"),
                ),
                mode,
            ) { graph.setHomeButtonMode(it) }
        }
        else -> null
    }
}

fun timeoutLabel(millis: Long): String = when {
    millis < 60_000 -> "${millis / 1000} seconds"
    millis == 60_000L -> "1 minute"
    else -> "${millis / 60_000} minutes"
}

/** A Confirm popup's contents: Cancel is always the other button (and focused first). */
class Confirm(val title: String, val line: String, val action: String, val handsOff: Boolean = false, val run: () -> Unit)

/** The confirmations Settings has (SettingsPopup.Confirm ids). Null for an unknown id. */
@Composable
fun rememberConfirm(id: String): Confirm? {
    val host = LocalSettingsHost.current
    val graph = host.graph
    val key = id.substringBefore(':')
    val arg = id.substringAfter(':', "")
    return when (key) {
        "storage.clearArt" -> Confirm("Clear box art?", "Every cover Wii-S has saved is deleted. They're fetched again as you need them.", "Clear box art") {
            graph.art.clearAll()
            graph.art.refreshSummary(graph.currentGames())
            host.say("storage", "Box art cleared.")
        }
        "theme.builtIn" -> Confirm("Use the built-in theme?", "The imported theme is removed from this device.", "Use the built-in theme") {
            graph.themes.reset()
            host.say("theme", "Back to the built-in theme.")
        }
        "ra.signOut" -> Confirm("Sign out of RetroAchievements?", "Your username and key are removed from this device.", "Sign out") {
            graph.raCredentials = null
            host.say("ra", "Signed out.")
        }
        "art.removeKey" -> Confirm("Remove the SteamGridDB key?", "Art already fetched stays.", "Remove key") {
            graph.steamGridKey = null
            host.say("art", "Key removed. Art already fetched stays.")
        }
        "art.removeFolder" -> Confirm("Remove the art folder?", "Wii-S stops looking for covers in it. Your files stay where they are.", "Remove folder") {
            graph.artFolder = null
            host.say("art", "Art folder removed.")
        }
        "games.dropKept" -> Confirm("Drop the kept games?", "They leave your library and its shelves. Their pins and collections stay saved but hidden, and come back if a later scan finds the games. Your files stay where they are.", "Drop them") {
            // The view model says "Dropped…" itself once the smaller list is saved.
            graph.shared.requestDropKept()
        }
        "widgets.removeFolder" -> Confirm("Remove the widgets folder?", "Your own widgets on the page below Home stop showing. Your files stay where they are.", "Remove folder") {
            graph.widgetsFolder = null
            host.say("widgets", "Widgets folder removed.")
        }
        "bluetooth.device" -> {
            val bt by host.controls.bluetooth.collectAsStateWithLifecycle()
            val device = bt.paired.firstOrNull { it.address == arg }
            val facts = listOfNotNull(
                device?.kind?.let(::kindLabel),
                if (device?.connected == true) "Connected" else "Not connected",
                device?.battery?.let { "Battery $it%" },
            ).joinToString(" · ")
            Confirm(device?.name ?: "Bluetooth device", facts, "Connect, disconnect or forget in Android", handsOff = true) {
                host.android(AndroidScreen.Bluetooth)
            }
        }
        "wifi.network" -> {
            val wifi by host.controls.wifi.collectAsStateWithLifecycle()
            val c = wifi.connection
            val facts = listOfNotNull(
                if (c?.internet == true) "Connected, internet works" else "Connected, no internet",
                c?.linkMbps?.let { "$it Mbps" },
                c?.band?.label,
                c?.ip,
            ).joinToString(" · ")
            Confirm(arg, facts, "Forget or change in Android", handsOff = true) { host.android(AndroidScreen.Wifi) }
        }
        else -> null
    }
}

/** A button of an Info popup; [handsOff] leaves Wii-S. */
class InfoButton(val label: String, val handsOff: Boolean = false, val run: () -> Unit)

/** An Info popup's contents. */
class Info(val title: String, val facts: List<Pair<String, String>>, val buttons: List<InfoButton>)

/** The Info popups Settings has (SettingsPopup.Info ids). Null for an unknown id. */
@Composable
fun rememberInfo(id: String): Info? {
    val host = LocalSettingsHost.current
    val graph = host.graph
    val messages by host.session.messages.collectAsStateWithLifecycle()
    fun close() = host.move { it.copy(popup = null) }
    return when (id) {
        "art.folder" -> {
            val folder = remember(messages) { graph.artFolder }
            Info(
                "Your art folder",
                listOf("Folder" to (folderName(folder) ?: "None")),
                listOfNotNull(
                    InfoButton("Choose a folder…") { close(); host.command(SettingsCommand.PickFolder("art")) },
                    if (folder == null) null else InfoButton("Remove") { host.popup(SettingsPopup.Confirm("art.removeFolder")) },
                ),
            )
        }
        "art.sgdb" -> {
            val key = remember(messages) { graph.steamGridKey }
            val type = { host.askText("art.key", "SteamGridDB API key", masked = true, action = "Save and test") }
            val get = InfoButton("Get a key", handsOff = true) { close(); host.command(SettingsCommand.OpenUrl("https://www.steamgriddb.com/profile/preferences/api")) }
            Info(
                "SteamGridDB",
                listOf("Key" to if (key == null) "None" else "Saved · works", "Fills" to "Games the others miss"),
                if (key == null) listOf(InfoButton("Add your key", run = type), get)
                else listOf(InfoButton("Change key", run = type), InfoButton("Remove key") { host.popup(SettingsPopup.Confirm("art.removeKey")) }, get),
            )
        }
        else -> null
    }
}

fun kindLabel(kind: BtKind): String = when (kind) {
    BtKind.Controller -> "Controller"
    BtKind.Headphones -> "Headphones"
    BtKind.Speaker -> "Speaker"
    BtKind.Keyboard -> "Keyboard"
    BtKind.Mouse -> "Mouse"
    BtKind.Phone -> "Phone"
    BtKind.Computer -> "Computer"
    BtKind.Watch -> "Watch"
    BtKind.Other -> "Device"
}

fun kindIcon(kind: BtKind): String = when (kind) {
    BtKind.Controller -> "gamepad"
    BtKind.Headphones -> "headphones"
    BtKind.Speaker -> "sound"
    BtKind.Keyboard -> "keyboard"
    else -> "bluetooth"
}
