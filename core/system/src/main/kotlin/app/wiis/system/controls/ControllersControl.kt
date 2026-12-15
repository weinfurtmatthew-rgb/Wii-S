package app.wiis.system.controls

import android.hardware.input.InputManager
import android.content.Context
import android.os.CombinedVibration
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.view.InputDevice
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Game controllers Android sees as input devices (gamepad or joystick sources, not virtual).
 * Needs no permission; [rumble] needs `VIBRATE` (declared).
 *
 * "Built in" is `!InputDevice.isExternal()`, plus names that are clearly the handheld's own pad
 * (AYN builds sometimes attach it over an internal USB bus, which Android calls external).
 * Battery is what Android reports for the input device (USB/Bluetooth HID battery); Android 13
 * sends no event when only the level changes, so it is re-read on device changes and [read].
 */
internal class ControllersControl(app: Context) {
    private val inputManager: InputManager? = app.getSystemService(InputManager::class.java)
    val state = MutableStateFlow<List<Controller>>(emptyList())
    private var registered = false

    private val listener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = read()
        override fun onInputDeviceRemoved(deviceId: Int) = read()
        override fun onInputDeviceChanged(deviceId: Int) = read()
    }

    fun read() {
        val im = inputManager ?: return
        state.value = runCatching {
            im.inputDeviceIds.asList().mapNotNull { InputDevice.getDevice(it) }
                .filter { !it.isVirtual && it.isGameController() }
                .distinctBy { it.descriptor ?: it.id.toString() }
                .map(::toController)
                .sortedWith(compareByDescending<Controller> { it.builtIn }.thenBy { it.id })
        }.getOrDefault(state.value)
    }

    private fun toController(device: InputDevice): Controller {
        val battery = runCatching { device.batteryState }.getOrNull()
        val present = battery != null && battery.isPresent && !battery.capacity.isNaN()
        return Controller(
            id = device.id,
            name = device.name.orEmpty().ifBlank { "Controller" },
            builtIn = !device.isExternal || looksBuiltIn(device.name),
            battery = if (present) (battery!!.capacity * 100).toInt().coerceIn(0, 100) else null,
            charging = present && battery!!.status == android.hardware.BatteryState.STATUS_CHARGING,
            canRumble = runCatching { device.vibratorManager.vibratorIds.isNotEmpty() }.getOrDefault(false),
        )
    }

    fun register() {
        if (!registered) {
            runCatching { inputManager?.registerInputDeviceListener(listener, Handler(Looper.getMainLooper())) }
                .onSuccess { registered = inputManager != null }
        }
        read()
    }

    fun unregister() {
        if (registered) runCatching { inputManager?.unregisterInputDeviceListener(listener) }
        registered = false
    }

    /** A 150 ms buzz on every motor the controller has. */
    fun rumble(id: Int): Boolean = runCatching {
        val vm = InputDevice.getDevice(id)?.vibratorManager ?: return@runCatching false
        if (vm.vibratorIds.isEmpty()) return@runCatching false
        vm.vibrate(CombinedVibration.createParallel(VibrationEffect.createOneShot(RUMBLE_MS, VibrationEffect.DEFAULT_AMPLITUDE)))
        true
    }.getOrDefault(false)

    internal companion object {
        const val RUMBLE_MS = 150L

        /** Names of the handheld's own controls (AYN Thor / Odin). */
        fun looksBuiltIn(name: String?): Boolean {
            val n = name.orEmpty().lowercase()
            return listOf("ayn", "odin", "thor").any { it in n } && "xbox" !in n
        }
    }
}
