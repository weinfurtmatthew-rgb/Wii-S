package app.wiis.launcher.screenshots

import android.app.Activity
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.CrashLog
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.HomeActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * Tester, round 2: every control of the error screen can be reached and seen at 2x, and at 686 x 386. At 2x the left column
 * scrolls (CrashScreen.kt), so the second button is below the first frame: a D-pad press to it must bring it fully on screen.
 * The screen is drawn by plain views, so each press here is a focus search followed by a requestFocus, as the D-pad does.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-night-xhdpi")
class TesterRound2CrashReachTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()

    // Robolectric has no EGL: the launch stage's probe is stood in for, as in LaunchSmokeTest.
    @org.junit.Before fun noEgl() { app.graph.launchEglProbe = {} }

    private fun run(millis: Long) {
        var left = millis
        while (left > 0) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); left -= 50 }
    }

    private fun View.views(): List<View> = listOf(this) + ((this as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).views() } } ?: emptyList())

    /** Opens the error screen at [fontScale] and [check]s it with a lookup of its buttons by label. */
    private fun errorScreen(fontScale: Float, check: (Activity, (String) -> Button) -> Unit) {
        RuntimeEnvironment.setFontScale(fontScale)
        val long = (1..80).joinToString("\n") { "at app.wiis.launcher.Line$it(Source.kt:$it)" }
        CrashLog.record(app, IllegalStateException(long))
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        try {
            ActivityScenario.launch(HomeActivity::class.java).use { s ->
                run(1000)
                s.onActivity { a ->
                    val all = a.window.decorView.views()
                    check(a) { label -> all.filterIsInstance<Button>().single { it.text.toString() == label } }
                }
            }
        } finally {
            CrashLog.clear(app)
            RuntimeEnvironment.setFontScale(1f)
        }
    }

    /** Wholly inside the screen: the button's rectangle is on the display, not cut off by the scrolling column. */
    private fun Button.wholly(): Boolean {
        val r = Rect()
        return getGlobalVisibleRect(r) && r.height() >= height
    }

    /** The D-pad's move from [from] in [direction], then the focus taken there, as the screen's own focus handling does. */
    private fun move(from: View, direction: Int): View {
        val next = from.focusSearch(direction) ?: error("nothing in direction $direction from ${from}")
        next.requestFocus()
        run(300)
        return next
    }

    @Test fun `at 2x Start with the top screen only is reached by Down and then wholly on screen`() = errorScreen(2f) { _, button ->
        val start = button("Start Wii-S")
        val topOnly = button("Start with the top screen only")
        assertTrue("focus is on Start Wii-S", start.isFocused)
        assertTrue("the second button is already on screen at 2x, so the press proves nothing", !topOnly.wholly())
        val next = move(start, View.FOCUS_DOWN)
        assertTrue("Down from Start went to ${next.javaClass.simpleName}", next === topOnly)
        assertTrue("Start with the top screen only is cut off at 2x: its rectangle is not on screen", topOnly.wholly())
    }

    /** Down to the second button, Right to Share, Right to Copy and Save, Left back to Start: each is wholly on screen when it has focus. */
    @Test fun `at 2x every button is reached by the D-pad and wholly on screen when focused`() = errorScreen(2f) { _, button ->
        val start = button("Start Wii-S")
        val topOnly = button("Start with the top screen only")
        val share = button("Share")
        val copy = button("Copy")
        val save = button("Save")
        val route = listOf(
            start to View.FOCUS_DOWN, topOnly to View.FOCUS_RIGHT, share to View.FOCUS_RIGHT, copy to View.FOCUS_RIGHT, save to View.FOCUS_LEFT,
            copy to View.FOCUS_LEFT, share to View.FOCUS_LEFT, start to View.FOCUS_DOWN,
        )
        // Start, Down to topOnly, Right to Share, Right to Copy, Right to Save, Left to Copy, Left to Share, Left to Start.
        var at: View = start
        val reached = mutableListOf<String>()
        for ((from, direction) in route) {
            check(at === from) { "expected focus on ${(from as Button).text}, was on ${(at as? Button)?.text}" }
            at = move(at, direction)
            val label = (at as Button).text.toString()
            assertTrue("$label is not wholly on screen at 2x when focused", (at as Button).wholly())
            reached += label
        }
        assertTrue("reached $reached", reached.toSet().size == 5)
    }

    @Config(qualifiers = "w686dp-h386dp-land-night-xhdpi")
    @Test fun `at 686 x 386 every button is wholly on screen`() = errorScreen(1f) { _, button ->
        for (label in listOf("Start Wii-S", "Start with the top screen only", "Share", "Copy", "Save")) {
            assertTrue("$label is not wholly on screen at 686 x 386", button(label).wholly())
        }
    }
}
