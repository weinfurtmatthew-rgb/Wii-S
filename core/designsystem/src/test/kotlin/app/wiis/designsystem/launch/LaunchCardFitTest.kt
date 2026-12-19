package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The flying card is a picture of the real tile: as it looks on screen it never leaves the top screen, and ends 1.30 times the tile. */
class LaunchCardFitTest {
    private val k = LaunchTokens()

    /** The card's four corners as the eye sees them, in top-screen dp: min x, max x, min y, max y. */
    private fun extent(p: SceneParams, s: SceneState): DoubleArray {
        val eye = p.layout
        var x0 = 1e9; var x1 = -1e9; var y0 = 1e9; var y1 = -1e9
        for (sx in listOf(-1.0, 1.0)) for (sy in listOf(-1.0, 1.0)) {
            val dx = sx * s.cardW / 2 * cos(s.cardRotY)
            val z = s.cardZ + sx * s.cardW / 2 * sin(s.cardRotY)
            val persp = eye.eyeZ / (eye.eyeZ - z)
            val x = eye.eyeX + (s.cardX + dx - eye.eyeX) * persp
            val y = eye.eyeY + (s.cardY + sy * s.cardH / 2 - eye.eyeY) * persp
            x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
        }
        return doubleArrayOf(x0, x1, y0, y1)
    }

    private fun tiles(): List<TileRect> {
        val out = ArrayList<TileRect>()
        for ((w, h) in listOf(96.0 to 96.0, 115.0 to 98.0, 196.0 to 196.0, 248.0 to 214.0, 330.0 to 250.0, 420.0 to 300.0, 120.0 to 330.0)) {
            for (fx in listOf(0.0, 0.5, 1.0)) for (fy in listOf(0.0, 0.5, 1.0)) {
                // tiles inside the screen, up to 8 dp from its edges
                out += TileRect(8 + fx * (833 - 16 - w), 8 + fy * (468 - 16 - h), w, h)
            }
        }
        return out
    }

    @Test fun `the projected card stays on the top screen at every moment for every tile`() {
        val s = SceneState()
        val bad = ArrayList<String>()
        for (tile in tiles()) for (single in listOf(false, true)) for (family in listOf(LaunchFamily.Cart, LaunchFamily.Disc)) {
            val p = SceneParams(k, LaunchMode.On, family, false, single, tile)
            var t = 0.0
            while (t <= p.marks.total) {
                LaunchScene.evaluate(t, p, s)
                if (s.cardA > 0.01) {
                    val e = extent(p, s)
                    if (e[0] < -0.5 || e[1] > 833.5 || e[2] < -0.5 || e[3] > 468.5) { bad += "tile ${tile.x.toInt()},${tile.y.toInt()} ${tile.w.toInt()}x${tile.h.toInt()} single=$single at ${t.toInt()}: ${e.map { it.toInt() }}"; break }
                }
                t += 10.0
            }
        }
        assertEquals("card leaves the glass", emptyList<String>(), bad.take(8))
    }

    @Test fun `the card ends 1_30 times the tile as it looks on screen`() {
        val tile = TileRect(100.0, 120.0, 196.0, 196.0)
        val p = SceneParams(k, LaunchMode.On, LaunchFamily.Cart, false, false, tile)
        val s = SceneState()
        LaunchScene.evaluate(p.marks.flyEnd.toDouble(), p, s)
        val persp = p.layout.eyeZ / (p.layout.eyeZ - s.cardZ)
        assertEquals(1.30, s.cardW * persp / tile.w, 0.01)
        assertEquals(1.30, s.cardH * persp / tile.h, 0.01)
    }

    @Test fun `a hero-sized tile is held to the screen with its margin`() {
        val tile = TileRect(60.0, 70.0, 420.0, 300.0)
        val p = SceneParams(k, LaunchMode.On, LaunchFamily.Cart, false, false, tile)
        val s = SceneState()
        LaunchScene.evaluate(p.marks.flyEnd.toDouble(), p, s)
        val e = extent(p, s)
        val m = k.cardMarginDp.toDouble()
        assertTrue("top ${e[2]} bottom ${e[3]}", e[2] >= m - 0.5 && e[3] <= 468 - m + 0.5)
        assertTrue("left ${e[0]} right ${e[1]}", e[0] >= m - 0.5 && e[1] <= 833 - m + 0.5)
        assertTrue("it is not shrunk below the tile it came from", abs(e[3] - e[2]) > 0)
    }
}
