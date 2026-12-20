package app.wiis.launcher.launch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The EGL probe the stage runs on the main thread before it makes a view (round 2, fix round 3): a device that cannot give a config or a context never gets a view. */
class LaunchEglProbeTest {
    private class Fake(val displayOk: Boolean = true, val startOk: Boolean = true, val configOk: Boolean = true, val contextOk: Boolean = true) : EglPort {
        val calls = ArrayList<String>()
        override fun display(): Any? { calls += "display"; return if (displayOk) "d" else null }
        override fun initialize(display: Any): Boolean { calls += "initialize"; return startOk }
        override fun config(display: Any): Any? { calls += "config"; return if (configOk) "c" else null }
        override fun createContext(display: Any, config: Any): Any? { calls += "createContext"; return if (contextOk) "x" else null }
        override fun destroyContext(display: Any, context: Any) { calls += "destroyContext" }
    }

    private fun failure(f: Fake): String? = try { LaunchEglProbe.check(f); null } catch (e: IllegalStateException) { e.message }

    @Test fun `a device with a config and a context passes, and the probe's context is destroyed`() {
        val f = Fake()
        assertEquals(null, failure(f))
        assertEquals(listOf("display", "initialize", "config", "createContext", "destroyContext"), f.calls)
    }

    @Test fun `no display fails`() = assertEquals("No EGL display", failure(Fake(displayOk = false)))

    @Test fun `EGL that will not start fails`() = assertEquals("EGL did not start", failure(Fake(startOk = false)))

    @Test fun `no config fails and no context is made`() {
        val f = Fake(configOk = false)
        assertEquals("No usable EGL config", failure(f))
        assertTrue(f.calls.none { it == "createContext" })
    }

    @Test fun `no context fails and nothing is destroyed`() {
        val f = Fake(contextOk = false)
        assertEquals("No EGL context", failure(f))
        assertTrue(f.calls.none { it == "destroyContext" })
    }
}
