package app.wiis.system.controls

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Android's brightness slider curve (SettingsLib `BrightnessUtils`, the HLG transfer function), so
 * Wii-S's slider sits where Android's own slider would for the same brightness.
 *
 * Android stores `Settings.System.SCREEN_BRIGHTNESS` as 1..255 (linear-ish light). The slider
 * position is the HLG "gamma" of that value normalised to [min]..[max]: the bottom half of the
 * slider covers the dimmest twelfth of the range, so small steps near the bottom stay usable.
 */
object BrightnessCurve {
    private const val R = 0.5f
    private const val A = 0.17883277f
    private const val B = 0.28466892f
    private const val C = 0.55991073f

    /** The lowest value of the setting Android's slider reaches (0 is "off", never set). */
    const val MIN = 1
    const val MAX = 255

    /** A stored brightness (min..max) as a slider position 0..1. */
    fun toPosition(value: Int, min: Int = MIN, max: Int = MAX): Float {
        if (max <= min) return 0f
        val normalized = ((value - min).toFloat() / (max - min)).coerceIn(0f, 1f) * 12f
        val gamma = if (normalized <= 1f) sqrt(normalized) * R else A * ln(normalized - B) + C
        return gamma.coerceIn(0f, 1f)
    }

    /** A slider position 0..1 as the value to store (min..max). */
    fun toValue(position: Float, min: Int = MIN, max: Int = MAX): Int {
        if (max <= min) return min
        val p = position.coerceIn(0f, 1f)
        val linear = if (p <= R) (p / R) * (p / R) else exp((p - C) / A) + B
        val normalized = linear.coerceIn(0f, 12f) / 12f
        return (min + normalized * (max - min)).roundToInt().coerceIn(min, max)
    }
}
