package app.wiis.system.controls

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.input.InputManager
import android.view.InputDevice
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * Bluetooth state, paired devices, discovery and pairing.
 *
 * **Permissions.** Adapter on/off needs none. Paired devices, their names, classes, connection
 * and battery, and [pair] need `BLUETOOTH_CONNECT`; without it [BluetoothState.paired] is empty.
 * Discovery needs `BLUETOOTH_SCAN` (declared `neverForLocation`, so no location is involved).
 *
 * **Limits.** Apps can't turn Bluetooth off (only ask to turn it on), connect, disconnect or forget
 * a device: those are Android's Bluetooth screen. "Connected" and battery have no public API on
 * Android 13, so they're pieced together from ACL broadcasts, the A2DP/headset profiles,
 * gamepads Android has as input devices (matched by name), and the hidden
 * `BluetoothDevice.isConnected()` / `getBatteryLevel()` when the platform lets an app call them.
 */
@SuppressLint("MissingPermission") // every call is behind has(...) or runCatching
internal class BluetoothControl(private val app: Context, private val scope: CoroutineScope) {
    private val adapter: BluetoothAdapter? = runCatching { app.getSystemService(BluetoothManager::class.java)?.adapter }.getOrNull()
    private val inputManager: InputManager? = app.getSystemService(InputManager::class.java)

    val state = MutableStateFlow(BluetoothState(available = adapter != null))

    private class Found(val device: BtDevice, val rssi: Int)

    private val aclConnected: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val batteries = ConcurrentHashMap<String, Int>()
    private val found = ConcurrentHashMap<String, Found>()
    private val pairing: MutableSet<String> = ConcurrentHashMap.newKeySet()
    @Volatile private var a2dp: BluetoothProfile? = null
    @Volatile private var headset: BluetoothProfile? = null
    private var registered = false

    /** Between register() and unregister(): a profile proxy that arrives after unregister() is closed again. */
    @Volatile private var active = false
    private var discoveryTimeout: Job? = null

    private val canConnect get() = app.has(Manifest.permission.BLUETOOTH_CONNECT)
    private val canScan get() = app.has(Manifest.permission.BLUETOOTH_SCAN)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onBroadcast(intent)
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (!active) {
                // unregister() ran before Android answered: nobody will close this proxy later.
                runCatching { adapter?.closeProfileProxy(profile, proxy) }
                return
            }
            when (profile) {
                BluetoothProfile.A2DP -> a2dp = proxy
                BluetoothProfile.HEADSET -> headset = proxy
            }
            read()
        }

        override fun onServiceDisconnected(profile: Int) {
            when (profile) {
                BluetoothProfile.A2DP -> a2dp = null
                BluetoothProfile.HEADSET -> headset = null
            }
        }
    }

    fun read() {
        val a = adapter ?: run {
            state.value = BluetoothState(available = false)
            return
        }
        val adapterState = runCatching { a.state }.getOrDefault(BluetoothAdapter.STATE_OFF)
        val on = adapterState == BluetoothAdapter.STATE_ON
        val discovering = on && discoveryTimeout?.isActive == true
        state.value = BluetoothState(
            available = true,
            on = on,
            changing = adapterState == BluetoothAdapter.STATE_TURNING_ON || adapterState == BluetoothAdapter.STATE_TURNING_OFF,
            paired = if (on && canConnect) paired(a) else emptyList(),
            found = if (on) foundList() else emptyList(),
            discovering = discovering,
        )
    }

    private fun paired(a: BluetoothAdapter): List<BtDevice> {
        val bonded = runCatching { a.bondedDevices.orEmpty().toList() }.getOrDefault(emptyList())
        if (bonded.isEmpty()) return emptyList()
        val profileConnected = buildSet {
            listOfNotNull(a2dp, headset).forEach { p ->
                runCatching { p.connectedDevices }.getOrNull()?.forEach { add(it.address) }
            }
        }
        val pads = externalGamepads()
        return BluetoothLogic.sortPaired(
            bonded.map { d ->
                val name = runCatching { d.alias ?: d.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: d.address
                val pad = pads[name]
                val connected = reflectConnected(d) ?: (d.address in aclConnected)
                BtDevice(
                    address = d.address,
                    name = name,
                    kind = BluetoothLogic.kind(runCatching { d.bluetoothClass?.deviceClass }.getOrNull(), name),
                    connected = connected || d.address in profileConnected || pad != null,
                    battery = BluetoothLogic.battery(batteries[d.address])
                        ?: BluetoothLogic.battery(reflectBattery(d))
                        ?: pad?.let(::inputBattery),
                )
            },
        )
    }

    private fun foundList(): List<BtDevice> =
        found.values.sortedByDescending { it.rssi }.map { f -> f.device.copy(pairing = f.device.address in pairing) }

    /** External gamepads Android sees, by name (Android 13 has no public link to their Bluetooth address). */
    private fun externalGamepads(): Map<String, InputDevice> {
        val im = inputManager ?: return emptyMap()
        return runCatching {
            im.inputDeviceIds.asList().mapNotNull { InputDevice.getDevice(it) }
                .filter { it.isExternal && !it.isVirtual && it.isGameController() }
                .associateBy { it.name }
        }.getOrDefault(emptyMap())
    }

    private fun inputBattery(device: InputDevice): Int? = runCatching {
        val battery = device.batteryState
        if (battery.isPresent && !battery.capacity.isNaN()) (battery.capacity * 100).toInt().coerceIn(0, 100) else null
    }.getOrNull()

    fun register() {
        val a = adapter ?: return
        active = true
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothDevice.ACTION_NAME_CHANGED)
                addAction(BluetoothDevice.ACTION_CLASS_CHANGED)
                addAction(ACTION_BATTERY_LEVEL_CHANGED)
            }
            // Sent by the Bluetooth app (not system_server): a not-exported receiver would miss them.
            // Only senders that hold BLUETOOTH_CONNECT (the Bluetooth app does) can reach it.
            runCatching { ContextCompat.registerReceiver(app, receiver, filter, Manifest.permission.BLUETOOTH_CONNECT, null, ContextCompat.RECEIVER_EXPORTED) }
                .onSuccess { registered = true }
            runCatching { a.getProfileProxy(app, profileListener, BluetoothProfile.A2DP) }
            runCatching { a.getProfileProxy(app, profileListener, BluetoothProfile.HEADSET) }
        }
        read()
    }

    fun unregister() {
        active = false
        stopDiscovery()
        if (registered) runCatching { app.unregisterReceiver(receiver) }
        registered = false
        a2dp?.let { p -> runCatching { adapter?.closeProfileProxy(BluetoothProfile.A2DP, p) } }
        headset?.let { p -> runCatching { adapter?.closeProfileProxy(BluetoothProfile.HEADSET, p) } }
        a2dp = null
        headset = null
    }

    private fun onBroadcast(intent: Intent) {
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        when (intent.action) {
            BluetoothAdapter.ACTION_STATE_CHANGED -> {
                val s = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (s != BluetoothAdapter.STATE_ON) {
                    found.clear()
                    aclConnected.clear()
                    discoveryTimeout?.cancel()
                    state.update { it.copy(discovering = false) }
                }
            }
            BluetoothAdapter.ACTION_DISCOVERY_STARTED -> Unit
            // Ignore the "finished" of a search that a restart just cancelled.
            BluetoothAdapter.ACTION_DISCOVERY_FINISHED ->
                if (runCatching { adapter?.isDiscovering }.getOrNull() != true) discoveryTimeout?.cancel()
            BluetoothDevice.ACTION_ACL_CONNECTED -> device?.let { aclConnected += it.address }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> device?.let {
                aclConnected -= it.address
                batteries -= it.address
            }
            BluetoothDevice.ACTION_BOND_STATE_CHANGED -> device?.let { d ->
                when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)) {
                    BluetoothDevice.BOND_BONDING -> pairing += d.address
                    BluetoothDevice.BOND_BONDED -> {
                        pairing -= d.address
                        found -= d.address
                    }
                    else -> pairing -= d.address
                }
            }
            BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_NAME_CHANGED, BluetoothDevice.ACTION_CLASS_CHANGED ->
                device?.let { onFound(it, intent) }
            ACTION_BATTERY_LEVEL_CHANGED -> device?.let { d ->
                val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
                if (level in 0..100) batteries[d.address] = level else batteries -= d.address
            }
        }
        read()
    }

    private fun onFound(device: BluetoothDevice, intent: Intent) {
        val bonded = runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false)
        if (bonded) return
        val known = found[device.address]
        if (intent.action != BluetoothDevice.ACTION_FOUND && known == null) return
        val name = intent.getStringExtra(BluetoothDevice.EXTRA_NAME)
            ?: runCatching { device.name }.getOrNull()
            ?: known?.device?.name
        if (name.isNullOrBlank()) return // unnamed devices aren't something a person can pick
        val cls = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_CLASS, BluetoothClass::class.java)
            ?: runCatching { device.bluetoothClass }.getOrNull()
        val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
            .takeIf { it != Short.MIN_VALUE.toInt() } ?: known?.rssi ?: Short.MIN_VALUE.toInt()
        found[device.address] = Found(BtDevice(device.address, name, BluetoothLogic.kind(cls?.deviceClass, name)), rssi)
    }

    fun startDiscovery(): Boolean {
        val a = adapter ?: return false
        if (!runCatching { a.isEnabled }.getOrDefault(false) || !canScan) return false
        found.keys.retainAll(pairing)
        runCatching { if (a.isDiscovering) a.cancelDiscovery() }
        val started = runCatching { a.startDiscovery() }.getOrDefault(false)
        discoveryTimeout?.cancel()
        if (started) {
            discoveryTimeout = scope.launch {
                delay(DISCOVERY_MS)
                stopDiscovery()
            }
        }
        state.update { it.copy(discovering = started, found = foundList()) }
        return started
    }

    fun stopDiscovery() {
        discoveryTimeout?.cancel()
        discoveryTimeout = null
        if (canScan) runCatching { adapter?.cancelDiscovery() }
        state.update { it.copy(discovering = false) }
    }

    fun pair(address: String): Boolean {
        val a = adapter ?: return false
        if (!canConnect) return false
        if (canScan) runCatching { a.cancelDiscovery() } // discovery slows bonding down
        val ok = runCatching { a.getRemoteDevice(address).createBond() }.getOrDefault(false)
        if (ok) pairing += address
        read()
        return ok
    }

    fun onIntent(): Intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)

    // ---- Hidden APIs: tried once, then left alone if Android refuses ----

    private fun reflectConnected(device: BluetoothDevice): Boolean? =
        isConnectedMethod?.let { m -> runCatching { m.invoke(device) as? Boolean }.getOrNull() }

    private fun reflectBattery(device: BluetoothDevice): Int? =
        batteryMethod?.let { m -> runCatching { m.invoke(device) as? Int }.getOrNull() }

    private companion object {
        const val DISCOVERY_MS = 12_000L
        const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"

        val isConnectedMethod: Method? by lazy { runCatching { BluetoothDevice::class.java.getMethod("isConnected") }.getOrNull() }
        val batteryMethod: Method? by lazy { runCatching { BluetoothDevice::class.java.getMethod("getBatteryLevel") }.getOrNull() }
    }
}

internal fun InputDevice.isGameController(): Boolean =
    (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
        (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
