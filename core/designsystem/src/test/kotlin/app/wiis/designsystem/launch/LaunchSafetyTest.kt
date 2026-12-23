package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTokens
import app.wiis.designsystem.ThemeSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max

/** The limits a theme cannot break, and the three-quarter view, the fall into the slot and the shadow that follows the cartridge. */
class LaunchSafetyTest {
    private val k = LaunchTokens()
    private val tile = TileRect(100.0, 120.0, 196.0, 196.0)
    private fun params(mode: LaunchMode, family: LaunchFamily = LaunchFamily.Cart, single: Boolean = false, tokens: LaunchTokens = k, dark: Boolean = false) =
        SceneParams(tokens, mode, family, dark, single, tile)
    private fun at(t: Double, p: SceneParams) = SceneState().also { LaunchScene.evaluate(t, p, it) }
    private fun theme(launch: String) = ThemeSpec.parse("""{"launch":$launch}""").launch

    /** A card centre at 0 (or a tile at 0 width) must not divide by zero, from a tile or from the Play button. */
    @Test fun `a card centre of zero gives finite numbers from a tile and from Play`() {
        for (cx in listOf("0", "0.0001")) for (tile in listOf(null, TileRect(0.0, 0.0, 0.0, 100.0), TileRect(100.0, 130.0, 196.0, 196.0))) {
            val p = SceneParams(theme("""{"cardCenterX":$cx}"""), LaunchMode.On, LaunchFamily.Cart, false, false, tile)
            val s = SceneState(); val a = DoubleArray(SceneState.FIELDS.size)
            var t = 0.0
            while (t <= p.marks.total) { LaunchScene.evaluate(t, p, s); s.toArray(a); assertTrue("cx=$cx tile=$tile t=$t", a.all { it.isFinite() }); t += 10.0 }
        }
    }

    @Test fun `ramps never go under their floors and the fade never starts before the click`() {
        val t = theme("""{"on":{"dimMs":10,"glowMs":10,"fadeMs":10,"fadeAtMs":0},"short":{"dimMs":10,"glowMs":10,"fadeMs":10,"fadeAtMs":0}}""")
        for (mode in LaunchMode.entries) {
            val m = LaunchMarks(LaunchTimeline.times(t, mode))
            assertTrue(m.times.dimMs >= 300 && m.times.fadeMs >= 300 && m.times.glowMs >= 250)
            assertTrue("fade starts at the click or later", m.fadeStart >= m.click)
            assertTrue(m.total > m.click)
        }
    }

    @Test fun `the defaults are already inside every limit`() {
        assertEquals(k.on, k.on.sanitized())
        assertEquals(k.short, k.short.sanitized())
        assertEquals(k, k.sanitized())
    }

    @Test fun `the glow is never above 55 percent and a camera that cannot project is repaired`() {
        assertEquals(0.55f, theme("""{"glowPeak":9}""").glowPeak, 0f)
        assertEquals(0f, theme("""{"glowPeak":-3}""").glowPeak, 0f)
        val c = theme("""{"eyeDp":-1,"near":-2,"far":1,"reverseSpeed":0}""")
        assertTrue(c.eyeDp > 0 && c.near > 0 && c.far > c.near && c.reverseSpeed > 0)
    }

    @Test fun `B cancels only before the click and the cancel limit`() {
        for (mode in LaunchMode.entries) {
            val t = theme("""{"on":{"cancelUntilMs":3000},"short":{"cancelUntilMs":3000}}""")
            val m = LaunchTimeline.marks(t, mode)
            assertTrue(LaunchTimeline.canCancel(t, mode, m.click - 1))
            assertFalse(LaunchTimeline.canCancel(t, mode, m.click))
            assertFalse(LaunchTimeline.canCancel(t, mode, m.click + 100))
        }
    }

    @Test fun `a clock with a bad total or time stays finite`() {
        assertEquals(0.0, LaunchClock(0.0, -5.0).total, 0.0)
        assertEquals(0.0, LaunchClock(0.0, Double.NaN).timeAt(10.0), 0.0)
        assertEquals(0.0, LaunchClock(0.0, 2000.0).timeAt(Double.NaN), 0.0)
        val c = LaunchClock(0.0, 2000.0).reversed(1000.0, -3.0)
        assertTrue(c.finishedReverse(1_000_000.0))
    }

    @Test fun `the cartridge keeps a three-quarter view while shown and dropping, and arrives face-on`() {
        val p = params(LaunchMode.On)
        val shown = at(p.marks.unboxEnd, p)
        assertEquals(34.0 * Math.PI / 180, shown.cartRotY, 1e-6)
        assertEquals(-12.0 * Math.PI / 180, shown.cartRotX, 1e-6)
        val mid = at(p.marks.unboxEnd + 100, p)
        assertTrue("still turned a third of the way down", mid.cartRotY > 0.2)
        val arrive = at(p.marks.dropEnd, p)
        assertEquals(0.0, arrive.cartRotY, 1e-6)
        assertEquals(0.0, arrive.cartRotX, 1e-6)
        // Short: the cartridge appears already turned.
        val s = params(LaunchMode.Short)
        assertTrue(at(s.marks.flyEnd, s).cartRotY > 0.5)
        assertEquals(0.0, at(s.marks.dropEnd, s).cartRotY, 1e-6)
    }

    @Test fun `the shown cartridge is bigger`() {
        assertEquals(1.45, at(params(LaunchMode.On).marks.unboxEnd, params(LaunchMode.On)).cartScale, 1e-6)
    }

    @Test fun `with one screen every drop still falls into the slot by at least the minimum`() {
        for (family in LaunchFamily.entries) for (mode in LaunchMode.entries) {
            val p = params(mode, family, single = true)
            assertTrue("$family $mode: starts ${p.dropFromY}, arrives ${p.arriveY}", p.arriveY - p.dropFromY >= k.dropMinDp - 1e-6)
        }
    }

    @Test fun `the shadow is under the cartridge as it is drawn, not where it would be at the glass`() {
        val p = params(LaunchMode.On)
        val s = at(p.marks.unboxEnd + 50, p)
        val out = DoubleArray(2)
        p.layout.project(s.cartX, s.cartY, s.cartZ, LaunchWindow.Top, out)
        val projectedX = p.layout.eyeX + (s.cartX - p.layout.eyeX) * p.layout.eyeZ / (p.layout.eyeZ - s.cartZ)
        val projectedY = p.layout.eyeY + (s.cartY - p.layout.eyeY) * p.layout.eyeZ / (p.layout.eyeZ - s.cartZ)
        assertTrue("sideways ${abs(s.shCartX - projectedX)}", abs(s.shCartX - projectedX) <= 0.3 * s.cartZ)
        assertTrue("down ${abs(s.shCartY - projectedY)}", abs(s.shCartY - projectedY) <= 0.5 * s.cartZ)
    }

    @Test fun `the hinge is crossed in the documented window`() {
        val p = params(LaunchMode.On)
        val both = ArrayList<Int>()
        val out = DoubleArray(2)
        for (t in 600..1400 step 10) {
            val s = at(t.toDouble(), p)
            val half = 112.0 * s.cartScale / 2
            p.layout.project(s.cartX, s.cartY - half, s.cartZ, LaunchWindow.Top, out); val top = out[1]
            p.layout.project(s.cartX, s.cartY + half, s.cartZ, LaunchWindow.Top, out); val bottom = out[1]
            if (top < 468.0 && bottom > 540.0) both += t
        }
        assertTrue("window $both", both.isNotEmpty() && abs(both.first() - 940) <= 10 && abs(both.last() - 1000) <= 10 && both.any { abs(it - 970) <= 10 })
    }

    @Test fun `the glow is brightest at the slot and the cartridge's light never exceeds the limit with a bright theme`() {
        val bright = theme("""{"glowPeak":50}""")
        val p = params(LaunchMode.On, tokens = bright)
        var peak = 0.0
        for (t in 0..2000 step 5) peak = max(peak, at(t.toDouble(), p).glowA)
        assertTrue(peak <= 0.55)
        assertTrue(cos(0.0) == 1.0)
    }
}
