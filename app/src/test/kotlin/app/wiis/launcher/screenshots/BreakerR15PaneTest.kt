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
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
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
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.SettingsScreenSide
import app.wiis.launcher.settings.SettingsTree
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The Settings panes after the titles moved back and the panes lost inner padding. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerR15PaneTest {
    @get:Rule val compose = createComposeRule()
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @After fun reset() { RuntimeEnvironment.setFontScale(1f) }

    private fun settle(n: Int = 12) = repeat(n) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(3) }

    private fun words(n: SemanticsNode): String = listOfNotNull(
        n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text },
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "),
    ).joinToString(" ").ifEmpty { n.children.joinToString(" ") { words(it) } }.replace('\n', ' ').take(40)

    private fun full(n: SemanticsNode): String {
        val b = n.boundsInRoot
        return when {
            b.width <= 0f || b.height <= 0f -> "out"
            b.height < n.size.height - 0.6f || b.width < n.size.width - 0.6f -> "CUT ${b.height.toInt()}/${n.size.height}"
            else -> "full"
        }
    }

    /** Room between the node and the edges of the nearest scrolling ancestor, in px (top, bottom). */
    private fun margins(n: SemanticsNode): String {
        var p = n.parent
        while (p != null && p.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) == null) p = p.parent
        if (p == null) return "noscroll"
        val b = n.boundsInRoot; val c = p.boundsInRoot
        return "m=${(b.top - c.top).toInt()},${(c.bottom - b.bottom).toInt()}"
    }

    private fun dump(tag: String, name: String) {
        val all = compose.onAllNodes(SemanticsMatcher("all") { true }).fetchSemanticsNodes()
        all.filter { it.config.getOrNull(SemanticsActions.OnClick) != null || it.config.getOrNull(SemanticsProperties.Text) != null }
            .forEach { println("BR15|$tag|$name|rest|${words(it)}|${full(it)}|y=${it.boundsInRoot.top.toInt()}..${it.boundsInRoot.bottom.toInt()}") }
    }

    private fun press(tag: String, name: String, key: Key) {
        val at = compose.onAllNodes(isFocused())
        if (at.fetchSemanticsNodes().isEmpty()) { println("BR15|$tag|$name|walk|NOTHING FOCUSED"); return }
        at[0].performKeyInput { pressKey(key) }
        settle(6)
        val f = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()
        if (f == null) println("BR15|$tag|$name|walk|${key}|none") else {
            val b = f.boundsInRoot
            println("BR15|$tag|$name|walk|${words(f)}|${full(f)}|y=${b.top.toInt()}..${b.bottom.toInt()} x=${b.left.toInt()}..${b.right.toInt()}|${margins(f)}")
        }
    }

    private fun show(scale: Float, route: SettingsRoute) {
        RuntimeEnvironment.setFontScale(scale)
        graph.setAppearance("light")
        graph.shared.openSettings(route)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
                    }
                }
            }
        }
        settle()
    }

    private fun key(k: Key) { compose.onAllNodes(isFocused())[0].performKeyInput { pressKey(k) }; settle(6) }

    private fun node(text: String): SemanticsNode = compose.onAllNodes(SemanticsMatcher("all") { true }).fetchSemanticsNodes()
        .first { n -> n.config.getOrNull(SemanticsActions.OnClick) != null && words(n).startsWith(text) }

    private fun focusedWords() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString(" | ") { words(it) }

    /** Ten sounds were all whole on the Thor at Android's large text before the hint pill, and still should be. */
    @Test fun theLastSoundIsStillWholeAtLargeText() {
        show(1.3f, SettingsRoute("wiis", "sounds", page = "events"))
        compose.onRoot().captureRoboImage(File(out, "br15-events-13.png").path)
        check(full(node("Power-on")) == "full") { "Power-on, the tenth sound, is ${full(node("Power-on"))}" }
    }

    /** Right from the Sound row lands on the volume slider, the pane's first control, not the button under it. */
    @Config(qualifiers = "w641dp-h360dp-land-xhdpi")
    @Test fun rightFromSoundLandsOnTheSlider() {
        show(1f, SettingsRoute("thor", "sound").copy(by = SettingsScreenSide.Bottom))
        key(Key.DirectionRight)
        check("Media volume" in focusedWords()) { "Right from Sound lands on ${focusedWords()}" }
    }
}
