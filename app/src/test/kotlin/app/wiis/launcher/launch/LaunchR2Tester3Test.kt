package app.wiis.launcher.launch

import app.wiis.designsystem.UiEvent
import app.wiis.emulator.EmulatorDef
import app.wiis.emulator.EmulatorLauncher
import app.wiis.emulator.IntentSpec
import app.wiis.emulator.LaunchResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
 * Tester, launch round 2, fix round 2: the gaps the builder's tests left. R9 (the director looks at the end of a run every 50 ms at the black, not
 * every frame, and still ends exactly at the hold) and R2 (the first frame gets 100 ms after a picture is given up on at 350 ms, and a window that
 * has not drawn by then drops the run to the plain launch).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LaunchR2Tester3Test {
    private val def = EmulatorDef("e", "Emu", emptyList(), app.wiis.emulator.LaunchSpec())
    private fun ready() = EmulatorLauncher.Ready(def, "p", IntentSpec("p", "p.Main", null, null, null, emptyMap(), emptyMap(), emptyMap(), false, false, emptyList()))

    private class Ops(val scope: TestScope) : LaunchOps {
        val log = ArrayList<Pair<Double, String>>()
        var pictureDelay = 0L
        private fun at() = scope.testScheduler.currentTime.toDouble()
        fun time(what: String) = log.first { it.second == what }.first
        fun count(what: String) = log.count { it.second == what }
        override suspend fun prepare(): EmulatorLauncher.Prepared = EmulatorLauncher.Prepared.Go(
            EmulatorLauncher.Ready(EmulatorDef("e", "Emu", emptyList(), app.wiis.emulator.LaunchSpec()), "p", IntentSpec("p", "p.Main", null, null, null, emptyMap(), emptyMap(), emptyMap(), false, false, emptyList())),
        )
        override suspend fun start(ready: EmulatorLauncher.Ready): LaunchResult = LaunchResult.Launched(ready.emulator, "p")
        override fun cue(event: UiEvent) { log += at() to "cue:" + event.name }
        override fun started(result: LaunchResult.Launched) { log += at() to "started" }
        override fun refused(result: LaunchResult) { log += at() to "refused" }
        override fun fallback() { log += at() to "fallback" }
        override fun finished() { log += at() to "finished" }
        override suspend fun pictures(): LaunchPictures.Picture? { delay(pictureDelay); return LaunchPictures.Picture("g1", null, null) }
    }

    private class Rig(val scope: TestScope) {
        val seq = LaunchSequence()
        var nowCalls = 0
        val now = { nowCalls++; scope.testScheduler.currentTime.toDouble() }
        val ops = Ops(scope)
        val dir = LaunchDirector(scope, seq, StandardTestDispatcher(scope.testScheduler), now)
        fun begin(picturesReady: Boolean = true, frameAfter: Long? = 16): Boolean {
            val ok = dir.begin(testRun(1, startedAt = scope.testScheduler.currentTime.toDouble(), picturesReady = picturesReady), ops, LaunchDirector::singleWorld)
            // The window reports every frame it draws until the run takes it (a report before the picture is in is ignored).
            if (ok && frameAfter != null) scope.launch { delay(frameAfter); while (seq.current != null && seq.current!!.phase == LaunchPhase.Preroll) { seq.frameDrawn(LaunchSide.Top, 1, scope.testScheduler.currentTime.toDouble()); delay(16) } }
            return ok
        }
    }

    @Test fun `at the black the director looks about every 50 ms and the run still ends at the 4 s hold`() = runTest {
        val r = Rig(this)
        assertTrue(r.begin())
        advanceTimeBy(2_300); runCurrent()
        assertTrue("it is at the black, still held", r.seq.current != null && r.seq.current!!.phase == LaunchPhase.Playing)
        val before = r.nowCalls
        advanceTimeBy(1_000); runCurrent()
        val calls = r.nowCalls - before
        // Every frame (8 ms) would be 125 looks in a second; every 50 ms is 20. Allow slack for the clock reads inside one look.
        assertTrue("looked $calls times in 1 s at the black; about 20 expected, 125 would be per frame", calls in 10..45)
        advanceTimeBy(2_000); runCurrent()
        val finished = r.ops.time("finished")
        // The hold ends at 4 s from A and the release takes at least 300 ms: 4300 with a frame-rate poll, at most 50 ms later with the slow one.
        assertTrue("the overlay let go at the hold plus the release, not late: $finished", finished in 4_000.0..4_400.0)
    }

    @Test fun `a picture that never comes is waited for 350 ms, then the first frame plays at once`() = runTest {
        val r = Rig(this)
        r.ops.pictureDelay = 5_000
        assertTrue(r.begin(picturesReady = false))
        advanceTimeBy(340); runCurrent()
        assertEquals("still waiting for the picture at 340 ms", LaunchPhase.Preroll, r.seq.current!!.phase)
        advanceTimeBy(60); runCurrent() // 400 ms: given up on at 350, the window's next frame is taken
        assertEquals("the stand-in is drawn after the 350 ms wait", LaunchPhase.Playing, r.seq.current!!.phase)
    }

    @Test fun `a window that draws during the grace is used, one that never draws drops to the plain launch after it`() = runTest {
        val late = Rig(this)
        late.ops.pictureDelay = 5_000
        assertTrue(late.begin(picturesReady = false, frameAfter = 400))
        advanceTimeBy(600); runCurrent()
        assertEquals("a first frame at 400 ms (after the limit, inside the grace) plays", LaunchPhase.Playing, late.seq.current!!.phase)
        assertEquals(0, late.ops.count("fallback"))
    }

    @Test fun `a window that never draws drops the run to the plain launch once the grace is over`() = runTest {
        val r = Rig(this)
        r.ops.pictureDelay = 5_000
        assertTrue(r.begin(picturesReady = false, frameAfter = null))
        advanceTimeBy(430); runCurrent()
        assertEquals("no fallback during the grace", 0, r.ops.count("fallback"))
        advanceTimeBy(100); runCurrent()
        assertEquals("one fallback after it", 1, r.ops.count("fallback"))
        assertTrue("the fallback came at 450 ms or after", r.ops.time("fallback") >= 450.0)
    }
}
