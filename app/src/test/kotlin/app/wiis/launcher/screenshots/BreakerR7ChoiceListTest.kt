package app.wiis.launcher.screenshots

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Breaker, after the first review: the long choice list with its arrows (screen timeout, six rows). Run with -Pscreenshots. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
@OptIn(ExperimentalTestApi::class)
class BreakerR7ChoiceListTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f) }

    private fun advance(ms: Int) { var left = ms; while (left > 0) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle(); left -= 50 }; Thread.sleep(20) }
    private fun press(k: Key) { compose.onRoot().performKeyInput { pressKey(k) }; advance(700) }

    private fun walk(tag: String, scale: Float) {
        RuntimeEnvironment.setFontScale(scale)
        graph.setAppearance("light")
        graph.shared.openSettings(SettingsRoute("wiis", "clock").copy(popup = SettingsPopup.Choice("screen.timeout", "60000")))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val r by graph.shared.settings.collectAsState()
                r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
            }
        }
        advance(2_000)
        val problems = mutableListOf<String>()
        val seen = mutableListOf<String>()
        fun look(step: String) {
            val at = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()
            val label = at?.config?.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: "nothing"
            seen += label.substringBefore(',')
            if (at == null) { problems += "$step: nothing focused"; return }
            val b = at.boundsInRoot
            val popup = compose.onNodeWithTag("popup").fetchSemanticsNode().boundsInRoot
            if (b.height < at.size.height - 1) problems += "$step: $label cut to ${b.height} of ${at.size.height}"
            if (b.top < popup.top - 1 || b.bottom > popup.bottom + 1) problems += "$step: $label at $b outside $popup"
        }
        look("open")
        compose.onRoot().captureRoboImage("build/screenshots/br7-choice-$tag-open.png")
        for (i in 1..6) { press(Key.DirectionDown); look("down $i") }
        compose.onRoot().captureRoboImage("build/screenshots/br7-choice-$tag-end.png")
        for (i in 1..6) { press(Key.DirectionUp); look("up $i") }
        val popup = compose.onNodeWithTag("popup").fetchSemanticsNode().boundsInRoot
        val screen = compose.onRoot().fetchSemanticsNode().size
        println("BR7 choice $tag popup=$popup screen=$screen seen=$seen problems=$problems")
        check(popup.top >= 0 && popup.bottom <= screen.height) { "the popup $popup runs off $screen" }
        check(seen.distinct().size == 6) { "not every row was reached: $seen" }
        check(problems.isEmpty()) { problems.toString() }
    }

    @Test fun choiceListThor() = walk("thor", 1f)

    @Config(qualifiers = "w641dp-h360dp-land-xhdpi") @Test fun choiceListSmallAndLarge() = walk("small", 1.3f)

    /** A Settings popup deflating (motion on) no longer holds focus: it is back on its row at once, and stays. */
    @Test fun focusIsBackOnTheRowWhileThePopupDeflates() {
        graph.setAppearance("light")
        graph.shared.openSettings(SettingsRoute("wiis", "clock"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val r by graph.shared.settings.collectAsState()
                r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
            }
        }
        advance(2_000)
        fun at() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.id to it.boundsInRoot }
        press(Key.DirectionRight); press(Key.DirectionDown)
        val before = at()
        press(Key.ButtonA)
        check(graph.shared.settings.value?.popup != null) { "A opened no popup on $before" }
        compose.onRoot().performKeyInput { pressKey(Key.ButtonB) }
        advance(100)
        compose.onNodeWithTag("popup").assertExists()
        check(at() == before) { "while it deflates: $before, now ${at()}" }
        advance(1_000)
        check(at() == before) { "after it: $before, now ${at()}" }
    }
}
