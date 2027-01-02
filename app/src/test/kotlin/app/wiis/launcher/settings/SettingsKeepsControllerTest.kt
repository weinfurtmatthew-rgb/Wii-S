package app.wiis.launcher.settings

import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.HomeWithBottomHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.Manifest
import android.os.SystemClock
import app.wiis.launcher.graph
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsTree
import org.robolectric.Shadows.shadowOf

/** Field report, 0.9.1: "in settings the menus won't work, the controls stop working". */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-night-mdpi")
class SettingsKeepsControllerTest : HomeWithBottomHarness() {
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

    /** Every page, every Motion level, with and without permissions: a press in each direction and B never leave the controller behind Settings. */
    @Test fun `no settings page hands the controller to what is behind it`() = start {
        val pages = SettingsTree.cards.flatMap { c -> c.rows.filterNot { it.handsOff }.map { c.id to it.id } }
        val permissions = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        val bad = mutableListOf<String>()
        paint = false
        for ((n, level) in MotionLevel.entries.withIndex()) {
            if (n % 2 == 0) shadowOf(app).grantPermissions(*permissions) else shadowOf(app).denyPermissions(*permissions)
            app.graph.themes.setLook { it.copy(motion = level) }
            for ((card, page) in pages) {
                app.graph.shared.openSettings(SettingsRoute(card, page, page))
                run(900)
                fun check(step: String) {
                    val open = app.graph.shared.settings.value != null
                    val on = focused()
                    // Home's own things: its card and its dock.
                    if (open && (on == "NOTHING" || "Jump back in" in on || on == "Home")) bad += "$level $page $step: $on"
                }
                for (code in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)) {
                    press(code, 500)
                    check("press $code")
                }
                press(KeyEvent.KEYCODE_BUTTON_B, 30)
                press(KeyEvent.KEYCODE_DPAD_DOWN, 700)
                check("B then Down mid-move")
                app.graph.shared.closeSettings()
                run(900)
            }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun `a direction pressed while a popup or the quick panel closes goes nowhere inside it`() = start {
        val home = focused()
        press(KeyEvent.KEYCODE_BUTTON_SELECT, 900)
        assertTrue("setup: a menu is open, focus=${focused()}", focused() != home)
        press(KeyEvent.KEYCODE_BUTTON_B, 30)
        press(KeyEvent.KEYCODE_DPAD_UP, 900)
        assertEquals("after the menu", home, focused())

        key(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.ACTION_DOWN)
        run(900)
        key(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.ACTION_DOWN, repeat = 1)
        run(900)
        key(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.ACTION_UP)
        run(600)
        assertTrue("setup: the quick panel is open, focus=${focused()}", focused() != home)
        press(KeyEvent.KEYCODE_BUTTON_B, 30)
        press(KeyEvent.KEYCODE_DPAD_UP, 900)
        assertEquals("after the quick panel", home, focused())
    }
}
