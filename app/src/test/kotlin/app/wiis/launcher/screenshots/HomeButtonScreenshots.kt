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
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.controller.HOME_MODE_HOLD
import app.wiis.launcher.controller.HOME_MODE_PRESS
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

/** The Home button section of Settings › Controllers, in every state, both themes and at 1x, 1.3x and 2x. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class HomeButtonScreenshots {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val controls = PreviewSystemControls()

    private enum class State { Off, On, NotRunning }

    @After fun reset() {
        RuntimeEnvironment.setFontScale(1f)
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

    private fun shot(name: String) {
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun focused(): SemanticsNode? = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()

    private fun texts(n: SemanticsNode): List<String> =
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.children.flatMap(::texts)

    private fun focusedText() = focused()?.let(::texts)?.joinToString(" ") ?: "nothing"

    /** Moves down the pane until the focused control says [label], checking that it is whole on the way. */
    private fun downTo(label: String) {
        repeat(12) {
            if (label in focusedText()) return
            press(Key.DirectionDown)
        }
        error("never reached '$label', on '${focusedText()}'")
    }

    private fun assertWhole(label: String) {
        val node = focused()!!
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val bounds = node.boundsInRoot
        assertTrue("'$label' is cut by the pane: $bounds, height ${node.size.height}", bounds.height >= node.size.height - 1f && bounds.bottom <= root.bottom)
        fun walk(n: SemanticsNode) {
            val results = mutableListOf<TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            // Not hasVisualOverflow: a centred label reports the width it was offered, not the width it took.
            results.forEach { r ->
                val whole = !r.didOverflowHeight && (0 until r.lineCount).all { !r.isLineEllipsized(it) && r.getLineRight(it) - r.getLineLeft(it) <= r.size.width + 1f }
                assertTrue("'${r.layoutInput.text}' is cut", whole)
            }
            n.children.forEach(::walk)
        }
        walk(node)
    }

    /** Into the pane, then down to each control of the section, shooting each stop. */
    private fun walkSection(state: State, scale: Float, dark: Boolean) {
        val tag = "home-button-${state.name.lowercase()}" + (if (scale != 1f) "-font$scale" else "") + if (dark) "-dark" else ""
        show(state, dark, scale)
        shot("$tag-0-rows")
        press(Key.DirectionRight)
        val controls = when (state) {
            State.Off -> listOf("Turn on in Android…", "App info…")
            State.On -> listOf("Go Home on", "Accessibility settings…")
            State.NotRunning -> listOf("Accessibility settings…")
        }
        controls.forEachIndexed { i, label ->
            downTo(label)
            assertWhole(label)
            shot("$tag-${i + 1}")
        }
    }

    @Test fun off() = walkSection(State.Off, 1f, false)
    @Test fun offDark() = walkSection(State.Off, 1f, true)
    @Test fun off13() = walkSection(State.Off, 1.3f, false)
    @Test fun off13Dark() = walkSection(State.Off, 1.3f, true)
    @Test fun off2() = walkSection(State.Off, 2f, false)
    @Test fun off2Dark() = walkSection(State.Off, 2f, true)
    @Test fun onHold() = walkSection(State.On, 1f, false)
    @Test fun onHoldDark() = walkSection(State.On, 1f, true)
    @Test fun onHold13() = walkSection(State.On, 1.3f, false)
    @Test fun onHold13Dark() = walkSection(State.On, 1.3f, true)
    @Test fun onHold2() = walkSection(State.On, 2f, false)
    @Test fun onHold2Dark() = walkSection(State.On, 2f, true)
    @Test fun notRunning() = walkSection(State.NotRunning, 1f, false)
    @Test fun notRunningDark() = walkSection(State.NotRunning, 1f, true)
    @Test fun notRunning13() = walkSection(State.NotRunning, 1.3f, false)
    @Test fun notRunning2() = walkSection(State.NotRunning, 2f, false)
    @Test fun notRunning2Dark() = walkSection(State.NotRunning, 2f, true)

    private fun shootChosen(mode: String, dark: Boolean) {
        graph.setHomeButtonMode(mode)
        show(State.On, dark)
        press(Key.DirectionRight)
        downTo("Go Home on")
        shot("home-button-on-$mode" + if (dark) "-dark" else "")
    }

    @Test fun onPress() = shootChosen(HOME_MODE_PRESS, false)
    @Test fun onPressDark() = shootChosen(HOME_MODE_PRESS, true)

    private fun popup(scale: Float, dark: Boolean = false) {
        show(State.On, dark, scale, popup = SettingsPopup.Choice("home.mode", HOME_MODE_HOLD))
        shot("home-button-popup" + (if (scale != 1f) "-font$scale" else "") + if (dark) "-dark" else "")
    }

    @Test fun choicePopup() = popup(1f)
    @Test fun choicePopupDark() = popup(1f, true)
    @Test fun choicePopup13() = popup(1.3f)
    @Test fun choicePopup2() = popup(2f)
    @Test fun choicePopup2Dark() = popup(2f, true)

    /** At 2x the section is taller than the pane: going back up shows its beginning again. */
    @Test fun off2BackUp() {
        show(State.Off, fontScale = 2f)
        press(Key.DirectionRight)
        downTo("App info…")
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        assertWhole("AYN controller settings…")
        shot("home-button-off-font2.0-back-up")
    }

    @Config(qualifiers = "w538dp-h468dp-land-xhdpi")
    @Test fun bottomCard() { show(State.Off, bottom = true); shot("home-button-bottom-card") }
    @Config(qualifiers = "w538dp-h468dp-land-xhdpi")
    @Test fun bottomCardDark() { show(State.Off, dark = true, bottom = true); shot("home-button-bottom-card-dark") }

    @Test fun pickingPressSavesAtOnce() {
        show(State.On)
        press(Key.DirectionRight)
        downTo("Go Home on")
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(HOME_MODE_PRESS, graph.homeButtonMode.value)
    }

    private fun turnedFrom(from: State, button: String, to: State, expectFocus: String) {
        show(from)
        press(Key.DirectionRight)
        downTo(button)
        press(Key.DirectionCenter)
        set(to)
        settle()
        assertTrue("focus is on '${focusedText()}'", expectFocus in focusedText())
    }

    @Test fun turningItOnMovesFocusToTheChoice() = turnedFrom(State.Off, "Turn on in Android…", State.On, "Go Home on")
    @Test fun turningItOnWithoutAConnectionMovesFocusToAccessibilitySettings() =
        turnedFrom(State.Off, "Turn on in Android…", State.NotRunning, "Accessibility settings…")
    @Test fun turningItOffMovesFocusToTurnOn() = turnedFrom(State.On, "Accessibility settings…", State.Off, "Turn on in Android…")
    @Test fun restartingItKeepsFocusOnAccessibilitySettings() = turnedFrom(State.NotRunning, "Accessibility settings…", State.On, "Accessibility settings…")
}
