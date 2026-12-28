package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The trimmed choice list, walked end to end and back: the focused row whole, no row cut, no blank band. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w641dp-h360dp-land-xhdpi")
class NewLookTrimmedListTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @After fun close() { graph.shared.closeSettings(); graph.setAppearance("system"); RuntimeEnvironment.setFontScale(1f) }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle() }

    private fun walk(dark: Boolean) {
        RuntimeEnvironment.setFontScale(1.3f)
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(SettingsRoute("thor", "screen").copy(popup = SettingsPopup.Choice("screen.timeout", "120000")))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            val route by graph.shared.settings.collectAsState()
            WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { route?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) } }
            }
        }
        repeat(3) { settle() }
        val wrong = mutableListOf<String>()
        fun look(step: String) {
            val box = compose.onNodeWithTag("popup").fetchSemanticsNode().boundsInRoot
            val rows = compose.onAllNodes(isFocusable().and(hasAnyAncestor(hasTestTag("popup")))).fetchSemanticsNodes()
            val shown = rows.filter { it.boundsInRoot.height > 0.5f }
            shown.filter { it.boundsInRoot.height < it.size.height - 1.5f }.forEach { wrong += "$step: a row is cut: ${it.boundsInRoot.height} of ${it.size.height}" }
            val under = box.bottom - shown.maxOf { it.boundsInRoot.bottom }
            if (under > 40f) wrong += "$step: $under px under the last row"
            val f = compose.onAllNodes(isFocused()).fetchSemanticsNodes().singleOrNull()
            if (f == null || f.boundsInRoot.height < f.size.height - 1.5f) wrong += "$step: the focused row is not whole"
        }
        fun press(k: Key) { compose.onNode(isFocused()).performKeyInput { pressKey(k) }; settle() }
        look("open")
        compose.onRoot().captureRoboImage(File(out, "tester-trimmed-open${if (dark) "-dark" else ""}.png").path)
        repeat(6) { press(Key.DirectionDown); look("down ${it + 1}") }
        compose.onRoot().captureRoboImage(File(out, "tester-trimmed-end${if (dark) "-dark" else ""}.png").path)
        repeat(6) { press(Key.DirectionUp); look("up ${it + 1}") }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun walked() = walk(false)
    @Test fun walkedInDarkMode() = walk(true)
}
