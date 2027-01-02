package app.wiis.launcher.companion

import android.os.SystemClock
import android.view.Display
import android.view.MotionEvent
import android.view.WindowManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.Focus
import app.wiis.launcher.HomeWithBottomHarness
import app.wiis.launcher.Session
import app.wiis.launcher.graph
import app.wiis.launcher.settings.SettingsRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowDisplayManager

/** Field report, 0.9.1: "when in a game, the bottom screen doesn't respond". */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-night-mdpi")
class BottomScreenDuringGameTest : HomeWithBottomHarness() {
    private fun gameStarts() {
        val game = app.graph.currentGames().first { it.systemId == "nds" }
        app.graph.shared.setFocus(Focus.OnGame(game))
        app.graph.shared.startSession(Session(game, "SomeEmulator", false, System.currentTimeMillis()))
        run(600)
        // The emulator covers the top screen: Home is stopped, its bottom window stays.
        scenario.moveToState(Lifecycle.State.CREATED)
        run(600)
        assertTrue("setup: the bottom window is still up", ShadowDialog.getLatestDialog().isShowing)
        assertTrue("setup: it says Now playing", "NOW PLAYING" in texts(bottom()!!))
    }

    /** Where the Stats page's heading is across the bottom screen: 0 or more and under the width when that page is showing. */
    private fun statsAt(): Float? = nodes(bottom()!!, merged = false).firstOrNull { label(it) == "Played in total" }?.positionInRoot?.x

    private fun tapStatsTab() {
        val w = bottom()!!
        val tab = nodes(w).firstOrNull { label(it) == "Stats" } ?: error("no Stats tab: ${texts(w)}")
        val at = tab.boundsInRoot.center
        val t = SystemClock.uptimeMillis()
        w.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, at.x, at.y, 0))
        run(64)
        w.dispatchTouchEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, at.x, at.y, 0))
        run(1500)
    }

    private fun shows(x: Float?) = x != null && x >= 0f && x < bottom()!!.width

    /** The control: the same tap with the game over but Home in front turns the page. */
    @Test fun `with Home in front a tap on the Stats tab turns the page`() = start {
        app.graph.shared.setFocus(Focus.OnGame(app.graph.currentGames().first { it.systemId == "nds" }))
        run(900)
        tapStatsTab()
        assertTrue("Stats heading at ${statsAt()}", shows(statsAt()))
    }

    @Test fun `during a game a tap on the Stats tab turns the page`() = start {
        gameStarts()
        tapStatsTab()
        assertTrue("the tap did nothing: the Stats page's heading is at x=${statsAt()} on a ${bottom()!!.width} px screen", shows(statsAt()))
    }

    @Test fun `during a game the bottom screen still follows what changes`() = start {
        gameStarts()
        app.graph.shared.openSettings(SettingsRoute())
        run(1200)
        val after = texts(bottom()!!)
        app.graph.shared.closeSettings()
        assertTrue("Settings was opened during the game; the bottom screen did not change: $after", "NOW PLAYING" !in after)
    }

    @Test fun `a display that is off leaves the window created, and on again resumes it`() = start {
        val window = ShadowDialog.getLatestDialog() as CompanionPresentation
        val id = window.display.displayId
        assertEquals(Lifecycle.State.RESUMED, window.lifecycle.currentState)
        fun display(state: Int) {
            shadowOf(window.display).setState(state)
            ShadowDisplayManager.changeDisplay(id, "w538dp-h468dp-land-mdpi")
            shadowOf(window.display).setState(state)
            window.onDisplayChanged()
            run(300)
        }
        display(Display.STATE_OFF)
        assertEquals(Lifecycle.State.CREATED, window.lifecycle.currentState)
        display(Display.STATE_ON)
        assertEquals(Lifecycle.State.RESUMED, window.lifecycle.currentState)
        assertTrue("it never takes the controller", window.window!!.attributes.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        window.dismiss()
        run(300)
        assertEquals(Lifecycle.State.DESTROYED, window.lifecycle.currentState)
        window.onDisplayChanged()
        assertEquals(Lifecycle.State.DESTROYED, window.lifecycle.currentState)
    }
}
