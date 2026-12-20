package app.wiis.launcher.launch

import app.wiis.designsystem.UiEvent
import app.wiis.emulator.EmulatorDef
import app.wiis.emulator.EmulatorLauncher
import app.wiis.emulator.IntentSpec
import app.wiis.emulator.LaunchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Breaker round 2 (launch sequence R2): the driver's stuck-input and lost-result paths. Each test states what SHOULD hold; each fails at f6d348e.
 * Input is locked for as long as [LaunchSequence.current] is non-null (HomeUiState.launchLocked), so a run that nobody ends is a dead Home.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BreakerLaunchR2DirectorTest {
    private val def = EmulatorDef("e", "Emu", emptyList(), app.wiis.emulator.LaunchSpec())
    private fun ready() = EmulatorLauncher.Ready(def, "p", IntentSpec("p", "p.Main", null, null, null, emptyMap(), emptyMap(), emptyMap(), false, false, emptyList()))

    private class Ops(val scope: TestScope) : LaunchOps {
        val log = ArrayList<Pair<Double, String>>()
        var prepareHangs = false
        var startTakes = 0L
        var startResult: LaunchResult? = null
        private fun at() = scope.testScheduler.currentTime.toDouble()
        fun count(what: String) = log.count { it.second == what }
        lateinit var ready: EmulatorLauncher.Ready
        override suspend fun prepare(): EmulatorLauncher.Prepared {
            log += at() to "prepare"
            if (prepareHangs) awaitCancellation()
            return EmulatorLauncher.Prepared.Go(ready)
        }
        override suspend fun start(ready: EmulatorLauncher.Ready): LaunchResult { log += at() to "start"; delay(startTakes); return startResult!! }
        override fun cue(event: UiEvent) { log += at() to "cue:" + event.name }
        override fun started(result: LaunchResult.Launched) { log += at() to "started" }
        override fun refused(result: LaunchResult) { log += at() to "refused" }
        override fun fallback() { log += at() to "fallback" }
        override fun finished() { log += at() to "finished" }
        override suspend fun pictures(): LaunchPictures.Picture? = null
    }

    /**
     * BREAK 1 (High). A preflight that never returns (the ROM's first line is read through a stalled storage provider; see
     * EmulatorLauncher.prepare/readFirstLine) freezes the driver at the click inside `prep.await()`. The release at 4 s, the result wait
     * and the finish all live in that same loop, so the black overlay never goes and every key stays locked: only Home-stopped ends it.
     * Repeat: make prepare() block, press A, wait past 1.34 s. B is already past its window (1.3 s), so nothing can unlock the screen.
     */
    @Test fun `a preflight that never returns still lets go of the screen 4 s from A`() = runTest {
        val seq = LaunchSequence()
        val now = { testScheduler.currentTime.toDouble() }
        val vmScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val dir = LaunchDirector(vmScope, seq, StandardTestDispatcher(testScheduler), now)
        val ops = Ops(this).also { it.prepareHangs = true; it.ready = ready(); it.startResult = LaunchResult.Launched(def, "p") }
        val run = testRun(1, startedAt = now())
        dir.begin(run, ops, LaunchDirector::singleWorld)
        vmScope.launch { delay(16); seq.frameDrawn(LaunchSide.Top, 1, now()) }
        advanceTimeBy(10_000); runCurrent()
        val left = seq.current
        vmScope.cancel()
        assertNull("the run is still there 10 s after A: input is locked for ever", left)
    }

    /**
     * BREAK 2 (Medium). The driver's `finally` cancels its jobs but never ends its own run. The run lives in SharedState (the process), the driver
     * in the view model's scope. When the scope goes (the view model is cleared) mid-run, the run stays and the next view model sees
     * `launchLocked = true` with nobody driving: `begin` is refused for ever and every key is swallowed.
     */
    @Test fun `a driver whose scope is cancelled leaves no run behind`() = runTest {
        val seq = LaunchSequence()
        val now = { testScheduler.currentTime.toDouble() }
        val vmScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val dir = LaunchDirector(vmScope, seq, StandardTestDispatcher(testScheduler), now)
        val ops = Ops(this).also { it.ready = ready(); it.startResult = LaunchResult.Launched(def, "p") }
        dir.begin(testRun(1, startedAt = now()), ops, LaunchDirector::singleWorld)
        vmScope.launch { delay(16); seq.frameDrawn(LaunchSide.Top, 1, now()) }
        advanceTimeBy(600); runCurrent()
        vmScope.cancel()
        advanceTimeBy(10_000); runCurrent()
        assertNull("nobody is driving, yet the run still locks the keys and refuses a new A", seq.current)
        seq.end()
    }

    /**
     * BREAK 3 (Medium). Home stops (the emulator took the screen) while the start is still in flight: the driver sees the run gone and returns
     * without awaiting the start, so `started` is never called: no Session is recorded (playtime, "usesBothScreens" for the bottom window) and a
     * start that then fails is never shown. The click happened, so the plan says nothing is undone, but the result must still be handled.
     */
    @Test fun `the result of a start in flight is still handled when Home stops`() = runTest {
        val seq = LaunchSequence()
        val now = { testScheduler.currentTime.toDouble() }
        val vmScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val dir = LaunchDirector(vmScope, seq, StandardTestDispatcher(testScheduler), now)
        val ops = Ops(this).also { it.ready = ready(); it.startTakes = 400; it.startResult = LaunchResult.Launched(def, "p") }
        dir.begin(testRun(1, startedAt = now()), ops, LaunchDirector::singleWorld)
        vmScope.launch { seq.frameDrawn(LaunchSide.Top, 1, now()) }
        advanceTimeBy(1_340 + 50); runCurrent()
        assertEquals("the start has been asked for", 1, ops.count("start"))
        dir.end() // HomeActivity.onStop, 50 ms after the click
        advanceTimeBy(3_000); runCurrent()
        val started = ops.count("started")
        vmScope.cancel()
        assertEquals("the launched game is never recorded", 1, started)
    }

}
