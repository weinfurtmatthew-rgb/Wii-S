package app.wiis.launcher.screenshots

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Launch round 2, fix round 3 (tester): at 2x the capped choice popup's card row scrolls from the controller. Down scrolls it forward, Up back,
 * and neither does anything when the row is already at that end (so focus can still move). Keys go to the root, as the controller's do.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
@OptIn(ExperimentalTestApi::class)
class ChoicePopupScrollKeysTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f) }

    private fun open(fontScale: Float) {
        RuntimeEnvironment.setFontScale(fontScale)
        graph.setAppearance("light")
        graph.shared.openSettings(SettingsRoute("wiis", "clock").copy(popup = SettingsPopup.Choice("launch.anim", "on")))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val r by graph.shared.settings.collectAsState()
                r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
            }
        }
        advance(2_000)
    }

    private fun advance(ms: Int) { var left = ms; while (left > 0) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle(); left -= 50 }; Thread.sleep(20) }
    private fun press(k: Key) { compose.onRoot().performKeyInput { pressKey(k) }; advance(700) }
    private fun cardTop() = compose.onAllNodes(isFocusable(), useUnmergedTree = true).fetchSemanticsNodes()
        .filter { it.boundsInRoot.width > 150f && it.boundsInRoot.height > 100f }.minOf { it.boundsInRoot.top }

    @Test fun `at 2x Up and Down scroll the card row, and at either end the key does nothing`() {
        open(2f)
        // Taking focus brings the focused card into view, so the row starts scrolled to its end: Up goes back first.
        val atEnd = cardTop()
        press(Key.DirectionDown)
        assertEquals("Down at the end does nothing", atEnd, cardTop(), 0.5f)
        press(Key.DirectionUp)
        val up1 = cardTop()
        assertTrue("Up scrolled the row back (cards moved down): $atEnd -> $up1", up1 > atEnd)
        repeat(8) { press(Key.DirectionUp) }
        val start = cardTop()
        press(Key.DirectionUp)
        assertEquals("Up at the start does nothing", start, cardTop(), 0.5f)
        press(Key.DirectionDown)
        assertTrue("Down scrolled forward again", cardTop() < start)
        repeat(8) { press(Key.DirectionDown) }
        assertEquals("Down all the way is the end again", atEnd, cardTop(), 0.5f)
    }

    @Test fun `at 1x nothing scrolls on Up or Down`() {
        open(1f)
        val top0 = cardTop()
        press(Key.DirectionDown); press(Key.DirectionUp)
        assertEquals(top0, cardTop(), 0.5f)
    }
}
