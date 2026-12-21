package app.wiis.launcher.launch

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Launch round 2, fix round 4: a plain start is in flight like an animated one, and a late report of a timed-out start is told it is stale. */
@OptIn(ExperimentalCoroutinesApi::class)
class LaunchR4FixesTest {
    private fun withDirector(body: suspend (LaunchDirector, kotlinx.coroutines.test.TestScope) -> Unit) = runTest {
        val vmScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val dir = LaunchDirector(vmScope, LaunchSequence(), StandardTestDispatcher(testScheduler), { testScheduler.currentTime.toDouble() })
        try { body(dir, this) } finally { vmScope.cancel() }
    }

    @Test fun `a plain start holds back new launches until it is reported`() = withDirector { dir, _ ->
        assertFalse(dir.busy)
        val g = dir.beginPlainStart()
        assertTrue(dir.busy)
        assertTrue("a report that is still current", dir.endPlainStart(g))
        assertFalse(dir.busy)
    }

    @Test fun `a plain start that never reports stops holding at the watchdog, and its late report is stale once a newer start began`() = withDirector { dir, scope ->
        val first = dir.beginPlainStart()
        scope.advanceTimeBy(LaunchDirector.START_TIMEOUT_MS + 1); scope.runCurrent()
        assertFalse("freed by the watchdog", dir.busy)
        val second = dir.beginPlainStart()
        assertFalse("the first start's late report is dropped, and does not free the newer start", dir.endPlainStart(first))
        assertTrue(dir.busy)
        assertTrue(dir.endPlainStart(second))
    }

    @Test fun `a late report with no newer start is still current`() = withDirector { dir, scope ->
        val first = dir.beginPlainStart()
        scope.advanceTimeBy(LaunchDirector.START_TIMEOUT_MS + 1); scope.runCurrent()
        assertTrue(dir.endPlainStart(first))
    }
}
