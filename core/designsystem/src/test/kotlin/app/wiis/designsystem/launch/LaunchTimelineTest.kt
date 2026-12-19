package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchTimelineTest {
    private val k = LaunchTokens()

    @Test fun `On marks match the plan`() {
        val m = LaunchTimeline.marks(k, LaunchMode.On)
        assertEquals(420.0, m.flyEnd, 0.0)
        assertEquals(840.0, m.unboxEnd, 0.0)
        assertEquals(1240.0, m.dropEnd, 0.0)
        assertEquals(1400.0, m.seatEnd, 0.0)
        assertEquals(1340.0, m.click, 0.0)
        assertEquals(1800.0, m.glowEnd, 0.0)
        assertEquals(1700.0, m.fadeStart, 0.0)
        assertEquals(2000.0, m.total, 0.0)
    }

    @Test fun `Short marks match the plan`() {
        val m = LaunchTimeline.marks(k, LaunchMode.Short)
        assertEquals(110.0, m.flyEnd, 0.0)
        assertEquals(110.0, m.unboxEnd, 0.0)
        assertEquals(590.0, m.dropEnd, 0.0)
        assertEquals(690.0, m.seatEnd, 0.0)
        assertEquals(650.0, m.click, 0.0)
        assertEquals(950.0, m.glowEnd, 0.0)
        assertEquals(800.0, m.fadeStart, 0.0)
        assertEquals(1100.0, m.total, 0.0)
    }

    @Test fun `cues sit where the plan puts the sounds`() {
        val on = LaunchTimeline.cues(k, LaunchMode.On).map { it.event to it.atMs }
        assertEquals(listOf("whoosh" to 0.0, "whoosh" to 840.0, "seat" to 1340.0, "hum" to 1400.0), on)
        val short = LaunchTimeline.cues(k, LaunchMode.Short).map { it.event to it.atMs }
        assertEquals(listOf("whoosh" to 110.0, "seat" to 650.0, "hum" to 690.0), short)
    }

    @Test fun `B cancels only before the click`() {
        assertTrue(LaunchTimeline.canCancel(k, LaunchMode.On, 1000.0))
        assertTrue(LaunchTimeline.canCancel(k, LaunchMode.On, 1299.0))
        assertFalse(LaunchTimeline.canCancel(k, LaunchMode.On, 1300.0))
        assertTrue(LaunchTimeline.canCancel(k, LaunchMode.Short, 599.0))
        assertFalse(LaunchTimeline.canCancel(k, LaunchMode.Short, 600.0))
        // The cancel window closes before the click in both modes.
        assertTrue(k.on.cancelUntilMs <= LaunchTimeline.marks(k, LaunchMode.On).click)
        assertTrue(k.short.cancelUntilMs <= LaunchTimeline.marks(k, LaunchMode.Short).click)
    }

    @Test fun `easing curves start at 0, end at 1 and never run backwards`() {
        for (f in listOf<(Double) -> Double>(LaunchEase::std, LaunchEase::accel, LaunchEase::smooth, LaunchEase::outCubic)) {
            assertEquals(0.0, f(0.0), 1e-9)
            assertEquals(1.0, f(1.0), 1e-9)
            var last = 0.0
            for (i in 0..200) { val v = f(i / 200.0); assertTrue(v >= last - 1e-9); last = v }
        }
        assertEquals(0.0, LaunchEase.std(-1.0), 0.0)
        assertEquals(1.0, LaunchEase.std(2.0), 0.0)
        // FastOutSlowIn(0.5) is well past the middle; the drop's ease-in is still early at 0.5.
        assertTrue(LaunchEase.std(0.5) > 0.75)
        assertTrue(LaunchEase.accel(0.5) < 0.4)
    }

    @Test fun `clock runs forward and is monotonic`() {
        val c = LaunchClock(1000.0, 2000.0)
        var last = -1.0
        for (now in 900..3200 step 7) { val t = c.timeAt(now.toDouble()); assertTrue(t >= last); last = t }
        assertEquals(0.0, c.timeAt(900.0), 0.0)
        assertEquals(500.0, c.timeAt(1500.0), 1e-9)
        assertEquals(2000.0, c.timeAt(9000.0), 0.0)
    }

    @Test fun `clock runs backward at one and a half times and clamps at 0`() {
        val c = LaunchClock(0.0, 2000.0)
        val back = c.reversed(1200.0, 1.5)
        assertTrue(back.reversing)
        assertEquals(1200.0, back.timeAt(1200.0), 1e-9)
        assertEquals(1200.0 - 150.0, back.timeAt(1300.0), 1e-9)
        assertEquals(0.0, back.timeAt(1200.0 + 1200 / 1.5), 1e-9)
        assertEquals(0.0, back.timeAt(99999.0), 0.0)
        assertFalse(back.finishedReverse(1300.0))
        assertTrue(back.finishedReverse(2100.0))
        var last = 2000.0
        for (now in 1200..2100 step 5) { val t = back.timeAt(now.toDouble()); assertTrue(t <= last + 1e-9); last = t }
        // Turning round twice keeps the first turn.
        assertEquals(back.timeAt(1400.0), back.reversed(1300.0, 3.0).timeAt(1400.0), 0.0)
    }

    @Test fun `a held clock stands still and the two windows differ only by their sampling`() {
        val c = LaunchClock(0.0, 2000.0).held(500.0)
        assertEquals(500.0, c.timeAt(500.0), 0.0)
        assertEquals(500.0, c.timeAt(4000.0), 0.0)
        val run = LaunchClock(0.0, 2000.0)
        // One frame apart at 60 Hz is at most one frame of sequence time.
        assertEquals(16.0, run.skew(1000.0, 1016.0), 1e-9)
        assertEquals(0.0, run.skew(1000.0, 1000.0), 0.0)
        // And a reversing clock drifts by 1.5x the sampling gap.
        assertEquals(24.0, run.reversed(1000.0, 1.5).skew(1100.0, 1116.0), 1e-9)
    }
}
