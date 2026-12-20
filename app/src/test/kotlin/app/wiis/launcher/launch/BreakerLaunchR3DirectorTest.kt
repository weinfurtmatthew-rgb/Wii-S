package app.wiis.launcher.launch

import app.wiis.designsystem.UiEvent
import app.wiis.emulator.EmulatorDef
import app.wiis.emulator.EmulatorLauncher
import app.wiis.emulator.IntentSpec
import app.wiis.emulator.LaunchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Breaker, launch round 2, third pass (4585c69): the director's fix round 2 (start in flight, the failure flush, the picture wait and its grace). Each test says
 * what SHOULD hold; the ones named "control" held at 4585c69.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BreakerLaunchR3DirectorTest {
    private val def = EmulatorDef("e", "Emu", emptyList(), app.wiis.emulator.LaunchSpec())
    private fun ready() = EmulatorLauncher.Ready(def, "p", IntentSpec("p", "p.Main", null, null, null, emptyMap(), emptyMap(), emptyMap(), false, false, emptyList()))

    private class Ops(val scope: TestScope) : LaunchOps {
        val log = ArrayList<Pair<Double, String>>()
        var prepared: EmulatorLauncher.Prepared? = null
        var startTakes = 0L
        var startResult: LaunchResult? = null
        /** How long the tile's picture takes to come (null: never). */
        var pictureTakes: Long? = 0L
        private fun at() = scope.testScheduler.currentTime.toDouble()
        fun count(what: String) = log.count { it.second == what }
        fun firstAt(what: String) = log.firstOrNull { it.second == what }?.first
        override suspend fun prepare(): EmulatorLauncher.Prepared { log += at() to "prepare"; return prepared!! }
        override suspend fun start(ready: EmulatorLauncher.Ready): LaunchResult { log += at() to "start"; delay(startTakes); return startResult!! }
        override fun cue(event: UiEvent) { log += at() to "cue:" + event.name }
        override fun started(result: LaunchResult.Launched) { log += at() to "started" }
        override fun refused(result: LaunchResult) { log += at() to "refused" }
        override fun fallback() { log += at() to "fallback" }
        override fun finished() { log += at() to "finished" }
        override suspend fun pictures(): LaunchPictures.Picture? { val t = pictureTakes ?: awaitCancellationForever(); delay(t); return LaunchPictures.Picture("k", null, null) }
        private suspend fun awaitCancellationForever(): Long { delay(Long.MAX_VALUE / 4); return 0 }
    }

    private class Rig(val scope: TestScope) {
        val seq = LaunchSequence()
        val now = { scope.testScheduler.currentTime.toDouble() }
        val vmScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scope.testScheduler))
        val dir = LaunchDirector(vmScope, seq, StandardTestDispatcher(scope.testScheduler), now)
        val ops = Ops(scope)
        /** Begins run [id]; the window reports a frame every 16 ms from 16 ms after A (like the renderer, which draws every frame), unless [draws] is false. */
        fun begin(id: Long = 1, ops: LaunchOps = this.ops, picturesReady: Boolean = true, draws: Boolean = true, needsBottom: Boolean = false): Boolean {
            val ok = dir.begin(testRun(id, startedAt = now(), picturesReady = picturesReady, needsBottom = needsBottom), ops, LaunchDirector::singleWorld)
            if (ok && draws) vmScope.launch { while (true) { delay(16); seq.frameDrawn(LaunchSide.Top, id, now()) } }
            return ok
        }
    }

    private fun TestScope.rig(prepared: EmulatorLauncher.Prepared? = EmulatorLauncher.Prepared.Go(ready()), startResult: LaunchResult? = LaunchResult.Launched(def, "p")) =
        Rig(this).also { it.ops.prepared = prepared; it.ops.startResult = startResult }

    // ---- startInFlight ---------------------------------------------------------------------------------------------------------------------

    /**
     * BREAK S2 (Medium). `startInFlight` is cleared only when the start's result comes back. A start that never returns (a stuck binder call into the system) leaves it set for the
     * life of the view model: every later `begin` is refused, and (with S1) every later A launches the plain way, so the launch animation is silently gone until Wii-S is
     * restarted. Should: the flag is bounded (a timeout on the start, or on the wait for it), as every other wait in the director is.
     */
    @Test fun `a start that never returns does not refuse every later launch for ever`() = runTest {
        val r = rig(); r.ops.startTakes = Long.MAX_VALUE / 4
        r.begin(1)
        advanceTimeBy(6_000); runCurrent()
        assertEquals("the overlay is gone", null, r.seq.current)
        advanceTimeBy(10 * 60_000L); runCurrent()
        val second = Ops(this).also { it.prepared = EmulatorLauncher.Prepared.Go(ready()); it.startResult = LaunchResult.Launched(def, "p") }
        val began = r.begin(2, second)
        r.vmScope.cancel()
        assertTrue("ten minutes after the release the first start is still 'in flight' and nothing can begin", began)
    }

    /** Control: a start that fails (not hangs) clears the flag; the next run begins at once. */
    @Test fun `control - a failed start frees the next launch`() = runTest {
        val r = rig(startResult = LaunchResult.Failed(def, "no"))
        r.begin(1)
        advanceTimeBy(6_000); runCurrent()
        val second = Ops(this).also { it.prepared = EmulatorLauncher.Prepared.Go(ready()); it.startResult = LaunchResult.Launched(def, "p") }
        val began = r.begin(2, second)
        r.vmScope.cancel()
        assertTrue(began)
    }

    /** Control: Home stopped with the start in flight, then the start lands: reported once, flag cleared, next run begins. */
    @Test fun `control - Home stopped with a start in flight is reported once and frees the next launch`() = runTest {
        val r = rig(); r.ops.startTakes = 3_000
        r.begin(1)
        advanceTimeBy(1_600); runCurrent()
        assertEquals(1, r.ops.count("start"))
        r.dir.end()
        advanceTimeBy(500); runCurrent()
        val during = Ops(this).also { it.prepared = EmulatorLauncher.Prepared.Go(ready()); it.startResult = LaunchResult.Launched(def, "p") }
        val duringBegan = r.begin(2, during)
        advanceTimeBy(5_000); runCurrent()
        val started = r.ops.count("started")
        val after = Ops(this).also { it.prepared = EmulatorLauncher.Prepared.Go(ready()); it.startResult = LaunchResult.Launched(def, "p") }
        val afterBegan = r.begin(3, after)
        r.vmScope.cancel()
        assertTrue("refused while unreported", !duringBegan); assertEquals(1, started); assertTrue("accepted once reported", afterBegan)
    }

    // ---- the failure flush -------------------------------------------------------------------------------------------------------------------

    /** Control: a failure waiting for the card to be home is shown once when the run ends first (Home stopped), and not again. */
    @Test fun `control - a waiting failure is flushed once on a Home stop`() = runTest {
        val r = rig(startResult = LaunchResult.Failed(def, "no")); r.ops.startTakes = 100
        r.begin()
        advanceTimeBy(1_470); runCurrent()
        assertEquals(LaunchPhase.Reversing, r.seq.current?.phase)
        r.dir.end(); r.dir.end()
        advanceTimeBy(3_000); runCurrent()
        val refused = r.ops.count("refused"); val fin = r.ops.count("finished")
        r.vmScope.cancel()
        assertEquals(1, refused); assertEquals(1, fin)
    }

    /** Control: a waiting failure shown by the card arriving home is not shown a second time at the end of the run. */
    @Test fun `control - a failure shown at the tile is not flushed again`() = runTest {
        val r = rig(startResult = LaunchResult.Failed(def, "no")); r.ops.startTakes = 100
        r.begin()
        advanceTimeBy(6_000); runCurrent()
        val refused = r.ops.count("refused")
        r.vmScope.cancel()
        assertEquals(1, refused)
    }

    /** Control: the run ends (Home stopped) and the next begins within the same tick: the old failure is still told once, to its own ops only. */
    @Test fun `control - a waiting failure is told to its own run even when a newer run has begun`() = runTest {
        val r = rig(startResult = LaunchResult.Failed(def, "no")); r.ops.startTakes = 100
        r.begin(1)
        advanceTimeBy(1_470); runCurrent()
        r.dir.end()
        val second = Ops(this).also { it.prepared = EmulatorLauncher.Prepared.Go(ready()); it.startResult = LaunchResult.Launched(def, "p") }
        assertTrue(r.begin(2, second))
        advanceTimeBy(6_000); runCurrent()
        val first = r.ops.count("refused"); val other = second.count("refused")
        r.vmScope.cancel()
        assertEquals(1, first); assertEquals(0, other)
    }

    // ---- the picture wait and its grace -----------------------------------------------------------------------------------------------------

    /** Control: a picture that never comes and a window that never draws: the run is dropped once, at 450 ms (350 + 100), and nothing else happens. */
    @Test fun `control - no picture and no frame drops once at 450 ms`() = runTest {
        val r = rig(); r.ops.pictureTakes = null
        r.begin(1, picturesReady = false, draws = false)
        advanceTimeBy(2_000); runCurrent()
        val fb = r.ops.firstAt("fallback")
        val n = r.ops.count("fallback"); val fin = r.ops.count("finished"); val st = r.ops.count("start")
        r.dir.rendererLost() // a dying renderer after the drop adds nothing
        advanceTimeBy(500); runCurrent()
        val n2 = r.ops.count("fallback")
        r.vmScope.cancel()
        assertTrue("fallback at $fb ms", fb != null && fb in 449.0..460.0)
        assertEquals(1, n); assertEquals(0, fin); assertEquals(0, st); assertEquals(1, n2)
    }

    /** Control: a picture that never comes but a window that draws: the stand-in plays from the 350 ms limit (first frame about 366 ms), no fallback. */
    @Test fun `control - no picture but frames draw plays from the limit`() = runTest {
        val r = rig(); r.ops.pictureTakes = null
        r.begin(1, picturesReady = false)
        advanceTimeBy(380); runCurrent()
        val phase = r.seq.current?.phase
        advanceTimeBy(3_000); runCurrent()
        val fb = r.ops.count("fallback")
        r.vmScope.cancel()
        assertEquals(LaunchPhase.Playing, phase); assertEquals(0, fb)
    }

    /** Control: the bottom window never draws (needsBottom): the world is the top screen's alone from 450 ms when the picture timed out, never a fallback. */
    @Test fun `control - a bottom window that never draws plays single from the grace`() = runTest {
        val r = rig(); r.ops.pictureTakes = null
        r.begin(1, picturesReady = false, needsBottom = true)
        advanceTimeBy(440); runCurrent()
        val before = r.seq.current?.phase
        advanceTimeBy(30); runCurrent()
        val after = r.seq.current?.phase
        r.vmScope.cancel()
        assertEquals(LaunchPhase.Preroll, before); assertEquals(LaunchPhase.Playing, after)
    }
}
