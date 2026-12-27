package app.wiis.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * Keeping a console's drawing clear on light mode's pale surfaces, as design/workbench.html does it
 * (contrastOf, atLightness, clearOn, tileInk, tabInk): the same hue and saturation at a lower
 * lightness, so a darker console colour stays vivid instead of turning grey. Worked on 8-bit
 * channels so both give the same colours. Dark mode is unchanged.
 */

private fun channels(c: Color): IntArray = c.toArgb().let { intArrayOf(it shr 16 and 0xFF, it shr 8 and 0xFF, it and 0xFF) }
private fun rgb(r: Int, g: Int, b: Int) = Color(0xFF000000.toInt() or (r shl 16) or (g shl 8) or b)

private fun luminanceOf(c: Color): Double {
    val (r, g, b) = channels(c).map { v -> (v / 255.0).let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) } }
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** WCAG contrast of two colours. */
fun contrastOf(a: Color, b: Color): Double {
    val p = luminanceOf(a)
    val q = luminanceOf(b)
    return (max(p, q) + 0.05) / (min(p, q) + 0.05)
}

private fun mix8(a: Color, b: Color, t: Double): Color {
    val x = channels(a)
    val y = channels(b)
    val m = IntArray(3) { (x[it] + (y[it] - x[it]) * t).roundToInt() }
    return rgb(m[0], m[1], m[2])
}

private fun lightnessOf(c: Color): Double = channels(c).let { (it.max() + it.min()) / 510.0 }

/** The same hue and saturation at lightness [l] (0 to 1). */
private fun atLightness(c: Color, l: Double): Color {
    val (r, g, b) = channels(c).map { it / 255.0 }
    val hi = maxOf(r, g, b)
    val lo = minOf(r, g, b)
    val d = hi - lo
    val mid = (hi + lo) / 2
    val s = if (d > 0) d / (1 - abs(2 * mid - 1)) else 0.0
    val h = when {
        d <= 0 -> 0.0
        hi == r -> ((g - b) / d + 6) % 6
        hi == g -> (b - r) / d + 2
        else -> (r - g) / d + 4
    }
    val a = s * min(l, 1 - l)
    val (x, y, z) = listOf(0, 8, 4).map { n ->
        val k = (n + h * 2) % 12
        (255 * (l - a * max(-1.0, minOf(k - 3, 9 - k, 1.0)))).roundToInt().coerceIn(0, 255)
    }
    return rgb(x, y, z)
}

/** [color], its lightness moved a step at a time (towards black on a pale [surface]) until it has [min] contrast. */
fun clearOn(color: Color, surface: Color, min: Double = 3.0): Color {
    val step = if (contrastOf(Color.Black, surface) >= contrastOf(Color.White, surface)) -0.01 else 0.01
    var l = lightnessOf(color)
    var c = color
    while (l > 0 && l < 1) {
        if (contrastOf(c, surface) >= min) return c
        l += step
        c = atLightness(color, l)
    }
    return if (step < 0) Color.Black else Color.White
}

/**
 * The drawing's two gradient colours on a light Home tile: clear on the glass with middling-grey
 * art and the colour wash (the theme's [tint]) over it, the second 18% darker.
 */
fun tileInk(color: Color, glassFill: Color, tint: Float): List<Color> {
    val art = mix8(glassFill.copy(alpha = 1f), Color(0xFF808080), 0.16 + 0.2 * tint)
    val first = clearOn(color, mix8(art, color, 0.2 * tint))
    return listOf(first, mix8(first, Color.Black, 0.18))
}

private val DARK_INK = Color(0xFF23212D)

/** The corner tab's drawing: white, or a dark ink where white is too faint on that console's colour (light mode only). */
fun tabInk(color: Color, glassFill: Color): Color =
    if (glassFill.luminance() < 0.3f || contrastOf(Color.White, color) >= 3.0) Color.White else DARK_INK

/** The drawing beside a console page's title: its colour a little darker, and in light mode then made 3:1 on the glass. */
fun titleInk(color: Color, glassFill: Color): Color {
    val ink = mix(color, Color.Black, 0.15f)
    return if (glassFill.luminance() < 0.3f) ink else clearOn(ink, glassFill.copy(alpha = 1f))
}

/**
 * A solid console tile's colour: [color] with [under] mixed in by [amount] (dark mode dims it), then deepened, keeping
 * its hue, until a white drawing has [min] contrast on the middle of the tile, where the sheen adds 5% white.
 */
fun solidTileColor(color: Color, under: Color, amount: Float, min: Double = 3.0): Color {
    val base = mix8(color, under, amount.toDouble())
    var c = base
    var l = lightnessOf(c)
    while (l > 0.1 && contrastOf(Color.White, mix8(c, Color.White, TILE_MIDDLE_SHEEN)) < min) {
        c = atLightness(base, l)
        l -= 0.01
    }
    return c
}

/** How much white the sheen puts over a coloured tile's centre. */
const val TILE_MIDDLE_SHEEN = 0.05
