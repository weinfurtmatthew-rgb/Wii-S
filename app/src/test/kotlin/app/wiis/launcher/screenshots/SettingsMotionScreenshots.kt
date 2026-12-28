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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.AppGraph
import app.wiis.system.DeviceStatus
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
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
 * in the middle of a balloon, the Settings reveal or a page slide is the same every run. Images:
 * settings-motion-*.png.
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

    private var homeState by mutableStateOf(HomeUiState(section = Section.Games, library = LibraryStatus.Ready))

    /** Home with Settings under it: Start grows Settings out of the status pill (and back), the pill opens the quick panel. */
    private fun home(level: MotionLevel, open: SettingsRoute? = null, dark: Boolean = false) {
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.closeSettings()
        open?.let { graph.shared.openSettings(it) }
        val actions = object : HeroActions by NoActions {
            override fun onStart() = if (graph.shared.settings.value == null) graph.shared.openSettings() else graph.shared.closeSettings()
            override fun closeSettings() = graph.shared.closeSettings()
        }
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
                        HeroHomeScreen(homeState.copy(settings = r), DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { route, close ->
                            SettingsScreen(route, onClose = close, onPickRomFolder = {})
                        }
                    }
                }
            }
        }
        advance(2_000)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun pressStart() { compose.onRoot().performKeyInput { pressKey(Key.ButtonStart) }; compose.waitForIdle() }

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

    /** A opens a card from the landing page: the page slides in from the right (no rotation). */
    @Test fun slideForward() {
        open(SettingsRoute(), MotionLevel.Normal)
        press(Key.ButtonA)
        advance(60); shot("settings-motion-01-slide-early")
        advance(100); shot("settings-motion-02-slide-mid")
        advance(300)
        shot("settings-motion-03-slide-done")
        check(route()?.card == "thor") { "A: ${route()}" }
    }

    /** Breaker, the new look (plan check 8): the panes keep their shadows while the page slides. */
    @Test fun breakerShadowsThroughAPageSlide() {
        open(SettingsRoute(), MotionLevel.Normal)
        press(Key.ButtonA)
        advance(160); shot("breaker-slide-mid")
        advance(300); shot("breaker-slide-done")
        // 6 dp under a pane (they end at y = 430 dp), where its shadow is.
        fun under(name: String): Int {
            val bmp = android.graphics.BitmapFactory.decodeFile(File(outDir, "$name.png").path)
            return android.graphics.Color.red(bmp.getPixel(750, 862))
        }
        val rest = under("breaker-slide-done")
        val moving = under("breaker-slide-mid")
        check(moving - rest <= 12) { "under a pane the screen is $rest at rest and $moving mid-slide: its shadow is cut off while it slides" }
    }

    /** Breaker, the new look: the theme Wii-S shipped as "Draft 3", imported. Its hints must stay readable. */
    @Test fun breakerImportedDraft3SettingsHintsAreReadable() {
        val file = File(ApplicationProvider.getApplicationContext<WiisApplication>().cacheDir, "draft3.json")
        file.writeText(javaClass.classLoader!!.getResource("breaker-draft3-theme.json")!!.readText())
        graph.themes.import(android.net.Uri.fromFile(file)).getOrThrow()
        open(SettingsRoute(), MotionLevel.Off)
        shot("breaker-draft3-settings")
        val hint = File(outDir, "breaker-draft3-settings-hint.png")
        compose.onAllNodes(androidx.compose.ui.test.hasText("Open"), useUnmergedTree = true)[0].captureRoboImage(hint.path)
        val bmp = android.graphics.BitmapFactory.decodeFile(hint.path)
        val all = (0 until bmp.width).flatMap { x -> (0 until bmp.height).map { y -> android.graphics.Color.luminance(bmp.getPixel(x, y)).toDouble() } }
        val ratio = (all.max() + 0.05) / (all.min() + 0.05)
        check(ratio >= 4.5) { "the hint 'Open' is ${"%.2f".format(ratio)}:1 against its own pill" }
    }

    /** B goes back: the mirror, from the left. */
    @Test fun slideBack() {
        open(SettingsRoute("thor", "wifi", page = "networks"), MotionLevel.Normal)
        press(Key.ButtonB)
        advance(110); shot("settings-motion-04-slide-back-mid")
        advance(400)
        check(route()?.page == null && route()?.card == "thor") { "B: ${route()}" }
    }

    /** R1 moves to the next card. */
    @Test fun slideCards() {
        open(SettingsRoute("thor", "battery"), MotionLevel.Normal)
        press(Key.ButtonR1)
        advance(110); shot("settings-motion-05-cards-mid")
        advance(400)
        check(route()?.card == "wiis") { "R1: ${route()}" }
    }

    @Test fun calmSlide() {
        open(SettingsRoute(), MotionLevel.Calm)
        press(Key.ButtonA)
        advance(60); shot("settings-motion-06-calm-slide-mid")
        advance(300)
        check(route()?.card == "thor") { "A: ${route()}" }
    }

    /** A confirm popup inflates from the status pill at the top right, and deflates back into it on B. */
    @Test fun balloonPopup() {
        open(SettingsRoute("thor", "storage"), MotionLevel.Normal)
        graph.shared.moveSettings { it.copy(popup = SettingsPopup.Confirm("storage.clearArt")) }
        advance(40); shot("settings-motion-07-balloon-early")
        advance(60); shot("settings-motion-08-balloon-mid")
        advance(700)
        shot("settings-motion-09-balloon-done")
        press(Key.ButtonB)
        advance(90); shot("settings-motion-10-balloon-closing")
        advance(500)
        check(route()?.popup == null) { "B: ${route()}" }
    }

    /** A choice popup (option cards), mid-inflate. */
    @Test fun balloonChoice() {
        open(SettingsRoute("wiis", "clock"), MotionLevel.Normal)
        graph.shared.moveSettings { it.copy(popup = SettingsPopup.Choice("motion.level", null)) }
        advance(110); shot("settings-motion-11-balloon-choice-mid")
        advance(700)
        check(route()?.popup != null) { "popup: ${route()}" }
    }

    /** Calm: a quick fade with a small scale from the pill, no overshoot. */
    @Test fun calmBalloon() {
        open(SettingsRoute("thor", "storage"), MotionLevel.Calm)
        graph.shared.moveSettings { it.copy(popup = SettingsPopup.Confirm("storage.clearArt")) }
        advance(80); shot("settings-motion-12-calm-balloon-mid")
        advance(400)
    }

    /** B pressed while a popup is still deflating steps back again at once: nothing waits for the animation. */
    @Test fun bNeverWaits() {
        open(SettingsRoute("thor", "storage", popup = SettingsPopup.Confirm("storage.clearArt")), MotionLevel.Normal)
        press(Key.ButtonB)
        advance(60)
        check(route()?.popup == null && route()?.card == "thor") { "first B: ${route()}" }
        press(Key.ButtonB)
        check(route()?.card == null) { "second B, mid-animation: ${route()}" }
        advance(600)
    }

    /** B in the middle of the balloon inflating: it turns round and deflates, taking no input. */
    @Test fun bDuringInflate() {
        open(SettingsRoute("thor", "storage"), MotionLevel.Normal)
        graph.shared.moveSettings { it.copy(popup = SettingsPopup.Confirm("storage.clearArt")) }
        advance(80)
        press(Key.ButtonB)
        advance(60); shot("settings-motion-13-balloon-b-during")
        check(route()?.popup == null && route()?.card == "thor") { "B while inflating: ${route()}" }
        advance(600)
    }

    /** With Off nothing moves: the next frame already has the new page. */
    @Test fun offIsInstant() {
        open(SettingsRoute(), MotionLevel.Off)
        press(Key.ButtonA)
        advance(50)
        shot("settings-motion-14-off")
        check(route()?.card == "thor") { "A: ${route()}" }
    }

    // ---- Home and its Settings ---------------------------------------------------------------------

    /** Start grows Settings out of the status pill: frames at about 25%, 50% and 75% of the way, then at rest. */
    private fun reveal(level: MotionLevel, dark: Boolean, names: List<String>, times: List<Int>) {
        home(level, dark = dark)
        pressStart()
        names.zip(times).forEachIndexed { i, (name, at) -> advance(at - (if (i == 0) 0 else times[i - 1])); shot(name) }
        advance(500)
        check(route() != null && route()?.card == null) { "Start: ${route()}" }
    }

    @Test fun homeRevealsSettings() {
        home(MotionLevel.Normal)
        shot("settings-motion-20-home")
        pressStart()
        advance(60); shot("settings-motion-21-reveal-early")
        advance(50); shot("settings-motion-22-reveal-mid")
        advance(60); shot("settings-motion-23-reveal-late")
        advance(400)
        shot("settings-motion-25-settings")
        check(route() != null && route()?.card == null) { "Start: ${route()}" }
    }

    @Test fun homeRevealsSettingsDark() =
        reveal(MotionLevel.Normal, true, listOf("settings-motion-21-reveal-early-dark", "settings-motion-22-reveal-mid-dark", "settings-motion-23-reveal-late-dark"), listOf(60, 110, 170))

    /** The pill never jumps: Settings' header pill is exactly where Home's pill was. */
    @Test fun settingsPillIsHomesPill() {
        home(MotionLevel.Off)
        val before = compose.onNodeWithContentDescription("Quick settings").getBoundsInRoot()
        pressStart()
        advance(100)
        val after = compose.onNodeWithContentDescription("Quick settings").getBoundsInRoot()
        fun near(a: androidx.compose.ui.unit.Dp, b: androidx.compose.ui.unit.Dp) = kotlin.math.abs(a.value - b.value) <= 0.5f
        check(near(before.left, after.left) && near(before.right, after.right) && near((before.top + before.bottom) / 2, (after.top + after.bottom) / 2)) { "Home $before, Settings $after" }
    }

    /** B on the landing page shrinks Settings back into the pill; Home un-dims. */
    @Test fun settingsShrinksBackToHome() {
        home(MotionLevel.Normal, open = SettingsRoute())
        press(Key.ButtonB)
        advance(60); shot("settings-motion-26-reveal-close-early")
        advance(100); shot("settings-motion-27-reveal-close-mid")
        advance(400)
        check(route() == null) { "B: ${route()}" }
        shot("settings-motion-28-home-again")
    }

    /** Start in the middle of the opening turns it round from where it is: it never restarts. */
    @Test fun startDuringOpenReverses() {
        home(MotionLevel.Normal)
        pressStart()
        advance(110); shot("settings-motion-36-reveal-reverse-start")
        pressStart()
        advance(60); shot("settings-motion-37-reveal-reverse-mid")
        advance(500)
        check(route() == null) { "Start twice: ${route()}" }
        shot("settings-motion-38-reveal-reverse-done")
    }

    @Test fun calmHomeFade() {
        home(MotionLevel.Calm)
        pressStart()
        advance(55); shot("settings-motion-29-calm-home-fade-early")
        advance(55); shot("settings-motion-29-calm-home-fade")
        advance(55); shot("settings-motion-29-calm-home-fade-late")
        advance(400)
        check(route() != null) { "Start: ${route()}" }
    }

    @Test fun calmHomeFadeDark() =
        reveal(MotionLevel.Calm, true, listOf("settings-motion-29-calm-home-fade-early-dark", "settings-motion-29-calm-home-fade-dark", "settings-motion-29-calm-home-fade-late-dark"), listOf(55, 110, 165))

    @Test fun offHomeIsInstant() {
        home(MotionLevel.Off)
        pressStart()
        advance(50); shot("settings-motion-30-off-home")
        check(route() != null) { "Start: ${route()}" }
    }

    @Test fun offHomeIsInstantDark() {
        home(MotionLevel.Off, dark = true)
        pressStart()
        advance(50); shot("settings-motion-30-off-home-dark")
        check(route() != null) { "Start: ${route()}" }
    }

    /** Tapping the status pill on Home: the quick panel inflates out of it. */
    @Test fun pillBalloonsQuickPanel() {
        home(MotionLevel.Normal)
        compose.onNodeWithContentDescription("Quick settings").performClick()
        compose.waitForIdle()
        advance(40); shot("settings-motion-31-quick-early")
        advance(60); shot("settings-motion-32-quick-mid")
        advance(700)
        shot("settings-motion-33-quick-done")
        compose.onNodeWithText("All settings").assertExists()
        press(Key.ButtonB)
        advance(100); shot("settings-motion-34-quick-closing")
        advance(500)
        compose.onNodeWithText("All settings").assertDoesNotExist()
    }

    /** The pill in Settings' header opens the quick panel too, from that pill. */
    @Test fun settingsPillBalloonsQuickPanel() {
        home(MotionLevel.Normal, open = SettingsRoute())
        compose.onNodeWithContentDescription("Quick settings").performClick()
        compose.waitForIdle()
        advance(100); shot("settings-motion-35-settings-quick-mid")
        advance(700)
        compose.onNodeWithText("All settings").assertExists()
        press(Key.ButtonB)
        advance(500)
        compose.onNodeWithText("All settings").assertDoesNotExist()
        check(route() != null) { "Settings stays open: ${route()}" }
    }
}
