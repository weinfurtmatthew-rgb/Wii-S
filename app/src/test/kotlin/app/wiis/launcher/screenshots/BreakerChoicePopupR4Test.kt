package app.wiis.launcher.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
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
 * Breaker, launch round 2, fourth pass (e7fd800): the choice popups that stop above the hint bar. Every test says what SHOULD hold; "control" tests held at e7fd800.
 * No pictures are written (these need no -Pscreenshots).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class BreakerChoicePopupR4Test {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f); RuntimeEnvironment.setQualifiers("+w833dp-h468dp-land-xhdpi") }

    private fun open(id: String, current: String, fontScale: Float, screen: String = "w833dp-h468dp", rtl: Boolean = false, offsetDp: Int = 0, embedded: Boolean = false) {
        RuntimeEnvironment.setQualifiers("+${if (rtl) "ldrtl-" else ""}$screen-land-xhdpi")
        RuntimeEnvironment.setFontScale(fontScale)
        graph.setAppearance("light")
        graph.shared.openSettings(SettingsRoute("wiis", "clock").copy(popup = SettingsPopup.Choice(id, current)))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val r by graph.shared.settings.collectAsState()
                r?.let {
                    if (offsetDp > 0) Column(Modifier.fillMaxSize()) {
                        Spacer(Modifier.height(offsetDp.dp))
                        Box(Modifier.weight(1f)) { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}, embedded = embedded) }
                    } else SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}, embedded = embedded)
                }
            }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
    }

    private fun settle() { repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() } }
    private fun popup() = compose.onNode(hasTestTag("popup"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun hintTop(): Float = compose.onAllNodes(hasText("Back"), useUnmergedTree = true).fetchSemanticsNodes().maxOf { it.boundsInRoot.top }
    // In the popup only: at large text a row of the list behind it takes two lines and is as tall as a card.
    private fun cards(): List<SemanticsNode> = compose.onAllNodes(isFocusable().and(hasAnyAncestor(hasTestTag("popup"))), useUnmergedTree = true).fetchSemanticsNodes().filter { it.boundsInRoot.height >= 150f }.sortedBy { it.boundsInRoot.left }
    private fun scrollBox() = compose.onNode(hasScrollAction().and(hasAnyAncestor(hasTestTag("popup"))), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** Control: right-to-left. Four equal cards, the popup clear of the hint bar. */
    @Test fun `control - right to left keeps four equal cards clear of the hint bar`() {
        open("theme.appearance", "light", 1.3f, rtl = true)
        val c = cards().map { it.boundsInRoot }
        assertTrue("4 cards ${c.size}", c.size == 4)
        assertTrue("equal widths ${c.map { it.width }}", c.maxOf { it.width } - c.minOf { it.width } < 2f)
        assertTrue("popup ${popup().bottom} hint ${hintTop()}", popup().bottom <= hintTop())
    }

    /** Control: two cards at 2x are clear of the hint bar and share the width evenly. */
    @Test fun `control - two cards at 13x font`() {
        open("screen.timeout".let { "bottom.method" }, "window", 1.3f)
        val c = cards().map { it.boundsInRoot }
        assertTrue("2 cards ${c.size}", c.size == 2)
        assertTrue("equal widths ${c.map { it.width }}", c.maxOf { it.width } - c.minOf { it.width } < 2f)
        assertTrue("popup ${popup().bottom} hint ${hintTop()}", popup().bottom <= hintTop())
    }

    /**
     * BREAK Q1 (Medium). The popup's reach is worked out from the hint bar's position in the ROOT (`positionInRoot`) but compared with the popup layer's own height
     * (`constraints.maxHeight`). Anywhere the settings screen is not at the top of the window, the two disagree. The older layouts (`layout.games` other than "hero") host
     * Settings as the third page under a header (`embedded = true`): here a 100 dp header pushes the hint bar 100 dp down in the root, the popup believes it has 100 dp more
     * room than it has, and at 2x font it is drawn over the A/B hint bar again (the thing round 3 set out to stop).
     * Repeat: a theme with `layout.games = "shelves"` or "grid", font size 2x, Start (Settings), Appearance.
     * Should: the popup ends at least 8 dp above the hint bar wherever Settings sits.
     */
    @Test fun `an embedded settings page below a header keeps its popup clear of the hint bar`() {
        open("theme.appearance", "light", 2f, offsetDp = 100, embedded = true)
        val bottom = popup().bottom; val bar = hintTop()
        assertTrue("the popup ends at $bottom px, the hint bar starts at $bar px", bottom <= bar)
    }

    /** Control: the same embedded page with no header (offset 0) is clear. */
    @Test fun `control - an embedded settings page at the top of the window keeps its popup clear`() {
        open("theme.appearance", "light", 1.3f, embedded = true)
        assertTrue("the popup ends at ${popup().bottom} px, the hint bar starts at ${hintTop()} px", popup().bottom <= hintTop())
    }

    /**
     * BREAK Q2 (Low). A window short enough that the hint bar starts above where a 140 dp popup, centred, would end (here 200 dp tall at 2x font: Android's largest display
     * size on a small window): the 140 dp floor wins over the hint bar and the popup is drawn over it, with only about 50 dp of its card row showing.
     * Should: the popup never covers the hint bar (move it up to the top of the screen, or let the bar give way), even at the floor.
     */
    @Test fun `a very short window at 13x font does not draw the popup over the hint bar`() {
        open("theme.appearance", "light", 1.3f, "w640dp-h200dp")
        assertTrue("the popup ends at ${popup().bottom} px, the hint bar starts at ${hintTop()} px", popup().bottom <= hintTop())
    }
}
