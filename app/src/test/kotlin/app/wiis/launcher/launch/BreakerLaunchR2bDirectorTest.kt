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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Breaker, launch round 2, second pass (against 49d99e4): the fixes of abe70ab, attacked. Each test says what SHOULD hold. The ones named
 * "control" held at 49d99e4 (the timeout and the hand-off do not double-start or lose a Session); the rest fail there.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BreakerLaunchR2bDirectorTest {
    private val def = EmulatorDef("e", "Emu", emptyList(), app.wiis.emulator.LaunchSpec())
    private fun ready() = EmulatorLauncher.Ready(def, "p", IntentSpec("p", "p.Main", null, null, null, emptyMap(), emptyMap(), emptyMap(), false, false, emptyList()))

    private class Ops(val scope: TestScope) : LaunchOps {
        val log = ArrayList<Pair<Double, String>>()
        var prepareTakes = 0L
        var prepared: EmulatorLauncher.Prepared? = null
        var startTakes = 0L
        var startResult: LaunchResult? = null
        private fun at() = scope.testScheduler.currentTime.toDouble()
        fun count(what: String) = log.count { it.second == what }
        override suspend fun prepare(): EmulatorLauncher.Prepared { log += at() to "prepare"; delay(prepareTakes); return prepared!! }
        override suspend fun start(ready: EmulatorLauncher.Ready): LaunchResult { log += at() to "start"; delay(startTakes); return startResult!! }
        override fun cue(event: UiEvent) { log += at() to "cue:" + event.name }
        override fun started(result: LaunchResult.Launched) { log += at() to "started" }
        override fun refused(result: LaunchResult) { log += at() to "refused" }
        override fun fallback() { log += at() to "fallback" }
        override fun finished() { log += at() to "finished" }
        override suspend fun pictures(): LaunchPictures.Picture? = null
    }

    private class Rig(val scope: TestScope) {
        val seq = LaunchSequence()
        val now = { scope.testScheduler.currentTime.toDouble() }
        val vmScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scope.testScheduler))
        val dir = LaunchDirector(vmScope, seq, StandardTestDispatcher(scope.testScheduler), now)
        val ops = Ops(scope)
        fun begin(id: Long = 1, ops: LaunchOps = this.ops): Boolean {
            val ok = dir.begin(testRun(id, startedAt = now()), ops, LaunchDirector::singleWorld)
            if (ok) vmScope.launch { delay(16); seq.frameDrawn(LaunchSide.Top, id, now()) }
            return ok
        }
    }

    private fun TestScope.rig(prepared: EmulatorLauncher.Prepared? = EmulatorLauncher.Prepared.Go(ready()), startResult: LaunchResult? = LaunchResult.Launched(def, "p")) =
        Rig(this).also { it.ops.prepared = prepared; it.ops.startResult = startResult }

    // ---- The renderer-death fallback ----------------------------------------------------------------------------------------------------------

    /**
     * BREAK R1 (High). `rendererLost` treats every run that has not clicked (`!seated`) as "the launch goes the plain way": that includes a run the user
     * just CANCELLED with B and is turning back to its tile (Reversing). The overlay dies, the card never lands, and `fallback()` starts the game anyway,
     * the one the user backed out of. Repeat: press A on a game, press B within 1.3 s, and have the renderer report Unavailable while the card flies
     * back (any GL error in either window; the status is process-wide and sticky). Should: B stays cancelled: no launch.
     */
    @Test fun `a renderer that dies while B is turning the card back does not launch the game`() = runTest {
        val r = rig()
        r.begin()
        advanceTimeBy(600); runCurrent()
        assert(r.dir.cancel(r.ops::cue)) { "B should have turned the run back" }
        advanceTimeBy(40); runCurrent()
        assertEquals(LaunchPhase.Reversing, r.seq.current?.phase)
        r.dir.rendererLost()
        advanceTimeBy(2_000); runCurrent()
        val fallbacks = r.ops.count("fallback"); val starts = r.ops.count("start")
        r.vmScope.cancel()
        assertEquals("the user pressed B: the game must not start (fallback() runs the plain launch)", 0, fallbacks + starts)
    }

    /**
     * BREAK R1b (High). Same hole after a refusal: a launch refused before the click (no emulator, file in the way) turns the card back (Reversing) with
     * the message waiting. If the renderer dies then, `fallback()` runs the whole launch again: the refusal is shown a second time (or, if the first
     * refusal was a race the plain path wins, the game starts).
     */
    @Test fun `a renderer that dies while a refused launch is turning back does not launch it again`() = runTest {
        val r = rig(prepared = EmulatorLauncher.Prepared.Refused(LaunchResult.NoEmulatorForSystem("gba"))); r.ops.prepareTakes = 800
        r.begin()
        advanceTimeBy(850); runCurrent()
        assertEquals("the refusal turns the card back", LaunchPhase.Reversing, r.seq.current?.phase)
        r.dir.rendererLost()
        advanceTimeBy(2_000); runCurrent()
        val fallbacks = r.ops.count("fallback")
        r.vmScope.cancel()
        assertEquals("the launch was refused; running it again is wrong", 0, fallbacks)
    }

    /** BREAK R1c: the same after the preflight timeout released the screen (the 4 s release): the refusal was shown, and `fallback()` then launches it. */
    @Test fun `a renderer that dies while the overlay fades after a timed-out preflight does not launch it`() = runTest {
        val r = rig(); r.ops.prepareTakes = 60_000
        r.begin()
        advanceTimeBy(4_050); runCurrent()
        assertEquals("the preflight gave up", 1, r.ops.count("refused"))
        assertEquals(LaunchPhase.Releasing, r.seq.current?.phase)
        r.dir.rendererLost()
        advanceTimeBy(1_000); runCurrent()
        val fallbacks = r.ops.count("fallback")
        r.vmScope.cancel()
        assertEquals("it was just refused: no second launch", 0, fallbacks)
    }

    /** Control: the renderer dying before the click launches once, and the end of the run is announced once. */
    @Test fun `control - a renderer that dies before the click falls back exactly once`() = runTest {
        val r = rig()
        r.begin()
        advanceTimeBy(500); runCurrent()
        r.dir.rendererLost(); r.dir.rendererLost()
        advanceTimeBy(2_000); runCurrent()
        val fb = r.ops.count("fallback"); val fin = r.ops.count("finished"); val st = r.ops.count("start")
        r.vmScope.cancel()
        assertEquals(1, fb); assertEquals(0, fin); assertEquals(0, st)
    }

    // ---- A failure the screen never hears of ------------------------------------------------------------------------------------------------

    /**
     * BREAK R2 (Low). The start fails after the click while the card is still short of black: the clock turns back and the message waits in
     * `pendingMessage` until the card is home (`finishReverse`). If the run ends first (Home stopped, or the renderer died), the message is dropped:
     * `handOff` only knows the unreported start. The launch failed and the user is told nothing.
     */
    @Test fun `a failed start whose card is still turning back is still reported when the run ends`() = runTest {
        val r = rig(startResult = LaunchResult.Failed(def, "no"))
        r.ops.startTakes = 100
        r.begin()
        advanceTimeBy(1_340 + 130); runCurrent()
        assertEquals(LaunchPhase.Reversing, r.seq.current?.phase)
        r.dir.end() // Home stopped
        advanceTimeBy(1_000); runCurrent()
        val refused = r.ops.count("refused")
        r.vmScope.cancel()
        assertEquals("the failure is never shown", 1, refused)
    }

    // ---- A slow start ---------------------------------------------------------------------------------------------------------------------------

    /**
     * BREAK R3 (Medium). The overlay (and with it `launching` and the director's `active`) is released at 4 s whether or not the start has come back.
     * A start still in flight then (a cold emulator, a busy provider) is no longer guarded: the next A is allowed and starts the emulator a second time
     * while the first call is still running. Should: `begin` stays refused until the first start has been reported.
     */
    @Test fun `a second launch is refused while the first start is still in flight after the release`() = runTest {
        val r = rig(); r.ops.startTakes = 8_000
        r.begin(1)
        advanceTimeBy(4_600); runCurrent()
        assertEquals("the overlay is gone", null, r.seq.current)
        assertEquals("the first start is still running", 1, r.ops.count("start"))
        val second = Ops(this).also { it.prepared = EmulatorLauncher.Prepared.Go(ready()); it.startResult = LaunchResult.Launched(def, "p") }
        val began = r.begin(2, second)
        advanceTimeBy(2_000); runCurrent()
        val starts = second.count("start")
        r.vmScope.cancel()
        assertFalse("a second sequence began while the first start was unreported (it started the emulator $starts time(s))", began)
    }

    /** Control: a start that comes back after the release is still recorded (one Session), not twice. */
    @Test fun `control - a start that lands after the release is reported once`() = runTest {
        val r = rig(); r.ops.startTakes = 4_800
        r.begin()
        advanceTimeBy(9_000); runCurrent()
        val started = r.ops.count("started"); val starts = r.ops.count("start"); val refused = r.ops.count("refused")
        r.vmScope.cancel()
        assertEquals(1, starts); assertEquals(1, started); assertEquals(0, refused)
    }

    /** Control: a start that fails after the release is shown once, and the screen is already free. */
    @Test fun `control - a late failure after the release is shown once`() = runTest {
        val r = rig(startResult = LaunchResult.Failed(def, "late")); r.ops.startTakes = 5_000
        r.begin()
        advanceTimeBy(9_000); runCurrent()
        val refused = r.ops.count("refused"); val fin = r.ops.count("finished"); val cur = r.seq.current
        r.vmScope.cancel()
        assertEquals(1, refused); assertEquals(1, fin); assertNull(cur)
    }

    /** Control: a slow preflight (3.5 s) still starts exactly once, and the timeout does not also refuse it. */
    @Test fun `control - a slow preflight that answers before the release starts once and is not refused`() = runTest {
        val r = rig(); r.ops.prepareTakes = 3_500
        r.begin()
        advanceTimeBy(9_000); runCurrent()
        val st = r.ops.count("start"); val refused = r.ops.count("refused"); val started = r.ops.count("started")
        r.vmScope.cancel()
        assertEquals(1, st); assertEquals(0, refused); assertEquals(1, started)
    }

    /** Control: a preflight that answers after the timeout never starts anything. */
    @Test fun `control - a preflight that answers after the timeout starts nothing`() = runTest {
        val r = rig(); r.ops.prepareTakes = 4_300
        r.begin()
        advanceTimeBy(9_000); runCurrent()
        val st = r.ops.count("start"); val refused = r.ops.count("refused")
        r.vmScope.cancel()
        assertEquals(0, st); assertEquals(1, refused)
    }

    // ---- The dead driver's finally ---------------------------------------------------------------------------------------------------------

    /** Control: a driver cancelled with its scope ends its own run only; a newer run (another director on the shared sequence) is untouched. */
    @Test fun `control - a dead driver does not end a newer run`() = runTest {
        val r = rig()
        r.begin(1)
        advanceTimeBy(300); runCurrent()
        r.seq.end() // run 1 is over (Home stopped)
        val second = LaunchDirector(CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)), r.seq, StandardTestDispatcher(testScheduler), r.now)
        assert(second.begin(testRun(2, startedAt = r.now()), Ops(this).also { it.prepared = EmulatorLauncher.Prepared.Go(ready()); it.startResult = LaunchResult.Launched(def, "p") }, LaunchDirector::singleWorld))
        r.vmScope.cancel() // run 1's driver dies now, after run 2 began
        runCurrent()
        val still = r.seq.current?.id
        assertEquals(2L, still)
    }
}
