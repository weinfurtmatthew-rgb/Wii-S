package app.wiis.launcher.settings.rows

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.SOUND_EVENTS
import app.wiis.designsystem.title
import app.wiis.designsystem.TileIcon
import app.wiis.launcher.BuildConfigInfo
import app.wiis.launcher.controller.HOME_MODE_PRESS
import app.wiis.launcher.controller.HomeButtonService
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.ui.regionalDay
import app.wiis.launcher.settings.LocalSettingsHost
import app.wiis.launcher.settings.SettingsCommand
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsTree
import app.wiis.launcher.settings.controls.LocalTouchScreen
import app.wiis.launcher.settings.controllersValue
import app.wiis.launcher.settings.controls.SettingButton
import app.wiis.launcher.settings.controls.SettingFact
import app.wiis.launcher.settings.controls.SettingSlider
import app.wiis.launcher.settings.controls.SettingSwitch
import app.wiis.launcher.settings.folderName
import app.wiis.launcher.settings.formatBytes
import app.wiis.launcher.settings.percent
import app.wiis.launcher.settings.rememberTimeText
import app.wiis.system.controls.AndroidScreen
import app.wiis.system.controls.BatteryHealth
import app.wiis.system.controls.Plug
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * The detail pane of [rowId], the same on both screens (LocalTouchScreen sizes the controls for
 * fingers on the bottom screen). Things only the top screen can do go through the host's commands.
 */
@Composable
fun RowDetail(rowId: String, modifier: Modifier = Modifier) {
    if (SettingsTree.rowById(rowId) == null) return
    val (explanation, art) = DETAIL_TEXT[rowId] ?: (null to null)
    // What both the lead and the facts below it show is read once.
    val games = if (rowId == "games") rememberGamesInfo() else null
    val widgets = if (rowId == "widgets") rememberWidgets() else null
    val lead: (@Composable ColumnScope.() -> Unit)? = when (rowId) {
        "games" -> games?.let { info -> { GamesLead(info) } }
        "widgets" -> widgets?.let { found -> { WidgetsLead(found) } }
        else -> leadFor(rowId)
    }
    DetailPane(explanation, art ?: rowId, modifier, lead = lead) {
        when (rowId) {
            "wifi" -> WifiDetail()
            "bluetooth" -> BluetoothDetail()
            "controllers" -> ControllersDetail()
            "screen" -> ScreenDetail()
            "sound" -> SoundDetail()
            "battery" -> BatteryDetail()
            "storage" -> StorageDetail()
            "time" -> TimeDetail()
            "theme" -> ThemeDetail()
            "clock" -> ClockDetail()
            "sounds" -> MenuSoundsDetail()
            "art" -> ArtDetail()
            "widgets" -> widgets?.let { WidgetsDetail(it) }
            "games" -> GamesDetail(games)
            "bottom" -> BottomDetail()
            "homeapp" -> HomeAppDetail()
            "ra" -> AchievementsDetail()
            "report" -> ReportDetail()
            "about" -> AboutDetail()
            "android" -> AndroidDetail()
        }
        RowMessage(rowId)
    }
}

/**
 * Each row's drawing id and, only when it says something the row's name and the controls do not (a
 * caveat, a permission, where something is), a line of explanation. A line that only restates the
 * title is cut.
 */
private val DETAIL_TEXT: Map<String, Pair<String?, String>> = mapOf(
    "wifi" to (null to "wifi"),
    "bluetooth" to (null to "bluetooth"),
    "controllers" to ("A on a controller makes it rumble, to tell which one it is." to "controllers"),
    "screen" to (null to "screen"),
    "sound" to (null to "sound"),
    "battery" to (null to "battery"),
    "storage" to (null to "storage"),
    "time" to ("Android sets the time from the network. Wii-S chooses how its clock looks." to "time"),
    "theme" to ("Colours, fonts and sounds come from the theme." to "theme"),
    "clock" to ("These win over the theme on this Thor; the theme itself stays as it is." to "hints"),
    "sounds" to (null to "sounds"),
    "art" to (null to "art"),
    "widgets" to (null to "widgets"),
    "games" to (null to "games"),
    "bottom" to ("Turning it on also undoes the crash screen's “Start with the top screen only”." to "bottom"),
    "homeapp" to (null to "home"),
    "ra" to ("Achievements for the highlighted game on the bottom screen." to "ra"),
    "report" to (null to "report"),
    "about" to (null to "about"),
    "android" to (null to "android"),
)

/** The drawing for row [rowId]. */
internal fun rowArt(rowId: String, charging: Boolean): String? = DETAIL_TEXT[rowId]?.second?.let { chargingArt(it, charging) }

/** A battery that isn't charging has no bolt. */
internal fun chargingArt(art: String, charging: Boolean): String = if (art == "battery" && !charging) "battery_idle" else art

/** The big value a status pane leads with (null for panes whose first thing is a control or a list). */
private fun leadFor(rowId: String): (@Composable ColumnScope.() -> Unit)? = when (rowId) {
    "wifi" -> ({ WifiLead() })
    "bluetooth" -> ({ BluetoothLead() })
    "controllers" -> ({ ControllersLead() })
    "screen" -> ({ ScreenLead() })
    "sound" -> ({ SoundLead() })
    "battery" -> ({ BatteryLead() })
    "time" -> ({ TimeLead() })
    "ra" -> ({ AchievementsLead() })
    "storage" -> ({ StorageLead() })
    "about" -> ({ AboutLead() })
    "theme" -> ({ ThemeLead() })
    "sounds" -> ({ MenuSoundsLead() })
    "art" -> ({ ArtLead() })
    "bottom" -> ({ BottomLead() })
    "homeapp" -> ({ HomeAppLead() })
    else -> null
}

// ---- My Thor ----------------------------------------------------------------------------------

@Composable
private fun WifiLead() {
    val host = LocalSettingsHost.current
    val style = LocalWiis.current
    val wifi by host.controls.wifi.collectAsStateWithLifecycle()
    val c = wifi.connection
    when {
        wifi.enabled == null -> BigValue("No Wi-Fi")
        wifi.airplane -> BigValue("Airplane mode")
        wifi.enabled == false -> BigValue("Wi-Fi is off")
        c == null -> BigValue("Not connected")
        else -> BigValue(c.ssid ?: "Name hidden", signalLabel(c.bars), leading = { SignalBars(c.bars, style.glassText, size = 32.dp) })
    }
}

@Composable
private fun WifiDetail() {
    val host = LocalSettingsHost.current
    val wifi by host.controls.wifi.collectAsStateWithLifecycle()
    val c = wifi.connection
    // The network and its signal are the lead; what is left is the detail.
    when {
        wifi.enabled == null || wifi.airplane -> Unit
        wifi.enabled == false -> Note("Android turns it on: Wi-Fi on/off… opens its panel over Wii-S.")
        c == null -> Unit
        else -> {
            if (c.ssid == null) Note("Android shows the name once Wii-S may see Nearby devices and Location.")
            c.linkMbps?.let { SettingFact("Speed", "$it Mbps" + (c.band?.let { b -> " · ${b.label}" } ?: "")) }
            c.ip?.let { SettingFact("IP address", it) }
            SettingFact("Internet", if (c.internet) "Works" else "Not checked yet")
        }
    }
    JoiningLine()
    if (wifi.enabled == true) SettingButton("Choose a network", onClick = { host.openPage("networks") }, primary = true)
    SettingButton("Wi-Fi on/off…", onClick = { host.android(AndroidScreen.WifiPanel) }, handsOff = true, primary = wifi.enabled != true)
    SettingButton("Airplane mode…", onClick = { host.android(AndroidScreen.InternetPanel) }, handsOff = true)
}

fun signalLabel(bars: Int): String = when (bars.coerceIn(0, 4)) {
    4 -> "Excellent"
    3 -> "Good"
    2 -> "Fair"
    1 -> "Weak"
    else -> "Very weak"
}

/** True when the paired list can't be read yet: nothing paired shows and Android has not allowed "Nearby devices". */
@Composable
private fun bluetoothNeedsNearby(): Boolean {
    val host = LocalSettingsHost.current
    val bt by host.controls.bluetooth.collectAsStateWithLifecycle()
    val access by host.controls.access.collectAsStateWithLifecycle()
    return bt.available && bt.on && bt.paired.isEmpty() && !access.nearby && !hasPermission(LocalContext.current, "android.permission.BLUETOOTH_CONNECT")
}

@Composable
private fun BluetoothLead() {
    val bt by LocalSettingsHost.current.controls.bluetooth.collectAsStateWithLifecycle()
    val needsAllow = bluetoothNeedsNearby()
    val connected = bt.paired.count { it.connected }
    when {
        !bt.available -> BigValue("No Bluetooth")
        !bt.on -> BigValue("Off")
        needsAllow -> BigValue("Can't list devices")
        bt.paired.isEmpty() -> BigValue("Nothing paired")
        else -> BigValue(if (connected == 0) "None connected" else "$connected connected", "of ${bt.paired.size} paired")
    }
}

@Composable
private fun BluetoothDetail() {
    val host = LocalSettingsHost.current
    val bt by host.controls.bluetooth.collectAsStateWithLifecycle()
    val needsAllow = bluetoothNeedsNearby()
    when {
        !bt.available || !bt.on -> Unit
        needsAllow -> {
            Note("Wii-S needs \"Nearby devices\" to list your Bluetooth devices.")
            SettingButton("Allow", onClick = { host.command(SettingsCommand.AskNearby) }, primary = true)
        }
        bt.paired.isEmpty() -> Unit
        else -> {
            SubHeading("Paired")
            bt.paired.forEach { d ->
                DeviceLine(kindIcon(d.kind), d.name, listOfNotNull(if (d.connected) "Connected" else null, d.battery?.let { "$it%" }).joinToString(" · ").ifEmpty { "Not connected" })
            }
        }
    }
    if (bt.available) {
        if (bt.on) SettingButton("Pair a device", onClick = { host.openPage("devices") }, primary = true)
        if (bt.on) SettingButton("Turn off…", onClick = { host.android(AndroidScreen.Bluetooth) }, handsOff = true)
        else SettingButton("Turn on", onClick = { host.command(SettingsCommand.TurnOnBluetooth) }, primary = true, handsOff = true)
    }
}

/** An icon, a name and a muted state on one line (a paired device, a controller). */
@Composable
fun DeviceLine(icon: String, name: String, state: String) {
    val style = LocalWiis.current
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        TileIcon(icon, 18.dp, style.glassText)
        Spacer(Modifier.width(10.dp))
        Text(name, style = strong(14, FontWeight.Medium), maxLines = 1, modifier = Modifier.weight(1f))
        Text(state, style = muted(13), maxLines = 1)
    }
}

@Composable
private fun ControllersLead() {
    val controllers by LocalSettingsHost.current.controls.controllers.collectAsStateWithLifecycle()
    BigValue(controllersValue(controllers), if (controllers.isEmpty()) null else "controllers")
}

@Composable
private fun ControllersDetail() {
    val host = LocalSettingsHost.current
    val controllers by host.controls.controllers.collectAsStateWithLifecycle()
    val rumbled by host.session.rumbled.collectAsStateWithLifecycle()
    controllers.forEach { c ->
        val kind = if (c.builtIn) "Built in" else "Bluetooth"
        val state = listOfNotNull(kind, c.battery?.let { "$it%" }, "This one".takeIf { rumbled == c.id }).joinToString(" · ")
        SettingButton(
            "${c.name}  ·  $state",
            onClick = {
                if (c.canRumble && host.controls.rumble(c.id)) host.session.rumbled.value = c.id
                else host.say("controllers", "${c.name} can't rumble.")
            },
        )
    }
    SettingButton("Test buttons and sticks", onClick = { host.openPage("test") }, primary = true)
    val ayn = androidx.compose.runtime.remember(host.controls) { host.controls.androidScreen(AndroidScreen.Handheld) != null }
    if (ayn) SettingButton("AYN controller settings…", onClick = { host.android(AndroidScreen.Handheld) }, handsOff = true)
    HomeButtonSection()
}

/** The controller Home button: whether it is on, and how it goes Home. Android switches it on and off. */
@Composable
private fun HomeButtonSection() {
    val host = LocalSettingsHost.current
    val access by host.controls.access.collectAsStateWithLifecycle()
    val connected by HomeButtonService.connected.collectAsStateWithLifecycle()
    val mode by host.graph.homeButtonMode.collectAsStateWithLifecycle()
    val on = access.homeButton && connected
    val notRunning = access.homeButton && !connected
    // The button pressed to go to Android can be gone on return: focus then moves to the section's first control.
    val first = remember { FocusRequester() }
    // Whether the service was on when a button here opened Android; null once dealt with.
    var askedWhenOn by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(access.homeButton) {
        if (askedWhenOn != null && askedWhenOn != access.homeButton) { askedWhenOn = null; first.requestFocus() }
    }
    fun open(screen: AndroidScreen) {
        askedWhenOn = access.homeButton
        host.android(screen)
    }
    // Focus moving off the button with nothing changed is the user leaving it: a later change must not pull it back.
    val forgetOnLeave = Modifier.onFocusChanged {
        if (!it.isFocused && askedWhenOn == host.controls.access.value.homeButton) askedWhenOn = null
    }
    SubHeading("Home button")
    when {
        on -> {
            BigValue("On", if (mode == HOME_MODE_PRESS) "press to go Home" else "hold to go Home")
            ChoiceControl("home.mode", "Go Home on", Modifier.focusRequester(first))
            Note("Some controllers, such as Switch pads, already go Home on their own.")
        }
        notRunning -> {
            BigValue("Not running")
            Note("Switch it off and on again in Android's Accessibility settings.")
        }
        else -> {
            BigValue("Off")
            Note("Takes you to Wii-S from a game or app with a controller's Home or Guide button.")
            Note("Android sends Wii-S every button press to do this. Wii-S only looks for that one button, and keeps and sends nothing.")
            SettingButton("Turn on in Android…", onClick = { open(AndroidScreen.Accessibility) }, modifier = forgetOnLeave.focusRequester(first), handsOff = true)
            Note("If Android says Restricted setting: open App info, choose ⋮, then Allow restricted settings, and try again.")
            SettingButton("App info…", onClick = { open(AndroidScreen.AppDetails) }, modifier = forgetOnLeave, handsOff = true)
        }
    }
    // One place for both states, so focus stays on it between On and Not running.
    if (access.homeButton) SettingButton(
        "Accessibility settings…",
        onClick = { open(AndroidScreen.Accessibility) },
        modifier = if (notRunning) forgetOnLeave.focusRequester(first) else forgetOnLeave,
        handsOff = true,
    )
}

@Composable
private fun ScreenLead() {
    val screen by LocalSettingsHost.current.controls.screen.collectAsStateWithLifecycle()
    BigValue(if (screen.auto) "Auto" else percent(screen.brightness), "brightness")
}

@Composable
private fun ScreenDetail() {
    val host = LocalSettingsHost.current
    val screen by host.controls.screen.collectAsStateWithLifecycle()
    val access by host.controls.access.collectAsStateWithLifecycle()
    if (!access.writeSettings) {
        Note("Wii-S needs \"Modify system settings\" to change the brightness and when the screen turns off.")
        SettingButton("Allow", onClick = { host.android(AndroidScreen.WriteSettings) }, primary = true, handsOff = true)
    }
    SettingSlider(
        "Brightness", screen.brightness,
        onChange = { host.controls.setBrightness(it) },
        valueText = percent(screen.brightness),
        showValue = false,
        enabled = access.writeSettings && !screen.auto,
    )
    SettingSwitch("Auto-brightness", screen.auto, onChange = { host.controls.setAutoBrightness(it) }, enabled = access.writeSettings)
    if (access.writeSettings) ChoiceControl("screen.timeout", "Screen off after")
    else SettingFact("Screen off after", timeoutLabel(screen.timeoutMillis))
    Note("The bottom screen's own brightness is in AYN's menu (the AYN button).")
}

@Composable
private fun SoundLead() {
    val sound by LocalSettingsHost.current.controls.sound.collectAsStateWithLifecycle()
    BigValue(percent(sound.volume.toFloat() / sound.max.coerceAtLeast(1)), "media volume")
}

@Composable
private fun SoundDetail() {
    val host = LocalSettingsHost.current
    val sound by host.controls.sound.collectAsStateWithLifecycle()
    val max = sound.max.coerceAtLeast(1)
    SettingSlider(
        "Media volume", sound.volume.toFloat() / max,
        onChange = { host.controls.setVolume((it * max).roundToInt()) },
        valueText = percent(sound.volume.toFloat() / max),
        showValue = false,
        step = 1f / max,
    )
    if (sound.muted) Note("The Thor is set to silent or vibrate.")
    SettingButton("More volume…", onClick = { host.android(AndroidScreen.VolumePanel) }, handsOff = true)
    Note("Menu sounds are in Wii-S › Menu sounds.")
}

@Composable
private fun BatteryLead() {
    val power by LocalSettingsHost.current.controls.power.collectAsStateWithLifecycle()
    BigValue(power.percent?.let { "$it%" } ?: "—", chargingLabel(power.charging, power.plug))
}

@Composable
private fun BatteryDetail() {
    val host = LocalSettingsHost.current
    val power by host.controls.power.collectAsStateWithLifecycle()
    LevelBar((power.percent ?: 0) / 100f, height = 12.dp)
    power.fullInMinutes?.takeIf { power.charging }?.let { SettingFact("Full in", "about ${durationLabel(it)}") }
    power.temperatureC?.let { SettingFact("Temperature", "${it.roundToInt()} °C") }
    SettingFact("Health", healthLabel(power.health))
    if (power.saver) SettingFact("Battery saver", "On")
    SettingButton("Battery saver…", onClick = { host.android(AndroidScreen.BatterySaver) }, handsOff = true)
    val ayn = androidx.compose.runtime.remember(host.controls) { host.controls.androidScreen(AndroidScreen.Handheld) != null }
    if (ayn) SettingButton("Performance & fan…", onClick = { host.android(AndroidScreen.Handheld) }, handsOff = true)
}

fun chargingLabel(charging: Boolean, plug: Plug?): String = when {
    !charging -> "On battery"
    plug == Plug.Usb -> "Charging over USB"
    plug == Plug.Wireless -> "Charging wirelessly"
    plug == Plug.Dock -> "Charging in the dock"
    else -> "Charging"
}

fun durationLabel(minutes: Int): String = if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"

fun healthLabel(h: BatteryHealth): String = when (h) {
    BatteryHealth.Good -> "Good"
    BatteryHealth.Overheat -> "Too hot"
    BatteryHealth.Cold -> "Too cold"
    BatteryHealth.Dead -> "Worn out"
    BatteryHealth.OverVoltage -> "Over voltage"
    BatteryHealth.Failure -> "Problem"
    BatteryHealth.Unknown -> "Unknown"
}

@Composable
private fun StorageLead() {
    val host = LocalSettingsHost.current
    val storage by host.controls.storage.collectAsStateWithLifecycle()
    val v = storage.volumes.firstOrNull { !it.removable } ?: storage.volumes.firstOrNull()
    if (v == null) BigValue(if (storage.measuring) "Measuring…" else "No storage")
    else BigValue("${formatBytes(v.freeBytes)} free", "of ${formatBytes(v.totalBytes)}")
}

@Composable
private fun AboutLead() {
    val host = LocalSettingsHost.current
    val d = host.controls.device
    val name = listOf(d.manufacturer, d.model).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { "this Thor" }
    BigValue("Wii-S " + BuildConfigInfo.versionName(LocalContext.current), "on $name")
}

@Composable
private fun StorageDetail() {
    val host = LocalSettingsHost.current
    val storage by host.controls.storage.collectAsStateWithLifecycle()
    LaunchedEffect(host.controls) { host.controls.refreshStorage() }
    if (storage.measuring && storage.volumes.isEmpty()) Note("Measuring…")
    storage.volumes.forEach { v ->
        val used = v.totalBytes - v.freeBytes
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(v.name, style = strong(14, FontWeight.Medium), modifier = Modifier.weight(1f))
            Text("${formatBytes(v.freeBytes)} free of ${formatBytes(v.totalBytes)}", style = muted(13))
        }
        LevelBar(if (v.totalBytes > 0) used.toFloat() / v.totalBytes else 0f)
    }
    val graph = host.graph
    val sizes by produceState<Pair<Long, Long>?>(null, host.session.messages.collectAsStateWithLifecycle().value) {
        value = withContext(Dispatchers.IO) {
            runCatching { dirSize(File(graph.context.filesDir, "art")) to dirSize(File(graph.context.cacheDir, "remote")) }.getOrNull()
        }
    }
    sizes?.let { (art, remote) ->
        SubHeading("Wii-S's own data")
        SettingFact("Box art", formatBytes(art))
        SettingFact("Pictures from the web", formatBytes(remote))
    }
    SettingButton("Clear box art", onClick = { host.popup(SettingsPopup.Confirm("storage.clearArt")) })
    SettingButton("Manage storage…", onClick = { host.android(AndroidScreen.Storage) }, handsOff = true)
}

private fun dirSize(dir: File): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

@Composable
private fun TimeLead() {
    val spec by LocalSettingsHost.current.graph.themes.spec.collectAsStateWithLifecycle()
    BigValue(
        rememberTimeText(spec.header.clock24h),
        if (spec.header.clock24h) null else if (java.util.Calendar.getInstance().get(java.util.Calendar.AM_PM) == 0) "AM" else "PM",
    )
}

@Composable
private fun TimeDetail() {
    val host = LocalSettingsHost.current
    val spec by host.graph.themes.spec.collectAsStateWithLifecycle()
    Text(DateFormat.getDateInstance(DateFormat.FULL).format(Date()), style = strong(14, FontWeight.Medium))
    SettingFact("Time zone", TimeZone.getDefault().getDisplayName(false, TimeZone.LONG))
    ChoiceControl("time.clock", "Wii-S clock")
    SettingButton("Date, time & time zone…", onClick = { host.android(AndroidScreen.DateTime) }, handsOff = true)
}

// ---- Wii-S ------------------------------------------------------------------------------------

@Composable
private fun ThemeLead() {
    val graph = LocalSettingsHost.current.graph
    val theme by graph.themes.theme.collectAsStateWithLifecycle()
    BigValue(theme.title, if (graph.themes.isImported) "imported" else "built in")
}

@Composable
private fun ThemeDetail() {
    val host = LocalSettingsHost.current
    val graph = host.graph
    val theme by graph.themes.theme.collectAsStateWithLifecycle()
    val fonts by graph.fonts.status.collectAsStateWithLifecycle()
    SettingFact("Font", listOf(theme.type.displayFont, theme.type.bodyFont).distinct().joinToString(" and "))
    // A font that could not be had is said, not silently replaced.
    if (fontFailed(fonts)) Note(fonts)
    ChoiceControl("theme.appearance", "Appearance")
    SettingButton("Import a theme file…", onClick = { host.command(SettingsCommand.PickFile("theme")) }, primary = true)
    if (graph.themes.isImported) SettingButton("Use the built-in theme", onClick = { host.popup(SettingsPopup.Confirm("theme.builtIn")) })
}

/** Whether FontRepository's status says a family could not be had. */
internal fun fontFailed(status: String): Boolean = "couldn't download" in status || "not found on Google Fonts" in status

@Composable
private fun ClockDetail() {
    val graph = LocalSettingsHost.current.graph
    val spec by graph.themes.spec.collectAsStateWithLifecycle()
    SettingSwitch("Button hints", spec.hints.show, onChange = { on -> graph.themes.setLook { it.copy(hints = on) } })
    ChoiceControl("motion.level", "Motion")
    ChoiceControl("launch.anim", "Launch animation")
    Note("Separate from Motion. Short skips the unboxing.")
    SettingSwitch("Show the date", spec.header.showDate, onChange = { on -> graph.themes.setLook { it.copy(showDate = on) } })
    Note("12- or 24-hour is in My Thor › Date & time.")
}

@Composable
private fun MenuSoundsLead() {
    val custom by LocalSettingsHost.current.graph.sounds.custom.collectAsStateWithLifecycle()
    // With any sound of your own, "from the theme" would not be true.
    BigValue("${SOUND_EVENTS.size} sounds", "from the theme".takeIf { custom.isEmpty() })
}

@Composable
private fun MenuSoundsDetail() {
    val host = LocalSettingsHost.current
    val graph = host.graph
    val theme by graph.themes.theme.collectAsStateWithLifecycle()
    val muted by graph.sounds.muted.collectAsStateWithLifecycle()
    val forceOn by graph.sounds.forceOn.collectAsStateWithLifecycle()
    val on = graph.sounds.menuSoundsOn(theme.sounds.enabled, muted, forceOn)
    SettingSwitch("Menu sounds", on, onChange = { graph.sounds.setMenuSounds(it) })
    if (!theme.sounds.enabled) Note(if (on) "This theme has sounds off; they play anyway on this Thor." else "This theme has sounds off. Turn them on here to hear them anyway.")
    SettingButton("Choose sounds", onClick = { host.openPage("events") }, primary = true)
}

@Composable
private fun ArtLead() {
    val graph = LocalSettingsHost.current.graph
    val on by graph.artEnabledFlow.collectAsStateWithLifecycle()
    val status by graph.art.status.collectAsStateWithLifecycle()
    when {
        status.running -> BigValue("Fetching…", "${status.checked} of ${status.total}")
        status.total == 0 -> BigValue("No games yet")
        else -> BigValue("${status.found} of ${status.total}", if (status.total == 1) "game has art" else "games have art")
    }
    if (!on) Note("Off: covers already fetched are hidden too.")
}

@Composable
private fun ArtDetail() {
    val host = LocalSettingsHost.current
    val graph = host.graph
    val on by graph.artEnabledFlow.collectAsStateWithLifecycle()
    val status by graph.art.status.collectAsStateWithLifecycle()
    SettingSwitch("Box art", on, onChange = { graph.artEnabled = it; host.say("art", if (it) "Box art is on." else null) })
    status.lastError?.let { Note("Last problem: $it") }
    if (on) SettingButton("Fetch missing art now", onClick = { graph.art.prefetch(graph.currentGames(), force = true) }, primary = true)
    SettingButton("Sources", onClick = { host.openPage("sources") })
}

/** The widgets folder and what is in it; [list] is null while the folder is being read. */
private data class Widgets(val folder: android.net.Uri?, val list: List<app.wiis.launcher.home.HtmlWidgetEntry>?)

@Composable
private fun rememberWidgets(): Widgets {
    val graph = LocalSettingsHost.current.graph
    val context = LocalContext.current
    val folder by graph.widgetsFolderFlow.collectAsStateWithLifecycle()
    val found by produceState<List<app.wiis.launcher.home.HtmlWidgetEntry>?>(null, folder) {
        value = null
        value = folder?.let { f -> withContext(Dispatchers.IO) { runCatching { app.wiis.launcher.home.WidgetFolder(context.contentResolver, f).widgets() }.getOrDefault(emptyList()) } }
    }
    return Widgets(folder, found)
}

@Composable
private fun WidgetsLead(widgets: Widgets) {
    val n = widgets.list?.size
    when {
        widgets.folder == null -> BigValue("No folder yet")
        n == null -> BigValue("Looking…")
        n == 0 -> BigValue("No widgets yet")
        else -> BigValue(if (n == 1) "1 widget" else "$n widgets", "of your own")
    }
}

@Composable
private fun WidgetsDetail(widgets: Widgets) {
    val host = LocalSettingsHost.current
    val folder = widgets.folder
    if (folder != null) {
        SettingFact("Folder", folderName(folder) ?: "None")
        widgets.list?.takeIf { it.isNotEmpty() }?.let { list -> SettingFact("Widgets", list.joinToString { it.name }) }
    }
    SettingButton(if (folder == null) "Choose a folder…" else "Change folder…", onClick = { host.command(SettingsCommand.PickFolder("widgets")) }, primary = folder == null)
    if (folder != null) SettingButton("Remove folder", onClick = { host.popup(SettingsPopup.Confirm("widgets.removeFolder")) })
    Note("Your own widgets are web pages: each .html file, or folder with an index.html, is one.")
    Note("Add any widget below Home: Select › Add a tile here")
}

private data class GamesInfo(val folder: String?, val games: Int, val systems: Int, val truncated: Boolean, val unreadable: List<String> = emptyList(), val kept: Int = 0, val scanned: Boolean = true)

/** The line under Games folder when games are kept from folders that couldn't be read (Proposed). */
internal fun keptGamesLine(n: Int) = "$n game${if (n == 1) "" else "s"} kept from folders that couldn't be read"

/** Settings › Games folder, when the last scan couldn't read some folders (Proposed M2): up to three names, otherwise two and a count. */
internal fun unreadableNote(folders: List<String>): String {
    val quoted = folders.map { "\"$it\"" }
    val names = when {
        quoted.size <= 1 -> quoted.joinToString()
        quoted.size <= 3 -> quoted.dropLast(1).joinToString(", ") + " and " + quoted.last()
        else -> quoted.take(2).joinToString(", ") + " and ${quoted.size - 2} more"
    }
    return "Couldn't read $names, so some games may be missing. Try Look for new games again."
}

/** What the Games folder page shows; null until the saved library has been read. */
@Composable
private fun rememberGamesInfo(): GamesInfo? {
    val host = LocalSettingsHost.current
    val graph = host.graph
    val messages by host.session.messages.collectAsStateWithLifecycle()
    // Reloads whenever the library is saved (a scan, or Drop them), not only when a message comes.
    val saves by graph.libraryStore.saves.collectAsStateWithLifecycle()
    // And whenever the folder is changed, so the page always names the folder that is set, whether or not its scan saves anything.
    var root by remember { mutableStateOf(graph.prefs.getString(HomeViewModel.KEY_ROOT, null)) }
    DisposableEffect(graph) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { p, key -> if (key == HomeViewModel.KEY_ROOT) root = p.getString(key, null) }
        graph.prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { graph.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val info by produceState<GamesInfo?>(null, messages, saves, root) {
        value = withContext(Dispatchers.IO) {
            val lib = runCatching { graph.libraryStore.load() }.getOrNull()
            // A library saved for another folder says nothing about this one.
            val mine = lib?.takeIf { it.rootUri == root }
            GamesInfo(root?.let { folderName(android.net.Uri.parse(it)) }, mine?.games?.size ?: 0, mine?.games?.map { it.systemId }?.toSet()?.size ?: 0, mine?.truncated == true, mine?.unreadable.orEmpty(), mine?.keptIds?.size ?: 0, scanned = mine != null)
        }
    }
    return info
}

@Composable
private fun GamesLead(info: GamesInfo) {
    val session = LocalSettingsHost.current.session
    val messages by session.messages.collectAsStateWithLifecycle()
    val busy by session.busy.collectAsStateWithLifecycle()
    val nothingNew by session.nothingNew.collectAsStateWithLifecycle()
    when {
        info.folder == null -> BigValue("No folder yet")
        "games" in busy || messages["games"] == HomeViewModel.LOOKING_MESSAGE -> BigValue("Looking…")
        !info.scanned -> BigValue("Not scanned yet")
        else -> BigValue(
            if (info.games == 1) "1 game" else "${info.games} games",
            if (nothingNew) "nothing new" else "on ${if (info.systems == 1) "1 console" else "${info.systems} consoles"}",
        )
    }
}

@Composable
private fun GamesDetail(info: GamesInfo?) {
    val host = LocalSettingsHost.current
    val graph = host.graph
    // "nothing new" is said until the page is left.
    DisposableEffect(Unit) {
        host.session.nothingNew.value = false
        onDispose { host.session.nothingNew.value = false }
    }
    info?.let { (folder, _, _, truncated, unreadable, kept) ->
        if (folder != null) SettingFact("Folder", folder)
        if (folder != null && unreadable.isNotEmpty()) Note(unreadableNote(unreadable))
        else if (folder != null && truncated) Note("The folder is very big, so some games may be missing. Pick a folder closer to your games.")
        if (folder != null && kept > 0) Note(keptGamesLine(kept))
    }
    // Drop them removes the button that has focus: once the kept games are gone, focus goes to Look for new games.
    val look = remember { FocusRequester() }
    var dropAsked by remember { mutableStateOf(false) }
    val kept = info?.kept
    LaunchedEffect(kept) { if (dropAsked && kept == 0) { dropAsked = false; look.requestFocus() } }
    SettingButton(if (info?.folder == null) "Choose a folder…" else "Change folder…", onClick = { host.command(SettingsCommand.PickFolder("roms")) }, primary = info?.folder == null)
    // Said before it is asked for: a scan that ends at once takes the message down again, never before it is up.
    if (info?.folder != null) SettingButton("Look for new games", onClick = { host.say("games", HomeViewModel.LOOKING_MESSAGE); graph.shared.requestRescan() }, modifier = Modifier.focusRequester(look), primary = true)
    if (info?.folder != null && (kept ?: 0) > 0) SettingButton("Drop them", onClick = { dropAsked = true; host.popup(SettingsPopup.Confirm("games.dropKept")) })
}

@Composable
private fun BottomLead() {
    val graph = LocalSettingsHost.current.graph
    val shown by graph.bottomShown.collectAsStateWithLifecycle()
    val companion by graph.shared.companion.collectAsStateWithLifecycle()
    BigValue(if (!shown) "Off" else if (companion != null) "Showing" else "Not showing")
}

@Composable
private fun BottomDetail() {
    val host = LocalSettingsHost.current
    val graph = host.graph
    val context = LocalContext.current
    val shown by graph.bottomShown.collectAsStateWithLifecycle()
    val method by graph.bottomMethod.collectAsStateWithLifecycle()
    SettingSwitch("Show the bottom screen", shown, onChange = {
        graph.setBottomShown(it, from = context)
        host.say("bottom", if (it) "The bottom screen is on." else "The bottom screen goes off the next time Wii-S starts.")
    })
    ChoiceControl("bottom.method", "Drawn by")
    if (method == "app") SettingButton("Re-place it", onClick = { graph.companionPlacer.ensurePlaced(force = true, from = context); host.say("bottom", "Placed again.") })
}

@Composable
private fun HomeAppLead() {
    val access by LocalSettingsHost.current.controls.access.collectAsStateWithLifecycle()
    if (access.home) BigValue("Wii-S", "is the home app")
    else {
        BigValue("Another app", "is the home app now")
        Note("Wii-S opens when you press Home once it is Android's home app.")
    }
}

@Composable
private fun HomeAppDetail() {
    val host = LocalSettingsHost.current
    val access by host.controls.access.collectAsStateWithLifecycle()
    if (!access.home) SettingButton("Make Wii-S the home app", onClick = { host.android(AndroidScreen.HomeRole) }, primary = true, handsOff = true)
    else Note("To use another home app, choose it in Android's settings.")
}

// ---- Accounts & help --------------------------------------------------------------------------

@Composable
private fun AchievementsLead() {
    val host = LocalSettingsHost.current
    val messages by host.session.messages.collectAsStateWithLifecycle()
    val creds = androidx.compose.runtime.remember(messages) { host.graph.raCredentials }
    if (creds != null) BigValue(creds.user, "signed in") else BigValue("Signed out")
}

@Composable
private fun AchievementsDetail() {
    val host = LocalSettingsHost.current
    val graph = host.graph
    val messages by host.session.messages.collectAsStateWithLifecycle()
    val creds = androidx.compose.runtime.remember(messages) { graph.raCredentials }
    if (creds != null) {
        SettingButton("Sign out", onClick = { host.popup(SettingsPopup.Confirm("ra.signOut")) })
    } else {
        Note("Sign in with your username and Web API key (retroachievements.org › Settings › Keys). The key stays on this Thor and only goes to retroachievements.org.")
        SettingButton("Sign in", onClick = { host.askText("ra.user", "Username", masked = false, action = "Next") }, primary = true)
        SettingButton("Get your key", onClick = { host.command(SettingsCommand.OpenUrl("https://retroachievements.org/settings")) }, handsOff = true)
    }
}

@Composable
private fun ReportDetail() {
    val host = LocalSettingsHost.current
    Note("Displays and how the bottom screen is placed, smoothness, the theme, box art, emulators and your library (folder and counts, no file names). Nothing is sent until you share it.")
    SettingButton("Create the report", onClick = { host.session.report.value = null; host.say("report", null); host.openPage("report") }, primary = true)
}

@Composable
private fun AboutDetail() {
    val host = LocalSettingsHost.current
    val d = host.controls.device
    SettingFact("Android", d.android)
    if (d.securityPatch.isNotEmpty()) SettingFact("Security patch", regionalDay(d.securityPatch))
    d.chip?.let { SettingFact("Chip", it) }
    if (d.memoryBytes > 0) SettingFact("Memory", formatBytes(d.memoryBytes))
    val update = androidx.compose.runtime.remember(host.controls) { host.controls.androidScreen(AndroidScreen.SystemUpdate) != null }
    if (update) SettingButton("System update…", onClick = { host.android(AndroidScreen.SystemUpdate) }, handsOff = true)
}

@Composable
private fun AndroidDetail() {
    val host = LocalSettingsHost.current
    Note("Language, accounts, apps, security and the rest.")
    SettingButton("Open Android settings", onClick = { host.android(AndroidScreen.Settings) }, primary = true, handsOff = true)
}

