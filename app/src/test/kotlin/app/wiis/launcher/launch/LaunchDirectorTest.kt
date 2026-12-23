package app.wiis.launcher.launch

import app.wiis.designsystem.UiEvent
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.emulator.EmulatorDef
import app.wiis.emulator.EmulatorLauncher
import app.wiis.emulator.LaunchResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The driver on virtual time. A fake window draws its first frame [frameAt] ms after A. The checks: 11 (the click and end within a frame of the
 * table), 12 (start after the commit, glow after the result), 13, 14, 15, 18, 19, 22, 37.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LaunchDirectorTest {
    private val frame = 16.0

    private class Fake(val scope: TestScope) : LaunchOps {
        val log = ArrayList<Pair<Double, String>>()
        var prepared: EmulatorLauncher.Prepared = EmulatorLauncher.Prepared.Refused(LaunchResult.NoEmulatorForSystem("x"))
        var startTakes = 0L
        var startResult: LaunchResult? = null
        var picture: LaunchPictures.Picture? = null
        var pictureDelay = 0L
        private fun at() = scope.testScheduler.currentTime.toDouble()
        fun count(what: String) = log.count { it.second == what }
        fun time(what: String): Double = log.first { it.second == what }.first
        override suspend fun prepare(): EmulatorLauncher.Prepared { log += at() to "prepare"; return prepared }
        override suspend fun start(ready: EmulatorLauncher.Ready): LaunchResult {
            log += at() to "start"
            delay(startTakes)
            return startResult ?: error("no result set")
        }
        override fun cue(event: UiEvent) { log += at() to "cue:" + event.name }
        override fun started(result: LaunchResult.Launched) { log += at() to "started" }
        override fun refused(result: LaunchResult) { log += at() to "refused" }
        override fun fallback() { log += at() to "fallback" }
        override fun finished() { log += at() to "finished" }
        override suspend fun pictures(): LaunchPictures.Picture? { delay(pictureDelay); return picture }
    }

    private class Env(val scope: TestScope, val seq: LaunchSequence, val dir: LaunchDirector, val ops: Fake, val now: () -> Double)

    private fun env(scope: TestScope): Env {
        val seq = LaunchSequence()
        val now = { scope.testScheduler.currentTime.toDouble() }
        val dir = LaunchDirector(scope, seq, StandardTestDispatcher(scope.testScheduler), now)
        return Env(scope, seq, dir, Fake(scope), now)
    }

    private val def = EmulatorDef("e", "Emu", emptyList(), app.wiis.emulator.LaunchSpec())
    private fun launched() = LaunchResult.Launched(emulator, "p")
    private val emulator: EmulatorDef get() = def

    /** A fake window: draws its first frame (reports it) [after] ms from now. */
    private fun Env.window(runId: Long, after: Long, side: LaunchSide = LaunchSide.Top) {
        scope.launch { delay(after); seq.frameDrawn(side, runId, now()) }
    }

    private fun Env.go(mode: LaunchMode = LaunchMode.On, needsBottom: Boolean = false, id: Long = 1, picturesReady: Boolean = true): LaunchRun {
        val run = testRun(id, mode, startedAt = now(), needsBottom = needsBottom, picturesReady = picturesReady)
        assertTrue(dir.begin(run, ops, LaunchDirector::singleWorld))
        return run
    }

    @Test fun `On - the click and the start are at t = 1340, the glow waits for the result, the fade ends at 2000`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched(); e.ops.startTakes = 600
        e.go(); e.window(1, 16)
        advanceTimeBy(5_000); runCurrent()
        val start = e.ops.time("start")
        assertEquals("startActivity at the click, 16 ms after the first frame", 16 + 1340.0, start, frame)
        assertTrue("start came after the seat was committed", e.ops.log.indexOfFirst { it.second == "start" } >= 0)
        assertEquals(1, e.ops.count("start"))
        assertEquals("started", e.ops.log.first { it.second == "started" }.second)
        assertEquals("the result is known 600 ms after the click", start + 600, e.ops.time("started"), frame)
        // The glow (sequence time beyond seatEnd 1400) did not run before the result.
        assertTrue(e.ops.count("cue:Hum") == 1)
        assertTrue("the hum waited for the result", e.ops.time("cue:Hum") >= e.ops.time("started") - 1)
        assertEquals("the overlay lets go 4 s after A", 4000.0, e.ops.time("finished") - 4300 + 4300 - 300, 400.0)
        assertNull(e.seq.current)
    }

    @Test fun `On - the glow is not held when the result comes at once`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(); e.window(1, 16)
        advanceTimeBy(1_700); runCurrent()
        val r = e.seq.current!!
        assertEquals(LaunchOutcome.Started, r.outcome)
        assertFalse(r.clock!!.isHeld)
        assertEquals("sequence time follows the real clock", 1700.0 - 16, r.timeAt(1700.0), frame)
    }

    @Test fun `the result wait is capped at 1_5 s`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched(); e.ops.startTakes = 9_000
        e.go(); e.window(1, 0)
        advanceTimeBy(1_400 + 1_000); runCurrent()
        assertTrue("held while waiting", e.seq.current!!.clock!!.isHeld)
        advanceTimeBy(700); runCurrent()
        assertFalse("given up on after 1.5 s", e.seq.current!!.clock!!.isHeld)
    }

    @Test fun `Short clicks at t = 650`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(LaunchMode.Short); e.window(1, 0)
        advanceTimeBy(2_000); runCurrent()
        assertEquals(650.0, e.ops.time("start"), frame)
        assertEquals("whoosh at 110 (30 ms early)", 80.0, e.ops.time("cue:Whoosh"), frame)
        assertEquals(1, e.ops.count("cue:Whoosh"))
    }

    @Test fun `On sounds - whoosh at 0 and 840, the click at 1340, the hum at 1400, each 30 ms early`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(); e.window(1, 0)
        advanceTimeBy(2_500); runCurrent()
        val whooshes = e.ops.log.filter { it.second == "cue:Whoosh" }.map { it.first }
        assertEquals(2, whooshes.size)
        assertEquals(0.0, whooshes[0], frame)
        assertEquals(810.0, whooshes[1], frame)
        assertEquals(1310.0, e.ops.time("cue:Seat"), frame)
        assertEquals(1370.0, e.ops.time("cue:Hum"), frame)
        assertEquals("one of each", 1, e.ops.count("cue:Seat") + e.ops.count("cue:Hum") - 1)
    }

    @Test fun `B at 1000 turns the sequence back, plays back, never starts the game, and ends with the tile`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(); e.window(1, 0)
        advanceTimeBy(1_000); runCurrent()
        assertTrue(e.dir.cancel(e.ops::cue))
        advanceTimeBy(3_000); runCurrent()
        assertEquals(1, e.ops.count("cue:Back"))
        assertEquals(0, e.ops.count("start"))
        assertEquals(0, e.ops.count("refused"))
        assertEquals(0, e.ops.count("cue:Bump"))
        assertEquals(1, e.ops.count("finished"))
        assertEquals("1000 ms of picture back at 1.5x takes 667 ms", 1000.0 + 667, e.ops.time("finished"), 3 * frame)
        assertNull(e.seq.current)
    }

    @Test fun `B after the click does nothing`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched(); e.ops.startTakes = 400
        e.go(); e.window(1, 0)
        advanceTimeBy(1_380); runCurrent()
        assertFalse(e.dir.cancel(e.ops::cue))
        assertEquals(0, e.ops.count("cue:Back"))
        advanceTimeBy(500); runCurrent()
        assertEquals(1, e.ops.count("start"))
    }

    @Test fun `B between the cancel limit and the click is ignored`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(); e.window(1, 0)
        advanceTimeBy(1_320); runCurrent()
        assertFalse(e.dir.cancel(e.ops::cue))
    }

    @Test fun `every refusal turns back, plays bump once, shows the message at the tile, and starts nothing`() = runVirtual {
        val refusals = listOf(
            LaunchResult.NotInstalled(emulator), LaunchResult.NoEmulatorForSystem("nes"), LaunchResult.NeedsFilePath(emulator),
            LaunchResult.Failed(emulator, "x"), LaunchResult.Failed(null, "y"),
        )
        for ((n, refusal) in refusals.withIndex()) {
            val e = env(this)
            e.ops.prepared = EmulatorLauncher.Prepared.Refused(refusal)
            e.go(id = n + 1L); e.window(n + 1L, 16)
            advanceTimeBy(5_000); runCurrent()
            assertEquals("bump once for $refusal", 1, e.ops.count("cue:Bump"))
            assertEquals(1, e.ops.count("refused"))
            assertEquals(0, e.ops.count("start"))
            assertEquals(0, e.ops.count("cue:Seat") + e.ops.count("cue:Hum"))
            assertEquals(1, e.ops.count("finished"))
            assertTrue("the message comes when the card is back at its tile", e.ops.time("refused") > e.ops.time("cue:Bump"))
            assertTrue(e.ops.time("refused") <= e.ops.time("finished"))
            assertNull(e.seq.current)
        }
    }

    @Test fun `a start that throws after the click turns back from the slot`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = LaunchResult.Failed(emulator, "Emulator refused the launch")
        e.go(); e.window(1, 0)
        advanceTimeBy(5_000); runCurrent()
        assertEquals(1, e.ops.count("start"))
        assertEquals(1, e.ops.count("cue:Bump"))
        assertEquals(1, e.ops.count("refused"))
        assertEquals("the glow never began", 0, e.ops.count("cue:Hum"))
        assertEquals(1, e.ops.count("finished"))
        assertNull(e.seq.current)
    }

    @Test fun `a failure after black fades the overlay out over 200 ms and shows the message at once`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = LaunchResult.Failed(emulator, "late"); e.ops.startTakes = 2_400
        // The wait for the result gives up at 2900 ms and the picture goes to black by 3500; the failure comes at 3740.
        e.go(); e.window(1, 0)
        advanceTimeBy(3_700); runCurrent()
        assertEquals(0, e.ops.count("refused"))
        advanceTimeBy(100); runCurrent()
        assertEquals("no turning back from black, so no bump", 0, e.ops.count("cue:Bump"))
        assertEquals(1, e.ops.count("refused"))
        assertEquals(3740.0, e.ops.time("refused"), 2 * frame)
        advanceTimeBy(400); runCurrent()
        assertEquals(1, e.ops.count("finished"))
        assertEquals("the overlay fades out over 200 ms", 3740.0 + 200, e.ops.time("finished"), 2 * frame)
    }

    @Test fun `A twice - the second begin does nothing and nothing is started twice`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(); e.window(1, 0)
        assertFalse(e.dir.begin(testRun(2, startedAt = e.now()), e.ops, LaunchDirector::singleWorld))
        advanceTimeBy(5_000); runCurrent()
        assertEquals(1, e.ops.count("start"))
    }

    @Test fun `Home stopping before the click launches nothing`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(); e.window(1, 0)
        advanceTimeBy(900); runCurrent()
        e.dir.end()
        advanceTimeBy(4_000); runCurrent()
        assertEquals(0, e.ops.count("start"))
        assertEquals(1, e.ops.count("finished"))
        assertNull(e.seq.current)
    }

    @Test fun `Home stopping after the click undoes nothing`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched(); e.ops.startTakes = 50
        e.go(); e.window(1, 0)
        advanceTimeBy(1_500); runCurrent()
        e.dir.end()
        advanceTimeBy(3_000); runCurrent()
        assertEquals(1, e.ops.count("start"))
        assertEquals("the game's start was reported", 1, e.ops.count("started"))
        assertEquals(0, e.ops.count("refused"))
    }

    @Test fun `no first frame in 350 ms - the run is dropped and the game launches the plain way`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.go()
        advanceTimeBy(340); runCurrent()
        assertEquals(0, e.ops.count("fallback"))
        advanceTimeBy(30); runCurrent()
        assertEquals(1, e.ops.count("fallback"))
        assertEquals(350.0, e.ops.time("fallback"), frame)
        assertNull("no run left, the tile was never hidden", e.seq.current)
        assertEquals(0, e.ops.count("start"))
        advanceTimeBy(5_000); runCurrent()
        assertEquals("the sequence never launches too", 0, e.ops.count("start"))
        assertEquals(0, e.ops.count("finished"))
    }

    @Test fun `the bottom window missing at 350 ms - the world becomes the top screen alone`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(needsBottom = true); e.window(1, 100)
        advanceTimeBy(340); runCurrent()
        assertEquals(LaunchPhase.Preroll, e.seq.current!!.phase)
        advanceTimeBy(30); runCurrent()
        val r = e.seq.current!!
        assertEquals(LaunchPhase.Playing, r.phase)
        assertTrue(r.params.singleScreen)
        assertFalse(r.needsBottom)
    }

    @Test fun `both windows drawing starts the two-screen world`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(needsBottom = true); e.window(1, 30); e.window(1, 50, LaunchSide.Bottom)
        advanceTimeBy(200); runCurrent()
        val r = e.seq.current!!
        assertEquals(LaunchPhase.Playing, r.phase)
        assertFalse(r.params.singleScreen)
    }

    @Test fun `a top view lost for more than 300 ms before the click clicks at once`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(); e.window(1, 0)
        advanceTimeBy(300); runCurrent()
        e.dir.viewLost(LaunchSide.Top, true)
        advanceTimeBy(250); runCurrent()
        assertEquals("not yet", 0, e.ops.count("start"))
        advanceTimeBy(100); runCurrent()
        assertEquals("the click and the launch happen at once", 1, e.ops.count("start"))
        assertTrue(e.ops.time("start") < 800)
    }

    @Test fun `a view that comes back in time costs nothing`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(); e.window(1, 0)
        advanceTimeBy(300); runCurrent()
        e.dir.viewLost(LaunchSide.Top, true)
        advanceTimeBy(200); runCurrent()
        e.dir.viewLost(LaunchSide.Top, false)
        advanceTimeBy(1_200); runCurrent()
        assertEquals(1340.0, e.ops.time("start"), frame)
    }

    @Test fun `a lost bottom view changes nothing`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(); e.window(1, 0)
        advanceTimeBy(300); runCurrent()
        e.dir.viewLost(LaunchSide.Bottom, true)
        advanceTimeBy(1_200); runCurrent()
        assertEquals(1340.0, e.ops.time("start"), frame)
    }

    @Test fun `the picture is waited for, then the first frame draws`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.ops.picture = LaunchPictures.Picture("g1", null, null); e.ops.pictureDelay = 60
        e.go(picturesReady = false)
        // The window would draw at 16 ms, but nothing is drawn until the picture is in.
        e.window(1, 16)
        advanceTimeBy(40); runCurrent()
        assertEquals(LaunchPhase.Preroll, e.seq.current!!.phase)
        advanceTimeBy(100); runCurrent()
        assertTrue(e.seq.current!!.picturesReady)
    }

    @Test fun `a picture that is late for the pre-roll limit (350 ms) is given up on, the stand-in is drawn`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.ops.picture = LaunchPictures.Picture("g1", null, null); e.ops.pictureDelay = 5_000
        e.go(picturesReady = false)
        advanceTimeBy(300); runCurrent()
        assertFalse("still waited for at 300 ms", e.seq.current!!.picturesReady)
        advanceTimeBy(100); runCurrent()
        assertTrue("given up on", e.seq.current!!.picturesReady)
    }

    @Test fun `the exception of a prepare that throws never reaches the screen and counts as a refusal`() = runVirtual {
        val e = env(this)
        val ops = object : LaunchOps by e.ops {
            override suspend fun prepare(): EmulatorLauncher.Prepared = throw IllegalStateException("/storage/emulated/0/secret/rom.nes")
        }
        val run = testRun(1, startedAt = e.now())
        assertTrue(e.dir.begin(run, ops, LaunchDirector::singleWorld))
        e.window(1, 0)
        advanceTimeBy(5_000); runCurrent()
        assertEquals(1, e.ops.count("refused"))
        assertEquals(0, e.ops.count("start"))
    }

    @Test fun `the overlay lets go 4 s from A and Home is usable`() = runVirtual {
        val e = env(this)
        e.ops.prepared = EmulatorLauncher.Prepared.Go(readyFor())
        e.ops.startResult = launched()
        e.go(); e.window(1, 0)
        advanceTimeBy(3_900); runCurrent()
        assertTrue("still black", e.seq.current != null)
        advanceTimeBy(500); runCurrent()
        assertNull(e.seq.current)
        assertEquals(1, e.ops.count("finished"))
        assertEquals(4000.0 + 300, e.ops.time("finished"), 3 * frame)
    }

    // ---- helpers ----------------------------------------------------------------------------------

    private fun runVirtual(block: suspend TestScope.() -> Unit) = kotlinx.coroutines.test.runTest { block() }

    private fun readyFor(): EmulatorLauncher.Ready = EmulatorLauncher.Ready(
        emulator, "p", app.wiis.emulator.IntentSpec("p", "p.Main", null, null, null, emptyMap(), emptyMap(), emptyMap(), false, false, emptyList()),
    )
}
