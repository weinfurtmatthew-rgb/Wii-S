package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class LaunchSceneTest {
    private val k = LaunchTokens()
    private val tile = TileRect(100.0, 120.0, 196.0, 196.0)

    private fun params(mode: LaunchMode, family: LaunchFamily = LaunchFamily.Cart, dark: Boolean = false, single: Boolean = false, t: TileRect? = tile) =
        SceneParams(k, mode, family, dark, single, t)

    private fun at(t: Double, p: SceneParams): SceneState = SceneState().also { LaunchScene.evaluate(t, p, it) }

    @Test fun `at t = 0 the card is exactly the tile`() {
        for (mode in LaunchMode.entries) {
            val s = at(0.0, params(mode))
            assertEquals(198.0, s.cardX, 1e-9)
            assertEquals(218.0, s.cardY, 0.0)
            assertEquals(0.0, s.cardZ, 0.0)
            assertEquals(196.0, s.cardW, 1e-9)
            assertEquals(196.0, s.cardH, 1e-9)
            assertEquals(0.0, s.cardRotY, 0.0)
            assertEquals(1.0, s.cardA, 0.0)
            assertEquals("the cartridge is not drawn yet", 0.0, s.cartA, 0.0)
            assertEquals(0.0, s.shCardA, 0.0)
            assertEquals(0.0, s.fade, 0.0)
            assertEquals(0.0, s.glowA, 0.0)
        }
    }

    @Test fun `a launch from the bottom Play button starts at the middle, small and clear`() {
        val p = params(LaunchMode.On, t = null)
        val start = at(0.0, p)
        assertEquals(416.5, start.cardX, 0.0)
        assertEquals(190.0, start.cardY, 0.0)
        assertEquals(0.0, start.cardA, 0.0)
        assertEquals(196.0 * 0.8, start.cardW, 1e-4)
        val end = at(420.0, p)
        assertEquals(1.0, end.cardA, 1e-9)
        assertEquals(196.0 * 1.3, end.cardW * p.cardLiftPersp, 1e-4) // as it looks, perspective included
    }

    @Test fun `the card reaches the middle at 1_3x and 180 dp`() {
        val s = at(420.0, params(LaunchMode.On))
        assertEquals(416.5, s.cardX, 1e-9)
        assertEquals(190.0, s.cardY, 1e-9)
        assertEquals(180.0, s.cardZ, 1e-9)
        assertEquals(196.0 * 1.3, s.cardW * (1400.0 / (1400.0 - 180.0)), 1e-4) // 1.30 as it looks, perspective included
        assertEquals(0.0, s.cardRotY, 1e-9)
    }

    @Test fun `the cartridge slides out of the card, then the card fades`() {
        val p = params(LaunchMode.On)
        val mid = at(530.0, p)
        assertEquals(1.0, mid.cartA, 0.0)
        assertTrue("below the card's middle", mid.cartY > 190.0)
        assertEquals(1.0, mid.cardA, 1e-9)
        val hold = at(780.0, p)
        assertTrue("lifting toward you", hold.cartZ > mid.cartZ)
        assertEquals(240.0, at(840.0, p).cartZ, 1e-6)
        assertTrue("clear of the card by the gap", hold.cartY - 112.0 * 1.25 / 2 >= 190.0 + 196.0 * p.cardEndScale / 2 + 14.0 - 1e-3)
        assertTrue(hold.cardA < 1.0)
        assertEquals(0.0, at(840.0, p).cardA, 1e-9)
    }

    /** The cartridge's top and bottom edges on the combined canvas (y down, the top screen is 0..468 and the bottom screen starts at 540). */
    private fun cartEdges(t: Double, p: SceneParams): Pair<Double, Double> {
        val s = at(t, p)
        val half = 112.0 * s.cartScale / 2
        val out = DoubleArray(2)
        p.layout.project(s.cartX, s.cartY - half * cos(s.cartRotX), s.cartZ, LaunchWindow.Top, out); val top = out[1]
        p.layout.project(s.cartX, s.cartY + half * cos(s.cartRotX), s.cartZ, LaunchWindow.Top, out)
        return top to out[1]
    }

    @Test fun `a small tile grows until it covers the cartridge`() {
        val p = params(LaunchMode.On, t = TileRect(50.0, 50.0, 96.0, 96.0))
        val s = at(420.0, p)
        assertEquals(240.0, s.cardW * p.cardLiftPersp, 1e-4)
        assertEquals(240.0, s.cardH * p.cardLiftPersp, 1e-4)
        val standard = params(LaunchMode.On)
        assertEquals(1.3, standard.cardEndScale * standard.cardLiftPersp, 1e-6)
        // The hero card (wide) still grows by the theme's scale.
        val hero = params(LaunchMode.On, t = TileRect(40.0, 90.0, 360.0, 190.0))
        assertEquals(1.3, hero.cardEndScale * hero.cardLiftPersp, 1e-6)
    }

    @Test fun `the cartridge stays behind the card while it waits and slides out`() {
        for (tile in listOf(tile, TileRect(50.0, 50.0, 96.0, 96.0))) for (family in LaunchFamily.entries) {
            val p = params(LaunchMode.On, family, t = tile)
            for (t in 420..560 step 10) {
                val s = at(t.toDouble(), p)
                // The turned cartridge's nearest corner (half its width at the turn, plus half its thickness) is behind the card's plane.
                val reach = (p.cartW / 2 * abs(sin(s.cartRotY)) + p.cartT / 2) * s.cartScale
                assertTrue("$family at $t: cart front ${s.cartZ + reach} vs card ${s.cardZ}", s.cartZ + reach <= s.cardZ + 1e-6)
            }
        }
    }

    @Test fun `label art is centre-cropped to the label's shape`() {
        val out = DoubleArray(4)
        LaunchScene.labelCrop(2.0, 1.0, out)
        assertEquals(0.25, out[0], 1e-9); assertEquals(0.0, out[1], 1e-9); assertEquals(0.5, out[2], 1e-9); assertEquals(1.0, out[3], 1e-9)
        LaunchScene.labelCrop(0.5, 1.0, out)
        assertEquals(0.0, out[0], 1e-9); assertEquals(0.25, out[1], 1e-9); assertEquals(1.0, out[2], 1e-9); assertEquals(0.5, out[3], 1e-9)
        LaunchScene.labelCrop(1.0, 1.0, out)
        assertEquals(1.0, out[2], 1e-9); assertEquals(1.0, out[3], 1e-9)
        LaunchScene.labelCrop(0.0, 1.0, out)
        assertEquals(1.0, out[2], 1e-9)
    }

    @Test fun `the cartridge crosses the hinge in one continuous perspective, on both screens at once for a moment`() {
        val p = params(LaunchMode.On)
        var both = 0; var onlyBottomAfter = false; var lastTop = -1e9
        for (t in 840..1240 step 10) {
            val (top, bottom) = cartEdges(t.toDouble(), p)
            if (top < 468.0 && bottom > 540.0) both++
            if (top > 540.0) onlyBottomAfter = true
            assertTrue("moves down only", top >= lastTop - 1e-6); lastTop = top
        }
        assertTrue("some frames straddle the hinge", both >= 3)
        assertTrue(onlyBottomAfter)
        // The gap shows on neither screen: there is a moment the cartridge's middle is in it.
        var inGap = false
        for (t in 840..1240 step 5) { val (top, bottom) = cartEdges(t.toDouble(), p); if ((top + bottom) / 2 in 468.0..540.0) inGap = true }
        assertTrue(inGap)
    }

    @Test fun `the cartridge seats in the slot, clicks and rests`() {
        val p = params(LaunchMode.On)
        val arrive = at(1240.0, p)
        assertEquals(416.5, arrive.cartX, 1e-9)
        assertEquals(p.arriveY, arrive.cartY, 1e-9)
        assertEquals(0.0, arrive.cartRotX, 1e-9)
        val click = at(1340.0, p)
        assertEquals(p.arriveY + p.seatDepth + 2.5, click.cartY, 1e-4)
        val rest = at(1400.0, p)
        assertEquals(p.arriveY + p.seatDepth + 1.0, rest.cartY, 1e-4)
        assertEquals(rest.cartY, at(2000.0, p).cartY, 1e-9)
        // Past the lip: the lower 62% is inside, so the centre is below the mouth.
        assertTrue(rest.cartY > p.mouthY)
        assertEquals(p.mouthY - 112.0 / 2 + 0.62 * 112.0 + 1.0, rest.cartY, 1e-4)
        assertEquals(0.0, at(1239.0, p).led, 0.0)
        assertEquals(1.0, at(1340.0 + 60.0, p).led, 1e-9)
        assertEquals(0.8, at(1340.0 + 160.0, p).led, 1e-6)
        assertEquals(0.8, at(1999.0, p).led, 1e-6)
    }

    @Test fun `a disc stands at 65 degrees in the slot`() {
        val p = params(LaunchMode.On, LaunchFamily.Disc)
        val rest = at(1500.0, p)
        assertEquals(-65.0 * Math.PI / 180, rest.cartRotX, 1e-9)
        assertEquals(150.0 * cos(65.0 * Math.PI / 180), p.extentY, 1e-9)
        assertTrue("the lowest edge clears the glass", rest.cartZ >= 1.0 + 75.0 * sin(65.0 * Math.PI / 180) - 1e-6)
    }

    @Test fun `the glow starts at the slot, covers both screens before the fade and never passes 55 percent`() {
        for (mode in LaunchMode.entries) {
            for (single in listOf(false, true)) {
                val p = params(mode, single = single)
                assertEquals(0.0, at(p.marks.seatEnd - 1, p).glowR, 0.0)
                val s0 = at(p.marks.seatEnd + 1, p)
                assertEquals(p.slotX, s0.glowX, 0.0)
                assertEquals(p.mouthY, s0.glowY, 0.0)
                assertTrue(s0.glowR < 30.0)
                var peak = 0.0
                for (t in 0..p.marks.total.toInt() step 5) peak = max(peak, at(t.toDouble(), p).glowA)
                assertTrue("peak $peak", peak <= 0.55 + 1e-6)
                assertTrue(peak > 0.5)
                // At the start of the fade the glow reaches the farthest corner of each screen.
                val s = at(p.marks.fadeStart, p)
                val corners = listOf(0.0 to 0.0, 833.0 to 0.0, 0.0 to 468.0, 833.0 to 468.0) +
                    (p.layout.bottom?.let { b -> listOf(b.x0 to b.y0, b.x1 to b.y0) } ?: emptyList())
                for ((x, y) in corners) assertTrue("corner $x,$y at r ${s.glowR}", hypot(x - s.glowX, y - s.glowY) <= s.glowR + 1e-6)
            }
        }
    }

    @Test fun `with no bottom screen the slot is 70 dp above the top screen's bottom edge`() {
        val p = params(LaunchMode.On, single = true)
        assertEquals(468.0 - 70.0, p.mouthY, 0.0)
        assertEquals(null, p.layout.bottom)
        val q = params(LaunchMode.On)
        assertEquals(468.0 + 72.0 + 468.0 - 90.0, q.mouthY, 0.0)
    }

    @Test fun `the fade ends fully black at the total`() {
        for (mode in LaunchMode.entries) {
            val p = params(mode)
            assertEquals(0.0, at(p.marks.fadeStart, p).fade, 0.0)
            assertEquals(1.0, at(p.marks.total, p).fade, 0.0)
            assertEquals(1.0, at(p.marks.total + 500, p).fade, 0.0)
            assertEquals(at(0.0, p).cardX, at(-50.0, p).cardX, 0.0)
        }
    }

    @Test fun `Short swaps in place, then flies straight to the slot`() {
        val p = params(LaunchMode.Short)
        val mid = at(55.0, p)
        assertTrue(mid.cardA in 0.4..0.6)
        assertEquals(mid.cardA + mid.cartA, 1.0, 1e-9)
        assertEquals(198.0, mid.cartX, 1e-9)
        val fly = at(350.0, p)
        assertTrue(fly.cartY > 218.0)
        assertEquals(0.0, fly.cardA, 0.0)
        assertEquals(p.arriveY, at(590.0, p).cartY, 1e-9)
        assertEquals(p.arriveY + p.seatDepth + 2.5, at(650.0, p).cartY, 1e-4)
    }

    @Test fun `evaluate gives identical numbers on every call and allocates nothing`() {
        val p = params(LaunchMode.On)
        val a = SceneState(); val b = SceneState()
        val x = DoubleArray(SceneState.FIELDS.size); val y = DoubleArray(SceneState.FIELDS.size)
        for (t in 0..2000 step 37) {
            LaunchScene.evaluate(t.toDouble(), p, a); LaunchScene.evaluate(t.toDouble(), p, b)
            a.toArray(x); b.toArray(y)
            assertTrue(x.contentEquals(y))
        }
        // The JVM's per-thread allocation counter, reached by reflection (the module is not on the compile path).
        val factory = Class.forName("java.lang.management.ManagementFactory")
        val bean = factory.getMethod("getThreadMXBean").invoke(null)
        val counter = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        val id = Thread.currentThread().id
        fun allocated(): Long = counter.invoke(bean, id) as Long
        repeat(2000) { LaunchScene.evaluate((it % 2000).toDouble(), p, a) } // warm up
        val before = allocated()
        repeat(20000) { LaunchScene.evaluate((it % 2000).toDouble(), p, a) }
        val used = allocated() - before
        assertTrue("allocated $used bytes", used < 4096)
        assertEquals(SceneState.FIELDS.size, x.size)
    }

    /** The screen's brightness over a mid-grey interface never reverses more than twice in a second and never steps faster than 15 percent per 50 ms. */
    @Test fun `no flashing for any mode, shape, light or dark`() {
        val scratch = SceneState()
        for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) for (dark in listOf(false, true)) {
            val p = params(mode, family, dark)
            val n = (p.marks.total / 5).toInt() + 20
            val b = DoubleArray(n) { LaunchScene.brightness(it * 5.0, p, scratch) }
            for (i in 10 until n) assertTrue("$mode $family dark=$dark step at ${i * 5}: ${abs(b[i] - b[i - 10])}", abs(b[i] - b[i - 10]) <= 0.15 + 1e-9)
            // Reversals: direction changes of the smoothed series that move by at least 0.5 percent.
            var dir = 0; var anchor = b[0]; val turns = ArrayList<Int>()
            for (i in 1 until n) {
                val d = b[i] - anchor
                if (abs(d) < 0.005) continue
                val nd = if (d > 0) 1 else -1
                if (dir != 0 && nd != dir) turns += i
                dir = nd; anchor = b[i]
            }
            for (i in turns.indices) {
                val inWindow = turns.count { it >= turns[i] && it < turns[i] + 200 }
                assertTrue("$mode $family dark=$dark: $inWindow reversals within 1 s", inWindow <= 2)
            }
            assertTrue(turns.size <= 2)
        }
    }

    @Test fun `light and dark differ only in the dim and the shadow`() {
        val light = params(LaunchMode.On, dark = false); val dark = params(LaunchMode.On, dark = true)
        assertEquals(0.6, light.dim, 1e-6); assertEquals(0.7, dark.dim, 1e-6)
        val a = at(700.0, light); val b = at(700.0, dark)
        assertEquals(a.cartY, b.cartY, 0.0)
        assertEquals(a.dim, b.dim, 0.0)
        assertEquals(0.35 / 0.50, a.shCartA / b.shCartA, 1e-6)
    }

    @Test fun `Short cancel closes before the click so min cannot pass it`() {
        assertEquals(600, min(k.short.cancelUntilMs, 650))
        assertFalse(LaunchTimeline.canCancel(k, LaunchMode.Short, 650.0))
    }
}
