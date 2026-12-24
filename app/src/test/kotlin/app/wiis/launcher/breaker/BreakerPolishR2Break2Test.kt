package app.wiis.launcher.breaker

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.screenshots.settingsFonts
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.instantItem
import app.wiis.launcher.settings.instantViewport
import app.wiis.launcher.settings.rememberInstantViewport
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.controls.LocalSettingsHost
import app.wiis.launcher.settings.controls.PreviewSettingsHost
import app.wiis.launcher.settings.quick.QuickPage
import app.wiis.system.controls.WifiConnection
import app.wiis.system.controls.WifiState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Breaker, polish round 2, second pass: the Motion Off scrolling, the choice popup that is drawn only once measured, and
 * the same popup after the window changes size while it is open.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerPolishR2Break2Test {
    @get:Rule val compose = createComposeRule()
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private var width by mutableStateOf(833)

    private fun settle(steps: Int = 20) = repeat(steps) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }

    /** Luminance (0 to 1) of the popup's own padding, a point with no text in it. Light theme: a drawn card is near white, dimmed page is well under. */
    private fun popupLuminance(): Float {
        val box = compose.onNode(hasTestTag("popup"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val d = compose.density.density
        // Roborazzi writes the picture when it is told to record (the screenshot runs do this for the whole suite).
        System.setProperty("roborazzi.test.record", "true")
        val file = java.io.File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "popup-${System.nanoTime()}.png")
        compose.onRoot().captureRoboImage(file.path)
        val bitmap = android.graphics.BitmapFactory.decodeFile(file.path) ?: error("no picture of the popup at ${file.path}")
        val c = bitmap.getPixel((box.left + 12 * d).toInt(), (box.top + 12 * d).toInt())
        return (0.2126f * android.graphics.Color.red(c) + 0.7152f * android.graphics.Color.green(c) + 0.0722f * android.graphics.Color.blue(c)) / 255f
    }

    /**
     * A choice popup of cards (the theme's appearance), on the top screen. The window's width is a test value: narrowing it is what
     * the rotation or the display size does, in place (the activity handles those changes itself).
     */
    @Test fun choicePopupIsStillDrawnAfterTheWindowChangesWidthWhileItIsOpen() {
        graph.setAppearance("light")
        graph.shared.openSettings(SettingsRoute("wiis", "theme", popup = SettingsPopup.Choice("theme.appearance", "theme")))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                val route by graph.shared.settings.collectAsState()
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                        Box(Modifier.requiredSize(width.dp, 468.dp)) {
                            route?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                        }
                    }
                }
            }
        }
        settle(30)
        val before = popupLuminance()
        check(before > 0.75f) { "baseline: the popup is not drawn even before the change (luminance $before)" }
        width = 800
        settle(30)
        val after = popupLuminance()
        check(after > 0.75f) {
            "the popup draws nothing after the window narrowed while it was open: its card is dimmed (luminance $after, was $before). " +
                "Its layer stays at alpha 0 because 'measured' resets with maxWidth and the LaunchedEffect keyed on requesters never runs again."
        }
    }

    /**
     * Motion Off: focus moving down a list brings each item in at once. Presses are one at a time, each followed by an idle
     * with the clock stopped, so a glide would still be running at the check.
     */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    private fun listWithFocusMovingDown(presses: Int, idleBetween: Boolean) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = ThemeSpec().resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalSettingsMotion provides MotionLevel.Off) {
                    val state = rememberLazyListState()
                    val viewport = rememberInstantViewport()
                    val first = remember { FocusRequester() }
                    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
                    LazyColumn(Modifier.size(300.dp).testTag("list").instantViewport(viewport), state = state) {
                        items((0 until 60).toList()) { i ->
                            Box(
                                Modifier.size(100.dp).instantItem(viewport, state)
                                    .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                                    .focusable(),
                                contentAlignment = Alignment.Center,
                            ) { }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        repeat(presses) {
            compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            if (idleBetween) compose.waitForIdle()
        }
        compose.waitForIdle()
        val list = compose.onNode(hasTestTag("list"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val focused = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "after $presses Down presses the focused item (top ${focused.top}, bottom ${focused.bottom}) is not in the list (top ${list.top}, bottom ${list.bottom}) " +
                "with the clock stopped: Motion Off is still gliding",
            focused.top >= list.top - 1f && focused.bottom <= list.bottom + 1f,
        )
    }

    @Test fun motionOffBringsAFocusedItemInAtOnceWithOnePressAtATime() = listWithFocusMovingDown(presses = 20, idleBetween = true)

    @Test fun motionOffKeepsTheFocusedItemInViewAfterAFastBurstOfPresses() = listWithFocusMovingDown(presses = 6, idleBetween = false)

    /**
     * The Wi-Fi tile on the bottom page names the network in two lines at most. A name that runs on past them must say so with
     * an ellipsis, not stop mid-word (its text has no ellipsis: it is clipped).
     */
    @Test fun aLongNetworkNameOnTheQuickPageEndsWithAnEllipsisNotMidWord() {
        val name = "Neighbourhood_Guest_Network_5GHz_Extended_Range_Mesh_Access_Point_Upstairs"
        graph.setAppearance("light")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(
                    LocalSystemControls provides PreviewSystemControls(wifi = WifiState(enabled = true, connection = WifiConnection(name, bars = 4, internet = true, linkMbps = 866, ip = "192.168.1.23"))),
                    LocalSettingsHost provides PreviewSettingsHost(),
                ) {
                    Box(Modifier.size(538.dp, 468.dp)) { QuickPage() }
                }
            }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
        val node = compose.onNode(hasText(name), useUnmergedTree = true).fetchSemanticsNode()
        val laid = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(laid)
        val layout = laid.first()
        check(!layout.hasVisualOverflow || layout.isLineEllipsized(layout.lineCount - 1)) {
            "the network name runs past two lines and is cut off without an ellipsis (${layout.lineCount} lines shown)"
        }
    }

    /** A text popup on the top screen (the API key's), with a paste of 200 characters' worth that ends in an emoji. */
    @Test fun aPasteThatHitsTheLimitInTheMiddleOfAnEmojiIsNotKeptHalfOfIt() {
        graph.setAppearance("light")
        graph.shared.setText(app.wiis.launcher.settings.TextEntry("art.key", "SteamGridDB API key", masked = false, action = "Save"))
        graph.shared.openSettings(SettingsRoute("wiis", "art", popup = SettingsPopup.Text("art.key")))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                val route by graph.shared.settings.collectAsState()
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                        route?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                    }
                }
            }
        }
        settle(30)
        val pasted = "a".repeat(199) + "\uD83D\uDE00"
        compose.onNode(hasSetTextAction(), useUnmergedTree = true).performTextReplacement(pasted)
        settle(10)
        val kept = graph.shared.text.value?.text.orEmpty()
        check(!kept.last().isHighSurrogate()) {
            "a paste of ${pasted.length} characters was cut to ${kept.length} and ends in half an emoji (a lone surrogate, ${kept.last().code.toString(16)})"
        }
    }

    /** Control: after the same change, B still closes the popup, and focus is on one of its cards (it is drawn over the dim). */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun bStillClosesTheChoicePopupAfterTheWindowChangedWidth() {
        graph.setAppearance("light")
        graph.shared.openSettings(SettingsRoute("wiis", "theme", popup = SettingsPopup.Choice("theme.appearance", "theme")))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                val route by graph.shared.settings.collectAsState()
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                        Box(Modifier.requiredSize(width.dp, 468.dp)) {
                            route?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                        }
                    }
                }
            }
        }
        settle(30)
        width = 800
        settle(30)
        val focusedInPopup = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        compose.onRoot().performKeyInput { pressKey(Key.ButtonB) }
        settle(10)
        check(graph.shared.settings.value?.popup == null) { "B did not close the invisible popup: ${graph.shared.settings.value?.popup}" }
        check(focusedInPopup) { "nothing had focus after the window changed width" }
    }
}
