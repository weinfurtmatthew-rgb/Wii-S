package app.wiis.launcher.screenshots

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.Focus
import app.wiis.launcher.Session
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.companion.CompanionPresentation
import app.wiis.launcher.home.HomeActivity
import app.wiis.launcher.settings.SettingsRoute
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowDisplayManager
import java.time.Duration

/**
 * Field report, 0.9.1 (AYN Thor): "in settings the menus won't work, the controls stop working" and "when in a game,
 * the bottom screen doesn't respond". The real [HomeActivity] with its bottom-screen window, one frame at a time.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-night-mdpi")
class BreakerFieldFreezeTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private lateinit var scenario: ActivityScenario<HomeActivity>
    private lateinit var top: View
    private var bitmap: Bitmap? = null

    @Before fun noEgl() {
        app.graph.launchEglProbe = {}
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    private fun bottom(): View? = (ShadowDialog.getLatestDialog() as? CompanionPresentation)?.window?.decorView

    /** As a device does each frame: the looper runs, then each window is laid out and drawn. */
    private fun frame() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        for (v in listOfNotNull(if (::top.isInitialized) top else null, bottom())) {
            if (v.width <= 0 || v.height <= 0) continue
            val b = bitmap?.takeIf { it.width >= v.width && it.height >= v.height } ?: Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { bitmap = it }
            v.draw(Canvas(b))
        }
    }

    private fun run(millis: Long) { var left = millis; while (left > 0) { frame(); left -= 16 } }

    private fun roots(v: View): List<RootForTest> =
        (if (v is RootForTest) listOf(v) else emptyList()) + (if (v is ViewGroup) (0 until v.childCount).flatMap { roots(v.getChildAt(it)) } else emptyList())

    private fun nodes(v: View, merged: Boolean = true) = roots(v).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = merged) }

    private fun label(n: SemanticsNode) = ((n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(",") ?: "") + " " +
        (n.config.getOrNull(SemanticsProperties.Text)?.joinToString(",") { it.text } ?: "")).trim()

    private fun texts(v: View) = nodes(v, merged = false).map { label(it) }.filter { it.isNotEmpty() }.joinToString(" | ")

    private fun focused() = nodes(top).filter { it.config.getOrNull(SemanticsProperties.Focused) == true }.joinToString(";") { label(it) }.ifEmpty { "NOTHING" }

    private fun press(code: Int, settle: Long = 700) {
        val t = SystemClock.uptimeMillis()
        scenario.onActivity { it.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0)) }
        frame()
        scenario.onActivity { it.dispatchKeyEvent(KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0)) }
        run(settle)
    }

    private fun start(block: () -> Unit) {
        LaunchSmokeTest().seedLibrary(app)
        val pm = shadowOf(app.packageManager)
        listOf("alpha", "beta", "gamma").forEach { name ->
            val cn = ComponentName("com.example.$name", "com.example.$name.Main")
            pm.addActivityIfNotPresent(cn)
            pm.addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        app.graph.apps.refresh()
        ShadowDisplayManager.addDisplay("w538dp-h468dp-land-mdpi")
        ActivityScenario.launch(HomeActivity::class.java).use { s ->
            scenario = s
            run(2000)
            s.onActivity { top = it.window.decorView }
            // Frames only as the clock is stepped (the focused tile's bob never ends).
            org.robolectric.shadows.ShadowChoreographer.setPaused(true)
            // The controller is in use: out of touch mode, with focus where Home puts it.
            s.onActivity { (roots(top).first() as View).requestFocusFromTouch() }
            run(600)
            block()
        }
    }

    private fun openThorCard() {
        press(KeyEvent.KEYCODE_BUTTON_START, 900)
        press(KeyEvent.KEYCODE_BUTTON_A, 900)
        assertTrue("setup: in the Thor card, focus=${focused()}", focused().startsWith("Wi-Fi"))
    }

    @Test fun `B from a settings page puts the controller back on its row, not on Home under Settings`() = start {
        openThorCard()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_BUTTON_A, 900)
        assertTrue("setup: on the networks page", app.graph.shared.settings.value?.page == "networks")
        press(KeyEvent.KEYCODE_BUTTON_B, 1200)
        val after = focused()
        press(KeyEvent.KEYCODE_BUTTON_B, 900)
        press(KeyEvent.KEYCODE_BUTTON_B, 900)
        press(KeyEvent.KEYCODE_BUTTON_B, 900)
        assertNull("focus went to '$after' under Settings, and B no longer closes it (focus now '${focused()}')", app.graph.shared.settings.value)
    }

    @Test fun `the controller test page keeps the controller, and holding B leaves it`() = start {
        openThorCard()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_BUTTON_A, 900)
        assertTrue("setup: on the test page, route=${app.graph.shared.settings.value}", app.graph.shared.settings.value?.page == "test")
        val on = focused()
        val t = SystemClock.uptimeMillis()
        scenario.onActivity { it.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_B, 0)) }
        run(1400)
        scenario.onActivity { it.dispatchKeyEvent(KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_B, 0)) }
        run(900)
        assertNull("holding B did not leave the test page; focus was on '$on' (Home, under Settings)", app.graph.shared.settings.value?.page)
    }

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
}
