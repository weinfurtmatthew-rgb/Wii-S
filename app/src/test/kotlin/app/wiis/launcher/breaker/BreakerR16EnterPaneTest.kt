package app.wiis.launcher.breaker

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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.screenshots.settingsFonts
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.SettingsScreenSide
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.system.controls.SystemControls
import app.wiis.system.controls.ScreenState
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Right from a card's row into its pane, and back. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerR16EnterPaneTest {
    @get:Rule val compose = createComposeRule()
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun reset() { RuntimeEnvironment.setFontScale(1f); graph.shared.closeSettings() }

    private fun settle(n: Int = 12) = repeat(n) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(3) }

    private fun adv(ms: Int) { var l = ms; while (l > 0) { val s = minOf(l, 16); compose.mainClock.advanceTimeBy(s.toLong()); compose.waitForIdle(); l -= s } }

    private fun words(n: SemanticsNode): String = listOfNotNull(
        n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text },
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "),
    ).joinToString(" ").ifEmpty { n.children.joinToString(" ") { words(it) } }.replace('\n', ' ').take(40)

    private fun full(n: SemanticsNode): String {
        val b = n.boundsInRoot
        return when {
            b.width <= 0f || b.height <= 0f -> "out"
            b.height < n.size.height - 1.5f || b.width < n.size.width - 1.5f -> "CUT ${b.height.toInt()}/${n.size.height}"
            else -> "full"
        }
    }

    private fun focusedNode() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()
    private fun desc(): String {
        val f = focusedNode() ?: return "NONE"
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        if (f.boundsInRoot.width > screen.width * 0.9f) return "WHOLE-SCREEN"
        val b = f.boundsInRoot
        return "${words(f)} @${b.left.toInt()},${b.top.toInt()} ${full(f)}"
    }

    private fun key(k: Key) {
        val at = compose.onAllNodes(isFocused())
        if (at.fetchSemanticsNodes().isEmpty()) compose.onRoot().performKeyInput { pressKey(k) } else at[0].performKeyInput { pressKey(k) }
        compose.waitForIdle()
    }

    private fun show(scale: Float, controls: SystemControls = PreviewSystemControls(), motion: MotionLevel = MotionLevel.Off, rtl: Boolean = false) {
        RuntimeEnvironment.setFontScale(scale)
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
                    CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsMotion provides motion,
                        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
                    }
                }
            }
        }
        settle()
    }

    private fun move(route: SettingsRoute) {
        graph.shared.moveSettings { route.copy(by = SettingsScreenSide.Bottom) }
        settle()
    }

    private fun enter(row: String) {
        move(SettingsRoute()); move(SettingsRoute("thor", row))
        key(Key.DirectionRight); settle(6)
    }
    private fun on(what: String) = desc().startsWith(what)

    /** Auto-brightness on: the slider is dimmed and takes no Left or Right, so Right must not leave the controller stuck on it. */
    @Test fun leftComesBackFromScreenWithAutoBrightnessOn() {
        show(1f, PreviewSystemControls(screen = ScreenState(brightness = 0.6f, auto = true, timeoutMillis = 120_000)))
        enter("screen")
        val at = desc()
        key(Key.DirectionLeft); settle(6)
        check(on("Screen @")) { "Right landed on $at, and Left stays on ${desc()}" }
    }

    /** "Right from a row ... into the detail pane, on its first control", also after the pane was left scrolled down. */
    @Test fun rightLandsOnTheFirstControlAfterThePaneWasScrolled() {
        show(1f)
        enter("controllers")
        val first = desc().substringBefore(" @")
        repeat(6) { key(Key.DirectionDown); settle(4) }
        key(Key.DirectionLeft); settle(6)
        check(on("Controllers @")) { "harness: Left went to ${desc()}" }
        key(Key.DirectionRight); settle(8)
        check(desc().substringBefore(" @") == first) { "Right landed on ${desc()}, the first control is $first" }
    }

    /** Down, then Right while the pane is still fading (50 ms): the press is not lost. */
    @Test fun rightJustAfterDownStillEntersThePane() {
        show(1f, motion = MotionLevel.Normal)
        move(SettingsRoute("thor", "screen"))
        key(Key.DirectionDown); adv(48)
        key(Key.DirectionRight); settle(10)
        check(!on("Sound @")) { "Right was swallowed: still on ${desc()}" }
    }

    /** The same in Calm, whose pane fades too. */
    @Test fun rightJustAfterDownStillEntersThePaneInCalm() {
        show(1f, motion = MotionLevel.Calm)
        move(SettingsRoute("thor", "screen"))
        key(Key.DirectionDown); adv(48)
        key(Key.DirectionRight); settle(10)
        check(!on("Sound @")) { "Right was swallowed: still on ${desc()}" }
    }

    /** Mirrored for a right-to-left system language: the pane is on the left, so Right from a row goes nowhere. */
    @Test fun rightFromARowStaysPutWhenMirrored() {
        show(1f, rtl = true)
        move(SettingsRoute("thor", "bluetooth"))
        check(on("Bluetooth @")) { "harness: ${desc()}" }
        key(Key.DirectionRight); settle(6)
        check(on("Bluetooth @")) { "Right, away from the pane, went to ${desc()}" }
    }
}
