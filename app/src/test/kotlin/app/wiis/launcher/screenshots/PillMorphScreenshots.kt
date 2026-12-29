package app.wiis.launcher.screenshots

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.DeviceStatus
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The status pill growing into the quick panel and stretching into Settings (0.9.1), at fixed
 * moments, with the things that must hold at both ends. Images: settings-motion-4*.png to 7*.png.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class PillMorphScreenshots {
    @get:Rule val compose = createComposeRule()

    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun reset() { RuntimeEnvironment.setFontScale(1f); graph.shared.closeSettings() }

    private val motion = mutableStateOf(MotionLevel.Normal)
    private var homeState by mutableStateOf(HomeUiState(section = Section.Games, library = LibraryStatus.Ready))

    private fun home(
        level: MotionLevel = MotionLevel.Normal,
        dark: Boolean = false,
        open: SettingsRoute? = null,
        scale: Float = 1f,
        date: Boolean = false,
        percent: Int? = 76,
        rtl: Boolean = false,
        theme: (ThemeSpec) -> ThemeSpec = { it },
    ) {
        RuntimeEnvironment.setFontScale(scale)
        motion.value = level
        graph.setAppearance(if (dark) "dark" else "light")
        graph.themes.setLook { it.copy(showDate = date) }
        graph.shared.closeSettings()
        open?.let { graph.shared.openSettings(it) }
        val actions = object : HeroActions by NoActions {
            override fun onStart() = if (graph.shared.settings.value == null) graph.shared.openSettings() else graph.shared.closeSettings()
            override fun closeSettings() = graph.shared.closeSettings()
            override fun openSettingsAt(route: SettingsRoute) = graph.shared.openSettings(route)
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = theme(spec.resolve(dark)), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(
                        LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides motion.value,
                        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                        val r by graph.shared.settings.collectAsState()
                        HeroHomeScreen(homeState.copy(settings = r), DeviceStatus(batteryPercent = percent, online = true, wifi = true), actions) { route, close ->
                            SettingsScreen(route, onClose = close, onPickRomFolder = {})
                        }
                    }
                }
            }
        }
        advance(2_000)
    }

    private fun advance(ms: Int) {
        var left = ms
        while (left > 0) { val step = minOf(left, 16); compose.mainClock.advanceTimeBy(step.toLong()); compose.waitForIdle(); left -= step }
        Thread.sleep(20)
    }

    private fun shot(name: String): Bitmap {
        val f = File(outDir, "$name.png")
        compose.onRoot().captureRoboImage(f.path)
        return BitmapFactory.decodeFile(f.path)
    }

    private fun press(key: Key) {
        val at = compose.onAllNodes(isFocused())
        if (at.fetchSemanticsNodes().isEmpty()) compose.onRoot().performKeyInput { pressKey(key) } else at[0].performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun tapPill() { compose.onNodeWithContentDescription("Quick settings").performClick(); compose.waitForIdle() }
    private fun start() { compose.onRoot().performKeyInput { pressKey(Key.ButtonStart) }; compose.waitForIdle() }

    /** Pixels that differ between two frames. */
    private fun differ(a: Bitmap, b: Bitmap): Int {
        var n = 0
        val pa = IntArray(a.width * a.height).also { a.getPixels(it, 0, a.width, 0, 0, a.width, a.height) }
        val pb = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        for (i in pa.indices) if (pa[i] != pb[i]) n++
        return n
    }

    /** The inside of the header's pill (the art behind the glass drifts, so whole frames are not compared). */
    private fun pillArea(b: Bitmap, rtl: Boolean = false) = Bitmap.createBitmap(b, if (rtl) 1666 - 1596 else 1300, 46, 296, 38)

    /** The pill shows the time: a comparison across a change of minute says nothing. */
    private fun minute() = System.currentTimeMillis() / 60_000

    private fun quick(name: String, dark: Boolean = false, scale: Float = 1f, date: Boolean = false, percent: Int? = 76, rtl: Boolean = false) {
        home(dark = dark, scale = scale, date = date, percent = percent, rtl = rtl)
        val since = minute()
        val before = shot("settings-motion-40-$name-home")
        tapPill()
        shot("settings-motion-41-$name-quick-00")
        advance(64); shot("settings-motion-41-$name-quick-25")
        advance(32); shot("settings-motion-41-$name-quick-50")
        advance(48); shot("settings-motion-41-$name-quick-75")
        advance(900); shot("settings-motion-42-$name-quick-rest")
        press(Key.ButtonB)
        advance(80); shot("settings-motion-43-$name-quick-close-early")
        advance(64); shot("settings-motion-43-$name-quick-close-late")
        advance(600)
        val after = shot("settings-motion-44-$name-quick-closed")
        compose.onNodeWithText("All settings").assertDoesNotExist()
        val n = differ(pillArea(before, rtl), pillArea(after, rtl))
        check(n == 0 || minute() != since) { "after closing, $n of the pill's pixels differ from before opening" }
    }

    @Test fun quickLight() = quick("light")
    @Test fun quickDark() = quick("dark", dark = true)
    @Test fun quickLarge() = quick("large", scale = 1.3f)
    @Test fun quickLargest() = quick("largest", scale = 2f)
    @Test fun quickDate() = quick("date", date = true)
    @Test fun quickNoPercent() = quick("nopercent", percent = null)
    @Test fun quickMirrored() = quick("rtl", rtl = true)

    /** The balloon's spring swings back under 1 at about 475 to 570 ms: the time, once there, stays. */
    @Test fun theTimeStaysPutWhileTheGlassSettles() {
        home()
        val since = minute()
        tapPill()
        advance(464)
        val settling = (0..7).map { advance(16); headerTime(shot("settings-motion-49-settling-$it")) }
        advance(900)
        val rest = headerTime(shot("settings-motion-49-settled"))
        // Text pixels only: the glass under it still swings, which shades its gradient a touch differently.
        val moved = settling.map { inked(it, rest) }
        check(moved.all { it == 0 } || minute() != since) { "the time differs from rest, frame by frame: $moved" }
    }

    /** Pixels that differ plainly (by more than a shade) between two frames. */
    private fun inked(a: Bitmap, b: Bitmap): Int = (0 until a.height).sumOf { y -> (0 until a.width).count { x -> kotlin.math.abs((a.getPixel(x, y) and 255) - (b.getPixel(x, y) and 255)) > 24 } }

    /** Where the panel's large time rests. */
    private fun headerTime(b: Bitmap) = Bitmap.createBitmap(b, 1036, 56, 230, 76)

    /** Mirrored, "8:52 PM" still reads in that order, in the pill and in the panel's header. */
    @Test fun mirroredTheTimeKeepsItsOrder() {
        home(rtl = true, date = true)
        tapPill(); advance(900)
        val times = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .mapNotNull { node ->
                val into = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(into)
                into.firstOrNull()?.takeIf { it.layoutInput.text.text.endsWith("M") && ':' in it.layoutInput.text.text }
            }
        check(times.isNotEmpty()) { "no time found" }
        for (layout in times) {
            val text = layout.layoutInput.text.text
            val colon = text.lastIndexOf(':')
            check(layout.getBoundingBox(colon).left < layout.getBoundingBox(text.length - 1).left) { "AM/PM is before the digits in '$text'" }
        }
    }

    /** The first frame of the growth is the pill, as it was. */
    @Test fun quickStartsAsThePill() {
        home()
        val since = minute()
        val before = shot("settings-motion-45-pill-before")
        tapPill()
        val first = shot("settings-motion-45-pill-first")
        val n = differ(pillArea(before), pillArea(first))
        check(n < 296 * 38 / 100 || minute() != since) { "$n of the pill's pixels changed on the first frame" }
    }

    /** Large text scrolled to the bottom: nothing flies in from off the screen. */
    @Test fun quickClosedScrolled() {
        home(scale = 2f)
        tapPill(); advance(900)
        repeat(6) { press(Key.DirectionDown); advance(300) }
        shot("settings-motion-46-scrolled")
        press(Key.ButtonB)
        advance(96); shot("settings-motion-46-scrolled-close")
        advance(600)
    }

    @Test fun quickReopenedMidClose() {
        home()
        tapPill(); advance(900)
        press(Key.ButtonB); advance(100)
        start() // Start on Home while the panel goes: Settings opens and the panel is removed at once.
        advance(48); shot("settings-motion-47-start-mid-close")
        compose.onNodeWithText("All settings").assertDoesNotExist()
        advance(900)
        check(graph.shared.settings.value != null)
    }

    @Test fun quickPillTappedAgainMidClose() {
        home()
        tapPill(); advance(900)
        press(Key.ButtonB); advance(100)
        tapPill()
        shot("settings-motion-47-reopen-first")
        advance(48); shot("settings-motion-47-reopen-mid")
        advance(900)
        compose.onNodeWithText("All settings").assertExists()
        press(Key.ButtonB); advance(700)
        compose.onNodeWithText("All settings").assertDoesNotExist()
    }

    /** Over Settings the panel grows from its header pill and goes back into it. */
    @Test fun quickOverSettings() {
        home(open = SettingsRoute())
        val since = minute()
        val before = shot("settings-motion-48-settings")
        tapPill()
        advance(96); shot("settings-motion-48-settings-quick-mid")
        advance(900); shot("settings-motion-48-settings-quick-rest")
        press(Key.ButtonB)
        advance(96); shot("settings-motion-48-settings-quick-close")
        advance(700)
        val n = differ(pillArea(before), pillArea(shot("settings-motion-48-settings-after")))
        check(n == 0 || minute() != since) { "$n pixels differ after closing the panel over Settings" }
    }

    private fun stretch(name: String, dark: Boolean = false, scale: Float = 1f, date: Boolean = false, rtl: Boolean = false) {
        home(dark = dark, scale = scale, date = date, rtl = rtl)
        val since = minute()
        val before = shot("settings-motion-50-$name-home")
        start()
        shot("settings-motion-51-$name-stretch-00")
        advance(80); shot("settings-motion-51-$name-stretch-25")
        advance(64); shot("settings-motion-51-$name-stretch-50")
        advance(96); shot("settings-motion-51-$name-stretch-75")
        advance(160); shot("settings-motion-52-$name-corner-arriving")
        advance(64); shot("settings-motion-52-$name-corner-arriving-later")
        advance(1_200); shot("settings-motion-53-$name-settings")
        press(Key.ButtonB)
        advance(64); shot("settings-motion-54-$name-corner-leaving")
        advance(160); shot("settings-motion-54-$name-shrink-early")
        advance(112); shot("settings-motion-54-$name-shrink-mid")
        advance(160); shot("settings-motion-54-$name-shrink-late")
        advance(900)
        val after = shot("settings-motion-55-$name-home-again")
        check(graph.shared.settings.value == null)
        val n = differ(pillArea(before, rtl), pillArea(after, rtl))
        check(n == 0 || minute() != since) { "back on Home, $n of the pill's pixels differ" }
    }

    @Test fun stretchLight() = stretch("light")
    @Test fun stretchDark() = stretch("dark", dark = true)
    @Test fun stretchLarge() = stretch("large", scale = 1.3f, date = true)
    @Test fun stretchMirrored() = stretch("rtl", rtl = true)

    /** The rest after the stretch is what Settings is without any motion. */
    @Test fun stretchRestsAsSettingsIs() {
        home(open = SettingsRoute())
        val atRest = shot("settings-motion-56-at-rest")
        press(Key.ButtonB); advance(1_500)
        start(); advance(2_000)
        val n = differ(atRest, shot("settings-motion-56-after-stretch"))
        check(n == 0) { "$n pixels differ from Settings at rest" }
    }

    /** B before the corner pill has come turns round at once; B as it arrives swells it first. */
    @Test fun stretchTurnedRound() {
        home()
        start(); advance(150)
        press(Key.ButtonB)
        advance(48); shot("settings-motion-57-turned-early")
        advance(900)
        check(graph.shared.settings.value == null)
        start(); advance(420)
        press(Key.ButtonB)
        advance(48); shot("settings-motion-57-turned-arriving")
        advance(900)
        check(graph.shared.settings.value == null)
    }

    /** The quick panel opened mid-stretch: the stretch finishes at once and the panel grows from Settings' pill. */
    @Test fun panelDuringStretch() {
        home()
        start(); advance(140)
        tapPill()
        advance(64); shot("settings-motion-58-panel-mid-stretch")
        advance(900); shot("settings-motion-58-panel-mid-stretch-rest")
        compose.onNodeWithText("All settings").assertExists()
    }

    /** The bottom screen opening Settings under the panel: no pill shows through or over it. */
    @Test fun settingsOpenedUnderThePanel() {
        home()
        tapPill(); advance(900)
        graph.shared.openSettings(SettingsRoute())
        compose.waitForIdle()
        advance(440); shot("settings-motion-59-under-panel")
        advance(900)
        press(Key.ButtonB); advance(80); shot("settings-motion-59-under-panel-closing")
        advance(700)
        compose.onNodeWithText("All settings").assertDoesNotExist()
        check(graph.shared.settings.value != null)
        shot("settings-motion-59-under-panel-closed")
    }

    private fun fromPanel(name: String, dark: Boolean, row: String?) {
        home(dark = dark)
        tapPill(); advance(900)
        if (row == null) compose.onNodeWithText("All settings").performClick() else compose.onAllNodesWithText(row)[0].performClick()
        compose.waitForIdle()
        shot("settings-motion-60-$name-00")
        advance(64); shot("settings-motion-60-$name-early")
        advance(96); shot("settings-motion-60-$name-mid")
        advance(230); shot("settings-motion-60-$name-arriving")
        advance(1_200); shot("settings-motion-60-$name-rest")
        compose.onNodeWithText("Menu sounds", useUnmergedTree = true).assertDoesNotExist()
        check(graph.shared.settings.value != null)
        val focused = compose.onAllNodes(isFocused()).fetchSemanticsNodes()
        check(focused.size == 1 && focused[0].boundsInRoot.width < 1600f) { "no card or row has the controller" }
    }

    @Test fun allSettingsFromThePanel() = fromPanel("all", false, null)
    @Test fun allSettingsFromThePanelDark() = fromPanel("all-dark", true, null)
    @Test fun wifiFromThePanel() = fromPanel("wifi", false, "Wi-Fi")

    /** "All settings" then B at once: it goes back into the pill, and the panel is gone. */
    @Test fun fromThePanelThenBackAtOnce() {
        home()
        tapPill(); advance(900)
        compose.onNodeWithText("All settings").performClick(); compose.waitForIdle()
        advance(48)
        press(Key.ButtonB)
        advance(48); shot("settings-motion-61-panel-back")
        compose.onNodeWithText("All settings").assertDoesNotExist()
        advance(900)
        check(graph.shared.settings.value == null)
        check(compose.onAllNodesWithContentDescription("Quick settings").fetchSemanticsNodes().size == 1)
    }

    /** Exactly one touch target on the pill in the middle of the stretch, and in the middle of the shrink. */
    @Test fun oneTouchTarget() {
        home()
        fun targets() = compose.onAllNodesWithContentDescription("Quick settings").fetchSemanticsNodes().size
        start(); advance(150)
        check(targets() == 1) { "opening: ${targets()}" }
        advance(900); press(Key.ButtonB); advance(250)
        check(targets() == 1) { "closing: ${targets()}" }
    }

    /** A theme without a status pill keeps the balloon. */
    @Test fun noStatusPill() {
        home(theme = { it.copy(header = it.header.copy(statusPill = false)) })
        press(Key.ButtonStart)
        advance(48); shot("settings-motion-62-nopill-stretch")
        advance(1_200)
        check(graph.shared.settings.value != null)
    }

    /** Off chosen while the shape stretches, while the corner pill holds the close, or while it arrives: done at once. */
    private fun offMid(name: String, act: () -> Unit) {
        home()
        val since = minute()
        val still = shot("settings-motion-63-$name-home")
        act()
        motion.value = MotionLevel.Off
        advance(48)
        val done = shot("settings-motion-63-$name")
        val open = graph.shared.settings.value != null
        val pills = compose.onAllNodesWithContentDescription("Quick settings").fetchSemanticsNodes().size
        check(pills == 1) { "$pills pills" }
        advance(1_000)
        val later = shot("settings-motion-63-$name-later")
        check(differ(pillArea(done), pillArea(later)) == 0 || minute() != since) { "the pill was still moving" }
        if (!open) check(differ(pillArea(still), pillArea(done)) == 0 || minute() != since) { "Home's pill is not back at once" }
    }

    @Test fun offMidStretch() = offMid("stretch") { start(); advance(120) }
    @Test fun offMidArrival() = offMid("arrival") { start(); advance(440) }
    @Test fun offMidHold() = offMid("hold") { start(); advance(1_200); press(Key.ButtonB); advance(48) }
    @Test fun offMidShrink() = offMid("shrink") { start(); advance(1_200); press(Key.ButtonB); advance(280) }

    /** Pages slide in from, and out to, the screen's own edge. */
    @Test fun slideReachesTheEdges() {
        home(open = SettingsRoute("thor", "battery"))
        press(Key.ButtonR1)
        advance(120); shot("settings-motion-64-slide-edges")
        advance(500)
        press(Key.ButtonB)
        advance(120); shot("settings-motion-64-slide-edges-back")
        advance(500)
    }
}
