package app.wiis.launcher.launch

import org.junit.Assert.assertEquals
import org.junit.Test

/** Tester: the start watchdog is the Proposed 15 s (DESIGN.md), not a number the timing tests would follow wherever it went. */
class LaunchTimeoutPinTest {
    @Test fun `the start watchdog is 15 seconds`() = assertEquals(15_000L, LaunchDirector.START_TIMEOUT_MS)
}
