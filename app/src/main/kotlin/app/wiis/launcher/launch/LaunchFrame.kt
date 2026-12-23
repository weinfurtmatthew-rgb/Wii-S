package app.wiis.launcher.launch

import app.wiis.designsystem.LaunchTokens
import app.wiis.designsystem.launch.LaunchEase
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.LaunchLayout
import app.wiis.designsystem.launch.LaunchScene
import app.wiis.designsystem.launch.LaunchWindow
import app.wiis.designsystem.launch.SceneState

/** What one draw call is. */
enum class DrawKind { Dim, Shadow, Slot, Card, Cart, Glow }

/** One draw call, described in plain numbers so the GL code only has to set uniforms and draw. Reused every frame. */
class DrawCall {
    var kind = DrawKind.Dim
    /** The mesh to draw ([DrawKind.Slot]: [LaunchFamily.slot]; [DrawKind.Cart]: the family), as an index into [LaunchMeshes]. */
    var mesh: LaunchFamily = LaunchFamily.Generic
    val model = FloatArray(16)
    val normal = FloatArray(9)
    var alpha = 0f
    var led = 0f
    /** Fragments below this world y are inside the slot; [NO_CLIP] disables it. */
    var clipY = NO_CLIP
    /** [DrawKind.Dim]: black opacity. [DrawKind.Shadow]: x, y, half width, half height, corner radius, blur, opacity. [DrawKind.Glow]: x, y, radius, opacity, fade. */
    val v = FloatArray(7)
    /** [DrawKind.Card]: its size and corner radius. */
    var w = 0f; var h = 0f; var radius = 0f
    /** [DrawKind.Cart]: the label crop (offset u, offset v, scale u, scale v) and whether the label has a picture. */
    val crop = FloatArray(4)
    var hasLabel = false

    companion object { const val NO_CLIP = 1e9f }
}

/** Everything one window draws in one frame. Reused: [LaunchFrame.plan] fills it and allocates nothing. */
class FramePlan {
    val calls = Array(MAX_CALLS) { DrawCall() }
    var count = 0
    /** The window's view-projection (column-major). */
    val viewProjection = FloatArray(16)
    /** The window's rectangle in world dp: x, y, width, height. */
    val rect = FloatArray(4)
    /** The sequence time this frame shows (ms). */
    var t = 0.0
    var drawsAnything = false
    /** [Releasing] only: how much of the black is left (1 at the start of the fade-out). */
    var releaseLeft = 0f
    val state = SceneState()
    internal val cropTmp = DoubleArray(4)

    internal fun next(kind: DrawKind): DrawCall = calls[count++].also { it.kind = kind; it.clipY = DrawCall.NO_CLIP; it.alpha = 0f; it.led = 0f; it.hasLabel = false }

    companion object { const val MAX_CALLS = 8 }
}

/** The mesh numbers the plan needs (the mesh's own size, to scale it to the family's rest size, and its label's shape). */
interface LaunchMeshes {
    /** The mesh's width, height and thickness as authored. */
    fun size(family: LaunchFamily): FloatArray
    fun labelAspect(family: LaunchFamily): Double
}

/**
 * The frame, worked out in plain Kotlin from the run and the time: the same draw order and numbers as the workbench's `launchDraw`
 * (dim, shadows, slot, card, cartridge or disc, glow and fade). Allocation free. The GL code only draws what this says.
 */
object LaunchFrame {
    fun plan(run: LaunchRun, side: LaunchSide, nowMs: Double, meshes: LaunchMeshes, out: FramePlan) {
        out.count = 0
        out.drawsAnything = false
        val p = run.params
        val k = p.tokens
        val window = if (side == LaunchSide.Top) LaunchWindow.Top else LaunchWindow.Bottom
        // A bottom window outside the world (one screen) draws nothing.
        if (!p.layout.hasWindow(window)) return
        val rect = p.layout.rect(window)
        out.rect[0] = rect.x0.toFloat(); out.rect[1] = rect.y0.toFloat(); out.rect[2] = rect.width.toFloat(); out.rect[3] = rect.height.toFloat()
        p.layout.viewProjection(window, out.viewProjection)

        // The overlay fading out over Home: only the black is left (a turned-back sequence is already clear).
        if (run.phase == LaunchPhase.Releasing) {
            val clock = run.clock
            out.releaseLeft = if (run.releaseFadeMs <= 0.0) 0f else (1.0 - LaunchEase.clamp01((nowMs - run.releaseAtMs) / run.releaseFadeMs)).toFloat()
            if (clock == null || clock.reversing || out.releaseLeft <= 0f) return
            val c = out.next(DrawKind.Glow)
            c.v[0] = 0f; c.v[1] = 0f; c.v[2] = 0f; c.v[3] = 0f; c.v[4] = out.releaseLeft
            out.drawsAnything = true
            return
        }

        val t = run.timeAt(nowMs)
        out.t = t
        val s = out.state
        LaunchScene.evaluate(t, p, s)

        // 1. The dim.
        if (s.dim > 0.0) {
            out.next(DrawKind.Dim).v[0] = (s.dim * p.dim).toFloat()
        }
        // 2. Soft shadows on the screen plane.
        shadow(out, s.shCardX, s.shCardY, s.shCardHW, s.shCardHH, run.cardRadiusDp.toDouble(), s.shCardBlur, s.shCardA)
        val discR = minOf(s.shCartHW, s.shCartHH)
        shadow(out, s.shCartX, s.shCartY, s.shCartHW, s.shCartHH, if (p.family.isDisc) discR else 8.0, s.shCartBlur, s.shCartA)
        // 3. The slot plate.
        if (s.slotA > 0.002) {
            val c = out.next(DrawKind.Slot)
            c.mesh = p.family
            LaunchLayout.model(p.slotX, p.mouthY + s.slotRise, 0.0, 0.0, 0.0, 0.0, 1.0, 1.0, 1.0, c.model)
            normalOf(c.model, c.normal)
            c.alpha = s.slotA.toFloat(); c.led = s.led.toFloat()
        }
        // 4. The card: the tile's picture.
        if (s.cardA > 0.002) {
            val c = out.next(DrawKind.Card)
            c.w = s.cardW.toFloat(); c.h = s.cardH.toFloat(); c.radius = (run.cardRadiusDp * (s.cardW / p.tileW)).toFloat()
            LaunchLayout.model(s.cardX, s.cardY, s.cardZ, 0.0, s.cardRotY, 0.0, s.cardW, s.cardH, 1.0, c.model)
            normalOf(c.model, c.normal)
            c.alpha = s.cardA.toFloat()
        }
        // 5. The cartridge or disc, hidden by the slot's front below the mouth.
        if (s.cartA > 0.002) {
            val c = out.next(DrawKind.Cart)
            val ms = meshes.size(p.family)
            c.mesh = p.family
            LaunchLayout.model(
                s.cartX, s.cartY, s.cartZ, s.cartRotX, s.cartRotY, 0.0,
                s.cartScale * p.cartW / ms[0], s.cartScale * p.cartH / ms[1], s.cartScale * p.cartT / ms[2], c.model,
            )
            normalOf(c.model, c.normal)
            c.alpha = s.cartA.toFloat(); c.led = s.led.toFloat()
            c.clipY = (p.mouthY + s.slotRise).toFloat()
            c.hasLabel = run.labelBitmap() != null
            val artAspect = run.labelBitmap()?.let { it.width.toDouble() / it.height } ?: 1.0
            val crop = out.cropTmp
            LaunchScene.labelCrop(artAspect, meshes.labelAspect(p.family), crop)
            for (i in 0 until 4) c.crop[i] = crop[i].toFloat()
        }
        // 6. The glow and the fade to black.
        if (s.glowA > 0.0 || s.fade > 0.0) {
            val c = out.next(DrawKind.Glow)
            c.v[0] = s.glowX.toFloat(); c.v[1] = s.glowY.toFloat(); c.v[2] = s.glowR.toFloat(); c.v[3] = s.glowA.toFloat(); c.v[4] = s.fade.toFloat()
        }
        out.drawsAnything = out.count > 0
    }

    private fun shadow(out: FramePlan, x: Double, y: Double, hw: Double, hh: Double, radius: Double, blur: Double, a: Double) {
        if (a <= 0.001) return
        val c = out.next(DrawKind.Shadow)
        c.v[0] = x.toFloat(); c.v[1] = y.toFloat(); c.v[2] = hw.toFloat(); c.v[3] = hh.toFloat()
        c.v[4] = radius.toFloat(); c.v[5] = maxOf(blur, 0.5).toFloat(); c.v[6] = a.toFloat()
    }

    /** The upper 3x3 of the model matrix without its scale, for normals (the model is a rotation and a scale, so this is the rotation alone). */
    internal fun normalOf(m: FloatArray, n: FloatArray) {
        for (col in 0 until 3) {
            val x = m[col * 4]; val y = m[col * 4 + 1]; val z = m[col * 4 + 2]
            val len = kotlin.math.sqrt(x * x + y * y + z * z).let { if (it < 1e-9f) 1f else it }
            n[col * 3] = x / len; n[col * 3 + 1] = y / len; n[col * 3 + 2] = z / len
        }
    }
}

/** The picture the cartridge's label is printed from: the box art, else the tile's picture (cropped to the label), else none (a plain console-colour label). */
fun LaunchRun.labelBitmap(): android.graphics.Bitmap? = art ?: card

/** Colours for the lit shader's palette, by material index (plastic, label, metal, glass, dark, led, rim, hub, grip, bezel). */
object LaunchPalette {
    const val FLOATS = 30

    fun rgb(hex: String, out: FloatArray, at: Int) {
        // Never throws and allocates nothing: anything that is not six hex digits (after an optional #) is mid grey.
        val o = if (hex.isNotEmpty() && hex[0] == '#') 1 else 0
        var ok = hex.length - o == 6
        if (ok) for (i in 0 until 6) if (Character.digit(hex[o + i], 16) < 0) { ok = false; break }
        for (i in 0 until 3) out[at + i] = if (ok) (Character.digit(hex[o + i * 2], 16) * 16 + Character.digit(hex[o + i * 2 + 1], 16)) / 255f else 0.5f
    }

    fun argb(color: Int, out: FloatArray, at: Int) {
        out[at] = ((color shr 16) and 0xFF) / 255f; out[at + 1] = ((color shr 8) and 0xFF) / 255f; out[at + 2] = (color and 0xFF) / 255f
    }

    private fun set(out: FloatArray, i: Int, r: Float, g: Float, b: Float) { out[i * 3] = r; out[i * 3 + 1] = g; out[i * 3 + 2] = b }

    /** The cartridge's palette in [out] (30 floats). Allocates nothing. */
    fun cart(k: LaunchTokens, systemColor: Int, out: FloatArray) {
        val r = ((systemColor shr 16) and 0xFF) / 255f; val g = ((systemColor shr 8) and 0xFF) / 255f; val b = (systemColor and 0xFF) / 255f
        val sr = r + (1f - r) * k.shellLighten; val sg = g + (1f - g) * k.shellLighten; val sb = b + (1f - b) * k.shellLighten
        set(out, 0, sr, sg, sb)
        set(out, 1, r + (1f - r) * 0.1f, g + (1f - g) * 0.1f, b + (1f - b) * 0.1f)
        rgb(k.contactColor, out, 6)
        set(out, 3, 0.74f, 0.86f, 0.95f)
        set(out, 4, 0.075f, 0.07f, 0.10f)
        set(out, 5, r, g, b)
        set(out, 6, 0.80f, 0.81f, 0.86f)
        set(out, 7, r, g, b)
        set(out, 8, sr * (1 - k.gripDarken), sg * (1 - k.gripDarken), sb * (1 - k.gripDarken))
        set(out, 9, sr * (1 - k.bezelDarken), sg * (1 - k.bezelDarken), sb * (1 - k.bezelDarken))
    }

    /** The slot plate's palette: its own plate, lip and interior, with the console colour for the LED. */
    fun slot(k: LaunchTokens, systemColor: Int, out: FloatArray) {
        for (i in 0 until 10) set(out, i, 0.5f, 0.5f, 0.5f)
        rgb(k.slotColor, out, 0); rgb(k.slotLip, out, 18); rgb(k.slotInterior, out, 12)
        argb(systemColor, out, 15)
    }

    /** The glow's colour: the system colour mixed toward white. */
    fun glow(k: LaunchTokens, systemColor: Int, out: FloatArray) {
        argb(systemColor, out, 0)
        for (i in 0 until 3) out[i] = out[i] + (1f - out[i]) * k.glowMix
    }
}
