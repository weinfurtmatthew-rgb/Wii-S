package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTokens
import app.wiis.designsystem.launch.LaunchEase.clamp01
import app.wiis.designsystem.launch.LaunchEase.lerp
import app.wiis.designsystem.launch.LaunchEase.outCubic
import app.wiis.designsystem.launch.LaunchEase.smooth
import app.wiis.designsystem.launch.LaunchEase.std
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The tile (or hero card) the sequence starts from, in world dp on the top screen. Null for a launch from the bottom screen's Play button. */
class TileRect(val x: Double, val y: Double, val w: Double, val h: Double) {
    val cx: Double get() = x + w / 2
    val cy: Double get() = y + h / 2
}

/**
 * Everything [LaunchScene.evaluate] needs, worked out once. [tile] null means the card starts at
 * the middle of the top screen (scale 0.8, transparent) as a launch from the bottom screen does.
 * [defaultTile] is the card's size then.
 */
class SceneParams(
    val tokens: LaunchTokens,
    val mode: LaunchMode,
    val family: LaunchFamily,
    val dark: Boolean,
    val singleScreen: Boolean,
    val tile: TileRect?,
    defaultTileW: Double = 196.0,
    defaultTileH: Double = 196.0,
) {
    val layout = LaunchLayout(tokens, singleScreen)
    val marks = LaunchMarks(LaunchTimeline.times(tokens, mode))
    val times: app.wiis.designsystem.LaunchTimes = marks.times

    val tileW = tile?.w ?: defaultTileW
    val tileH = tile?.h ?: defaultTileH
    val tileCx = tile?.cx ?: tokens.cardCenterX.toDouble()
    val tileCy = tile?.cy ?: tokens.cardCenterY.toDouble()
    val fromPlay = tile == null

    private val size = family.size(tokens)
    val cartW = size[0].toDouble()
    val cartH = size[1].toDouble()
    val cartT = size[2].toDouble()

    /** The nose-up tilt the cartridge keeps at the slot: a disc stands at an angle, the rest lie flat. */
    val finalTilt: Double = if (family.isDisc) tokens.discTiltDeg * DEG else 0.0
    /** The cartridge's height on screen at the slot. */
    val extentY: Double = cartH * cos(finalTilt)
    val slotX = layout.slotX
    val mouthY = layout.mouthY
    /** Centre y when the cartridge's lower edge just reaches the mouth, and when fully seated. */
    val arriveY = mouthY - extentY / 2
    val seatDepth = tokens.insertDepth * extentY

    val cardCx = tokens.cardCenterX.toDouble()
    val cardCy = tokens.cardCenterY.toDouble()
    /** How much the card grows by the middle: the theme's scale, or more for a small tile. */
    val cardEndScale: Double = max(tokens.cardScale.toDouble(), tokens.cardMinDp / min(tileW, tileH))
    /** Where the cartridge waits behind the card: far enough back that its turned corner stays behind it. */
    val cartBackZ: Double = tokens.cardLiftZ - (cartW / 2 * sin(tokens.unboxTurnDeg * DEG) + cartT / 2) * tokens.cartShowScale - 4.0

    /** The cartridge's centre y, z and scale at the end of the unbox (On) or after the swap (Short). */
    val unboxEndY: Double
    val dropFromX: Double
    val dropFromY: Double
    val dropFromZ: Double
    val dropFromScale: Double

    init {
        val cardHEnd = tileH * cardEndScale
        val showScale = tokens.cartShowScale.toDouble()
        unboxEndY = cardCy + cardHEnd / 2 + cartH * showScale / 2 + tokens.slideOutGapDp
        if (marks.times.unboxMs > 0) {
            dropFromX = cardCx; dropFromY = unboxEndY; dropFromZ = tokens.cartShowZ.toDouble(); dropFromScale = showScale
        } else {
            dropFromX = tileCx; dropFromY = tileCy; dropFromZ = tokens.shortLiftDp.toDouble(); dropFromScale = 1.0
        }
    }

    /** The z at which a cartridge lying at [tilt] just clears the glass. */
    fun restZ(tilt: Double, scale: Double): Double = 1.0 + scale * (cartT / 2 * cos(tilt) + cartH / 2 * sin(abs(tilt)))

    val dim: Double get() = (if (dark) tokens.dimDark else tokens.dimLight).toDouble()

    companion object {
        const val DEG = PI / 180
    }
}

/** What is on screen at one instant: reusable, filled by [LaunchScene.evaluate]. All lengths in dp, angles in radians. */
class SceneState {
    var cardA = 0.0; var cardX = 0.0; var cardY = 0.0; var cardZ = 0.0; var cardW = 0.0; var cardH = 0.0; var cardRotY = 0.0
    var cartA = 0.0; var cartX = 0.0; var cartY = 0.0; var cartZ = 0.0; var cartScale = 1.0; var cartRotX = 0.0; var cartRotY = 0.0
    var slotA = 0.0; var slotRise = 0.0; var led = 0.0
    /** Dim amount before the theme's dim level: 0..1 (the shader multiplies by the light or dark level). */
    var dim = 0.0
    var glowX = 0.0; var glowY = 0.0; var glowR = 0.0; var glowA = 0.0
    var fade = 0.0
    // Soft shadows on the screen plane: centre, half size, blur and opacity.
    var shCardX = 0.0; var shCardY = 0.0; var shCardHW = 0.0; var shCardHH = 0.0; var shCardBlur = 0.0; var shCardA = 0.0
    var shCartX = 0.0; var shCartY = 0.0; var shCartHW = 0.0; var shCartHH = 0.0; var shCartBlur = 0.0; var shCartA = 0.0

    /** The values in a fixed order, for the golden file and for equality checks. */
    fun toArray(out: DoubleArray) {
        var i = 0
        out[i++] = cardA; out[i++] = cardX; out[i++] = cardY; out[i++] = cardZ; out[i++] = cardW; out[i++] = cardH; out[i++] = cardRotY
        out[i++] = cartA; out[i++] = cartX; out[i++] = cartY; out[i++] = cartZ; out[i++] = cartScale; out[i++] = cartRotX; out[i++] = cartRotY
        out[i++] = slotA; out[i++] = slotRise; out[i++] = led
        out[i++] = dim; out[i++] = glowX; out[i++] = glowY; out[i++] = glowR; out[i++] = glowA; out[i++] = fade
        out[i++] = shCardX; out[i++] = shCardY; out[i++] = shCardHW; out[i++] = shCardHH; out[i++] = shCardBlur; out[i++] = shCardA
        out[i++] = shCartX; out[i++] = shCartY; out[i++] = shCartHW; out[i++] = shCartHH; out[i++] = shCartBlur; out[i++] = shCartA
    }

    companion object {
        val FIELDS = listOf(
            "cardA", "cardX", "cardY", "cardZ", "cardW", "cardH", "cardRotY",
            "cartA", "cartX", "cartY", "cartZ", "cartScale", "cartRotX", "cartRotY",
            "slotA", "slotRise", "led",
            "dim", "glowX", "glowY", "glowR", "glowA", "fade",
            "shCardX", "shCardY", "shCardHW", "shCardHH", "shCardBlur", "shCardA",
            "shCartX", "shCartY", "shCartHW", "shCartHH", "shCartBlur", "shCartA",
        )
    }
}

/**
 * The launch scene as a pure function of time (ms): the same numbers every call, nothing allocated.
 * Mirrored in JavaScript in design/workbench.html; a golden file keeps the two equal.
 */
object LaunchScene {
    fun evaluate(tMs: Double, p: SceneParams, out: SceneState) {
        val k = p.tokens
        val m = p.marks
        val ts = p.times
        val t = min(max(tMs, 0.0), m.total)

        // Dim and slot plate.
        out.dim = if (ts.dimMs <= 0) 1.0 else smooth(t / ts.dimMs)
        val sp = if (ts.slotInMs <= 0) (if (t >= ts.slotInAtMs) 1.0 else 0.0) else std((t - ts.slotInAtMs) / ts.slotInMs)
        out.slotA = sp
        out.slotRise = (1 - sp) * k.slotRiseDp

        // The card.
        val fly = if (m.flyEnd <= 0) 1.0 else std(t / m.flyEnd)
        val tileCx = p.tileCx; val tileCy = p.tileCy
        val unboxing = ts.unboxMs > 0
        if (unboxing) {
            val dir = max(-1.0, min(1.0, (tileCx - p.cardCx) / (p.cardCx)))
            val fadeP = if (t < m.flyEnd + ts.cardFadeAtMs) 0.0 else std((t - m.flyEnd - ts.cardFadeAtMs) / max(1, ts.cardFadeMs))
            val s = lerp(if (p.fromPlay) 0.8 else 1.0, p.cardEndScale, fly)
            out.cardX = lerp(tileCx, p.cardCx, fly)
            out.cardY = lerp(tileCy, p.cardCy, fly)
            out.cardZ = lerp(0.0, k.cardLiftZ.toDouble(), fly) - k.cardDriftZ * fadeP
            out.cardW = p.tileW * s
            out.cardH = p.tileH * s
            out.cardRotY = dir * k.cardTiltDeg * SceneParams.DEG * sin(PI * fly)
            out.cardA = (if (p.fromPlay) fly else 1.0) * (1 - fadeP)
        } else {
            val swap = clamp01(t / max(1, ts.flyMs))
            out.cardX = tileCx; out.cardY = tileCy; out.cardZ = 0.0
            out.cardW = p.tileW; out.cardH = p.tileH; out.cardRotY = 0.0
            out.cardA = if (p.fromPlay) 0.0 else 1 - swap
        }

        // The cartridge.
        val finalZ = p.restZ(p.finalTilt, 1.0)
        if (unboxing && t < m.flyEnd) {
            out.cartA = 0.0
            out.cartX = p.cardCx; out.cartY = p.cardCy; out.cartZ = p.cartBackZ
            out.cartScale = 1.0; out.cartRotX = 0.0; out.cartRotY = 0.0
        } else if (t < m.unboxEnd) {
            if (unboxing) {
                // Slide out of the card's bottom edge, then lift and turn face-on.
                val u = outCubic((t - m.flyEnd) / max(1, ts.slideOutMs))
                val liftFrom = m.flyEnd + 0.8 * ts.slideOutMs
                val lift = smooth((t - liftFrom) / max(1.0, m.unboxEnd - liftFrom))
                val showScale = k.cartShowScale.toDouble()
                out.cartA = 1.0
                out.cartX = p.cardCx
                out.cartY = lerp(p.cardCy, p.unboxEndY, u)
                out.cartZ = lerp(p.cartBackZ, k.cartShowZ.toDouble(), lift)
                out.cartScale = lerp(1.0, showScale, u)
                out.cartRotX = 0.0
                out.cartRotY = k.unboxTurnDeg * SceneParams.DEG * (1 - smooth(u))
            } else {
                // Short: the cartridge fades in where the card was, a little larger and lifted.
                val swap = clamp01(t / max(1, ts.flyMs))
                out.cartA = swap
                out.cartX = tileCx; out.cartY = tileCy
                out.cartZ = k.shortLiftDp * swap
                out.cartScale = lerp(k.shortStartScale.toDouble(), 1.0, swap)
                out.cartRotX = 0.0; out.cartRotY = 0.0
            }
        } else if (t < m.dropEnd) {
            val ms = t - m.unboxEnd
            val dropIn = min(ts.dropInMs.toDouble(), ts.dropMs.toDouble())
            val u = if (ms < dropIn) k.dropSplit * LaunchEase.accel(ms / max(1.0, dropIn))
            else k.dropSplit + (1 - k.dropSplit) * outCubic((ms - dropIn) / max(1.0, ts.dropMs - dropIn))
            val tau = clamp01(ms / ts.dropMs)
            val q = smooth((ms - dropIn) / max(1.0, ts.dropMs - dropIn))
            val zq = smooth(u)
            out.cartA = 1.0
            out.cartX = lerp(p.dropFromX, p.slotX, u)
            out.cartY = lerp(p.dropFromY, p.arriveY, u)
            out.cartScale = lerp(p.dropFromScale, 1.0, zq)
            val tilt = if (p.family.isDisc) p.finalTilt * smooth((u - 0.4) / 0.6) else 0.0
            out.cartRotX = -(k.dropTipDeg * SceneParams.DEG * smooth(tau / 0.25) * (1 - q) + tilt)
            out.cartRotY = 0.0
            out.cartZ = lerp(p.dropFromZ, p.restZ(tilt, out.cartScale), zq)
        } else {
            // Seat: slide in, push past the lip, rebound a little (the click), settle.
            val ms = t - m.dropEnd
            val push = k.clickPushDp.toDouble()
            val depth = if (ms < ts.clickMs) (p.seatDepth + push) * std(ms / max(1, ts.clickMs))
            else p.seatDepth + push - k.clickReboundDp * outCubic((ms - ts.clickMs) / max(1, ts.seatMs - ts.clickMs))
            out.cartA = 1.0
            out.cartX = p.slotX
            out.cartY = p.arriveY + depth
            out.cartScale = 1.0
            out.cartRotX = -p.finalTilt
            out.cartRotY = 0.0
            out.cartZ = finalZ
        }

        // The slot's light: one pulse at the click, then rest.
        val sinceClick = t - m.click
        out.led = when {
            sinceClick < 0 -> 0.0
            sinceClick < k.ledUpMs -> sinceClick / k.ledUpMs
            sinceClick < k.ledUpMs + k.ledDownMs -> lerp(1.0, k.ledRest.toDouble(), (sinceClick - k.ledUpMs) / k.ledDownMs)
            else -> k.ledRest.toDouble()
        }

        // The power-on glow from the slot, then the fade to black.
        out.glowX = p.slotX; out.glowY = p.mouthY
        if (t <= m.seatEnd) { out.glowR = 0.0; out.glowA = 0.0 } else {
            val g = clamp01((t - m.seatEnd) / max(1, ts.glowMs))
            out.glowR = k.glowRadiusDp * outCubic(g)
            out.glowA = k.glowPeak * g
        }
        out.fade = clamp01((t - m.fadeStart) / max(1, ts.fadeMs))

        // Soft shadows, falling away from the key light onto the screen plane.
        val ox = -k.keyX / k.keyZ.toDouble() * k.shadowReach
        val oy = -k.keyY / k.keyZ.toDouble() * k.shadowReach
        val shadowLevel = if (p.dark) k.shadowDark.toDouble() else k.shadowLight.toDouble()
        out.shCardX = out.cardX + ox * out.cardZ; out.shCardY = out.cardY + oy * out.cardZ
        out.shCardHW = out.cardW / 2 * abs(cos(out.cardRotY)); out.shCardHH = out.cardH / 2
        out.shCardBlur = k.shadowBlurDp + k.shadowBlurPerZ * out.cardZ
        out.shCardA = shadowLevel * out.cardA * smooth(out.cardZ / 12.0)
        out.shCartX = out.cartX + ox * out.cartZ; out.shCartY = out.cartY + oy * out.cartZ
        out.shCartHW = p.cartW / 2 * out.cartScale * abs(cos(out.cartRotY)); out.shCartHH = p.cartH / 2 * out.cartScale * abs(cos(out.cartRotX))
        out.shCartBlur = k.shadowBlurDp + k.shadowBlurPerZ * out.cartZ
        out.shCartA = shadowLevel * out.cartA * smooth(out.cartZ / 12.0)
    }

    /** Centre-crop of art of aspect [artAspect] (w/h) to a label of aspect [labelAspect]: [out] = offset u, offset v, scale u, scale v. */
    fun labelCrop(artAspect: Double, labelAspect: Double, out: DoubleArray) {
        if (!(artAspect > 0) || !(labelAspect > 0)) { out[0] = 0.0; out[1] = 0.0; out[2] = 1.0; out[3] = 1.0; return }
        if (artAspect > labelAspect) {
            val s = labelAspect / artAspect
            out[0] = (1 - s) / 2; out[1] = 0.0; out[2] = s; out[3] = 1.0
        } else {
            val s = artAspect / labelAspect
            out[0] = 0.0; out[1] = (1 - s) / 2; out[2] = 1.0; out[3] = s
        }
    }

    /**
     * A rough picture of how bright the screen is over a mid-grey interface (0 to 1): the dim, the
     * glow's share of the screen, and the fade. Used to check the sequence never flashes.
     */
    fun brightness(tMs: Double, p: SceneParams, scratch: SceneState): Double {
        evaluate(tMs, p, scratch)
        val base = 0.5 * (1 - scratch.dim * p.dim)
        val screenArea = 833.0 * 468.0
        val cover = min(1.0, PI * scratch.glowR * scratch.glowR / (2 * screenArea))
        val lit = min(1.0, base + 0.8 * scratch.glowA * cover)
        return lit * (1 - scratch.fade)
    }
}
