package app.wiis.launcher.launch

import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** Tester round 6: the warm-up's caps, and the views across pause, stop and resume on the real Home activity. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class LaunchR6StageTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val realProbe = app.graph.launchEglProbe
    private val seq get() = app.graph.shared.launch

    @Before fun setUp() { seq.end(); app.graph.shared.endSession(); app.graph.setLaunchAnimation("on"); app.graph.launchEglProbe = {} }
    @After fun tearDown() { seq.end(); app.graph.shared.endSession(); app.graph.launchEglProbe = realProbe }

    private fun idle(ms: Long) { var left = ms; while (left > 0) { shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); Thread.sleep(2); left -= 16 } }

    private fun topView(s: ActivityScenario<HomeActivity>): LaunchGlView {
        var out: LaunchGlView? = null
        fun walk(v: View) { if (v is LaunchGlView && v.side == LaunchSide.Top) out = v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        s.onActivity { walk(it.window.decorView) }
        return out!!
    }

    private fun home(body: (ActivityScenario<HomeActivity>) -> Unit) = ActivityScenario.launch(HomeActivity::class.java).use(body)
    private fun begin() = assertTrue(seq.begin(testRun(seq.newId(), startedAt = LaunchTime.now())))

    @Test fun `a run that ends while the window is only paused hides the view`() = home { s ->
        idle(2000); begin(); idle(300)
        val v = topView(s)
        s.moveToState(Lifecycle.State.STARTED); idle(100)
        seq.end(); idle(3000)
        assertEquals("paused: the run ended", View.GONE, v.visibility); assertFalse(v.isSwallowingTouches)
        s.moveToState(Lifecycle.State.RESUMED); idle(2500)
        assertEquals("hidden again after the warm-up", View.GONE, v.visibility)
    }

    @Test fun `a run that ends while the window is stopped leaves the view hidden and idle on the way back`() = home { s ->
        idle(2000); begin(); idle(300)
        val v = topView(s)
        s.moveToState(Lifecycle.State.CREATED); idle(100)
        seq.end(); idle(3000)
        assertEquals(View.GONE, v.visibility)
        s.moveToState(Lifecycle.State.RESUMED); idle(2500)
        assertFalse(v.isPaused)
        assertEquals(View.GONE, v.visibility); assertFalse(v.isSwallowingTouches)
    }

    private fun stoppedDuringWarmUp(after: Long) = home { s ->
        idle(2000)
        val v = topView(s)
        s.moveToState(Lifecycle.State.CREATED); idle(100)
        s.moveToState(Lifecycle.State.RESUMED); idle(after)   // warming again
        s.moveToState(Lifecycle.State.CREATED); idle(3000)    // the warm-up gives up while the window is stopped
        s.moveToState(Lifecycle.State.RESUMED); idle(4000)
        assertEquals("stopped $after ms into a warm-up: the view is left in the window", View.GONE, v.visibility)
    }

    @Test fun `a window stopped during its warm-up (50 ms in) still ends with the view hidden`() = stoppedDuringWarmUp(50)
    @Test fun `a window stopped during its warm-up (200 ms in) still ends with the view hidden`() = stoppedDuringWarmUp(200)
}

/** The cap for a window that gets no surface: 300 ms (Proposed), pinned on the compose clock. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class LaunchR6WarmCapTest {
    @get:org.junit.Rule val compose = androidx.compose.ui.test.junit4.createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()

    @Test fun `with no surface the view is still in at 200 ms and hidden by 500 ms`() {
        val real = app.graph.launchEglProbe
        app.graph.shared.launch.end(); app.graph.setLaunchAnimation("on"); app.graph.launchEglProbe = {}
        try {
            var root: View? = null
            compose.mainClock.autoAdvance = false
            compose.setContent {
                root = androidx.compose.ui.platform.LocalView.current
                androidx.compose.runtime.CompositionLocalProvider(LocalLaunchGraph provides app.graph) { LaunchStage(LaunchSide.Top) }
            }
            fun find(v: View): LaunchGlView? = if (v is LaunchGlView) v else if (v is ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) } else null
            compose.mainClock.advanceTimeBy(200); compose.waitForIdle()
            val view = find(root!!.rootView)!!
            assertEquals("200 ms", View.VISIBLE, view.visibility)
            compose.mainClock.advanceTimeBy(300); compose.waitForIdle()
            assertEquals("500 ms", View.GONE, view.visibility)
        } finally { app.graph.launchEglProbe = real }
    }

    /** A window with its own lifecycle and nothing else ending the run (the bottom window): a run that is up when it comes back is shown and swallows touches. */
    @Test fun `a window that comes back from a stop during a run shows its view and swallows touches`() {
        val real = app.graph.launchEglProbe
        app.graph.shared.launch.end(); app.graph.setLaunchAnimation("on"); app.graph.launchEglProbe = {}
        try {
            val owner = object : androidx.lifecycle.LifecycleOwner {
                val registry = androidx.lifecycle.LifecycleRegistry(this)
                override val lifecycle: Lifecycle get() = registry
            }
            var root: View? = null
            compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.RESUMED }
            compose.setContent {
                root = androidx.compose.ui.platform.LocalView.current
                androidx.compose.runtime.CompositionLocalProvider(LocalLaunchGraph provides app.graph, androidx.lifecycle.compose.LocalLifecycleOwner provides owner) { LaunchStage(LaunchSide.Bottom) }
            }
            fun find(v: View): LaunchGlView? = if (v is LaunchGlView) v else if (v is ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) } else null
            compose.mainClock.advanceTimeBy(2000); compose.waitForIdle()
            val view = find(root!!.rootView)!!
            compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.CREATED }
            assertTrue(view.isPaused); assertEquals(View.GONE, view.visibility)
            assertTrue(app.graph.shared.launch.begin(testRun(1)))
            compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.RESUMED }
            compose.mainClock.advanceTimeBy(2500); compose.waitForIdle()
            assertFalse(view.isPaused); assertTrue(view.isInWindow); assertTrue(view.isSwallowingTouches)
            app.graph.shared.launch.end()
            compose.mainClock.advanceTimeBy(600); compose.waitForIdle()
            assertEquals(View.GONE, view.visibility); assertFalse(view.isSwallowingTouches)
        } finally { app.graph.shared.launch.end(); app.graph.launchEglProbe = real }
    }
}
