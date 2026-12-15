package app.wiis.system.controls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Parcelable
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.Inet4Address

/**
 * Wi-Fi status, scans and the "Save this network?" hand-off.
 *
 * **Permissions (Android 13, targetSdk ≥ 33), as the platform enforces them.** `NEARBY_WIFI_DEVICES`
 * (declared `neverForLocation`) only covers the peer-to-peer, hotspot and Wi-Fi Aware APIs.
 * `WifiManager.startScan()`, `getScanResults()` and an unredacted SSID in [WifiInfo] still go through
 * `WifiPermissionsUtil.enforceCanAccessScanResults`, which needs `ACCESS_FINE_LOCATION` **and**
 * location turned on (Android 13's own docs list getScanResults/startScan as still needing fine
 * location). So:
 * - `ACCESS_FINE_LOCATION` (with `ACCESS_COARSE_LOCATION`, which Android 12+ requires in the same
 *   request) is part of [AndroidSystemControls.nearbyPermissions]; "Approximate" is not enough.
 * - Without it, [WifiScan.blocked] is [ScanBlock.NeedsPermission] and [WifiConnection.ssid] is null.
 * - With it but location off, [ScanBlock.LocationOff] and, again, no SSID.
 * - `startScan()` is throttled to 4 calls per 2 minutes for a foreground app; when it refuses, the
 *   last list stays and [ScanBlock.TooSoon] says why it didn't refresh.
 * - Apps can't turn Wi-Fi on or off, or join a saved network directly: those are Android's panel.
 */
internal class WifiControl(
    private val app: Context,
    private val scope: CoroutineScope,
    private val hasLocationPermission: () -> Boolean,
) {
    private val hasWifi = app.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)
    private val wifiManager: WifiManager? = if (hasWifi) app.getSystemService(WifiManager::class.java) else null
    private val connectivity: ConnectivityManager? = app.getSystemService(ConnectivityManager::class.java)
    private val locationManager: LocationManager? = app.getSystemService(LocationManager::class.java)

    val state = MutableStateFlow(WifiState())
    val scan = MutableStateFlow(WifiScan())

    private val lock = Any()
    private val tracked = LinkedHashMap<Network, Tracked>()
    private var lastEntries: List<ScanEntry> = emptyList()
    @Volatile private var enhancedOpen: Set<String> = emptySet()
    private var scanTimeout: Job? = null
    private var callbackRegistered = false
    private var receiverRegistered = false

    private class Tracked(val caps: NetworkCapabilities?, val link: LinkProperties?)

    private val callback = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            synchronized(lock) { tracked[network] = Tracked(caps, tracked[network]?.link) }
            publishConnection()
        }

        override fun onLinkPropertiesChanged(network: Network, link: LinkProperties) {
            synchronized(lock) { tracked[network] = Tracked(tracked[network]?.caps, link) }
            publishConnection()
        }

        override fun onLost(network: Network) {
            synchronized(lock) { tracked.remove(network) }
            publishConnection()
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiManager.WIFI_STATE_CHANGED_ACTION, Intent.ACTION_AIRPLANE_MODE_CHANGED -> readState()
                WifiManager.SCAN_RESULTS_AVAILABLE_ACTION -> {
                    scanTimeout?.cancel()
                    val fresh = intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)
                    scan.update { it.copy(scanning = false, blocked = if (fresh && it.blocked == ScanBlock.TooSoon) null else it.blocked) }
                    readResults()
                }
                LocationManager.MODE_CHANGED_ACTION -> {
                    val blocked = scan.value.blocked
                    if (blocked == ScanBlock.LocationOff || blocked == ScanBlock.NeedsPermission) readResults()
                    reRegisterCallback() // the SSID's redaction depends on location being on
                }
            }
        }
    }

    fun readState() {
        val wm = wifiManager
        val enabled = wm?.let { runCatching { it.isWifiEnabled }.getOrNull() }
        val airplane = runCatching { Settings.Global.getInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0 }
            .getOrDefault(false)
        state.update { it.copy(enabled = enabled, airplane = airplane, connection = if (enabled == false) null else it.connection) }
        if (enabled == false) {
            scanTimeout?.cancel()
            scan.update { it.copy(networks = emptyList(), scanning = false, blocked = ScanBlock.WifiOff) }
        } else if (enabled == true && scan.value.blocked == ScanBlock.WifiOff) {
            scan.update { it.copy(blocked = null) }
        }
    }

    fun register() {
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
                addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
                addAction(LocationManager.MODE_CHANGED_ACTION)
            }
            // System broadcasts only; exported so ones sent by system modules aren't filtered out.
            runCatching { ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_EXPORTED) }
                .onSuccess { receiverRegistered = true }
        }
        registerCallback()
        readState()
        readResults()
    }

    fun unregister() {
        if (receiverRegistered) runCatching { app.unregisterReceiver(receiver) }
        receiverRegistered = false
        unregisterCallback()
        scanTimeout?.cancel()
        scan.update { it.copy(scanning = false) }
    }

    /** After a permission answer: callbacks only carry the SSID once re-registered. */
    fun refresh(started: Boolean) {
        readState()
        if (started) reRegisterCallback()
        readResults()
    }

    private fun registerCallback() {
        if (callbackRegistered) return
        val cm = connectivity ?: return
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        runCatching { cm.registerNetworkCallback(request, callback) }.onSuccess { callbackRegistered = true }
    }

    private fun unregisterCallback() {
        if (!callbackRegistered) return
        runCatching { connectivity?.unregisterNetworkCallback(callback) }
        callbackRegistered = false
        synchronized(lock) { tracked.clear() }
    }

    private fun reRegisterCallback() {
        if (!callbackRegistered) return
        unregisterCallback()
        registerCallback()
    }

    private fun publishConnection() {
        val current = synchronized(lock) {
            tracked.values.filter { it.caps != null }
                .maxByOrNull { if (it.caps!!.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) 1 else 0 }
        }
        val connection = current?.caps?.let { caps ->
            val info = caps.transportInfo as? WifiInfo
            WifiConnection(
                ssid = WifiLogic.cleanSsid(info?.ssid),
                bars = info?.let { barsFor(it.rssi) } ?: 0,
                internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                linkMbps = info?.linkSpeed?.takeIf { it > 0 },
                band = info?.let { WifiLogic.band(it.frequency) },
                ip = current.link?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress,
            )
        }
        state.update { it.copy(connection = connection) }
        regroup()
    }

    private fun barsFor(rssi: Int): Int {
        val wm = wifiManager ?: return 0
        return runCatching { WifiLogic.bars(wm.calculateSignalLevel(rssi), wm.maxSignalLevel) }.getOrDefault(0)
    }

    private fun locationOn(): Boolean = runCatching { locationManager?.isLocationEnabled }.getOrNull() ?: true

    /** Why scan results can't be read right now, or null when they can. */
    private fun blockReason(): ScanBlock? {
        val wm = wifiManager ?: return ScanBlock.WifiOff
        return when {
            runCatching { wm.isWifiEnabled }.getOrDefault(false).not() -> ScanBlock.WifiOff
            !hasLocationPermission() -> ScanBlock.NeedsPermission
            !locationOn() -> ScanBlock.LocationOff
            else -> null
        }
    }

    fun startScan(): Boolean {
        val wm = wifiManager
        val block = blockReason()
        if (wm == null || block != null) {
            scan.update { it.copy(scanning = false, blocked = block ?: ScanBlock.WifiOff, networks = emptyList()) }
            return false
        }
        readResults() // what Android already has, right away
        @Suppress("DEPRECATION") // still the only way to ask for a fresh scan; throttled by Android
        val started = runCatching { wm.startScan() }.getOrDefault(false)
        if (!started) {
            scan.update { it.copy(scanning = false, blocked = ScanBlock.TooSoon) }
            return false
        }
        scan.update { it.copy(scanning = true, blocked = null) }
        scanTimeout?.cancel()
        scanTimeout = scope.launch {
            delay(SCAN_TIMEOUT_MS)
            scan.update { it.copy(scanning = false) }
            readResults()
        }
        return true
    }

    /** Reads Android's latest scan results into [scan]. */
    fun readResults() {
        val wm = wifiManager ?: return
        val block = blockReason()
        if (block != null) {
            scan.update { it.copy(networks = emptyList(), scanning = false, blocked = block) }
            return
        }
        val results: List<ScanResult> = try {
            wm.scanResults.orEmpty()
        } catch (_: SecurityException) {
            scan.update { it.copy(networks = emptyList(), scanning = false, blocked = ScanBlock.NeedsPermission) }
            return
        } catch (_: RuntimeException) {
            return
        }
        val entries = results.map { r ->
            val types = runCatching { r.securityTypes }.getOrNull()
            @Suppress("DEPRECATION") // SSID is the plain (unquoted) name; getWifiSsid() quotes it
            ScanEntry(
                ssid = r.SSID,
                rssi = r.level,
                bars = barsFor(r.level),
                security = WifiLogic.securityFromTypes(types) ?: WifiLogic.securityFromCapabilities(r.capabilities),
                band = WifiLogic.band(r.frequency),
                enhancedOpen = WifiLogic.enhancedOpenFromTypes(types) ||
                    ((types == null || types.isEmpty()) && WifiLogic.enhancedOpenFromCapabilities(r.capabilities)),
            )
        }
        synchronized(lock) { lastEntries = entries }
        enhancedOpen = WifiLogic.enhancedOpenNames(entries)
        scan.update {
            it.copy(
                networks = WifiLogic.group(entries, state.value.connection?.ssid),
                blocked = if (it.blocked == ScanBlock.TooSoon) ScanBlock.TooSoon else null,
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    private fun regroup() {
        val entries = synchronized(lock) { lastEntries }
        if (entries.isEmpty()) return
        scan.update { it.copy(networks = WifiLogic.group(entries, state.value.connection?.ssid)) }
    }

    /**
     * Android's "Save this network?" sheet (Settings.ACTION_WIFI_ADD_NETWORKS). Start it with
     * startActivityForResult / an ActivityResultLauncher: Settings reads the calling app from it
     * and closes at once without one. Null for Enterprise/Other networks, a password Android would
     * reject ([isAcceptableWifiPassword]), or when the sheet doesn't exist.
     */
    fun joinIntent(network: WifiNetwork, password: String?): Intent? = runCatching {
        if (!WifiLogic.isValidPassword(network.security, password)) return@runCatching null
        val builder = WifiNetworkSuggestion.Builder().setSsid(network.ssid)
        when (network.security) {
            WifiSecurity.Open -> if (network.ssid in enhancedOpen) builder.setIsEnhancedOpen(true)
            WifiSecurity.Personal -> builder.setWpa2Passphrase(password!!)
            WifiSecurity.Wpa3 -> builder.setWpa3Passphrase(password!!)
            WifiSecurity.Enterprise, WifiSecurity.Other -> return@runCatching null
        }
        val suggestion = builder.build()
        Intent(Settings.ACTION_WIFI_ADD_NETWORKS)
            .putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf<Parcelable>(suggestion))
            .takeIf { app.resolves(it) }
    }.getOrNull()

    private companion object {
        const val SCAN_TIMEOUT_MS = 15_000L
    }
}
