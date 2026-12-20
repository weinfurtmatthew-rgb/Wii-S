package app.wiis.launcher.launch

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicInteger

/** Breaker, launch round 2, fourth pass (e7fd800): the EGL probe the stage runs. Every test says what SHOULD hold; "control" tests held. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerLaunchR4StageTest {
    @get:Rule val compose = createComposeRule()
    private var root: View? = null
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val realProbe = app.graph.launchEglProbe

    @Before fun setUp() { app.graph.shared.launch.end(); app.graph.setLaunchAnimation("on") }
    @After fun tearDown() { app.graph.shared.launch.end(); app.graph.launchEglProbe = realProbe }

    private fun views(): List<LaunchGlView> {
        val out = ArrayList<LaunchGlView>()
        fun walk(v: View) { if (v is LaunchGlView) out += v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        root?.let { walk(it.rootView) }
        return out
    }

    private fun show(vararg sides: LaunchSide) {
        compose.setContent {
            root = androidx.compose.ui.platform.LocalView.current
            CompositionLocalProvider(LocalLaunchGraph provides app.graph) { Box(Modifier.fillMaxSize()) { sides.forEach { LaunchStage(it) } } }
        }
        compose.waitForIdle()
    }

    /** Control: the probe runs once per window and not again when the stage recomposes (the setting changing between On and Short, a run starting and ending). */
    @Test fun `control - the probe runs once per window, not on every composition`() {
        val n = AtomicInteger()
        app.graph.launchEglProbe = { n.incrementAndGet() }
        show(LaunchSide.Top, LaunchSide.Bottom)
        assertEquals(2, n.get())
        app.graph.setLaunchAnimation("short"); compose.waitForIdle()
        app.graph.shared.launch.begin(testRun(1)); compose.waitForIdle()
        app.graph.shared.launch.end(); compose.waitForIdle()
        app.graph.setLaunchAnimation("on"); compose.waitForIdle()
        assertEquals("no probe after the first two", 2, n.get())
    }

    /**
     * BREAK E1 (Low). One failed probe is final for the process. The probe now runs on the main thread when the first window composes (app start, or when the companion
     * attaches), which is exactly when the GPU and memory are busiest, so a one-off `EGL_BAD_ALLOC` / lost display there removes the launch animation until Wii-S is killed:
     * `setLaunchRenderer` never lets Unavailable be replaced, `startSequence` refuses on it, and the stage's `remember(side)` has cached the null view; switching the
     * setting Off and back On, or the GPU recovering, changes nothing (Settings > Report keeps saying "off (IllegalStateException)").
     * Should: turning Launch animation Off and On again (or the stage coming back) asks EGL again; a probe that fails once and then works gives a view.
     */
    @Test fun `a probe that failed once is asked again when the setting is turned Off and On`() {
        val n = AtomicInteger()
        app.graph.launchEglProbe = { if (n.getAndIncrement() == 0) throw IllegalStateException("No EGL context") }
        show(LaunchSide.Top)
        assertFalse("the first probe failed, no view", views().isNotEmpty())
        app.graph.setLaunchAnimation("off"); compose.waitForIdle()
        app.graph.setLaunchAnimation("on"); compose.waitForIdle()
        assertEquals("the second look found EGL working and made the view (probe asked ${n.get()} times, status ${app.graph.shared.launchRenderer.value.line()})", 1, views().size)
    }
}
