package app.wiis.launcher.settings

import app.wiis.designsystem.title
import app.wiis.launcher.settings.controls.rememberSystemControls
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.launcher.BuildConfigInfo
import app.wiis.launcher.graph
import app.wiis.launcher.theme.DeviceLook
import app.wiis.launcher.ui.isDark
import app.wiis.system.controls.Access
import app.wiis.system.controls.BluetoothState
import app.wiis.system.controls.Controller
import app.wiis.system.controls.PowerState
import app.wiis.system.controls.ScreenState
import app.wiis.system.controls.SoundState
import app.wiis.system.controls.StorageState
import app.wiis.system.controls.WifiState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Everything the rows' grey values come from, read once per screen ([rememberSettingsValues]). */
data class SettingsValues(
    val wifi: WifiState = WifiState(),
    val bluetooth: BluetoothState = BluetoothState(),
    val controllers: List<Controller> = emptyList(),
    val screen: ScreenState = ScreenState(),
    val sound: SoundState = SoundState(),
    val power: PowerState = PowerState(),
    val storage: StorageState = StorageState(),
    val access: Access = Access(),
    /** The time as Wii-S shows it ("9:41"). */
    val time: String = "",
    val look: DeviceLook = DeviceLook(),
    /** The clock in 24-hour form, as it is now (after "Follow Android"). */
    val clock24: Boolean = false,
    val hints: Boolean = true,
    val motion: app.wiis.launcher.theme.MotionLevel = app.wiis.launcher.theme.MotionLevel.Normal,
    /** Launch animation as it works now (the choice, else On unless Android removes animations). */
    val launch: app.wiis.launcher.launch.LaunchSetting = app.wiis.launcher.launch.LaunchSetting.On,
    val themeName: String = "",
    val dark: Boolean = false,
    val menuSounds: Boolean = true,
    val artOn: Boolean = true,
    val artSources: Int = 0,
    val widgetsFolder: String? = null,
    val romFolder: String? = null,
    val bottomShown: Boolean = true,
    val raUser: String? = null,
    val version: String = "",
)

/** Each row's grey value at the right of its title; null when it has none. */
fun rowValue(rowId: String, v: SettingsValues): String? = when (rowId) {
    "wifi" -> when {
        v.wifi.airplane -> "Airplane mode"
        v.wifi.enabled == null -> "Not available"
        v.wifi.enabled == false -> "Off"
        v.wifi.connection == null -> "Not connected"
        else -> v.wifi.connection?.ssid ?: "Name hidden"
    }
    "bluetooth" -> when {
        !v.bluetooth.available -> "Not available"
        !v.bluetooth.on -> "Off"
        else -> v.bluetooth.paired.count { it.connected }.let { if (it == 0) "On" else "On · $it connected" }
    }
    "controllers" -> controllersValue(v.controllers)
    "screen" -> if (v.screen.auto) "Auto" else percent(v.screen.brightness)
    "sound" -> if (v.sound.max <= 0) null else percent(v.sound.volume.toFloat() / v.sound.max)
    "battery" -> v.power.percent?.let { "$it%" + if (v.power.charging) " · Charging" else "" }
    "storage" -> v.storage.volumes.firstOrNull { !it.removable }?.let { "${formatBytes(it.freeBytes)} free" }
    "time" -> listOf(v.time, if (v.clock24) "24-hour" else "12-hour").filter { it.isNotEmpty() }.joinToString(" · ")
    "theme" -> "${v.themeName} · ${if (v.dark) "Dark" else "Light"}"
    "clock" -> "Hints ${onOff(v.hints)}" + (if (v.motion != app.wiis.launcher.theme.MotionLevel.Normal) " · ${v.motion.title}" else "") +
        (if (v.launch != app.wiis.launcher.launch.LaunchSetting.On) " · Launch ${v.launch.title}" else "")
    "sounds" -> onOff(v.menuSounds).replaceFirstChar { it.uppercase() }
    "art" -> if (!v.artOn) "Off" else "On · ${v.artSources} source${if (v.artSources == 1) "" else "s"}"
    "widgets" -> v.widgetsFolder ?: "No folder"
    "games" -> v.romFolder ?: "No folder"
    "bottom" -> if (v.bottomShown) "On" else "Off"
    "homeapp" -> if (v.access.home) "Wii-S" else "Another app"
    "ra" -> v.raUser ?: "Signed out"
    "about" -> "Wii-S ${v.version}"
    else -> null
}

/** "Thor + 1": the built-in controls, then how many more. */
fun controllersValue(controllers: List<Controller>): String {
    if (controllers.isEmpty()) return "None"
    val builtIn = controllers.any { it.builtIn }
    val others = controllers.count { !it.builtIn }
    return when {
        builtIn && others == 0 -> "Thor"
        builtIn -> "Thor + $others"
        else -> "$others connected"
    }
}

private fun onOff(on: Boolean) = if (on) "on" else "off"

fun percent(value: Float): String = "${(value.coerceIn(0f, 1f) * 100).roundToInt()}%"

/** Bytes as people read them: "301 GB", "4.2 MB", "880 KB" (powers of 1024, like Android's storage screen). */
fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) { value /= 1024; unit++ }
    val text = if (value >= 100 || value == Math.floor(value)) value.roundToInt().toString() else String.format(Locale.US, "%.1f", value)
    return "$text ${units[unit]}"
}

/** The last segment of a folder Android gave us ("primary:Roms/Nintendo" → "Nintendo"). */
fun folderName(uri: android.net.Uri?): String? =
    uri?.lastPathSegment?.substringAfter(':')?.trimEnd('/')?.substringAfterLast('/')?.ifEmpty { "Internal storage" }

/** The time as Wii-S shows it on this device, updated on the minute. */
@Composable
fun rememberTimeText(clock24: Boolean): String {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000 - value % 60_000)
        }
    }
    return SimpleDateFormat(if (clock24) "H:mm" else "h:mm", Locale.getDefault()).format(Date(now))
}

@Composable
fun rememberSettingsValues(): SettingsValues {
    val context = LocalContext.current
    val graph = context.graph
    val controls = rememberSystemControls()
    val wifi by controls.wifi.collectAsStateWithLifecycle()
    val bluetooth by controls.bluetooth.collectAsStateWithLifecycle()
    val controllers by controls.controllers.collectAsStateWithLifecycle()
    val screen by controls.screen.collectAsStateWithLifecycle()
    val sound by controls.sound.collectAsStateWithLifecycle()
    val power by controls.power.collectAsStateWithLifecycle()
    val storage by controls.storage.collectAsStateWithLifecycle()
    val access by controls.access.collectAsStateWithLifecycle()
    val spec by graph.themes.spec.collectAsStateWithLifecycle()
    val look by graph.themes.look.collectAsStateWithLifecycle()
    val appearance by graph.appearance.collectAsStateWithLifecycle()
    val muted by graph.sounds.muted.collectAsStateWithLifecycle()
    val forceOn by graph.sounds.forceOn.collectAsStateWithLifecycle()
    val artOn by graph.artEnabledFlow.collectAsStateWithLifecycle()
    val widgets by graph.widgetsFolderFlow.collectAsStateWithLifecycle()
    val bottomShown by graph.bottomShown.collectAsStateWithLifecycle()
    val messages by graph.settingsSession.messages.collectAsStateWithLifecycle()
    // Values that aren't watched are read again whenever a message changes (after every action).
    val sources = listOfNotNull(graph.artFolder, if (graph.artLibretro) 1 else null, graph.steamGridKey).size
    val raUser = graph.raCredentials?.user
    val romFolder = produceState<String?>(null, messages) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            graph.prefs.getString(app.wiis.launcher.home.HomeViewModel.KEY_ROOT, null)?.let { folderName(android.net.Uri.parse(it)) }
        }
    }.value
    return SettingsValues(
        wifi = wifi, bluetooth = bluetooth, controllers = controllers, screen = screen, sound = sound, power = power,
        storage = storage, access = access,
        time = rememberTimeText(spec.header.clock24h),
        look = look,
        clock24 = spec.header.clock24h,
        hints = spec.hints.show,
        motion = graph.themes.motion.collectAsStateWithLifecycle().value,
        launch = app.wiis.launcher.launch.LaunchSetting.effective(graph.launchAnimation.collectAsStateWithLifecycle().value, graph.themes.systemAnimationsOff),
        themeName = spec.title,
        dark = isDark(appearance, spec.appearance, isSystemInDarkTheme()),
        menuSounds = graph.sounds.menuSoundsOn(spec.sounds.enabled, muted, forceOn),
        artOn = artOn,
        artSources = sources,
        widgetsFolder = folderName(widgets),
        romFolder = romFolder,
        bottomShown = bottomShown,
        raUser = raUser,
        version = BuildConfigInfo.versionName(context),
    )
}
