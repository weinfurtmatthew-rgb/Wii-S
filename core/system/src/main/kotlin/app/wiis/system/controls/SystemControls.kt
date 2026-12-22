package app.wiis.system.controls

import android.content.Intent
import kotlinx.coroutines.flow.StateFlow

/**
 * What Settings can see and change on the device: Wi-Fi, Bluetooth, the screen, sound, battery,
 * storage, controllers and facts about the device. Both screens read the same instance (one per
 * process, in AppGraph), so the top screen's Settings, the bottom screen's twin and the quick
 * panels always agree.
 *
 * Android limits what an app may do (see docs/BLUEPRINT.md, 0.7.0): where Wii-S can't change a
 * thing itself it returns an [Intent] for Android's own panel or screen, and the caller starts it
 * from the top-screen activity. Nothing here needs an Activity.
 *
 * Cheap state (battery, volume, screen, Wi-Fi status) is kept fresh while [start]ed; scanning
 * and Bluetooth discovery run only when asked and stop on their own.
 */
interface SystemControls {
    val wifi: StateFlow<WifiState>
    val wifiScan: StateFlow<WifiScan>
    val bluetooth: StateFlow<BluetoothState>
    val screen: StateFlow<ScreenState>
    val sound: StateFlow<SoundState>
    val power: StateFlow<PowerState>
    val storage: StateFlow<StorageState>
    val controllers: StateFlow<List<Controller>>
    val device: DeviceInfo
    val access: StateFlow<Access>

    /** Settings or a quick panel is showing: listen for changes. Calls nest; [stop] as often. */
    fun start()
    fun stop()

    /** Re-read everything (coming back from an Android screen, or a permission answer). */
    fun refresh()

    /** Ask Android for a fresh list of networks. False when it can't (see [WifiScan.blocked]). */
    fun scanWifi(): Boolean

    /**
     * Android's "Save this network?" sheet for [network] with [password] (null for open ones):
     * Android saves it as if it was added in its own settings and joins it. Null when this
     * Android can't (then [androidScreen] (WifiPanel) is the way).
     */
    fun joinWifiIntent(network: WifiNetwork, password: String?): Intent?

    /** Look for Bluetooth devices nearby for about 12 s; results arrive in [bluetooth]. */
    fun startDiscovery(): Boolean
    fun stopDiscovery()

    /** Pair with a device [startDiscovery] found; Android shows its own pairing confirmation. */
    fun pair(address: String): Boolean

    /** Android's "turn on Bluetooth?" dialog. (Apps can't turn it off: that's [AndroidScreen.Bluetooth].) */
    fun bluetoothOnIntent(): Intent

    /** Brightness as the slider shows it, 0..1 (Android's own curve). False without [Access.writeSettings]. */
    fun setBrightness(position: Float): Boolean
    fun setAutoBrightness(on: Boolean): Boolean
    fun setScreenTimeout(millis: Long): Boolean

    /** Media volume in Android's steps, 0..[SoundState.max]. */
    fun setVolume(level: Int)

    /** A short rumble on a controller that can, to tell which one it is. */
    fun rumble(controllerId: Int): Boolean

    /** Re-measure storage (it isn't watched). */
    fun refreshStorage()

    /** An Android screen or panel, or null when this device has none. Start it from the top screen. */
    fun androidScreen(screen: AndroidScreen): Intent?

    /** Runtime permissions for Wi-Fi networks and Bluetooth devices ("Nearby devices"). */
    val nearbyPermissions: List<String>
}

// ---- Wi-Fi ----

data class WifiState(
    /** Null: no Wi-Fi on this device. */
    val enabled: Boolean? = null,
    val airplane: Boolean = false,
    val connection: WifiConnection? = null,
)

data class WifiConnection(
    /** Null when Android hides the name (Wii-S hasn't been allowed to see nearby devices). */
    val ssid: String?,
    /** 0..4 bars. */
    val bars: Int,
    /** True once Android has checked the internet works through it. */
    val internet: Boolean,
    val linkMbps: Int? = null,
    val band: WifiBand? = null,
    val ip: String? = null,
)

enum class WifiBand(val label: String) { Ghz24("2.4 GHz"), Ghz5("5 GHz"), Ghz6("6 GHz") }

enum class WifiSecurity { Open, Personal, Wpa3, Enterprise, Other }

data class WifiNetwork(
    val ssid: String,
    val bars: Int,
    val security: WifiSecurity,
    val band: WifiBand?,
    val connected: Boolean = false,
)

data class WifiScan(
    /** One entry per name, strongest first, the connected one at the top. */
    val networks: List<WifiNetwork> = emptyList(),
    val scanning: Boolean = false,
    /** Why there's no list: null when there is one (or none in range). */
    val blocked: ScanBlock? = null,
    /** When the list was last refreshed (System.currentTimeMillis), 0 never. */
    val updatedAt: Long = 0,
)

enum class ScanBlock { WifiOff, NeedsPermission, LocationOff, TooSoon }

// ---- Bluetooth ----

data class BluetoothState(
    val available: Boolean = false,
    val on: Boolean = false,
    /** Turning on or off right now. */
    val changing: Boolean = false,
    /** Paired devices, connected first. Empty without [Access.nearby]. */
    val paired: List<BtDevice> = emptyList(),
    /** Found by [SystemControls.startDiscovery] and not paired, strongest first. */
    val found: List<BtDevice> = emptyList(),
    val discovering: Boolean = false,
)

data class BtDevice(
    val address: String,
    val name: String,
    val kind: BtKind,
    val connected: Boolean = false,
    /** Percent, when the device reports it. */
    val battery: Int? = null,
    val pairing: Boolean = false,
)

enum class BtKind { Controller, Headphones, Speaker, Keyboard, Mouse, Phone, Computer, Watch, Other }

// ---- Screen and sound ----

data class ScreenState(
    /** 0..1 on Android's slider curve. */
    val brightness: Float = 0.5f,
    val auto: Boolean = false,
    val timeoutMillis: Long = 60_000,
)

data class SoundState(
    val volume: Int = 0,
    val max: Int = 15,
    /** The device's volume is set to silent or vibrate (only media is shown here). */
    val muted: Boolean = false,
)

// ---- Battery ----

data class PowerState(
    val percent: Int? = null,
    val charging: Boolean = false,
    val plug: Plug? = null,
    val temperatureC: Float? = null,
    val health: BatteryHealth = BatteryHealth.Unknown,
    val saver: Boolean = false,
    /** Android's estimate while charging, when it has one. */
    val fullInMinutes: Int? = null,
)

enum class Plug { Charger, Usb, Wireless, Dock }

enum class BatteryHealth { Good, Overheat, Cold, Dead, OverVoltage, Failure, Unknown }

// ---- Storage ----

data class StorageState(
    val volumes: List<StorageSpace> = emptyList(),
    val measuring: Boolean = false,
)

data class StorageSpace(
    val name: String,
    val removable: Boolean,
    val totalBytes: Long,
    val freeBytes: Long,
)

// ---- Controllers ----

data class Controller(
    val id: Int,
    val name: String,
    /** The Thor's own controls (not Bluetooth or USB). */
    val builtIn: Boolean,
    val battery: Int? = null,
    val charging: Boolean = false,
    val canRumble: Boolean = false,
)

// ---- The device ----

data class DeviceInfo(
    val manufacturer: String = "",
    val model: String = "",
    val android: String = "",
    val sdk: Int = 0,
    val securityPatch: String = "",
    val build: String = "",
    val kernel: String = "",
    val chip: String? = null,
    val memoryBytes: Long = 0,
)

/** What Wii-S has been allowed to do. */
data class Access(
    /** "Nearby devices": Wi-Fi network names and Bluetooth devices. */
    val nearby: Boolean = false,
    /** "Modify system settings": brightness and screen timeout. */
    val writeSettings: Boolean = false,
    /** Wii-S is Android's home app. */
    val home: Boolean = false,
    /** Wii-S's accessibility service (the controller Home button) is switched on in Android. */
    val homeButton: Boolean = false,
)

/** Android screens and panels Settings hands off to. */
enum class AndroidScreen {
    /** The Wi-Fi panel that slides over Wii-S: on/off and its own list. */
    WifiPanel,
    /** The Internet panel: Wi-Fi, airplane mode. */
    InternetPanel,
    VolumePanel,
    Wifi,
    Bluetooth,
    Airplane,
    Display,
    Sound,
    Battery,
    BatterySaver,
    Storage,
    DateTime,
    Language,
    /** "Modify system settings" for Wii-S. */
    WriteSettings,
    /** Wii-S's app info (permissions answered "don't ask again" are changed there). */
    AppDetails,
    /** Android's choice of home app (when the role request isn't offered). */
    HomeApp,
    /** The role request: "Set Wii-S as your default home app?". */
    HomeRole,
    /** Android's Accessibility settings (the list; a service's own page needs a system permission). */
    Accessibility,
    /** The handheld's own settings (performance, fan, controller style), when installed. */
    Handheld,
    SystemUpdate,
    Settings,
}
