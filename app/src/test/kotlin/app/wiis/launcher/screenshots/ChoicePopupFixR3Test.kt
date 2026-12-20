package app.wiis.launcher.screenshots

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Launch round 2, fix round 3: the choice popups at 1x, 1.3x and 2x font size, light and dark. The popup never reaches down onto the A/B hint bar (its card
 * row scrolls instead), and on a narrow screen the cards share the width evenly and stay readable. Pictures land in build/screenshots (run with -Pscreenshots).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class ChoicePopupFixR3Test {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f); RuntimeEnvironment.setQualifiers("+w833dp-h468dp-land-xhdpi") }

    private fun open(id: String, current: String, fontScale: Float, dark: Boolean, screen: String = "w833dp-h468dp") {
        RuntimeEnvironment.setQualifiers("+$screen-land-xhdpi")
        RuntimeEnvironment.setFontScale(fontScale)
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(SettingsRoute("wiis", "clock").copy(popup = SettingsPopup.Choice(id, current)))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val r by graph.shared.settings.collectAsState()
                r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
            }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    private fun popupBottom(): Float = compose.onNode(hasTestTag("popup"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.bottom
    private fun hintTop(): Float = compose.onAllNodes(hasText("Back"), useUnmergedTree = true).fetchSemanticsNodes().maxOf { it.boundsInRoot.top }

    private fun clear(id: String, current: String, scale: Float, dark: Boolean) {
        open(id, current, scale, dark)
        shot("choice-r3-${id.substringAfter('.')}-${scale}x-${if (dark) "dark" else "light"}")
        val bottom = popupBottom(); val bar = hintTop()
        assertTrue("$id at ${scale}x ${if (dark) "dark" else "light"}: the popup ends at $bottom px, the hint bar starts at $bar px", bottom <= bar)
    }

    @Test fun `appearance 1x light stays clear of the hint bar`() = clear("theme.appearance", "light", 1f, false)
    @Test fun `appearance 1x dark stays clear of the hint bar`() = clear("theme.appearance", "light", 1f, true)
    @Test fun `appearance 1_3x light stays clear of the hint bar`() = clear("theme.appearance", "light", 1.3f, false)
    @Test fun `appearance 1_3x dark stays clear of the hint bar`() = clear("theme.appearance", "light", 1.3f, true)
    @Test fun `appearance 2x light stays clear of the hint bar`() = clear("theme.appearance", "light", 2f, false)
    @Test fun `appearance 2x dark stays clear of the hint bar`() = clear("theme.appearance", "light", 2f, true)
    @Test fun `launch 1x light stays clear of the hint bar`() = clear("launch.anim", "on", 1f, false)
    @Test fun `launch 1x dark stays clear of the hint bar`() = clear("launch.anim", "on", 1f, true)
    @Test fun `launch 1_3x light stays clear of the hint bar`() = clear("launch.anim", "on", 1.3f, false)
    @Test fun `launch 1_3x dark stays clear of the hint bar`() = clear("launch.anim", "on", 1.3f, true)
    @Test fun `launch 2x light stays clear of the hint bar`() = clear("launch.anim", "on", 2f, false)
    @Test fun `launch 2x dark stays clear of the hint bar`() = clear("launch.anim", "on", 2f, true)

    @Test fun `at 2x the card row is a scroll area inside the popup and it scrolls`() {
        open("launch.anim", "on", 2f, false)
        val card = { compose.onAllNodes(isFocusable(), useUnmergedTree = true).fetchSemanticsNodes().filter { it.boundsInRoot.width > 150f && it.boundsInRoot.height > 100f }.minOf { it.boundsInRoot.top } }
        val before = card()
        // The popup is capped at 2x (the picture of it shows the last caption line cut), so its card row scrolls: dragging up brings the rest into view.
        compose.onNode(androidx.compose.ui.test.hasScrollAction().and(androidx.compose.ui.test.hasAnyAncestor(hasTestTag("popup"))), useUnmergedTree = true)
            .performTouchInput { swipeUp() }
        repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        val after = card()
        assertTrue("cards at $before, then $after", after < before)
    }

    private fun narrow(dark: Boolean) {
        open("theme.appearance", "light", 1f, dark, "w641dp-h360dp")
        shot("choice-r3-narrow-${if (dark) "dark" else "light"}")
        val widths = compose.onAllNodes(isFocusable(), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.height >= 200f }.map { it.width / 2f }
        assertTrue("4 cards: $widths", widths.size == 4)
        assertTrue("each at least 100 dp and even: $widths", widths.all { it >= 100f } && widths.max() - widths.min() < 1f)
    }

    @Test fun `on a narrow screen the cards share the width and none is squeezed, light`() = narrow(false)
    @Test fun `on a narrow screen the cards share the width and none is squeezed, dark`() = narrow(true)
}
