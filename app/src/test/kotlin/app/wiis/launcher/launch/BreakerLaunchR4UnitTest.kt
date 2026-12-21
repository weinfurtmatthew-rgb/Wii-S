package app.wiis.launcher.launch

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Breaker, launch round 2, fourth pass (e7fd800): the bounded blocking read. */
class BreakerLaunchR4UnitTest {
    /**
     * BREAK A1 (Low). `awaitBlocking` ends the WAIT at the limit but leaves the read running: `job.cancel()` does nothing to a thread blocked in a file or database read (the
     * block is not `runInterruptible`, which the preflight read already is). Each Play launch over a stalled disk then parks one IO thread until the read returns; the shared
     * IO pool (64 threads, also used for the library, art and the emulator start) is used up after that many presses.
     * Should: the read thread is interrupted when the wait is given up.
     */
    @Test fun `a read given up on at the limit is interrupted, not left holding its thread`() {
        val pool = Executors.newFixedThreadPool(2)
        val scope = CoroutineScope(SupervisorJob() + pool.asCoroutineDispatcher())
        val interrupted = CountDownLatch(1)
        val running = CountDownLatch(1)
        try {
            runBlocking {
                withTimeoutOrNull(150) {
                    awaitBlocking(scope, pool.asCoroutineDispatcher()) {
                        running.countDown()
                        try { Thread.sleep(8_000) } catch (e: InterruptedException) { interrupted.countDown() }
                        "late"
                    }
                }
            }
            assertTrue("the read started", running.await(2, TimeUnit.SECONDS))
            assertTrue("the read thread was never interrupted after the wait ended (it is still blocked)", interrupted.await(1, TimeUnit.SECONDS))
        } finally { scope.cancel(); pool.shutdownNow() }
    }
}
