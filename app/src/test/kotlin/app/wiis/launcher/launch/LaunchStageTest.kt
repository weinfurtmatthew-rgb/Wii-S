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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Check 48: Off composes no GL view, On composes one parked view per window, never focusable and hidden from accessibility, touches swallowed only while active. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class LaunchStageTest {
    @get:Rule val compose = createComposeRule()
    private var root: View? = null
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()

    private val realProbe = app.graph.launchEglProbe

    // Robolectric has no EGL: the probe is stood in for (its own tests are in LaunchEglProbeTest).
    @Before fun setUp() { app.graph.shared.launch.end(); app.graph.setLaunchAnimation("on"); app.graph.launchEglProbe = {} }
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
            CompositionLocalProvider(LocalLaunchGraph provides app.graph) {
                Box(Modifier.fillMaxSize()) { sides.forEach { LaunchStage(it) } }
            }
        }
        compose.waitForIdle()
    }

    @Test fun `Off composes no GL view`() {
        app.graph.setLaunchAnimation("off")
        show(LaunchSide.Top)
        assertTrue(views().isEmpty())
        assertFalse("and no stage is up", app.graph.shared.stageUp(LaunchSide.Top))
    }

    @Test fun `with no graph nothing is composed`() {
        compose.setContent { root = androidx.compose.ui.platform.LocalView.current; Box(Modifier.fillMaxSize()) { LaunchStage(LaunchSide.Top) } }
        compose.waitForIdle()
        assertTrue(views().isEmpty())
    }

    @Test fun `On composes one parked view that cannot take focus and is hidden from accessibility`() {
        show(LaunchSide.Top)
        val v = views().single()
        assertEquals(LaunchSide.Top, v.side)
        assertFalse(v.isFocusable)
        assertFalse(v.isFocusableInTouchMode)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, v.importantForAccessibility)
        // 1 dp at xhdpi (2x): 2 px.
        assertTrue("parked: ${v.width} x ${v.height}", v.width <= 4 && v.height <= 4)
        assertFalse("a parked view swallows nothing", v.isSwallowingTouches)
        assertTrue(app.graph.shared.stageUp(LaunchSide.Top))
    }

    @Test fun `one parked view per window`() {
        show(LaunchSide.Top, LaunchSide.Bottom)
        assertEquals(setOf(LaunchSide.Top, LaunchSide.Bottom), views().map { it.side }.toSet())
        assertEquals(2, views().size)
    }

    @Test fun `the view fills its window and swallows touches only while a sequence runs, then parks again`() {
        show(LaunchSide.Top)
        val v = views().single()
        assertTrue(app.graph.shared.launch.begin(testRun(1)))
        compose.waitForIdle()
        assertTrue(v.isSwallowingTouches)
        assertTrue("fills the window: ${v.width} x ${v.height}", v.width >= 800 && v.height >= 400)
        val down = android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        assertTrue("a touch is consumed", v.dispatchTouchEvent(down))
        down.recycle()
        app.graph.shared.launch.end()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        assertFalse(v.isSwallowingTouches)
        assertTrue("parked again: ${v.width} x ${v.height}", v.width <= 4)
        val up = android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        assertFalse("a parked view takes no touch", v.dispatchTouchEvent(up))
        up.recycle()
    }

    @Test fun `an unavailable renderer removes the view`() {
        show(LaunchSide.Top)
        assertEquals(1, views().size)
        app.graph.shared.setLaunchRenderer(LaunchRendererStatus.Unavailable("test"))
        compose.waitForIdle()
        assertTrue(views().isEmpty())
        // A failure sticks for the process; reset by a fresh graph is not possible, so leave the status for other tests to be independent:
        assertNotNull(app.graph.shared.launchRenderer.value)
    }

    @Test fun `a device that fails the EGL probe reports Unavailable, composes no view and launches the Off way`() {
        app.graph.launchEglProbe = { throw IllegalStateException("No EGL context") }
        show(LaunchSide.Top, LaunchSide.Bottom)
        assertTrue(views().isEmpty())
        val status = app.graph.shared.launchRenderer.value
        assertTrue("reported: $status", status is LaunchRendererStatus.Unavailable)
        assertEquals("the reason is the probe's, not a path", "Launch renderer: off (IllegalStateException)", status.line())
        assertFalse(app.graph.shared.stageUp(LaunchSide.Top))
    }

    @Test fun `Top and Bottom stages together send exactly one announcement for a run`() {
        val manager = app.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        org.robolectric.Shadows.shadowOf(manager).setEnabled(true)
        show(LaunchSide.Top, LaunchSide.Bottom)
        assertTrue(app.graph.shared.launch.begin(testRun(1)))
        compose.waitForIdle()
        val sent = org.robolectric.Shadows.shadowOf(manager).sentAccessibilityEvents.filter { it.eventType == android.view.accessibility.AccessibilityEvent.TYPE_ANNOUNCEMENT }
        assertEquals("one announcement for one run: ${sent.map { it.text }}", 1, sent.size)
        assertEquals("Starting Game", sent[0].text.joinToString(""))
    }
}
