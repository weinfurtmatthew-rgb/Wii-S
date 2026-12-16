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
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Behaviour of the Home -> Settings reveal that the screenshots do not prove: closing step by step,
 * where focus is during and after the motion, the quick panel handing over to Settings, taps on the
 * status pill while it moves, and Settings coming back at rest.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class SettingsRevealBehaviourTest {
    @get:Rule val compose = createComposeRule()
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val homeState = HomeUiState(section = Section.Games, library = LibraryStatus.Ready)
    private fun route() = graph.shared.settings.value

    private fun home(level: MotionLevel, open: SettingsRoute? = null) {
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
                        HeroHomeScreen(homeState.copy(settings = r), DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { rt, close ->
                            SettingsScreen(rt, onClose = close, onPickRomFolder = {})
                        }
                    }
                }
            }
        }
        advance(2_000)
    }

    private fun advance(ms: Int) {
        var left = ms
        while (left > 0) { val step = minOf(left, 50); compose.mainClock.advanceTimeBy(step.toLong()); compose.waitForIdle(); left -= step }
        Thread.sleep(20)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun pressStart() { compose.onRoot().performKeyInput { pressKey(Key.ButtonStart) }; compose.waitForIdle() }

    @OptIn(ExperimentalTestApi::class)
    private fun press(key: Key) { compose.onNode(isFocused()).performKeyInput { pressKey(key) }; compose.waitForIdle() }

    private fun homeButtonFocused() = compose.onAllNodes(hasText("Choose another folder") and isFocused()).fetchSemanticsNodes().isNotEmpty()

    /** Closing from a deep page steps back page by page; only the last B closes Settings. */
    @Test fun closeFromDeepPageStepsBackThenCloses() {
        home(MotionLevel.Normal, open = SettingsRoute("thor", "wifi", page = "networks"))
        press(Key.ButtonB); advance(500)
        check(route()?.card == "thor" && route()?.page == null) { "1st B: ${route()}" }
        press(Key.ButtonB); advance(500)
        check(route() != null && route()?.card == null) { "2nd B: ${route()}" }
        press(Key.ButtonB); advance(600)
        check(route() == null) { "3rd B: ${route()}" }
    }

    /** Home never holds focus while Settings is open or opening; after open, focus is inside Settings. */
    @Test fun focusMovesToSettingsOnOpen() {
        home(MotionLevel.Normal)
        check(homeButtonFocused()) { "Home's button should hold focus before Start" }
        pressStart()
        advance(100)
        check(!homeButtonFocused()) { "Home still focused while Settings grows" }
        advance(600)
        check(!homeButtonFocused()) { "Home focused after open" }
        compose.onNode(isFocused()).assertExists()
        compose.onNodeWithText("My Thor").assertExists()
    }

    /** After the close, focus returns to the Home element that opened Settings, and Home's own keys work again. */
    @Test fun focusReturnsToHomeAfterClose() {
        home(MotionLevel.Normal)
        pressStart(); advance(700)
        press(Key.ButtonB)
        advance(40)
        check(!homeButtonFocused() || route() == null) { "focus must not land on a dimmed Home while Settings is still shrinking" }
        advance(600)
        check(route() == null)
        check(homeButtonFocused()) { "focus did not return to Home's button" }
    }

    /** B at once after Start (mid-open) turns the motion round and closes; nothing queues a second open. */
    @Test fun bDuringOpenCloses() {
        home(MotionLevel.Normal)
        pressStart(); advance(100)
        press(Key.ButtonB)
        advance(900)
        check(route() == null) { "B mid-open: ${route()}" }
    }

    /** The quick panel's All settings opens Settings; the panel is gone at once, not deflating over the reveal. */
    @Test fun quickPanelHandsOverToSettings() {
        home(MotionLevel.Normal)
        compose.onNodeWithContentDescription("Quick settings").performClick()
        compose.waitForIdle()
        advance(800)
        compose.onNodeWithText("All settings").performClick()
        compose.waitForIdle()
        advance(50)
        check(route() != null) { "Settings did not open" }
        compose.onNodeWithText("All settings").assertDoesNotExist()
        advance(600)
        compose.onNodeWithText("My Thor").assertExists()
        compose.onNodeWithText("All settings").assertDoesNotExist()
    }

    /** While Settings is arriving only Settings' pill answers a tap: one pill target, and it opens the quick panel. */
    @Test fun pillTapDuringRevealWorksOnlyOnSettingsPill() {
        home(MotionLevel.Normal)
        pressStart(); advance(120)
        val n = compose.onAllNodesWithContentDescription("Quick settings").fetchSemanticsNodes().size
        check(n == 1) { "$n pill targets mid-reveal, expected 1" }
        compose.onNodeWithContentDescription("Quick settings").performClick()
        compose.waitForIdle(); advance(800)
        compose.onNodeWithText("All settings").assertExists()
        check(route() != null) { "Settings must stay open under the panel" }
    }

    /** While Settings shrinks back, Home is the arriving page: the topmost pill target is Home's and it opens the quick panel on Home. */
    @Test fun pillTapDuringCloseAnswersOnHome() {
        home(MotionLevel.Normal, open = SettingsRoute())
        press(Key.ButtonB); advance(100)
        compose.onAllNodesWithContentDescription("Quick settings").onLast().performClick()
        compose.waitForIdle(); advance(800)
        compose.onNodeWithText("All settings").assertExists()
        check(route() == null) { "Settings should be closed under the panel: ${route()}" }
    }

    /** Settings shown again from a saved route (rotation: the route lives in the graph) is at rest at once, on the right page. */
    @Test fun routeComesBackAtRest() {
        home(MotionLevel.Normal, open = SettingsRoute("thor", "battery"))
        compose.onNodeWithText("Battery saver…", substring = true).assertExists()
        compose.onNodeWithText("Choose another folder").assertExists()
        check(route()?.card == "thor" && route()?.row == "battery") { "${route()}" }
    }

    /** Off: Start swaps at once, B swaps back at once. */
    @Test fun offIsInstantBothWays() {
        home(MotionLevel.Off)
        pressStart(); advance(50)
        compose.onNodeWithText("My Thor").assertExists()
        press(Key.ButtonB); advance(50)
        check(route() == null)
        compose.onNodeWithText("My Thor").assertDoesNotExist()
    }
}
