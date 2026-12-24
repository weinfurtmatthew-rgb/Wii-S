@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.settings.TextEntry
import app.wiis.launcher.settings.controls.LocalSettingsHost
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.controls.PreviewSettingsHost
import app.wiis.launcher.settings.keyboard.KeyboardPanel
import app.wiis.launcher.settings.quick.QuickPage
import app.wiis.launcher.settings.quick.QuickPanel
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
import kotlin.math.roundToInt

private const val PAGE = "w538dp-h468dp-land-xhdpi"

/** Round 2's quick panel, Quick page and keyboard. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = PAGE, application = Application::class)
class PolishRound2QuickTest {
    @get:Rule val compose = createComposeRule()
    private val spec = ThemeSpec()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private lateinit var pager: PagerState

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun render(dark: Boolean = false, controls: PreviewSystemControls = PreviewSystemControls(), host: PreviewSettingsHost = PreviewSettingsHost(), content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsHost provides host) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { content() }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }
    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    private fun dp(px: Float) = (px / compose.density.density).roundToInt()

    private fun quickPage(dark: Boolean = false) = render(dark) {
        val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements, CompanionPage.Quick)
        pager = rememberPagerState(initialPage = 3) { pages.size }
        CompanionPager(pages, pager, showClock = true) { p -> if (p == CompanionPage.Quick) QuickPage() }
    }

    /** Every word is drawn whole: nothing ellipsized or cut in height. */
    private fun wholeWords(name: String) {
        compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
            val out = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            val l = out.firstOrNull() ?: return@forEach
            val text = l.layoutInput.text.text
            assertTrue("$name: '$text' is cut", !l.didOverflowHeight && (0 until l.lineCount).none(l::isLineEllipsized))
        }
    }

    @Test fun quickPageFitsWithoutScrolling() {
        quickPage()
        shot("r2-quick-page")
        wholeWords("quick page")
        val all = compose.onNodeWithText("All settings").fetchSemanticsNode().boundsInRoot
        assertTrue("All settings ends at ${dp(all.bottom)}", dp(all.bottom) <= 468)
        val scroller = compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).fetchSemanticsNodes()
            .mapNotNull { it.config.getOrElseNullable(SemanticsProperties.VerticalScrollAxisRange) { null } }
        assertTrue("the page scrolls by ${scroller.map { it.maxValue() }}", scroller.all { it.maxValue() == 0f })
    }

    @Test fun quickPageDark() { quickPage(dark = true); shot("r2-quick-page-dark") }
    @Test fun quickPageAt13x() { RuntimeEnvironment.setFontScale(1.3f); quickPage(); shot("r2-quick-page-13x"); wholeWords("quick page 13x") }

    @Test fun draggingASliderDoesNotTurnThePage() {
        quickPage()
        // A finger dragged along the brightness track.
        val y = compose.onNodeWithText("62%", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.y
        compose.onRoot().performTouchInput { swipe(Offset(width * 0.7f, y), Offset(width * 0.35f, y), 200) }
        settle()
        assertEquals(3, pager.currentPage)
    }

    private fun panel(controls: PreviewSystemControls = PreviewSystemControls()) = render(controls = controls) {
        QuickPanel(onClose = {}, onOpenSettings = {})
    }

    /** The sliders show no word, and a screen reader still hears what they are. */
    @Config(qualifiers = "w833dp-h468dp-land-xhdpi")
    @Test fun panelSlidersHaveNoWordButASpokenName() {
        panel()
        shot("r2-quick-panel")
        for (name in listOf("Brightness", "Volume")) {
            assertEquals("$name is written", 0, compose.onAllNodesWithText(name).fetchSemanticsNodes().size)
            assertTrue("$name is not spoken", compose.onAllNodesWithContentDescription(name, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        }
        fun box(t: String) = compose.onNodeWithText(t, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("the value is under its name: ${box("Light or dark")} ${box("As the theme says")}", box("As the theme says").left >= box("Light or dark").right - 1)
    }

    @Config(qualifiers = "w833dp-h468dp-land-xhdpi")
    @Test fun panelAt13x() { RuntimeEnvironment.setFontScale(1.3f); panel(); shot("r2-quick-panel-13x"); wholeWords("panel 13x") }

    // ---- Tester, round 2 -------------------------------------------------------------------------

    /** The brightness slider takes a drag on its own: swiping back across it leaves the Quick page where it is. */
    @Test fun testerSwipingBackAcrossASliderDoesNotTurnThePage() {
        quickPage()
        val y = compose.onNodeWithText("62%", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.y
        compose.onRoot().performTouchInput { swipe(Offset(width * 0.35f, y), Offset(width * 0.75f, y), 200) }
        settle()
        assertEquals("the slider turned the page", 3, pager.currentPage)
    }

    /** The control for the test above: a swipe on the battery card, which takes no drags, does turn the page. */
    @Test fun testerSwipingOnAPlainCardTurnsThePage() {
        quickPage()
        val c = compose.onNodeWithText("76%", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { swipe(Offset(c.x, c.y), Offset(width * 0.95f, c.y), 200) }
        settle()
        assertEquals("the page did not turn", 2, pager.currentPage)
    }

    @Test fun testerQuickPageAt13xKeepsEveryWordWholeAndAllSettingsThere() {
        RuntimeEnvironment.setFontScale(1.3f)
        quickPage()
        shot("r2-quick-page-13x")
        wholeWords("quick page 1.3x")
        compose.onNodeWithText("All settings").assertExists()
    }

    @Config(qualifiers = "w833dp-h468dp-land-xhdpi")
    @Test fun testerPanelAt13xKeepsEveryWordWhole() {
        RuntimeEnvironment.setFontScale(1.3f)
        panel()
        shot("r2-quick-panel-13x")
        wholeWords("panel 1.3x")
    }

    /** With no nearby or write-settings access (and no SSID to show) the worded rows say "Allow on the top screen", and nothing is a lock. */
    @Test fun testerWithoutAccessTheRowsSayAllowOnTheTopScreen() {
        render(controls = PreviewSystemControls(
            wifi = app.wiis.system.controls.WifiState(enabled = true, connection = null),
            access = app.wiis.system.controls.Access(nearby = false, writeSettings = false),
        )) {
            pager = rememberPagerState(initialPage = 3) { 4 }
            CompanionPager(listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements, CompanionPage.Quick), pager, showClock = true) { p -> if (p == CompanionPage.Quick) QuickPage() }
        }
        shot("r2-quick-page-no-access")
        val allow = textMatching(Regex("Allow on the top screen")).size
        assertEquals("'Allow on the top screen' shown $allow times (Wi-Fi, Bluetooth, Brightness)", 3, allow)
        wholeWords("no access")
    }

    /** The airplane row says what its tap does: it opens Android's panel on the top screen. */
    @Test fun testerAirplaneWordingAndItsTap() {
        val host = PreviewSettingsHost()
        render(host = host) {
            pager = rememberPagerState(initialPage = 3) { 4 }
            CompanionPager(listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements, CompanionPage.Quick), pager, showClock = true) { p -> if (p == CompanionPage.Quick) QuickPage() }
        }
        compose.onNodeWithText("Off · Android's panel").assertExists()
        compose.onNodeWithText("Airplane mode").performClick()
        settle()
        assertEquals(listOf(app.wiis.launcher.settings.SettingsCommand.OpenAndroid(app.wiis.system.controls.AndroidScreen.InternetPanel)), host.commands)
    }

    @Test fun testerAirplaneOnSaysOn() {
        render(controls = PreviewSystemControls(wifi = app.wiis.system.controls.WifiState(enabled = false, airplane = true))) {
            pager = rememberPagerState(initialPage = 3) { 4 }
            CompanionPager(listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements, CompanionPage.Quick), pager, showClock = true) { p -> if (p == CompanionPage.Quick) QuickPage() }
        }
        compose.onNodeWithText("On · Android's panel").assertExists()
    }

    /** Every node whose text matches [re]. */
    private fun textMatching(re: Regex) = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
        .fetchSemanticsNodes().filter { n -> n.config[SemanticsProperties.Text].any { re.matches(it.text) } }

    /** The clock in the panel follows the 12 or 24 hour setting of the theme. */
    private fun panelWithClock(clock24h: Boolean) {
        val spec = ThemeSpec().let { it.copy(header = it.header.copy(clock24h = clock24h)) }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsHost provides PreviewSettingsHost()) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { QuickPanel(onClose = {}, onOpenSettings = {}) }
                }
            }
        }
        settle()
    }

    @Test fun testerPanelClockIs24HourWhenTheThemeSaysSo() {
        panelWithClock(clock24h = true)
        assertEquals("24-hour clock not shown", 1, textMatching(Regex("^\\d{2}:\\d{2}$")).size)
        assertEquals("AM/PM shown", 0, textMatching(Regex("[AP]M$")).size)
    }

    @Test fun testerPanelClockIs12HourWhenTheThemeSaysSo() {
        panelWithClock(clock24h = false)
        assertEquals("12-hour clock not shown", 1, textMatching(Regex("^\\d{1,2}:\\d{2} [AP]M$")).size)
    }

    // ---- The keyboard ----------------------------------------------------------------------------

    private fun keyboard(entry: TextEntry, dark: Boolean = false) = render(dark) {
        var shown by remember { mutableStateOf(entry) }
        KeyboardPanel(shown, onEdit = { shown = it(shown) }, onCancel = {})
    }

    private val password = TextEntry("wifi.password", "Password for Home-5G", "correct horse", masked = true, action = "Join")

    /** A key's height: from the top of one row to the top of the next, less the gap between them (the node itself sits inside the key's line). */
    private fun keyHeight(gap: Int = 4): Int {
        fun top(t: String) = compose.onNodeWithText(t).fetchSemanticsNode().boundsInRoot.top
        val pitches = listOf("1" to "q", "q" to "a", "z" to "space").map { (a, b) -> dp(top(b) - top(a)) }
        assertEquals("rows are uneven: $pitches", 1, pitches.drop(0).take(2).distinct().size)
        return pitches.first() - gap
    }

    @Test fun keyboardKeysAre60AndNeverFocusable() {
        keyboard(password)
        shot("r2-keyboard-password")
        assertEquals(60, keyHeight())
        assertEquals(0, compose.onAllNodes(isFocused()).fetchSemanticsNodes().size)
        compose.onNodeWithText("Show").performClick()
        settle()
        compose.onNodeWithText("Hide").assertExists()
        compose.onNodeWithText("correct horse", substring = true).assertExists()
        for (b in listOf("Cancel", "Hide")) assertTrue("$b is under 44 dp", dp(compose.onNode(hasText(b) and hasClickAction()).fetchSemanticsNode().boundsInRoot.height) >= 44)
    }

    @Test fun keyboardOffersShowOnlyForSecrets() {
        keyboard(TextEntry("name", "Collection name", "", action = "Save"))
        assertEquals(0, compose.onAllNodesWithText("Show").fetchSemanticsNodes().size)
        compose.onNodeWithText("Type here").assertExists()
    }

    @Test fun keyboardDark() { keyboard(password, dark = true); shot("r2-keyboard-dark") }

    @Test fun keyboardAt13x() {
        RuntimeEnvironment.setFontScale(1.3f)
        keyboard(TextEntry("x.key", "SteamGridDB key", "", action = "Save and test"))
        shot("r2-keyboard-13x")
        wholeWords("keyboard 13x")
    }

    @Config(qualifiers = "w538dp-h360dp-land-xhdpi")
    @Test fun keyboardOnAShortScreen() {
        keyboard(password)
        shot("r2-keyboard-short")
        val bottom = dp(compose.onNodeWithText("Join").fetchSemanticsNode().boundsInRoot.bottom)
        assertTrue("the last row ends at $bottom", bottom <= 360)
        assertTrue("keys: ${keyHeight(2)}", keyHeight(2) >= 44)
    }
}
