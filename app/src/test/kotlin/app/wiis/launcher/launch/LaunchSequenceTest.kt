package app.wiis.launcher.launch

import app.wiis.designsystem.launch.LaunchMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Check 37: the state machine handles every path with no illegal state; check 13 and the cancel/commit race (risk 10). */
class LaunchSequenceTest {
    private val seq = LaunchSequence()
    private val speed = 1.5
    private val clickOn get() = testRun().marks.click

    @Test fun `a second A does nothing - one run at a time`() {
        assertTrue(seq.begin(testRun(1)))
        assertFalse(seq.begin(testRun(2)))
        assertEquals(1L, seq.current!!.id)
    }

    @Test fun `the clock starts at the first frame of every window the run needs`() {
        val r = testRun(1, needsBottom = true)
        assertTrue(seq.begin(r))
        assertEquals(LaunchPhase.Preroll, seq.current!!.phase)
        assertTrue(seq.frameDrawn(LaunchSide.Top, 1, 40.0))
        assertEquals("the bottom window has not drawn", LaunchPhase.Preroll, seq.current!!.phase)
        assertNull(seq.current!!.clock)
        assertFalse("a window's second frame changes nothing", seq.frameDrawn(LaunchSide.Top, 1, 56.0))
        assertTrue(seq.frameDrawn(LaunchSide.Bottom, 1, 60.0))
        assertEquals(LaunchPhase.Playing, seq.current!!.phase)
        assertEquals("t = 0 is the moment the last window drew", 0.0, seq.current!!.timeAt(60.0), 0.0)
        assertEquals(100.0, seq.current!!.timeAt(160.0), 1e-9)
    }

    @Test fun `with one screen only the top window is needed`() {
        seq.playing(testRun(1, needsBottom = false))
        assertEquals(LaunchPhase.Playing, seq.current!!.phase)
    }

    @Test fun `frames of another run, or before the pictures are in, start nothing`() {
        assertTrue(seq.begin(testRun(1, picturesReady = false)))
        assertFalse(seq.frameDrawn(LaunchSide.Top, 1, 10.0))
        assertTrue(seq.setPictures(1, null, null))
        assertFalse("again does nothing", seq.setPictures(1, null, null))
        assertFalse(seq.frameDrawn(LaunchSide.Top, 99, 10.0))
        assertTrue(seq.frameDrawn(LaunchSide.Top, 1, 10.0))
    }

    @Test fun `a run that never draws is dropped, only before its clock starts`() {
        seq.begin(testRun(1))
        assertFalse("another run's id", seq.drop(2))
        assertTrue(seq.drop(1))
        assertNull(seq.current)
        seq.playing(testRun(2))
        assertFalse(seq.drop(2))
        assertNotNullRun()
    }

    private fun assertNotNullRun() = assertTrue(seq.current != null)

    @Test fun `the tile hides from the first frame, not before`() {
        seq.begin(testRun(1))
        assertFalse(seq.current!!.hidesTile)
        seq.frameDrawn(LaunchSide.Top, 1, 0.0)
        assertTrue(seq.current!!.hidesTile)
        seq.release(100.0, 300.0)
        assertFalse("the overlay fades out over a visible tile", seq.current!!.hidesTile)
    }

    @Test fun `B before the click turns the clock back at 1_5x and the click can no longer happen`() {
        seq.playing()
        assertTrue(seq.cancel(1000.0, speed))
        val r = seq.current!!
        assertEquals(LaunchPhase.Reversing, r.phase)
        assertEquals(LaunchTurn.Cancel, r.turn)
        assertEquals(1000.0, r.timeAt(1000.0), 1e-9)
        assertEquals("1.5x back", 1000.0 - 150.0, r.timeAt(1100.0), 1e-9)
        assertFalse("the click lost", seq.commitSeat())
        assertFalse("a second B does nothing", seq.cancel(1010.0, speed))
        assertFalse(seq.finishReverse(1100.0, 0.0))
        assertTrue(seq.finishReverse(1000.0 + 1000.0 / 1.5 + 1, 0.0))
        assertEquals(LaunchPhase.Releasing, seq.current!!.phase)
        assertTrue(seq.finishRelease(5000.0))
        assertNull(seq.current)
    }

    @Test fun `B after the click does nothing`() {
        seq.playing()
        assertTrue(seq.commitSeat())
        assertFalse(seq.cancel(1400.0, speed))
        assertEquals(LaunchPhase.Playing, seq.current!!.phase)
    }

    @Test fun `B is refused after the cancel limit even before the click`() {
        seq.playing()
        // The limit is 1300 ms (On) and the click is at 1340.
        assertFalse(seq.cancel(1320.0, speed))
        assertTrue(seq.cancel(1299.0, speed))
    }

    @Test fun `Short cancels until 600 ms`() {
        seq.playing(testRun(1, LaunchMode.Short))
        assertFalse(seq.cancel(601.0, speed))
        assertTrue(seq.cancel(599.0, speed))
    }

    @Test fun `the click and B are one step - exactly one wins, always`() {
        val rounds = 3000
        val clicks = AtomicInteger()
        val cancels = AtomicInteger()
        repeat(rounds) { i ->
            val s = LaunchSequence()
            s.playing(testRun(i.toLong() + 1))
            val barrier = CyclicBarrier(2)
            val a = thread { barrier.await(); if (s.commitSeat()) clicks.incrementAndGet() }
            val b = thread { barrier.await(); if (s.cancel(500.0, speed)) cancels.incrementAndGet() }
            a.join(); b.join()
            val r = s.current!!
            assertTrue("exactly one of the click and B won in round $i", r.seated != (r.phase == LaunchPhase.Reversing))
        }
        assertEquals(rounds, clicks.get() + cancels.get())
        assertTrue("both outcomes happened in the stress loop (clicks ${clicks.get()}, cancels ${cancels.get()})", clicks.get() > 0 && cancels.get() > 0)
    }

    @Test fun `a launch that fails before black turns back, once`() {
        seq.playing()
        seq.commitSeat()
        assertEquals(LaunchSequence.Fail.Reversed, seq.fail(1500.0, speed, 200.0))
        assertEquals(LaunchTurn.Failure, seq.current!!.turn)
        assertEquals(LaunchOutcome.Failed, seq.current!!.outcome)
        assertEquals("a second failure or a B changes nothing", LaunchSequence.Fail.None, seq.fail(1510.0, speed, 200.0))
        assertFalse(seq.cancel(1510.0, speed))
    }

    @Test fun `a launch that fails after black fades the black out instead of turning back`() {
        seq.playing()
        seq.commitSeat()
        assertEquals(LaunchSequence.Fail.Late, seq.fail(2100.0, speed, 200.0))
        val r = seq.current!!
        assertEquals(LaunchPhase.Releasing, r.phase)
        assertEquals(200.0, r.releaseFadeMs, 0.0)
        assertFalse(seq.finishRelease(2250.0))
        assertTrue(seq.finishRelease(2301.0))
    }

    @Test fun `a refusal while the card is still flying turns it back before the click`() {
        seq.playing()
        assertEquals(LaunchSequence.Fail.Reversed, seq.fail(200.0, speed, 200.0))
        assertFalse("the click cannot follow", seq.commitSeat())
        assertFalse(seq.current!!.seated)
    }

    @Test fun `a failure before any picture ends at once`() {
        seq.begin(testRun(1))
        assertEquals(LaunchSequence.Fail.Early, seq.fail(5.0, speed, 200.0))
        assertTrue(seq.finishRelease(5.0))
        assertNull(seq.current)
    }

    @Test fun `a started game resumes a held clock, and the glow waits for it`() {
        seq.playing()
        seq.commitSeat()
        val seatEnd = seq.current!!.marks.seatEnd
        assertTrue(seq.holdClock(seatEnd))
        assertEquals(seatEnd, seq.current!!.timeAt(seatEnd + 900), 1e-9)
        assertFalse("holding twice does nothing", seq.holdClock(seatEnd + 10))
        assertTrue(seq.started(seatEnd + 900))
        assertEquals(seatEnd, seq.current!!.timeAt(seatEnd + 900), 1e-9)
        assertEquals(seatEnd + 100, seq.current!!.timeAt(seatEnd + 1000), 1e-9)
        assertFalse("the result is taken once", seq.started(seatEnd + 1000))
    }

    @Test fun `the result wait can be given up on`() {
        seq.playing()
        seq.commitSeat()
        val seatEnd = seq.current!!.marks.seatEnd
        seq.holdClock(seatEnd)
        assertTrue(seq.resumeClock(seatEnd + 1500))
        assertEquals(seatEnd + 50, seq.current!!.timeAt(seatEnd + 1550), 1e-9)
        assertFalse(seq.resumeClock(seatEnd + 1600))
    }

    @Test fun `the black is released only once played, and fades out over its time`() {
        seq.begin(testRun(1))
        assertFalse("not before the clock", seq.release(10.0, 300.0))
        seq.frameDrawn(LaunchSide.Top, 1, 0.0)
        assertTrue(seq.release(4000.0, 300.0))
        assertFalse(seq.release(4001.0, 300.0))
        assertFalse(seq.finishRelease(4299.0))
        assertTrue(seq.finishRelease(4300.0))
    }

    @Test fun `Home leaving ends the run in any phase, and nothing follows`() {
        seq.begin(testRun(1))
        assertTrue(seq.end())
        assertFalse(seq.end())
        seq.playing(testRun(2))
        assertFalse("the click of an ended run does not happen", seq.end(1))
        assertTrue(seq.end(2))
        assertFalse(seq.commitSeat())
        assertFalse(seq.cancel(10.0, speed))
        assertFalse(seq.fail(10.0, speed, 200.0) != LaunchSequence.Fail.None)
        seq.playing(testRun(3))
        seq.commitSeat()
        assertTrue(seq.end())
        assertNull(seq.current)
    }

    @Test fun `a lost view is noted, and skipping to the click moves the clock there`() {
        seq.playing()
        assertTrue(seq.viewLost(400.0, true))
        assertEquals(400.0, seq.current!!.lostAtMs, 0.0)
        assertFalse(seq.viewLost(410.0, true))
        assertTrue(seq.jumpToClick(800.0))
        assertEquals(clickOn, seq.current!!.timeAt(800.0), 1e-9)
        assertTrue("lost-ness is cleared by the jump", seq.current!!.lostAtMs.isNaN())
        assertTrue(seq.commitSeat())
        assertFalse("after the click nothing jumps", seq.jumpToClick(900.0))
    }

    @Test fun `a restart after a finished run works and the id counter never repeats`() {
        val a = seq.newId(); val b = seq.newId()
        assertTrue(b > a)
        seq.playing(testRun(a))
        seq.end()
        seq.playing(testRun(b))
        assertEquals(b, seq.current!!.id)
    }

    @Test fun `no phase allows an illegal change - every operation in every phase leaves one phase`() {
        // Drive random operations; the invariants: seated implies Playing or later and never Preroll, and a reversing run is never seated unless it failed after the click.
        val rnd = java.util.Random(7)
        repeat(400) { round ->
            val s = LaunchSequence()
            s.begin(testRun(round.toLong() + 1))
            var t = 0.0
            repeat(60) {
                t += rnd.nextInt(60)
                when (rnd.nextInt(12)) {
                    0 -> s.frameDrawn(LaunchSide.Top, s.current?.id ?: 0, t)
                    1 -> s.commitSeat()
                    2 -> s.cancel(t, speed)
                    3 -> s.fail(t, speed, 200.0)
                    4 -> s.started(t)
                    5 -> s.holdClock(t)
                    6 -> s.resumeClock(t)
                    7 -> s.finishReverse(t, 0.0)
                    8 -> s.release(t, 300.0)
                    9 -> s.finishRelease(t)
                    10 -> s.jumpToClick(t)
                    else -> s.viewLost(t, rnd.nextBoolean())
                }
                val r = s.current ?: return@repeat
                if (r.seated) assertTrue("seated run in ${r.phase}", r.phase != LaunchPhase.Preroll)
                if (r.phase == LaunchPhase.Preroll) assertNull(r.clock)
                if (r.phase == LaunchPhase.Playing || r.phase == LaunchPhase.Reversing) assertTrue(r.clock != null)
                if (r.turn == LaunchTurn.Cancel) assertFalse("a cancelled run never clicked", r.seated)
            }
        }
    }
}
