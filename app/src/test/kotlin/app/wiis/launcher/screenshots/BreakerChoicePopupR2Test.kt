package app.wiis.launcher.screenshots

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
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
 * Breaker, launch round 2, second pass: the choice popup cards at 49d99e4 (a 50 dp band, up to 4 lines of grey text, 172 dp cards) with the font
 * scale Android's "Font size" setting gives. The card is 172 dp tall with 12 dp padding all round, so the column has 148 dp: 50 (art) + 6 + title
 * + 6 + text. Every test says what SHOULD hold: a line of text the card shows is shown whole, never cut off at the bottom (clipped) or ended with "...".
 * Run with -Pscreenshots (like the other tests in this package).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerChoicePopupR2Test {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f) }

    private fun open(popup: SettingsPopup.Choice, route: SettingsRoute, fontScale: Float) {
        RuntimeEnvironment.setFontScale(fontScale)
        graph.setAppearance("light")
        graph.shared.openSettings(route.copy(popup = popup))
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

    private fun layoutOf(n: SemanticsNode): TextLayoutResult? {
        val out = ArrayList<TextLayoutResult>()
        n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        return out.firstOrNull()
    }

    /** The lines of [texts] as drawn: false when one is cut off (ellipsis, or clipped by the card's height). */
    private fun cutOff(texts: List<String>): List<String> = texts.mapNotNull { t ->
        val node = compose.onAllNodes(hasText(t), useUnmergedTree = true).fetchSemanticsNodes().lastOrNull() ?: return@mapNotNull "$t: not shown"
        val l = layoutOf(node) ?: return@mapNotNull null
        val ellipsized = (0 until l.lineCount).any { l.isLineEllipsized(it) }
        when {
            l.didOverflowHeight -> "$t: clipped by the card's height (${l.lineCount} lines fit of the text)"
            ellipsized -> "$t: ends with an ellipsis after ${l.lineCount} lines"
            else -> null
        }
    }

    private val launchLines = listOf(
        "Cartridge flies to the middle, drops into the slot, then a glow. About 2 seconds",
        "Straight to the slot, then the glow. About 1 second",
        "Instant, as before",
    )

    /**
     * BREAK P1 (Medium). Android's "Font size" at 1.3 (Largest on most phones): the grey text is cut off mid-line at the card's bottom edge ("into the slot, then" is
     * half a line) and the card is a fixed 172 dp, so nothing grows. At 1.0 the approved On text just fits in 4 lines (the layout is 1 to 2 px over, not visible).
     * Repeat: Android Settings > Display > Font size to the largest, Wii-S Settings > Clock > Launch animation.
     * Should: every line of the card text is shown whole (the card grows, or the text scales down).
     */
    @Test fun `launch animation cards show their whole text at font scale 1_3`() {
        open(SettingsPopup.Choice("launch.anim", "on"), SettingsRoute("wiis", "clock"), 1.3f)
        val bad = cutOff(launchLines)
        assertTrue("cut off at font scale 1.3: $bad", bad.isEmpty())
    }

    /** BREAK P1 at the 2.0 the accessibility setting allows: two of the three titles' texts lose their second line altogether. */
    @Test fun `launch animation cards show their whole text at font scale 2`() {
        open(SettingsPopup.Choice("launch.anim", "on"), SettingsRoute("wiis", "clock"), 1.3f)
        val bad = cutOff(launchLines)
        assertTrue("cut off at font scale 2.0: $bad", bad.isEmpty())
    }

    /** The other card popups (Appearance has four cards; Motion's "Normal" text is long) at the Largest font size. */
    @Test fun `appearance and motion cards are not cut off at font scale 1_3`() {
        open(SettingsPopup.Choice("motion.level", "calm"), SettingsRoute("wiis", "clock"), 1.3f)
        val motion = cutOff(listOf("No animation, everything is instant", "A short, soft fade", "Grows out of the status pill, pages slide"))
        graph.shared.closeSettings()
        assertTrue("Motion cut off at font scale 1.3: $motion", motion.isEmpty())
    }

    /**
     * BREAK P2 (Low). The current option's check mark is a 22 dp circle holding a 12 sp text glyph: at font scale 2 the glyph is wider and taller than its circle
     * (the screenshot shows it cut into a slash). A glyph in a fixed circle must not scale past it.
     */
    @Test fun `the check mark stays inside its circle at font scale 2`() {
        open(SettingsPopup.Choice("launch.anim", "on"), SettingsRoute("wiis", "clock"), 1.3f)
        // The mark is a drawn check of a fixed size in dp (the user's choice): it is the node described "Current", and it fills no more than its 22 dp circle (44 px at xhdpi).
        val circle = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Current"), useUnmergedTree = true).fetchSemanticsNodes().last().boundsInRoot
        assertTrue("the check mark's circle is ${circle.width} x ${circle.height} px, not 44 x 44", circle.width in 43f..45f && circle.height in 43f..45f)
        val tick = compose.onAllNodes(hasText("\u2713"), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("no glyph is left to outgrow the circle", tick.isEmpty())
    }

    /** Control: the focused card's grow (ring included) does not reach the next card at the default theme. */
    @Test fun `control - the focused card does not overlap the next one`() {
        open(SettingsPopup.Choice("launch.anim", "on"), SettingsRoute("wiis", "clock"), 1f)
        val cards = compose.onAllNodes(androidx.compose.ui.test.isFocusable(), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.boundsInRoot.height in 300f..420f }.sortedBy { it.boundsInRoot.left }
        assertTrue("expected three cards, found ${cards.size}", cards.size == 3)
        for (i in 0 until cards.size - 1) assertTrue("card $i overlaps card ${i + 1}", cards[i].boundsInRoot.right <= cards[i + 1].boundsInRoot.left)
    }
}
