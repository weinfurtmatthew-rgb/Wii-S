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
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Mirrored on a short screen, the pane is on the left: Left from the Sound row reaches the slider, as in 0.8.8. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w641dp-h360dp-land-xhdpi")
class BreakerR17MirroredSoundTest {
    @get:Rule val compose = createComposeRule()
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun reset() { graph.shared.closeSettings() }

    private var mirrored by mutableStateOf(false)

    private fun settle(n: Int = 10) = repeat(n) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(2) }

    private fun words(n: SemanticsNode): String = listOfNotNull(
        n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text },
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "),
    ).joinToString(" ").ifEmpty { n.children.joinToString(" ") { words(it) } }.replace('\n', ' ').replace('|', '/').take(40)

    private fun desc(): String {
        val f = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull() ?: return "NONE"
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        if (f.boundsInRoot.width > screen.width * 0.9f) return "WHOLE-SCREEN"
        return words(f)
    }

    private fun key(k: Key) {
        val at = compose.onAllNodes(isFocused())
        if (at.fetchSemanticsNodes().isEmpty()) compose.onRoot().performKeyInput { pressKey(k) } else at[0].performKeyInput { pressKey(k) }
        compose.waitForIdle()
    }

    private fun show() {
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
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off,
                        LocalLayoutDirection provides if (mirrored) LayoutDirection.Rtl else LayoutDirection.Ltr) {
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

    @Test fun leftFromSoundLandsOnTheSliderWhenMirrored() {
        show()
        mirrored = true; settle()
        move(SettingsRoute("thor", "sound"))
        check(desc().startsWith("Sound")) { "harness: ${desc()}" }
        key(Key.DirectionLeft); settle(6)
        check(desc().startsWith("Media volume")) { "Left from Sound, toward the pane, landed on ${desc()}" }
    }
}
