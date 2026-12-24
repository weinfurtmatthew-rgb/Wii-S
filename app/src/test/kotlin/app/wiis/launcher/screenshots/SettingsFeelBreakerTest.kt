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
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.DeviceStatus
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.system.controls.WifiConnection
import app.wiis.system.controls.WifiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The breaker's tests for the Settings feel change (docs/plans/2026-12-16-settings-feel.md).
 * Each test here states what should hold; the ones that fail show a break.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class SettingsFeelBreakerTest {
    @get:Rule val compose = createComposeRule()

    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private var level by mutableStateOf(MotionLevel.Normal)

    private fun route() = graph.shared.settings.value

    private fun advance(ms: Int) {
        var left = ms
        while (left > 0) { val step = minOf(left, 20); compose.mainClock.advanceTimeBy(step.toLong()); compose.waitForIdle(); left -= step }
        Thread.sleep(20)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun pressRoot(key: Key) { compose.onRoot().performKeyInput { pressKey(key) }; compose.waitForIdle() }

    private fun home(start: MotionLevel, open: SettingsRoute? = null) {
        level = start
        graph.setAppearance("light")
        graph.shared.closeSettings()
        open?.let { graph.shared.openSettings(it) }
        val actions = object : HeroActions by NoActions {
            override fun onStart() = if (graph.shared.settings.value == null) graph.shared.openSettings() else graph.shared.closeSettings()
            override fun closeSettings() = graph.shared.closeSettings()
            override fun openSettingsAt(route: SettingsRoute) = graph.shared.openSettings(route)
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides level) {
                        val r by graph.shared.settings.collectAsState()
                        HeroHomeScreen(HomeUiState(section = Section.Games, library = LibraryStatus.Ready).copy(settings = r), DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { route, close ->
                            SettingsScreen(route, onClose = close, onPickRomFolder = {})
                        }
                    }
                }
            }
        }
        advance(2_000)
    }

    /**
     * After "All settings" has closed the quick panel without deflating, the next quick panel
     * (opened by holding Start) must still deflate into the pill when it is closed: the snap was
     * only for the panel that handed over to Settings.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test fun quickPanelStillDeflatesAfterAllSettingsWasUsed() {
        home(MotionLevel.Normal)
        compose.onNodeWithContentDescription("Quick settings").performClick()
        compose.waitForIdle()
        advance(800)
        compose.onNodeWithText("All settings").performClick()
        compose.waitForIdle()
        advance(800)
        check(route() != null) { "All settings opened Settings" }
        press(Key.ButtonB)
        advance(800)
        check(route() == null) { "B closed Settings: ${route()}" }
        // Hold Start on Home: the quick panel opens.
        compose.onRoot().performKeyInput { keyDown(Key.ButtonStart) }
        advance(900)
        compose.onRoot().performKeyInput { keyUp(Key.ButtonStart) }
        compose.waitForIdle()
        advance(800)
        compose.onNodeWithText("All settings").assertExists()
        press(Key.ButtonB)
        advance(60)
        // 60 ms into a 220 ms deflate the panel is still on its way in to the pill.
        compose.onNodeWithText("All settings").assertExists()
    }

    /** With Settings open over Home, no arrow key may put focus on a Home element hidden under it. */
    @Test fun arrowsNeverLeakFocusToHomeUnderSettings() {
        home(MotionLevel.Normal)
        pressRoot(Key.ButtonStart)
        advance(800)
        val settingsTexts = listOf("My Thor", "Wii-S", "Accounts & help")
        val leaks = mutableListOf<String>()
        for (k in listOf(Key.DirectionRight, Key.DirectionLeft, Key.DirectionUp, Key.DirectionDown)) {
            repeat(5) {
                press(k)
                val n = compose.onAllNodes(isFocused()).fetchSemanticsNodes()
                val text = n.joinToString { node -> node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString { it.text } ?: "" }
                if (n.size != 1 || settingsTexts.none { text.contains(it) }) leaks += "$k: ${n.size} focused, text='$text'"
            }
        }
        check(leaks.isEmpty()) { leaks.joinToString("\n") }
    }

    private fun bAfterStart(gap: Int) {
        home(MotionLevel.Normal)
        pressRoot(Key.ButtonStart)
        if (gap > 0) advance(gap)
        pressRoot(Key.ButtonB)
        advance(1_000)
        check(route() == null) { "B $gap ms after Start did nothing: ${route()}" }
    }

    /** B in the first frames of the opening (Settings has not taken focus yet) still closes it. */
    @Test fun bRightAfterStartCloses() = bAfterStart(0)
    @Test fun bOneFrameAfterStartCloses() = bAfterStart(16)
    @Test fun bTwoFramesAfterStartCloses() = bAfterStart(32)
    @Test fun bFourFramesAfterStartCloses() = bAfterStart(64)

    /** Control for the test above: the same hold of Start, without "All settings" before it, deflates (this passes today). */
    @OptIn(ExperimentalTestApi::class)
    @Test fun controlQuickPanelDeflatesFromHoldStart() {
        home(MotionLevel.Normal)
        compose.onRoot().performKeyInput { keyDown(Key.ButtonStart) }
        advance(900)
        compose.onRoot().performKeyInput { keyUp(Key.ButtonStart) }
        compose.waitForIdle()
        advance(800)
        compose.onNodeWithText("All settings").assertExists()
        press(Key.ButtonB)
        advance(60)
        compose.onNodeWithText("All settings").assertExists()
    }

    /** After Settings closes, focus is back on Home (A, B and Start work from it at once). */
    @Test fun focusIsOnHomeAfterClose() {
        home(MotionLevel.Normal)
        pressRoot(Key.ButtonStart)
        advance(800)
        compose.onNode(isFocused()).assertExists()
        press(Key.ButtonB)
        advance(800)
        check(route() == null) { "B: ${route()}" }
        compose.onNodeWithText("My Thor").assertDoesNotExist()
        compose.onNode(isFocused()).assertExists()
    }

    /** Start, B and the pill hammered through the whole reveal land in a clean state: one of Home or Settings, not both, focus on the visible one. */
    @Test fun startHammeredDuringRevealEndsClean() {
        home(MotionLevel.Normal)
        repeat(7) { pressRoot(Key.ButtonStart); advance(45) }
        advance(1_500)
        check(route() != null) { "7 Starts leave Settings open: ${route()}" }
        compose.onNodeWithText("My Thor").assertExists()
        compose.onNode(isFocused()).assertExists()
        repeat(3) { pressRoot(Key.ButtonStart); advance(45) }
        advance(1_500)
        check(route() == null) { "10 Starts leave it closed: ${route()}" }
        compose.onNodeWithText("My Thor").assertDoesNotExist()
        check(compose.onAllNodesWithContentDescription("Quick settings").fetchSemanticsNodes().size == 1) { "one pill target" }
        compose.onNode(isFocused()).assertExists()
    }

    /** The Motion level turned to Off in the middle of the reveal ends it at once, fully open and not dimmed or half drawn. */
    @Test fun levelOffMidRevealFinishes() {
        home(MotionLevel.Normal)
        pressRoot(Key.ButtonStart)
        advance(100)
        level = MotionLevel.Off
        advance(100)
        compose.onNodeWithText("My Thor").assertExists()
        press(Key.ButtonB)
        advance(100)
        check(route() == null) { "B: ${route()}" }
        compose.onNodeWithText("My Thor").assertDoesNotExist()
    }

    private fun showScreen(fontScale: Float, route: SettingsRoute, bottom: Boolean = false) {
        graph.setAppearance("light")
        graph.shared.openSettings(route)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                val d = androidx.compose.ui.platform.LocalDensity.current
                CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, fontScale)) {
                    WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                            val r by graph.shared.settings.collectAsState()
                            r?.let { if (bottom) app.wiis.launcher.settings.SettingsBottom(it) else SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                        }
                    }
                }
            }
        }
        advance(1_500)
    }

    private fun overflowed(text: String): Boolean {
        val node = compose.onAllNodesWithText(text).fetchSemanticsNodes().first()
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val l = results.first()
        // hasVisualOverflow also counts the paragraph's spare width, so lines and the words' own width are looked at.
        return l.multiParagraph.didExceedMaxLines || l.didOverflowHeight || (l.lineCount == 1 && l.multiParagraph.intrinsics.maxIntrinsicWidth > l.size.width + 1.5f)
    }

    /** With the largest text Wii-S draws (1.3x) a landing card's title is still whole: "Accounts & help" is cut to "Accounts &" at the moment. */
    @Test fun landingCardTitleIsWholeAtLargestFont() {
        showScreen(1.3f, SettingsRoute())
        check(!overflowed("Accounts & help")) { "the card title is cut at font scale 1.3" }
    }

    /** The bottom card at the largest font keeps its title whole and its hints above the buttons. */
    @Test fun bottomCardAtLargestFontStaysInside() {
        showScreen(1.3f, SettingsRoute("help", "ra"), bottom = true)
        check(!overflowed("RetroAchievements")) { "the bottom card's title is cut at font scale 1.3" }
        val hintBottom = compose.onNodeWithText("Back").fetchSemanticsNode().boundsInRoot.bottom
        val button = compose.onNodeWithText("‹ Back").fetchSemanticsNode().boundsInRoot
        check(hintBottom <= button.top) { "the hint row ($hintBottom) runs into the Back button (${button.top})" }
    }

    /** A very long network name must show whole (it may wrap, it may not be cut with "…"). */
    @Test fun longNetworkNameIsNotCut() {
        val ssid = "The-Quick-Brown-Fox-Jumps-Over-1"
        graph.setAppearance("light")
        graph.shared.openSettings(SettingsRoute("thor", "wifi"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    val controls = remember { PreviewSystemControls(wifi = WifiState(enabled = true, connection = WifiConnection(ssid, bars = 4, internet = true, linkMbps = 866, ip = "192.168.1.23"))) }
                    CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsMotion provides MotionLevel.Off) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                    }
                }
            }
        }
        advance(1_500)
        // The row on the left shows the name too (merged with its title); the big value is the other node.
        val node = compose.onAllNodesWithText(ssid).fetchSemanticsNodes().last()
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val layout = results.first()
        check(!layout.hasVisualOverflow) { "the network name is cut: ${layout.lineCount} line(s), overflow ${layout.hasVisualOverflow}" }
    }
}
