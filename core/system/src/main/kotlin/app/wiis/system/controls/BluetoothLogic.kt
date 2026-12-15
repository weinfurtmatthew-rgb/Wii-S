package app.wiis.system.controls

import android.bluetooth.BluetoothClass

/** Pure Bluetooth rules (no Android calls), unit-tested. */
internal object BluetoothLogic {
    // Peripheral minor sub-types (bits 2..5), which BluetoothClass has no constants for.
    private const val PERIPHERAL_SUBTYPE_MASK = 0x3C
    private const val PERIPHERAL_JOYSTICK = 0x04
    private const val PERIPHERAL_GAMEPAD = 0x08
    private const val PERIPHERAL_KEYBOARD_BIT = 0x40
    private const val PERIPHERAL_POINTING_BIT = 0x80
    private const val MAJOR_MASK = 0x1F00

    /**
     * What a device is, from its class of device ([BluetoothClass.getDeviceClass], major + minor)
     * and, when the class says nothing useful, its name.
     */
    fun kind(deviceClass: Int?, name: String?): BtKind {
        val byClass = deviceClass?.let(::kindFromClass) ?: BtKind.Other
        return if (byClass != BtKind.Other) byClass else kindFromName(name)
    }

    fun kindFromClass(deviceClass: Int): BtKind = when (deviceClass and MAJOR_MASK) {
        BluetoothClass.Device.Major.PERIPHERAL -> {
            val sub = deviceClass and PERIPHERAL_SUBTYPE_MASK
            when {
                sub == PERIPHERAL_JOYSTICK || sub == PERIPHERAL_GAMEPAD -> BtKind.Controller
                deviceClass and PERIPHERAL_KEYBOARD_BIT != 0 -> BtKind.Keyboard
                deviceClass and PERIPHERAL_POINTING_BIT != 0 -> BtKind.Mouse
                else -> BtKind.Other
            }
        }
        BluetoothClass.Device.Major.AUDIO_VIDEO -> when (deviceClass) {
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
            -> BtKind.Headphones
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO,
            -> BtKind.Speaker
            else -> BtKind.Other
        }
        BluetoothClass.Device.Major.PHONE -> BtKind.Phone
        BluetoothClass.Device.Major.COMPUTER -> BtKind.Computer
        BluetoothClass.Device.Major.WEARABLE ->
            if (deviceClass == BluetoothClass.Device.WEARABLE_WRIST_WATCH) BtKind.Watch else BtKind.Other
        else -> BtKind.Other
    }

    fun kindFromName(name: String?): BtKind {
        val n = name.orEmpty().lowercase()
        return when {
            n.isEmpty() -> BtKind.Other
            CONTROLLER_WORDS.any { it in n } -> BtKind.Controller
            HEADPHONE_WORDS.any { it in n } -> BtKind.Headphones
            "speaker" in n || "soundbar" in n -> BtKind.Speaker
            "keyboard" in n -> BtKind.Keyboard
            "mouse" in n -> BtKind.Mouse
            "watch" in n -> BtKind.Watch
            else -> BtKind.Other
        }
    }

    /** Connected first, then by name. */
    fun sortPaired(devices: List<BtDevice>): List<BtDevice> =
        devices.sortedWith(compareByDescending<BtDevice> { it.connected }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    /** A battery level Android reported, or null for its "unknown" / "Bluetooth off" values. */
    fun battery(level: Int?): Int? = level?.takeIf { it in 0..100 }

    private val CONTROLLER_WORDS = listOf(
        "controller", "gamepad", "joy-con", "joycon", "dualsense", "dualshock", "xbox", "8bitdo", "gamesir", "stadia",
    )
    private val HEADPHONE_WORDS = listOf("buds", "headphone", "headset", "airpods", "earphone", "wh-1000", "wf-1000")
}
