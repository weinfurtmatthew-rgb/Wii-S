package app.wiis.launcher.home

import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.HomeWithBottomHarness
import app.wiis.launcher.graph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Field reports, 0.9.1: the new-games message squished the page, and the pin row was squished. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-night-xhdpi")
class HomeMessageAndPinsTest : HomeWithBottomHarness() {
    private val message = "Found 3 new games"

    private fun say() {
        val vm = homeViewModel()
        scenario.onActivity {
            HomeViewModel::class.java.getDeclaredMethod("showMessage", String::class.java, Boolean::class.javaPrimitiveType)
                .apply { isAccessible = true }.invoke(vm, message, false)
        }
        run(300)
    }

    /** Where everything that can be focused lies. */
    private fun layout() = nodes(top).filter { it.config.getOrNull(SemanticsProperties.Focused) != null }.map { it.boundsInRoot }

    private fun messageAt() = nodes(top, merged = false).firstOrNull { label(it) == message }?.boundsInRoot

    private fun unmoved(what: String, name: String) {
        run(900)
        val before = layout()
        val on = focused()
        say()
        val at = messageAt() ?: error("$what: no message")
        shot(name)
        assertEquals("$what: something moved or a row went", before, layout())
        assertEquals("$what: focus", on, focused())
        val t = SystemClock.uptimeMillis()
        top.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, at.center.x, at.center.y, 0))
        run(64)
        top.dispatchTouchEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, at.center.x, at.center.y, 0))
        run(600)
        assertEquals("$what: a tap on the message reached something", before, layout())
        assertEquals("$what: a tap on the message moved focus", on, focused())
        assertNull("$what: a tap on the message launched", app.graph.shared.session.value)
        run(5_000)
        assertNull("$what: still there", messageAt())
    }

    /** Console tiles give up a few dp under their 96 for a whole pin row, and the card follows them (2 px a dp). */
    private fun heights(what: String) {
        val sizes = nodes(top).filter { it.config.getOrNull(SemanticsProperties.Focused) != null }.map { it.size.width to it.size.height }
        val tile = sizes.groupingBy { it.second }.eachCount().maxBy { it.value }.key
        assertTrue("$what: console tiles $tile px in $sizes", tile in 184..186)
        assertTrue("$what: the card is not two tiles and a gap in $sizes", sizes.any { it.second == 2 * tile + 36 })
    }

    private fun pins() = nodes(top).filter { it.size.width == 192 && it.size.height == 192 }

    private fun messageAndHeights(mode: String) {
        app.graph.currentGames().take(5).forEach { app.graph.togglePin(it.stableKey) }
        run(900)
        shot("fix092-home-pins-$mode")
        heights(mode)
        assertTrue("$mode: pins are not 96 x 96", pins().size >= 4)
        shot("fix092-home-pins-$mode")
        unmoved("Home", "fix092-home-message-$mode")
        homeViewModel().openSystem(HomeModel.ALL)
        unmoved("All games", "fix092-allgames-message-$mode")
        homeViewModel().closeView()
        setApps((1..40).map { "App %02d".format(it) })
        homeViewModel().selectSection(Section.Apps)
        unmoved("Apps", "fix092-apps-message-$mode")
    }

    @Test fun `the message moves nothing and the pins are square, dark`() = start { messageAndHeights("dark") }

    @Config(qualifiers = "w833dp-h468dp-land-notnight-xhdpi")
    @Test fun `the message moves nothing and the pins are square, light`() = start { messageAndHeights("light") }

    @Test fun `with nothing pinned the heights are the same, dark`() = start {
        heights("nothing pinned")
        shot("fix092-home-nopins-dark")
    }

    @Config(qualifiers = "w833dp-h468dp-land-notnight-xhdpi")
    @Test fun `with nothing pinned the heights are the same, light`() = start {
        heights("nothing pinned")
        shot("fix092-home-nopins-light")
    }
}
