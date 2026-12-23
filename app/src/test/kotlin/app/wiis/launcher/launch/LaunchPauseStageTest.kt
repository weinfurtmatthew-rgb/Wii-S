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

/** A window that is paused (the emulator opening over Home) keeps its 3D view rendering and up; only a stopped window hides it and stops its thread. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class LaunchPauseStageTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val realProbe = app.graph.launchEglProbe

    @Before fun setUp() { app.graph.shared.launch.end(); app.graph.shared.endSession(); app.graph.setLaunchAnimation("on"); app.graph.launchEglProbe = {} }
    @After fun tearDown() { app.graph.shared.launch.end(); app.graph.shared.endSession(); app.graph.launchEglProbe = realProbe }

    private fun idle(ms: Long) { var left = ms; while (left > 0) { shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); Thread.sleep(4); left -= 16 } }

    private fun topView(s: ActivityScenario<HomeActivity>): LaunchGlView {
        var out: LaunchGlView? = null
        fun walk(v: View) { if (v is LaunchGlView && v.side == LaunchSide.Top) out = v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        s.onActivity { walk(it.window.decorView) }
        return out!!
    }

    @Test fun `a paused window keeps rendering and stays up, a stopped one hides and stops`() {
        ActivityScenario.launch(HomeActivity::class.java).use { s ->
            idle(2000)
            val seq = app.graph.shared.launch
            assertTrue(seq.begin(testRun(seq.newId(), startedAt = LaunchTime.now())))
            idle(300)
            val v = topView(s)
            assertTrue(v.isInWindow); assertFalse(v.isPaused)
            s.moveToState(Lifecycle.State.STARTED) // ON_PAUSE only
            idle(300)
            assertFalse("paused but not stopped: the render thread still runs", v.isPaused)
            assertTrue("and the view is still in the window", v.isInWindow)
            assertTrue(v.isSwallowingTouches)
            s.moveToState(Lifecycle.State.CREATED) // ON_STOP
            idle(300)
            assertTrue("stopped: the thread is stopped", v.isPaused)
            assertEquals(View.GONE, v.visibility)
            assertFalse(v.isSwallowingTouches)
        }
    }
}
