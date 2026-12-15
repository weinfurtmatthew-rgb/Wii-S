package app.wiis.system.controls

import android.content.Context
import android.content.Intent
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The real device behind [SystemControls].
 *
 * SKELETON: the contract compiles against this; the system-layer work fills it in (Wi-Fi,
 * Bluetooth, screen, sound, battery, storage, controllers, device facts, hand-offs).
 */
class AndroidSystemControls(context: Context, @Suppress("unused") private val scope: CoroutineScope) : SystemControls {
    private val app = context.applicationContext

    private val _wifi = MutableStateFlow(WifiState())
    override val wifi: StateFlow<WifiState> = _wifi.asStateFlow()
    private val _wifiScan = MutableStateFlow(WifiScan())
    override val wifiScan: StateFlow<WifiScan> = _wifiScan.asStateFlow()
    private val _bluetooth = MutableStateFlow(BluetoothState())
    override val bluetooth: StateFlow<BluetoothState> = _bluetooth.asStateFlow()
    private val _screen = MutableStateFlow(ScreenState())
    override val screen: StateFlow<ScreenState> = _screen.asStateFlow()
    private val _sound = MutableStateFlow(SoundState())
    override val sound: StateFlow<SoundState> = _sound.asStateFlow()
    private val _power = MutableStateFlow(PowerState())
    override val power: StateFlow<PowerState> = _power.asStateFlow()
    private val _storage = MutableStateFlow(StorageState())
    override val storage: StateFlow<StorageState> = _storage.asStateFlow()
    private val _controllers = MutableStateFlow<List<Controller>>(emptyList())
    override val controllers: StateFlow<List<Controller>> = _controllers.asStateFlow()
    private val _access = MutableStateFlow(Access())
    override val access: StateFlow<Access> = _access.asStateFlow()
    override val device: DeviceInfo = DeviceInfo()

    override fun start() = Unit
    override fun stop() = Unit
    override fun refresh() = Unit
    override fun scanWifi(): Boolean = false
    override fun joinWifiIntent(network: WifiNetwork, password: String?): Intent? = null
    override fun startDiscovery(): Boolean = false
    override fun stopDiscovery() = Unit
    override fun pair(address: String): Boolean = false
    override fun bluetoothOnIntent(): Intent = Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)
    override fun setBrightness(position: Float): Boolean = false
    override fun setAutoBrightness(on: Boolean): Boolean = false
    override fun setScreenTimeout(millis: Long): Boolean = false
    override fun setVolume(level: Int) = Unit
    override fun rumble(controllerId: Int): Boolean = false
    override fun refreshStorage() = Unit
    override fun androidScreen(screen: AndroidScreen): Intent? = Intent(Settings.ACTION_SETTINGS).takeIf { app.packageManager != null }
    override val nearbyPermissions: List<String> = emptyList()
}
