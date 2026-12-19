package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTokens
import kotlin.math.cos
import kotlin.math.sin

/** The two windows of the one world. */
enum class LaunchWindow { Top, Bottom }

/** A rectangle in world dp (x right, y down). */
class WorldRect(val x0: Double, val y0: Double, val x1: Double, val y1: Double) {
    val width: Double get() = x1 - x0
    val height: Double get() = y1 - y0
}

/**
 * The world both windows draw. Units are dp: x right, y down, z toward the viewer. The top screen
 * is (0,0)-(833,468); the bottom screen is centred under it, a hinge gap lower. One eye sits in
 * front of the middle of the whole canvas, and each window renders the part of that one perspective
 * view that covers its own rectangle (an off-axis frustum), so perspective continues across the
 * hinge. Anything at z = 0 is drawn 1:1 in dp.
 *
 * With [singleScreen] (no bottom screen) the world is only the top screen.
 */
class LaunchLayout(val tokens: LaunchTokens, val singleScreen: Boolean) {
    val top = WorldRect(0.0, 0.0, TOP_W, TOP_H)
    val bottom: WorldRect? =
        if (singleScreen) null
        else WorldRect((TOP_W - BOTTOM_W) / 2, TOP_H + tokens.hingeGapDp, (TOP_W + BOTTOM_W) / 2, TOP_H + tokens.hingeGapDp + BOTTOM_H)
    val eyeX: Double = TOP_W / 2
    val eyeY: Double = (bottom?.y1 ?: TOP_H) / 2
    val eyeZ: Double = tokens.eyeDp.toDouble()

    /** The slot's mouth: centred on the bottom screen, [LaunchTokens.slotMouthDp] above its bottom edge. */
    val slotX: Double = TOP_W / 2
    val mouthY: Double = if (bottom != null) bottom.y1 - tokens.slotMouthDp else TOP_H - tokens.singleSlotDp

    fun rect(window: LaunchWindow): WorldRect = if (window == LaunchWindow.Top) top else bottom ?: top

    /** Where a world point lands in [window], in that window's own dp (0,0 at its top left). */
    fun project(x: Double, y: Double, z: Double, window: LaunchWindow, out: DoubleArray) {
        val s = eyeZ / (eyeZ - z)
        val r = rect(window)
        out[0] = eyeX + (x - eyeX) * s - r.x0
        out[1] = eyeY + (y - eyeY) * s - r.y0
    }

    /** The off-axis frustum of [window] as left, right, bottom, top, near, far at the near plane. */
    fun frustum(window: LaunchWindow, out: DoubleArray) {
        val r = rect(window)
        val n = tokens.near.toDouble()
        val k = n / eyeZ
        out[0] = (r.x0 - eyeX) * k
        out[1] = (r.x1 - eyeX) * k
        out[2] = -(r.y1 - eyeY) * k
        out[3] = -(r.y0 - eyeY) * k
        out[4] = n
        out[5] = tokens.far.toDouble()
    }

    /** View-projection for [window], column-major for OpenGL: world (y down) to clip space. Writes into [out]; allocates nothing. */
    fun viewProjection(window: LaunchWindow, out: FloatArray) {
        val r = rect(window)
        val n = tokens.near.toDouble()
        val fa = tokens.far.toDouble()
        val k = n / eyeZ
        val l = (r.x0 - eyeX) * k
        val rt = (r.x1 - eyeX) * k
        val b = -(r.y1 - eyeY) * k
        val t = -(r.y0 - eyeY) * k
        // Projection (glFrustum), then the view: x - eyeX, flip y, z - eyeZ.
        val p00 = 2 * n / (rt - l); val p02 = (rt + l) / (rt - l)
        val p11 = 2 * n / (t - b); val p12 = (t + b) / (t - b)
        val p22 = -(fa + n) / (fa - n); val p23 = -2 * fa * n / (fa - n)
        out[0] = p00.toFloat(); out[1] = 0f; out[2] = 0f; out[3] = 0f
        out[4] = 0f; out[5] = (-p11).toFloat(); out[6] = 0f; out[7] = 0f
        out[8] = p02.toFloat(); out[9] = p12.toFloat(); out[10] = p22.toFloat(); out[11] = -1f
        out[12] = (-p00 * eyeX - p02 * eyeZ).toFloat()
        out[13] = (p11 * eyeY - p12 * eyeZ).toFloat()
        out[14] = (-p22 * eyeZ + p23).toFloat()
        out[15] = eyeZ.toFloat()
    }

    companion object {
        const val TOP_W = 833.0
        const val TOP_H = 468.0
        const val BOTTOM_W = 538.0
        const val BOTTOM_H = 468.0

        /** Column-major model matrix: translate * Rz * Ry * Rx * scale, angles in radians. */
        fun model(cx: Double, cy: Double, cz: Double, rx: Double, ry: Double, rz: Double, sx: Double, sy: Double, sz: Double, out: FloatArray) {
            val cxr = cos(rx); val sxr = sin(rx)
            val cyr = cos(ry); val syr = sin(ry)
            val czr = cos(rz); val szr = sin(rz)
            // R = Rz * Ry * Rx
            val r00 = czr * cyr; val r01 = czr * syr * sxr - szr * cxr; val r02 = czr * syr * cxr + szr * sxr
            val r10 = szr * cyr; val r11 = szr * syr * sxr + czr * cxr; val r12 = szr * syr * cxr - czr * sxr
            val r20 = -syr; val r21 = cyr * sxr; val r22 = cyr * cxr
            out[0] = (r00 * sx).toFloat(); out[1] = (r10 * sx).toFloat(); out[2] = (r20 * sx).toFloat(); out[3] = 0f
            out[4] = (r01 * sy).toFloat(); out[5] = (r11 * sy).toFloat(); out[6] = (r21 * sy).toFloat(); out[7] = 0f
            out[8] = (r02 * sz).toFloat(); out[9] = (r12 * sz).toFloat(); out[10] = (r22 * sz).toFloat(); out[11] = 0f
            out[12] = cx.toFloat(); out[13] = cy.toFloat(); out[14] = cz.toFloat(); out[15] = 1f
        }
    }
}
