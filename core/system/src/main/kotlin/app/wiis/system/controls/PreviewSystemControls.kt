package app.wiis.system.controls

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * A pretend device for screenshot tests and the workbench's sample data: a Thor on home Wi-Fi with
 * a controller and earbuds paired. Every change only updates the state, so a test can drive it and
 * see the screens follow.
 */
class PreviewSystemControls(
    wifi: WifiState = WifiState(
        enabled = true,
        connection = WifiConnection("Home-5G", bars = 4, internet = true, linkMbps = 866, band = WifiBand.Ghz5, ip = "192.168.1.23"),
    ),
    networks: List<WifiNetwork> = SAMPLE_NETWORKS,
    bluetooth: BluetoothState = BluetoothState(
        available = true,
        on = true,
        paired = listOf(
            BtDevice("00:11:22:33:44:01", "8BitDo Ultimate 2", BtKind.Controller, connected = true, battery = 80),
            BtDevice("00:11:22:33:44:02", "Pixel Buds", BtKind.Headphones, connected = false),
        ),
    ),
    screen: ScreenState = ScreenState(brightness = 0.62f, auto = false, timeoutMillis = 120_000),
    sound: SoundState = SoundState(volume = 9, max = 15),
    power: PowerState = PowerState(percent = 76, charging = false, temperatureC = 31.5f, health = BatteryHealth.Good),
    storage: StorageState = StorageState(
        listOf(
            StorageSpace("Internal storage", removable = false, totalBytes = 512L shl 30, freeBytes = 301L shl 30),
            StorageSpace("SD card", removable = true, totalBytes = 1024L shl 30, freeBytes = 388L shl 30),
        ),
    ),
    controllers: List<Controller> = listOf(
        Controller(1, "Thor controls", builtIn = true, canRumble = true),
        Controller(7, "8BitDo Ultimate 2", builtIn = false, battery = 80, canRumble = true),
    ),
    override val device: DeviceInfo = DeviceInfo(
        manufacturer = "AYN", model = "Thor", android = "13", sdk = 33, securityPatch = "2025-09-05",
        build = "Thor_13.0_20251020", kernel = "5.15.123", chip = "Snapdragon 8 Gen 2", memoryBytes = 16L shl 30,
    ),
    access: Access = Access(nearby = true, writeSettings = true, home = true),
) : SystemControls {
    override val wifi = MutableStateFlow(wifi)
    override val wifiScan = MutableStateFlow(WifiScan(networks, updatedAt = 1L))
    override val bluetooth = MutableStateFlow(bluetooth)
    override val screen = MutableStateFlow(screen)
    override val sound = MutableStateFlow(sound)
    override val power = MutableStateFlow(power)
    override val storage = MutableStateFlow(storage)
    override val controllers = MutableStateFlow(controllers)
    override val access = MutableStateFlow(access)

    /** What was asked of Android, newest last (tests check hand-offs with it). */
    val requests = mutableListOf<String>()

    override fun start() = Unit
    override fun stop() = Unit
    override fun refresh() = Unit

    override fun scanWifi(): Boolean {
        requests += "scanWifi"
        return wifi.value.enabled == true
    }

    override fun joinWifiIntent(network: WifiNetwork, password: String?): Intent? {
        requests += "join:${network.ssid}"
        return Intent("app.wiis.preview.JOIN_WIFI").putExtra("ssid", network.ssid)
    }

    override fun startDiscovery(): Boolean {
        requests += "discover"
        bluetooth.update { it.copy(discovering = true, found = SAMPLE_FOUND) }
        return true
    }

    override fun stopDiscovery() = bluetooth.update { it.copy(discovering = false) }

    override fun pair(address: String): Boolean {
        requests += "pair:$address"
        bluetooth.update { s -> s.copy(found = s.found.map { if (it.address == address) it.copy(pairing = true) else it }) }
        return true
    }

    override fun bluetoothOnIntent(): Intent {
        requests += "bluetoothOn"
        return Intent("app.wiis.preview.BLUETOOTH_ON")
    }

    override fun setBrightness(position: Float): Boolean {
        if (!access.value.writeSettings) return false
        screen.update { it.copy(brightness = position.coerceIn(0f, 1f)) }
        return true
    }

    override fun setAutoBrightness(on: Boolean): Boolean {
        if (!access.value.writeSettings) return false
        screen.update { it.copy(auto = on) }
        return true
    }

    override fun setScreenTimeout(millis: Long): Boolean {
        if (!access.value.writeSettings) return false
        screen.update { it.copy(timeoutMillis = millis) }
        return true
    }

    override fun setVolume(level: Int) = sound.update { it.copy(volume = level.coerceIn(0, it.max)) }

    override fun rumble(controllerId: Int): Boolean {
        requests += "rumble:$controllerId"
        return controllers.value.any { it.id == controllerId && it.canRumble }
    }

    override fun refreshStorage() = Unit

    override fun androidScreen(screen: AndroidScreen): Intent? {
        requests += "android:${screen.name}"
        return Intent("app.wiis.preview.${screen.name}")
    }

    override val nearbyPermissions: List<String> = listOf("android.permission.NEARBY_WIFI_DEVICES", "android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_CONNECT")

    companion object {
        val SAMPLE_NETWORKS = listOf(
            WifiNetwork("Home-5G", 4, WifiSecurity.Personal, WifiBand.Ghz5, connected = true),
            WifiNetwork("Home-2.4", 3, WifiSecurity.Personal, WifiBand.Ghz24),
            WifiNetwork("Café Guest", 2, WifiSecurity.Open, WifiBand.Ghz24),
            WifiNetwork("NETGEAR-17", 2, WifiSecurity.Wpa3, WifiBand.Ghz5),
            WifiNetwork("Office", 1, WifiSecurity.Enterprise, WifiBand.Ghz5),
        )
        val SAMPLE_FOUND = listOf(
            BtDevice("00:11:22:33:44:10", "Xbox Wireless Controller", BtKind.Controller),
            BtDevice("00:11:22:33:44:11", "JBL Flip 6", BtKind.Speaker),
        )
    }
}
