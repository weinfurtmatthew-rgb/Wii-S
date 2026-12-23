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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The 3D view is a surface on top of the window: it keeps showing its last buffer until it is hidden. So after every way a run can end (release,
 * hold end, hand-off, cancel, failure, renderer loss, a pause and resume around the emulator) the view must be out of the window, on both sides.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class LaunchViewHiddenTest {
    @get:Rule val compose = createComposeRule()
    private var root: View? = null
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val realProbe = app.graph.launchEglProbe

    @Before fun setUp() { app.graph.shared.launch.end(); app.graph.setLaunchAnimation("on"); app.graph.launchEglProbe = {}; LaunchGlReport.reset() }
    @After fun tearDown() { app.graph.shared.launch.end(); app.graph.launchEglProbe = realProbe }

    private fun views(): List<LaunchGlView> {
        val out = ArrayList<LaunchGlView>()
        fun walk(v: View) { if (v is LaunchGlView) out += v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        root?.let { walk(it.rootView) }
        return out
    }

    private fun show() {
        compose.setContent {
            root = androidx.compose.ui.platform.LocalView.current
            CompositionLocalProvider(LocalLaunchGraph provides app.graph) {
                Box(Modifier.fillMaxSize()) { LaunchStage(LaunchSide.Top); LaunchStage(LaunchSide.Bottom) }
            }
        }
        compose.waitForIdle()
    }

    private fun settle() { compose.waitForIdle(); compose.mainClock.advanceTimeBy(2000); compose.waitForIdle() }

    private fun begin() {
        assertTrue(app.graph.shared.launch.begin(testRun(1)))
        settle()
        views().forEach { assertTrue("${it.side} is in the window during a run", it.isInWindow); assertEquals(View.VISIBLE, it.visibility) }
    }

    private fun assertHidden(why: String) {
        settle()
        assertEquals(2, views().size)
        views().forEach { assertFalse("$why: ${it.side} is out of the window", it.isInWindow); assertEquals(View.GONE, it.visibility); assertFalse(it.isSwallowingTouches) }
        assertTrue(LaunchGlReport.lines().contains("GL view now: hidden"))
        assertFalse(LaunchGlReport.lines().contains("GL view now: visible"))
    }

    @Test fun `parked views start hidden`() {
        show()
        assertHidden("before any run")
    }

    @Test fun `ending the run at once hides both views`() {
        show(); begin()
        app.graph.shared.launch.end()
        assertHidden("end()")
    }

    @Test fun `ending a run by its id hides both views`() {
        show(); begin()
        assertTrue(app.graph.shared.launch.end(1))
        assertHidden("end(id)")
    }

    @Test fun `the release fade finishing hides both views`() {
        show()
        val run = app.graph.shared.launch.playing(testRun(1), at = 0.0)
        settle()
        assertTrue(app.graph.shared.launch.release(100.0, 200.0))
        settle()
        views().forEach { assertTrue("${it.side} stays up while the overlay fades", it.isInWindow) }
        assertTrue(app.graph.shared.launch.finishRelease(400.0))
        assertHidden("release ${run.id}")
    }

    @Test fun `a view lost during the run still ends hidden`() {
        show(); begin()
        app.graph.shared.launch.viewLost(10.0, true)
        app.graph.shared.launch.end()
        assertHidden("view lost")
    }

    @Test fun `a pause and resume around the emulator leaves them hidden`() {
        show(); begin()
        app.graph.shared.launch.end()
        settle()
        // The window pauses (the emulator took the screen) and comes back with no run: nothing stale is shown.
        views().forEach { it.onPause() }
        views().forEach { it.onResume() }
        settle()
        assertHidden("pause and resume")
    }

    @Test fun `a second run shows the views again`() {
        show(); begin()
        app.graph.shared.launch.end()
        assertHidden("first run")
        begin()
    }

    @Test fun `an unavailable renderer removes the views`() {
        show(); begin()
        app.graph.shared.launch.end()
        app.graph.shared.setLaunchRenderer(LaunchRendererStatus.Unavailable("test"))
        settle()
        assertTrue(views().isEmpty())
        app.graph.shared.setLaunchRenderer(LaunchRendererStatus.Unknown)
    }
}
