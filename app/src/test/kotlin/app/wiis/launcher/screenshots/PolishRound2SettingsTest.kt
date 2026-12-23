package app.wiis.launcher.screenshots

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.settings.SETTINGS_HELP
import app.wiis.launcher.settings.SettingsBottom
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.SettingsTree
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Round 2 in Settings: choice popups at large text, the bottom screen's card, detail pane fades, the help lines. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class PolishRound2SettingsTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun show(route: SettingsRoute, fontScale: Float = 1f, screen: String? = null, bottom: Boolean = false, dark: Boolean = false) {
        screen?.let(RuntimeEnvironment::setQualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(route)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(bottom) }
            if (!bottom) LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let { if (bottom) SettingsBottom(it) else SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }
    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    private fun dp(px: Float) = px / compose.density.density

    private fun cards() = compose.onAllNodesWithContentDescription("Current", useUnmergedTree = true).fetchSemanticsNodes().size

    private fun popup(id: String, current: String, fontScale: Float, screen: String? = null) =
        show(SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice(id, current)), fontScale, screen)

    @Test fun launchAnimationIsAListWhereItsCardsWouldHideTheirTitles() {
        popup("launch.anim", "short", 2f, "w641dp-h468dp-land-xhdpi")
        assertEquals("cards drawn", 0, cards())
        val focused = compose.onNode(isFocused()).fetchSemanticsNode()
        val words = focused.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
        assertTrue("focus on the current row: $words", words.startsWith("On") && "✓" in words)
        shot("r2-popup-launch-list-641-2x")
    }

    @Test fun popupsKeepTheirCardsOnTheThor() { popup("launch.anim", "on", 1f); assertEquals(1, cards()) }
    @Test fun popupsKeepTheirCardsOnTheThorAt2x() { popup("launch.anim", "on", 2f); assertEquals(1, cards()); shot("r2-popup-launch-cards-833-2x") }
    @Test fun motionKeepsItsCardsAt2x() { popup("motion.level", "normal", 2f); assertEquals(1, cards()) }

    /** The card names the row, says what it is for, and every button is at least 44 dp; nothing overlaps. */
    private fun bottomCard(name: String, route: SettingsRoute, title: String, line: String, fontScale: Float = 1f, dark: Boolean = false) {
        show(route, fontScale, "w538dp-h468dp-land-xhdpi", bottom = true, dark = dark)
        shot(name)
        fun node(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().last()
        fun layout(text: String): TextLayoutResult {
            val out = mutableListOf<TextLayoutResult>()
            node(text).config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            return out.first()
        }
        for (text in listOf(title, line)) assertTrue("$name: '$text' is cut", !layout(text).didOverflowHeight && (0 until layout(text).lineCount).none(layout(text)::isLineEllipsized))
        val done = node(if (route.card == null) "Close Settings" else "Done").boundsInRoot
        assertTrue("$name: title over the line", node(title).boundsInRoot.bottom <= node(line).boundsInRoot.top + 1)
        assertTrue("$name: the card runs into the buttons", node(line).boundsInRoot.bottom <= done.top + 1)
    }

    @Test fun bottomLanding() = bottomCard("r2-bottom-landing", SettingsRoute(row = "thor"), "My Thor", SETTINGS_HELP.getValue("thor"))
    @Test fun bottomRow() = bottomCard("r2-bottom-row", SettingsRoute("thor", "screen"), "Screen", SETTINGS_HELP.getValue("screen"))
    @Test fun bottomRowDark() = bottomCard("r2-bottom-row-dark", SettingsRoute("thor", "battery"), "Battery", SETTINGS_HELP.getValue("battery"), dark = true)
    @Test fun bottomRowAt2x() = bottomCard("r2-bottom-row-2x", SettingsRoute("wiis", "clock"), "Clock, hints & motion", SETTINGS_HELP.getValue("clock"), fontScale = 2f)
    @Test fun bottomPopup() = bottomCard("r2-bottom-popup", SettingsRoute("wiis", "clock", popup = SettingsPopup.Choice("launch.anim", "on")), "Clock, hints & motion", SETTINGS_HELP.getValue("clock"))
    @Test fun bottomPage() = bottomCard("r2-bottom-page", SettingsRoute("thor", "wifi", page = "networks"), "Networks", SETTINGS_HELP.getValue("wifi"))

    /** Going down a long detail pane: the focused control never sits under either 28 dp fade. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun theFocusedControlIsNeverUnderAFade() {
        show(SettingsRoute("thor", "controllers"), 1.3f)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        var scrolled = 0
        for (i in 0..6) {
            val focused = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
            val pane = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
                .single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) && it.boundsInRoot.left <= focused.left && it.boundsInRoot.right >= focused.right }
            val range = pane.config[SemanticsProperties.VerticalScrollAxisRange]
            if (range.value() > 0f) { scrolled++; assertTrue("under the top fade: ${dp(focused.top - pane.boundsInRoot.top)}", dp(focused.top - pane.boundsInRoot.top) >= 28f) }
            if (range.value() < range.maxValue()) assertTrue("under the bottom fade: ${dp(pane.boundsInRoot.bottom - focused.bottom)}", dp(pane.boundsInRoot.bottom - focused.bottom) >= 28f)
            if (i == 3) shot("r2-detail-fade")
            compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
            settle()
        }
        assertTrue("the pane never scrolled", scrolled > 0)
    }

    /** One help line for every card and row, the same words as the workbench's ST_HELP. */
    @Test fun helpLinesAreTheWorkbenchs() {
        val workbench = generateSequence(File(".").absoluteFile) { it.parentFile }.map { File(it, "design/workbench.html") }.first { it.isFile }.readText()
        val block = workbench.substringAfter("const ST_HELP = {").substringBefore("\n};")
        val theirs = Regex("(\\w+): \"((?:[^\"\\\\]|\\\\.)*)\"").findAll(block).associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals(theirs, SETTINGS_HELP)
        val ids = SettingsTree.cards.flatMap { c -> listOf(c.id) + c.rows.map { it.id } }
        assertEquals(ids.toSet(), SETTINGS_HELP.keys)
    }
}
