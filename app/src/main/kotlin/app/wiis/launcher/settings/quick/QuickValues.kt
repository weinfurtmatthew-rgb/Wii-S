package app.wiis.launcher.settings.quick

import app.wiis.system.controls.BluetoothState
import app.wiis.system.controls.PowerState
import app.wiis.system.controls.SoundState
import app.wiis.system.controls.WifiState
import java.util.Locale
import kotlin.math.roundToInt

/** What the quick settings say about the device; shared by the top panel and the bottom page. */
internal object QuickValues {
    /** The appearances the Light/Dark row cycles through, in order. */
    val APPEARANCES = listOf("theme", "light", "dark")

    fun appearanceLabel(value: String): String = when (value) {
        "light" -> "Light"
        "dark" -> "Dark"
        "system" -> "Follow Android"
        else -> "As the theme says"
    }

    /** The next appearance after [value] ("Follow Android" goes on to Light). */
    fun nextAppearance(value: String): String =
        if (value !in APPEARANCES) "light" else APPEARANCES[(APPEARANCES.indexOf(value) + 1) % APPEARANCES.size]

    fun wifi(state: WifiState): String = when {
        state.enabled == null -> "Not available"
        state.airplane -> "Airplane mode"
        state.enabled == false -> "Off"
        state.connection != null -> state.connection?.ssid ?: "Connected · name hidden"
        else -> "Not connected"
    }

    /** True when the Wi-Fi tile is lit: on and not in airplane mode. */
    fun wifiOn(state: WifiState): Boolean = state.enabled == true && !state.airplane

    fun bluetooth(state: BluetoothState): String {
        if (!state.available) return "Not available"
        if (state.changing) return if (state.on) "Turning off…" else "Turning on…"
        if (!state.on) return "Off"
        val connected = state.paired.count { it.connected }
        return if (connected > 0) "On · $connected connected" else "On"
    }

    fun percent(position: Float): String = "${(position.coerceIn(0f, 1f) * 100).roundToInt()}%"

    fun volume(sound: SoundState): Float = if (sound.max <= 0) 0f else sound.volume.toFloat() / sound.max

    fun battery(power: PowerState): String = power.percent?.let { "$it%" } ?: "–"

    /** "Charging · 31.5 °C", "On battery". */
    fun batteryLine(power: PowerState): String = listOfNotNull(
        when {
            power.charging && power.fullInMinutes != null -> "Charging · full in ${power.fullInMinutes} min"
            power.charging -> "Charging"
            else -> "On battery"
        },
        power.temperatureC?.let { String.format(Locale.getDefault(), "%.1f °C", it) },
    ).joinToString(" · ")
}
