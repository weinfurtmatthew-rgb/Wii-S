package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.SettingsTree
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.DeviceStatus
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.system.controls.SystemControls
import app.wiis.system.controls.WifiConnection
import app.wiis.system.controls.WifiState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The breaker's round 2 tests: Settings' own back handler inside Home, long big values at large fonts, row titles in the 324 dp column. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class SettingsRound2BreakerTest {
    @get:Rule val compose = createComposeRule()
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private var level by mutableStateOf(MotionLevel.Normal)
    private fun route() = graph.shared.settings.value

    private fun advance(ms: Int) {
        var left = ms
        while (left > 0) { val step = minOf(left, 20); compose.mainClock.advanceTimeBy(step.toLong()); compose.waitForIdle(); left -= step }
        Thread.sleep(20)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun pressRoot(key: Key) { compose.onRoot().performKeyInput { pressKey(key) }; compose.waitForIdle() }

    private fun home(start: MotionLevel, open: SettingsRoute? = null, controls: SystemControls = PreviewSystemControls(), fontScale: Float = 1f, behind: androidx.compose.ui.graphics.Color? = null) {
        level = start
        graph.setAppearance("light")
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
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                    WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsMotion provides level) {
                            val r by graph.shared.settings.collectAsState()
                            androidx.compose.foundation.layout.Box(if (behind != null) androidx.compose.ui.Modifier.fillMaxSize().background(behind) else androidx.compose.ui.Modifier.fillMaxSize()) {
                            HeroHomeScreen(HomeUiState(section = Section.Games, library = LibraryStatus.Ready).copy(settings = r), DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { route, close ->
                                SettingsScreen(route, onClose = close, onPickRomFolder = {})
                            }
                            }
                        }
                    }
                }
            }
        }
        advance(2_000)
    }

    private fun layouts(text: String): List<TextLayoutResult> = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { n ->
        val out = mutableListOf<TextLayoutResult>()
        n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        out.firstOrNull()
    }

    /** The controller test page says "hold B to leave": inside Home a short B must not leave it. */
    @Test fun controllerTestPageNeedsAHoldOfB() {
        home(MotionLevel.Off, open = SettingsRoute("thor", "controllers", page = "test"))
        pressRoot(Key.ButtonB)
        advance(200)
        check(route()?.page == "test") { "a short B left the controller test: ${route()}" }
    }

    /** One B is one step, at every depth, including with a popup up. */
    @Test fun oneBIsOneStepWithAPopup() {
        home(MotionLevel.Off, open = SettingsRoute("thor", "storage", popup = SettingsPopup.Confirm("storage.clearArt")))
        pressRoot(Key.ButtonB); advance(200)
        check(route()?.popup == null && route()?.card == "thor") { "B with a popup closed more than the popup: ${route()}" }
    }

    @Test fun oneEscapeIsOneStepOnAPage() {
        home(MotionLevel.Off, open = SettingsRoute("thor", "wifi", page = "networks"))
        pressRoot(Key.Escape); advance(200)
        check(route()?.card == "thor" && route()?.page == null) { "Escape: ${route()}" }
    }

    /** The quick panel opened from Settings' pill: B closes only the panel; the next B steps Settings back. */
    @Test fun bAfterQuickPanelClosedStillReachesSettings() {
        home(MotionLevel.Normal, open = SettingsRoute("thor", "wifi", page = "networks"))
        compose.onNodeWithContentDescription("Quick settings").performClick(); compose.waitForIdle()
        advance(800)
        compose.onNodeWithText("All settings").assertExists()
        pressRoot(Key.ButtonB); advance(600)
        compose.onNodeWithText("All settings").assertDoesNotExist()
        check(route()?.page == "networks") { "B closed the quick panel and more: ${route()}" }
        pressRoot(Key.ButtonB); advance(600)
        check(route()?.page == null && route()?.card == "thor") { "B after the panel: ${route()}" }
    }

    @Test fun escapeWhileQuickPanelIsUpOnlyClosesThePanel() {
        home(MotionLevel.Normal, open = SettingsRoute("thor", "wifi", page = "networks"))
        compose.onNodeWithContentDescription("Quick settings").performClick(); compose.waitForIdle()
        advance(800)
        pressRoot(Key.Escape); advance(600)
        compose.onNodeWithText("All settings").assertDoesNotExist()
        check(route()?.page == "networks") { "Escape went through the panel to Settings: ${route()}" }
    }

    private fun longWifi(ssid: String) = PreviewSystemControls(wifi = WifiState(enabled = true, connection = WifiConnection(ssid, bars = 4, internet = true, linkMbps = 866, ip = "192.168.1.23")))

    private fun bigValueWhole(ssid: String, scale: Float) {
        home(MotionLevel.Off, open = SettingsRoute("thor", "wifi"), controls = longWifi(ssid), fontScale = scale)
        val big = layouts(ssid).lastOrNull() ?: error("no big value for $ssid")
        check(!big.hasVisualOverflow) { "'$ssid' at ${scale}x is cut: ${big.lineCount} lines" }
    }

    private val ssid32 = "The-Quick-Brown-Fox-Jumps-Over-1"
    @Test fun bigValue32At1_6x() = bigValueWhole(ssid32, 1.6f)
    @Test fun bigValue32At2x() = bigValueWhole(ssid32, 2f)
    @Test fun bigValueEmojiAt1x() = bigValueWhole("🏠Familie-Müller-Gästenetz-5G-🎮", 1f)
    @Test fun bigValueRtlAt1_6x() = bigValueWhole("شبكة_المنزل_الكبيرة_جدا", 1.6f)
    @Test fun bigValueNoSpacesAt1x() = bigValueWhole("A".repeat(32), 1f)

    /**
     * Calm splits the fade so Home is gone before Settings arrives: at the split nothing is drawn
     * over the window, so the window's own background (a dark navy) shows through for a moment.
     * Painting magenta behind the screen shows how much of it leaks mid-reveal.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test fun calmRevealNeverShowsTheWindowBehind() {
        home(MotionLevel.Calm, behind = androidx.compose.ui.graphics.Color.Magenta)
        pressRoot(Key.ButtonStart)
        var worst = 0f
        val shares = mutableListOf<String>()
        var at = 0
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "calm-leak").apply { mkdirs() }
        while (at < 260) {
            advance(10); at += 10
            val f = java.io.File(dir, "f.png")
            compose.onRoot().captureRoboImage(f.path)
            val img = android.graphics.BitmapFactory.decodeFile(f.path)
            var magenta = 0
            for (y in 0 until img.height step 4) for (x in 0 until img.width step 4) {
                val p = img.getPixel(x, y); val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                if (r > 120 && b > 120 && g < r * 0.6f && g < b * 0.6f) magenta++
            }
            val share = magenta / ((img.width / 4f) * (img.height / 4f))
            shares += "$at:${(share * 100).toInt()}"
            worst = maxOf(worst, share)
        }
        check(worst < 0.05f) { "the window behind showed through ${(worst * 100).toInt()}% of the screen mid-reveal in Calm (ms:percent ${shares.joinToString(" ")})" }
    }

    private fun frames(dir: java.io.File, steps: Int, afterEach: (Int) -> Unit = {}): List<android.graphics.Bitmap> {
        val out = mutableListOf<android.graphics.Bitmap>()
        repeat(steps) { i ->
            advance(10)
            afterEach(i)
            val f = java.io.File(dir, "f$i.png")
            compose.onRoot().captureRoboImage(f.path)
            out += android.graphics.BitmapFactory.decodeFile(f.path)
        }
        return out
    }

    /** Mean absolute colour change between two frames, sampled on a grid (0..255). */
    private fun step(a: android.graphics.Bitmap, b: android.graphics.Bitmap): Float {
        var sum = 0L; var n = 0
        for (y in 0 until a.height step 8) for (x in 0 until a.width step 8) {
            val p = a.getPixel(x, y); val q = b.getPixel(x, y)
            sum += kotlin.math.abs(((p shr 16) and 255) - ((q shr 16) and 255)) + kotlin.math.abs(((p shr 8) and 255) - ((q shr 8) and 255)) + kotlin.math.abs((p and 255) - (q and 255)); n += 3
        }
        return sum / n.toFloat()
    }

    /** Normal switched to Calm in the middle of the reveal: the biggest frame-to-frame change must stay near a plain Calm reveal's. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun normalSwitchedToCalmMidRevealDoesNotJump() {
        home(MotionLevel.Normal)
        pressRoot(Key.ButtonStart)
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "calm-switch").apply { mkdirs() }
        val frames = frames(dir, 40) { i -> if (i == 10) level = MotionLevel.Calm }
        val steps = frames.zipWithNext { a, b -> step(a, b) }
        val worst = steps.max()
        println("SWITCHSTEPS " + steps.joinToString(" ") { "%.1f".format(it) })
        check(worst < 12f) { "a frame changed by $worst on average when Normal became Calm mid-reveal (steps ${steps.joinToString(" ") { "%.1f".format(it) }})" }
    }

    /** Control: the largest step of a whole plain Calm reveal. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun plainCalmRevealStepsForComparison() {
        home(MotionLevel.Calm)
        pressRoot(Key.ButtonStart)
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "calm-plain").apply { mkdirs() }
        val steps = frames(dir, 30).zipWithNext { a, b -> step(a, b) }
        println("PLAINSTEPS " + steps.joinToString(" ") { "%.1f".format(it) })
    }

    /** A many-line name at 2x font: the caption sits under it (no overlap), the drawing stays clear of it, and the pane's buttons are still reachable. */
    private fun manyLinePane(scale: Float) {
        home(MotionLevel.Off, open = SettingsRoute("thor", "wifi"), controls = longWifi(ssid32), fontScale = scale)
        val density = 2f // xhdpi
        val big = compose.onAllNodesWithText(ssid32, useUnmergedTree = true).fetchSemanticsNodes().last().boundsInRoot
        val cap = compose.onAllNodesWithText("Excellent", useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot ?: error("no caption")
        check(cap.top >= big.bottom - 1f) { "caption (${cap.top}) overlaps the name (bottom ${big.bottom}) at ${scale}x" }
        // The pane scrolls, so at a big font the button may sit below the fold (clipped: no bounds) but must still exist.
        val node = compose.onAllNodesWithText("Choose a network").fetchSemanticsNodes().firstOrNull() ?: error("the pane's button is not reachable at ${scale}x")
        // Pane content width (the button's own width at 1x, 790 px), the same at every font size.
        val paneRight = if (node.boundsInRoot.width > 0f) node.boundsInRoot.right else cap.left + 790f
        val artLeft = paneRight - 96f * density
        check(big.right + 8f * density <= artLeft) { "the name (right ${big.right}) runs under the drawing (left $artLeft) at ${scale}x" }
    }
    /** Guards the guard: the 790 px pane width the many-line test falls back on really is caption-left to button-right wherever the button is measurable (and its box at 2x is reported, not skipped). */
    private fun paneEdge(scale: Float) {
        home(MotionLevel.Off, open = SettingsRoute("thor", "wifi"), controls = longWifi(ssid32), fontScale = scale)
        val cap = compose.onAllNodesWithText("Excellent", useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
        val node = compose.onAllNodesWithText("Choose a network").fetchSemanticsNodes().first().boundsInRoot
        println("PANEEDGE ${scale}x capLeft=${cap.left} button=$node width=${node.width} right-minus-capLeft=${node.right - cap.left}")
        if (node.width > 0f) check(kotlin.math.abs((node.right - cap.left) - 790f) <= 2f) { "pane edge at ${scale}x is ${node.right - cap.left} px from the caption, not 790: the fallback in manyLinePane reads the wrong edge" }
    }
    @Test fun paneEdgeIs790At1x() = paneEdge(1f)
    @Test fun paneEdgeIs790At1_6x() = paneEdge(1.6f)
    @Test fun paneEdgeIs790At2x() = paneEdge(2f)
    /** Round 4: the 790 px the many-line test adds to the caption's left is the pane's real content width (the primary button's own width at 1x), and the caption's left does not move with the font. */
    private fun paneWidth(scale: Float) {
        home(MotionLevel.Off, open = SettingsRoute("thor", "wifi"), controls = longWifi(ssid32), fontScale = scale)
        val cap = compose.onAllNodesWithText("Excellent", useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
        check(cap.left == 778f) { "the pane's content left moved to ${cap.left} at ${scale}x" }
        val btn = compose.onAllNodesWithText("Choose a network").fetchSemanticsNodes().first().boundsInRoot
        if (btn.width > 0f) check(btn.right - cap.left == 790f && btn.left == cap.left) { "the button spans ${btn.left}..${btn.right}, not caption left + 790" }
    }
    @Test fun paneContentWidthIs790At1x() = paneWidth(1f)
    @Test fun paneContentWidthIs790At2x() = paneWidth(2f)
    @Test fun manyLineNamePaneAt1x() = manyLinePane(1f)
    @Test fun manyLineNamePaneAt1_6x() = manyLinePane(1.6f)
    @Test fun manyLineNamePaneAt2x() = manyLinePane(2f)
}
