package app.wiis.launcher.screenshots

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Launch round 2, fix round 3 (tester): the exact limits of a choice popup. At least 8 dp above the hint bar, at most the screen less 64 dp wide,
 * and never shorter than 140 dp however high the hint bar sits. Screen is xhdpi, so 1 dp is 2 px.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class ChoicePopupBoundsTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f); RuntimeEnvironment.setQualifiers("+w833dp-h468dp-land-xhdpi") }

    private fun open(id: String, current: String, fontScale: Float, screen: String) {
        RuntimeEnvironment.setQualifiers("+$screen-land-xhdpi")
        RuntimeEnvironment.setFontScale(fontScale)
        graph.setAppearance("light")
        graph.shared.openSettings(SettingsRoute("wiis", "clock").copy(popup = SettingsPopup.Choice(id, current)))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val r by graph.shared.settings.collectAsState()
                r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
            }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
    }

    private fun popup() = compose.onNode(hasTestTag("popup"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun hintTop() = compose.onAllNodes(hasText("Back"), useUnmergedTree = true).fetchSemanticsNodes().maxOf { it.boundsInRoot.top }

    @Test fun `at 13x the popup stops at least 8 dp above the hint bar`() {
        open("theme.appearance", "light", 1.3f, "w833dp-h468dp")
        val gap = hintTop() - popup().bottom
        assertTrue("gap to the hint bar is $gap px, needs at least 16 (8 dp)", gap >= 16f - 0.5f)
    }

    @Test fun `at 13x four cards make the popup at most the screen less 64 dp wide`() {
        open("theme.appearance", "light", 1.3f, "w833dp-h468dp")
        val w = popup().width
        assertTrue("popup is $w px wide, the limit is ${(833 - 64) * 2} px", w <= (833 - 64) * 2 + 0.5f)
        assertTrue("and the cap is the thing that sets it (not a narrower layout): $w", w >= (833 - 64) * 2 - 1.3f)
    }

    @Test fun `with the hint bar very high the popup is still at least 140 dp tall`() {
        open("theme.appearance", "light", 1.3f, "w833dp-h200dp")
        val h = popup().height
        assertTrue("popup is $h px tall, the minimum is 280", h >= 280f - 0.5f)
    }
}
