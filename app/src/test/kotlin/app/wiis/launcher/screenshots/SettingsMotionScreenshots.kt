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
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Settings' animations at fixed moments: the test clock is paused and moved by hand, so a frame
 * in the middle of a page flip or a fold is the same every run. Images: settings-motion-*.png.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class SettingsMotionScreenshots {
    @get:Rule val compose = createComposeRule()

    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    private fun open(route: SettingsRoute, level: MotionLevel, dark: Boolean = false) {
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(route)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides level) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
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

    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    @OptIn(ExperimentalTestApi::class)
    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun route() = graph.shared.settings.value

    /** A opens a card from the landing page: the page flips (forward, from the right). */
    @Test fun flipForward() {
        open(SettingsRoute(), MotionLevel.Normal)
        press(Key.ButtonA)
        advance(60); shot("settings-motion-1-flip-early")
        advance(80); shot("settings-motion-2-flip-mid")
        advance(340)
        shot("settings-motion-3-flip-done")
        check(route()?.card == "thor") { "A: ${route()}" }
    }

    /** B goes back: the mirror, from the left. */
    @Test fun flipBack() {
        open(SettingsRoute("thor", "wifi", page = "networks"), MotionLevel.Normal)
        press(Key.ButtonB)
        advance(110); shot("settings-motion-4-flip-back-mid")
        advance(400)
        check(route()?.page == null && route()?.card == "thor") { "B: ${route()}" }
    }

    /** R1 moves to the next card. */
    @Test fun flipCards() {
        open(SettingsRoute("thor", "battery"), MotionLevel.Normal)
        press(Key.ButtonR1)
        advance(110); shot("settings-motion-5-cards-mid")
        advance(400)
        check(route()?.card == "wiis") { "R1: ${route()}" }
    }

    @Test fun calmFlip() {
        open(SettingsRoute(), MotionLevel.Calm)
        press(Key.ButtonA)
        advance(60); shot("settings-motion-6-calm-mid")
        advance(300)
        check(route()?.card == "thor") { "A: ${route()}" }
    }

    /** A confirm popup folds out from its top edge, and folds away on B. */
    @Test fun foldPopup() {
        open(SettingsRoute("thor", "storage"), MotionLevel.Normal)
        graph.shared.moveSettings { it.copy(popup = SettingsPopup.Confirm("storage.clearArt")) }
        advance(40); shot("settings-motion-7-fold-early")
        advance(60); shot("settings-motion-8-fold-mid")
        advance(500)
        shot("settings-motion-9-fold-done")
        press(Key.ButtonB)
        advance(70); shot("settings-motion-10-fold-closing")
        advance(500)
        check(route()?.popup == null) { "B: ${route()}" }
    }

    /** B pressed while a popup is still folding away steps back again at once: nothing waits for the animation. */
    @Test fun bNeverWaits() {
        open(SettingsRoute("thor", "storage", popup = SettingsPopup.Confirm("storage.clearArt")), MotionLevel.Normal)
        press(Key.ButtonB)
        advance(60)
        check(route()?.popup == null && route()?.card == "thor") { "first B: ${route()}" }
        press(Key.ButtonB)
        check(route()?.card == null) { "second B, mid-animation: ${route()}" }
        advance(600)
    }

    /** With Off nothing moves: the next frame already has the new page. */
    @Test fun offIsInstant() {
        open(SettingsRoute(), MotionLevel.Off)
        press(Key.ButtonA)
        advance(50)
        shot("settings-motion-11-off")
        check(route()?.card == "thor") { "A: ${route()}" }
    }
}
