package app.wiis.system.controls

import android.Manifest
import android.app.ActivityManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The real device behind [SystemControls], built from one small class per area ([WifiControl],
 * [BluetoothControl], [ScreenControl], [SoundControl], [PowerControl], [StorageControl],
 * [ControllersControl], [AndroidScreens]); each one's KDoc says what Android allows and what it needs.
 *
 * Cheap state is read once here; [start]/[stop] are reference-counted, and receivers, callbacks
 * and observers are registered on the first [start] and dropped on the last [stop]. Every flow is
 * a StateFlow updated from those callbacks; storage is measured on IO.
 *
 * Permissions, all declared in the app's manifest:
 * - [nearbyPermissions]: `NEARBY_WIFI_DEVICES` + `BLUETOOTH_SCAN` + `BLUETOOTH_CONNECT` (one
 *   "Nearby devices" dialog) and `ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION` (a second,
 *   "Location" dialog, "Precise" needed). Android 13 still gates Wi-Fi scan results and the
 *   connected network's name behind fine location and location being on; see [WifiControl].
 * - `WRITE_SETTINGS` ("Modify system settings", Android's page only): brightness, auto-brightness,
 *   screen timeout.
 * - `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` (normal): reading Wi-Fi and asking for scans.
 * - `VIBRATE` (normal): [rumble].
 */
class AndroidSystemControls(context: Context, private val scope: CoroutineScope) : SystemControls {
    private val app = context.applicationContext

    private val wifiControl = WifiControl(app, scope) { app.has(Manifest.permission.ACCESS_FINE_LOCATION) }
    private val bluetoothControl = BluetoothControl(app, scope)
    private val screenControl = ScreenControl(app)
    private val soundControl = SoundControl(app)
    private val powerControl = PowerControl(app)
    private val storageControl = StorageControl(app, scope)
    private val controllersControl = ControllersControl(app)
    private val screens = AndroidScreens(app)

    override val wifi: StateFlow<WifiState> = wifiControl.state.asStateFlow()
    override val wifiScan: StateFlow<WifiScan> = wifiControl.scan.asStateFlow()
    override val bluetooth: StateFlow<BluetoothState> = bluetoothControl.state.asStateFlow()
    override val screen: StateFlow<ScreenState> = screenControl.state.asStateFlow()
    override val sound: StateFlow<SoundState> = soundControl.state.asStateFlow()
    override val power: StateFlow<PowerState> = powerControl.state.asStateFlow()
    override val storage: StateFlow<StorageState> = storageControl.state.asStateFlow()
    override val controllers: StateFlow<List<Controller>> = controllersControl.state.asStateFlow()
    private val _access = MutableStateFlow(Access())
    override val access: StateFlow<Access> = _access.asStateFlow()
    override val device: DeviceInfo = readDevice()

    override val nearbyPermissions: List<String> = listOf(
        Manifest.permission.NEARBY_WIFI_DEVICES,
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    private val lock = Any()
    private var starts = 0

    init {
        readCheap()
    }

    override fun start() {
        synchronized(lock) {
            if (starts++ > 0) return
            readAccess()
            wifiControl.register()
            bluetoothControl.register()
            screenControl.register()
            soundControl.register()
            powerControl.register()
            controllersControl.register()
            if (storageControl.state.value.volumes.isEmpty()) storageControl.refresh()
        }
    }

    override fun stop() {
        synchronized(lock) {
            if (starts == 0) return
            if (--starts > 0) return
            wifiControl.unregister()
            bluetoothControl.unregister()
            screenControl.unregister()
            soundControl.unregister()
            powerControl.unregister()
            controllersControl.unregister()
        }
    }

    override fun refresh() {
        val started = synchronized(lock) { starts > 0 }
        readAccess()
        screens.reset()
        wifiControl.refresh(started)
        bluetoothControl.read()
        screenControl.read()
        soundControl.read()
        powerControl.read()
        controllersControl.read()
        storageControl.refresh()
    }

    private fun readCheap() {
        readAccess()
        runCatching { wifiControl.readState() }
        runCatching { bluetoothControl.read() }
        runCatching { screenControl.read() }
        runCatching { soundControl.read() }
        runCatching { powerControl.read() }
        runCatching { controllersControl.read() }
    }

    private fun readAccess() {
        _access.value = Access(
            nearby = nearbyPermissions.all { app.has(it) },
            writeSettings = screenControl.canWrite(),
            home = runCatching { app.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) }.getOrNull() ?: false,
            homeButton = runCatching { ownAccessibilityServiceOn() }.getOrDefault(false),
        )
    }

    /** One of this app's accessibility services is in Android's list of switched-on ones. */
    private fun ownAccessibilityServiceOn(): Boolean =
        Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':')
            .any { ComponentName.unflattenFromString(it)?.packageName == app.packageName }

    override fun scanWifi(): Boolean = wifiControl.startScan()
    override fun joinWifiIntent(network: WifiNetwork, password: String?): Intent? = wifiControl.joinIntent(network, password)
    override fun startDiscovery(): Boolean = bluetoothControl.startDiscovery()
    override fun stopDiscovery() = bluetoothControl.stopDiscovery()
    override fun pair(address: String): Boolean = bluetoothControl.pair(address)
    override fun bluetoothOnIntent(): Intent = bluetoothControl.onIntent()
    override fun setBrightness(position: Float): Boolean = screenControl.setBrightness(position)
    override fun setAutoBrightness(on: Boolean): Boolean = screenControl.setAuto(on)
    override fun setScreenTimeout(millis: Long): Boolean = screenControl.setTimeout(millis)
    override fun setVolume(level: Int) = soundControl.setVolume(level)
    override fun rumble(controllerId: Int): Boolean = controllersControl.rumble(controllerId)
    override fun refreshStorage() = storageControl.refresh()
    override fun androidScreen(screen: AndroidScreen): Intent? = screens.intent(screen)

    private fun readDevice(): DeviceInfo {
        val chip = listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL)
            .filter { it.isNotBlank() && !it.equals(Build.UNKNOWN, ignoreCase = true) }
            .joinToString(" ")
            .ifBlank { null }
        val memory = runCatching {
            val info = ActivityManager.MemoryInfo()
            app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
            info.totalMem
        }.getOrDefault(0L)
        return DeviceInfo(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            android = Build.VERSION.RELEASE.orEmpty(),
            sdk = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty(),
            build = Build.DISPLAY.orEmpty(),
            kernel = System.getProperty("os.version").orEmpty(),
            chip = chip,
            memoryBytes = memory,
        )
    }
}
