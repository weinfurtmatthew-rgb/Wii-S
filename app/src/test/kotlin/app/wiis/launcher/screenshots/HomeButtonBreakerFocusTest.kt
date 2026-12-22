package app.wiis.launcher.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.controller.HOME_MODE_HOLD
import app.wiis.launcher.controller.HomeButtonService
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsBottom
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.Access
import app.wiis.system.controls.PreviewSystemControls
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Breaker round 1: focus in Settings, Controllers when nothing changed on the way back from one of
 * the Home button section's buttons and the state changes later.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class HomeButtonBreakerFocusTest {
    @get:Rule val compose = createComposeRule()
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val controls = PreviewSystemControls()

    private enum class State { Off, On, NotRunning }

    @After fun reset() {
        HomeButtonService.connected.value = false
        graph.setHomeButtonMode(HOME_MODE_HOLD)
    }

    private fun set(state: State) {
        HomeButtonService.connected.value = state == State.On
        controls.access.value = Access(nearby = true, writeSettings = true, home = true, homeButton = state != State.Off)
    }

    private fun show(state: State, dark: Boolean = false, fontScale: Float = 1f, popup: SettingsPopup? = null, bottom: Boolean = false) {
        RuntimeEnvironment.setFontScale(fontScale)
        set(state)
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(SettingsRoute("thor", "controllers", popup = popup))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsMotion provides MotionLevel.Off) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let {
                            if (bottom) Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { SettingsBottom(it) }
                            else SettingsScreen(it, onClose = {}, onPickRomFolder = {})
                        }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }

    @OptIn(ExperimentalTestApi::class)
    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun focused(): SemanticsNode? = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()

    private fun texts(n: SemanticsNode): List<String> =
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.children.flatMap(::texts)

    private fun focusedText() = focused()?.let(::texts)?.joinToString(" ") ?: "nothing"

    private fun downTo(label: String) {
        repeat(12) {
            if (label in focusedText()) return
            press(Key.DirectionDown)
        }
        error("never reached '$label', on '${focusedText()}'")
    }

    /**
     * Went to App info and came back with nothing changed, then stepped left to the list. A later
     * change of state must not pull focus out of the list.
     */
    @Test fun aLaterChangeDoesNotStealFocusFromTheList() {
        show(State.Off)
        press(Key.DirectionRight)
        downTo("App info…")
        press(Key.DirectionCenter)
        press(Key.DirectionLeft)
        val inList = focusedText()
        set(State.On)
        settle()
        assertTrue("focus jumped from '$inList' to '${focusedText()}'", focusedText() == inList)
    }
}
