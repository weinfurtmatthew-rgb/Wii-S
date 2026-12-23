package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchCameraTest {
    private val k = LaunchTokens()

    private fun clip(m: FloatArray, x: Double, y: Double, z: Double): DoubleArray {
        val v = doubleArrayOf(x, y, z, 1.0)
        val out = DoubleArray(4)
        for (r in 0 until 4) for (c in 0 until 4) out[r] += m[c * 4 + r] * v[c]
        return out
    }
    private fun ndc(m: FloatArray, x: Double, y: Double, z: Double): DoubleArray { val c = clip(m, x, y, z); return doubleArrayOf(c[0] / c[3], c[1] / c[3], c[2] / c[3]) }

    @Test fun `the world matches the plan`() {
        val l = LaunchLayout(k, false)
        assertEquals(833.0, l.top.x1, 0.0); assertEquals(468.0, l.top.y1, 0.0)
        val b = l.bottom!!
        assertEquals(147.5, b.x0, 0.0); assertEquals(685.5, b.x1, 0.0)
        assertEquals(540.0, b.y0, 0.0); assertEquals(1008.0, b.y1, 0.0)
        assertEquals(416.5, l.eyeX, 0.0); assertEquals(504.0, l.eyeY, 0.0); assertEquals(1400.0, l.eyeZ, 0.0)
    }

    @Test fun `each window's plane z = 0 maps to its whole screen`() {
        val l = LaunchLayout(k, false)
        val m = FloatArray(16)
        l.viewProjection(LaunchWindow.Top, m)
        val tl = ndc(m, 0.0, 0.0, 0.0); val br = ndc(m, 833.0, 468.0, 0.0)
        assertEquals(-1.0, tl[0], 1e-5); assertEquals(1.0, tl[1], 1e-5)
        assertEquals(1.0, br[0], 1e-5); assertEquals(-1.0, br[1], 1e-5)
        val b = l.bottom!!
        l.viewProjection(LaunchWindow.Bottom, m)
        val btl = ndc(m, b.x0, b.y0, 0.0); val bbr = ndc(m, b.x1, b.y1, 0.0)
        assertEquals(-1.0, btl[0], 1e-5); assertEquals(1.0, btl[1], 1e-5)
        assertEquals(1.0, bbr[0], 1e-5); assertEquals(-1.0, bbr[1], 1e-5)
    }

    @Test fun `z = 0 is drawn 1 to 1 in dp and perspective is shared across the hinge`() {
        val l = LaunchLayout(k, false)
        val out = DoubleArray(2)
        l.project(123.0, 45.0, 0.0, LaunchWindow.Top, out)
        assertEquals(123.0, out[0], 1e-9); assertEquals(45.0, out[1], 1e-9)
        val b = l.bottom!!
        l.project(300.0, 700.0, 0.0, LaunchWindow.Bottom, out)
        assertEquals(300.0 - b.x0, out[0], 1e-9); assertEquals(700.0 - b.y0, out[1], 1e-9)
        // The same point seen from both windows lands at the same canvas place.
        l.project(300.0, 480.0, 150.0, LaunchWindow.Top, out); val topY = out[1]
        l.project(300.0, 480.0, 150.0, LaunchWindow.Bottom, out)
        assertEquals(topY, out[1] + b.y0, 1e-9)
        // Things nearer the viewer look larger.
        l.project(0.0, 0.0, 200.0, LaunchWindow.Top, out)
        assertTrue(out[0] < 0.0)
    }

    @Test fun `the matrix agrees with the projection formula for points above the glass`() {
        val l = LaunchLayout(k, false)
        val m = FloatArray(16); val out = DoubleArray(2)
        for (w in LaunchWindow.entries) {
            l.viewProjection(w, m)
            val r = l.rect(w)
            for ((x, y, z) in listOf(Triple(400.0, 300.0, 120.0), Triple(500.0, 700.0, 30.0), Triple(250.0, 900.0, 240.0))) {
                val n = ndc(m, x, y, z)
                l.project(x, y, z, w, out)
                assertEquals((out[0] / r.width) * 2 - 1, n[0], 1e-4)
                assertEquals(1 - (out[1] / r.height) * 2, n[1], 1e-4)
            }
        }
    }

    @Test fun `with no bottom screen the eye is over the top screen`() {
        val l = LaunchLayout(k, true)
        assertEquals(234.0, l.eyeY, 0.0)
        val m = FloatArray(16)
        l.viewProjection(LaunchWindow.Bottom, m) // falls back to the top rectangle
        val tl = ndc(m, 0.0, 0.0, 0.0)
        assertEquals(-1.0, tl[0], 1e-5)
    }

    @Test fun `model matrix places and turns a point`() {
        val m = FloatArray(16)
        LaunchLayout.model(10.0, 20.0, 30.0, 0.0, 0.0, 0.0, 2.0, 3.0, 4.0, m)
        assertEquals(10f, m[12], 0f); assertEquals(2f, m[0], 0f); assertEquals(3f, m[5], 0f); assertEquals(4f, m[10], 0f)
        // A quarter turn about z sends +x to +y.
        LaunchLayout.model(0.0, 0.0, 0.0, 0.0, 0.0, Math.PI / 2, 1.0, 1.0, 1.0, m)
        assertEquals(0f, m[0], 1e-6f); assertEquals(1f, m[1], 1e-6f)
        // A tilt about x with a negative angle sends the lower edge (+y) away from the viewer (-z).
        LaunchLayout.model(0.0, 0.0, 0.0, -Math.PI / 6, 0.0, 0.0, 1.0, 1.0, 1.0, m)
        assertTrue(m[6] < 0f)
    }
}
