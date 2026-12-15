package app.wiis.system.controls

import android.app.usage.StorageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Battery (the sticky ACTION_BATTERY_CHANGED) and battery saver. Reading needs no permission;
 * battery saver can only be switched on Android's screen.
 */
internal class PowerControl(private val app: Context) {
    private val power: PowerManager? = app.getSystemService(PowerManager::class.java)
    private val battery: BatteryManager? = app.getSystemService(BatteryManager::class.java)
    val state = MutableStateFlow(PowerState())
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) onBattery(intent) else readSaver()
        }
    }

    private fun filter() = IntentFilter().apply {
        addAction(Intent.ACTION_BATTERY_CHANGED)
        addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
    }

    fun read() {
        runCatching {
            ContextCompat.registerReceiver(app, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        }.getOrNull()?.let(::onBattery)
        readSaver()
    }

    fun register() {
        if (!registered) {
            runCatching { ContextCompat.registerReceiver(app, receiver, filter(), ContextCompat.RECEIVER_NOT_EXPORTED) }
                .onSuccess { registered = true }
                .getOrNull()?.let(::onBattery)
        }
        read()
    }

    fun unregister() {
        if (registered) runCatching { app.unregisterReceiver(receiver) }
        registered = false
    }

    private fun readSaver() {
        val saver = runCatching { power?.isPowerSaveMode }.getOrNull() ?: false
        state.update { it.copy(saver = saver) }
    }

    private fun onBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val temperature = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val fullIn = if (status == BatteryManager.BATTERY_STATUS_CHARGING) {
            runCatching { battery?.computeChargeTimeRemaining() }.getOrNull()
                ?.takeIf { it > 0 }?.let { ((it + 59_999) / 60_000).toInt() }
        } else {
            null
        }
        state.update {
            it.copy(
                percent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else it.percent,
                charging = charging,
                plug = plugFrom(plugged),
                temperatureC = if (temperature != Int.MIN_VALUE) temperature / 10f else it.temperatureC,
                health = healthFrom(intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)),
                fullInMinutes = fullIn,
            )
        }
    }

    companion object {
        fun plugFrom(plugged: Int): Plug? = when {
            plugged and BatteryManager.BATTERY_PLUGGED_AC != 0 -> Plug.Charger
            plugged and BatteryManager.BATTERY_PLUGGED_USB != 0 -> Plug.Usb
            plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> Plug.Wireless
            plugged and BatteryManager.BATTERY_PLUGGED_DOCK != 0 -> Plug.Dock
            else -> null
        }

        fun healthFrom(health: Int): BatteryHealth = when (health) {
            BatteryManager.BATTERY_HEALTH_GOOD -> BatteryHealth.Good
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> BatteryHealth.Overheat
            BatteryManager.BATTERY_HEALTH_COLD -> BatteryHealth.Cold
            BatteryManager.BATTERY_HEALTH_DEAD -> BatteryHealth.Dead
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> BatteryHealth.OverVoltage
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> BatteryHealth.Failure
            else -> BatteryHealth.Unknown
        }
    }
}

/**
 * Internal storage (StorageStatsManager, the same numbers as Android's Storage screen) and mounted
 * removable cards (StatFs on the volume's directory). No permission needed. Measured on IO.
 */
internal class StorageControl(private val app: Context, private val scope: CoroutineScope) {
    private val storageManager: StorageManager? = app.getSystemService(StorageManager::class.java)
    private val stats: StorageStatsManager? = app.getSystemService(StorageStatsManager::class.java)
    val state = MutableStateFlow(StorageState())
    private val measuring = AtomicBoolean(false)

    fun refresh() {
        if (!measuring.compareAndSet(false, true)) return
        state.update { it.copy(measuring = true) }
        scope.launch(Dispatchers.IO) {
            val volumes = runCatching { measure() }.getOrDefault(state.value.volumes)
            state.value = StorageState(volumes, measuring = false)
            measuring.set(false)
        }
    }

    private fun measure(): List<StorageSpace> = buildList {
        val volumes = runCatching { storageManager?.storageVolumes.orEmpty() }.getOrDefault(emptyList())
        val primary = volumes.firstOrNull { it.isPrimary }
        primaryInternal(primary)?.let(::add)
        volumes.filter { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }.forEach { v ->
            removable(v)?.let(::add)
        }
    }

    private fun primaryInternal(volume: StorageVolume?): StorageSpace? {
        val name = volume?.let { runCatching { it.getDescription(app) }.getOrNull() }?.takeIf { it.isNotBlank() } ?: "Internal storage"
        val fromStats = runCatching {
            val s = stats ?: return@runCatching null
            s.getTotalBytes(StorageManager.UUID_DEFAULT) to s.getFreeBytes(StorageManager.UUID_DEFAULT)
        }.getOrNull()
        val (total, free) = fromStats ?: runCatching {
            val fs = StatFs(Environment.getDataDirectory().path)
            fs.totalBytes to fs.availableBytes
        }.getOrNull() ?: return null
        return StorageSpace(name, removable = false, totalBytes = total, freeBytes = free.coerceIn(0, total))
    }

    private fun removable(volume: StorageVolume): StorageSpace? = runCatching {
        val dir = volume.directory ?: return@runCatching null
        val fs = StatFs(dir.path)
        val name = volume.getDescription(app)?.takeIf { it.isNotBlank() } ?: "SD card"
        StorageSpace(name, removable = true, totalBytes = fs.totalBytes, freeBytes = fs.availableBytes.coerceIn(0, fs.totalBytes))
    }.getOrNull()
}
