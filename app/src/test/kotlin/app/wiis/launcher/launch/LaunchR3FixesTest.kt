package app.wiis.launcher.launch

import app.wiis.designsystem.UiEvent
import app.wiis.emulator.EmulatorDef
import app.wiis.emulator.EmulatorLauncher
import app.wiis.emulator.IntentSpec
import app.wiis.emulator.LaunchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Launch round 2, fix round 3: the director's busy state and start timeout, and the bounded blocking read. */
@OptIn(ExperimentalCoroutinesApi::class)
class LaunchR3FixesTest {
    private val def = EmulatorDef("e", "Emu", emptyList(), app.wiis.emulator.LaunchSpec())
    private fun ready() = EmulatorLauncher.Ready(def, "p", IntentSpec("p", "p.Main", null, null, null, emptyMap(), emptyMap(), emptyMap(), false, false, emptyList()))

    private class Ops(val scope: TestScope, val startTakes: Long) : LaunchOps {
        val log = ArrayList<String>()
        override suspend fun prepare() = EmulatorLauncher.Prepared.Go(EmulatorLauncher.Ready(EmulatorDef("e", "Emu", emptyList(), app.wiis.emulator.LaunchSpec()), "p", IntentSpec("p", "p.Main", null, null, null, emptyMap(), emptyMap(), emptyMap(), false, false, emptyList())))
        override suspend fun start(ready: EmulatorLauncher.Ready): LaunchResult { delay(startTakes); return LaunchResult.Launched(ready.emulator, "p") }
        override fun cue(event: UiEvent) {}
        override fun started(result: LaunchResult.Launched) { log += "started" }
        override fun refused(result: LaunchResult) { log += "refused" }
        override fun fallback() { log += "fallback" }
        override fun finished() { log += "finished" }
        override suspend fun pictures(): LaunchPictures.Picture? = LaunchPictures.Picture("k", null, null)
    }

    private class Rig(val scope: TestScope) {
        val seq = LaunchSequence()
        val now = { scope.testScheduler.currentTime.toDouble() }
        val vmScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scope.testScheduler))
        val dir = LaunchDirector(vmScope, seq, StandardTestDispatcher(scope.testScheduler), now)
        fun begin(id: Long, ops: LaunchOps): Boolean {
            val ok = dir.begin(testRun(id, startedAt = now()), ops, LaunchDirector::singleWorld)
            if (ok) vmScope.launch { while (true) { delay(16); seq.frameDrawn(LaunchSide.Top, id, now()) } }
            return ok
        }
    }

    private fun withRig(body: suspend TestScope.(Rig) -> Unit) = runTest {
        val r = Rig(this)
        try { body(r) } finally { r.vmScope.cancel() }
    }

    @Test fun `busy is true while a sequence runs and while a start is unreported, and false after`() = withRig { r ->
        assertFalse(r.dir.busy)
        r.begin(1, Ops(this, startTakes = 8_000))
        advanceTimeBy(100); runCurrent()
        assertTrue("running", r.dir.busy)
        advanceTimeBy(5_000); runCurrent()
        assertEquals("the overlay is gone", null, r.seq.current)
        assertFalse(r.dir.active)
        assertTrue("the start is unreported, so still busy", r.dir.busy)
        advanceTimeBy(7_000); runCurrent()
        assertFalse("reported", r.dir.busy)
    }

    @Test fun `a start that never returns stops holding back launches after the timeout, and no sooner`() = withRig { r ->
        r.begin(1, Ops(this, startTakes = Long.MAX_VALUE / 4))
        advanceTimeBy(5_000); runCurrent()
        assertTrue(r.dir.busy)
        advanceTimeBy(LaunchDirector.START_TIMEOUT_MS - 6_000); runCurrent()
        assertTrue("not yet", r.dir.busy)
        advanceTimeBy(6_000); runCurrent()
        assertFalse("freed by the timeout", r.dir.busy)
    }

    @Test fun `the late report of a timed-out start does not free a newer start`() = withRig { r ->
        r.begin(1, Ops(this, startTakes = LaunchDirector.START_TIMEOUT_MS + 8_000))
        advanceTimeBy(LaunchDirector.START_TIMEOUT_MS + 3_000); runCurrent()
        assertFalse(r.dir.busy)
        // A newer run whose start takes long, begun after the first timed out.
        assertTrue(r.begin(2, Ops(this, startTakes = 30_000)))
        // The first start reports in this time (its own flag is already clear); the newer start must still count as in flight.
        advanceTimeBy(9_000); runCurrent()
        assertTrue("the newer start is unreported and still holds", r.dir.busy)
    }

    @Test fun `awaitBlocking ends the wait at the limit even when the read does not return`() {
        val release = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val t0 = System.nanoTime()
        val got = kotlinx.coroutines.runBlocking {
            withTimeoutOrNull(200) { awaitBlocking(scope, Dispatchers.IO) { release.await(10, TimeUnit.SECONDS); "late" } }
        }
        val ms = (System.nanoTime() - t0) / 1_000_000
        release.countDown(); scope.cancel()
        assertEquals(null, got)
        assertTrue("the wait ended at the limit, not when the read did: $ms ms", ms < 2_000)
    }

    @Test fun `awaitBlocking returns what the read returns`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        assertEquals("art", kotlinx.coroutines.runBlocking { awaitBlocking(scope, Dispatchers.IO) { "art" } })
        scope.cancel()
    }
}
