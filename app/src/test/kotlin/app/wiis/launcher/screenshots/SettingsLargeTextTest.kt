package app.wiis.launcher.screenshots

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.system.controls.WifiConnection
import app.wiis.system.controls.WifiState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Settings at large font sizes and with unusual network names: nothing cut, nothing running into the header or hint bar. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class SettingsLargeTextTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    private fun show(fontScale: Float, route: SettingsRoute, ssid: String? = null, dark: Boolean = false) {
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(route)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                    WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        val controls = remember {
                            if (ssid == null) PreviewSystemControls()
                            else PreviewSystemControls(wifi = WifiState(enabled = true, connection = WifiConnection(ssid, bars = 4, internet = true, linkMbps = 866, ip = "192.168.1.23")))
                        }
                        CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsMotion provides MotionLevel.Off) {
                            val r by graph.shared.settings.collectAsState()
                            r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                        }
                    }
                }
            }
        }
        var left = 1_500
        while (left > 0) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle(); left -= 50 }
        Thread.sleep(20)
    }

    private fun layoutOf(text: String, last: Boolean = false): TextLayoutResult {
        val nodes = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes()
        check(nodes.isNotEmpty()) { "no node with '$text'" }
        val results = mutableListOf<TextLayoutResult>()
        (if (last) nodes.last() else nodes.first()).config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.first()
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    /** 1.3x font: the landing header and the hint bar stay whole, on screen, and the hint bar does not run into the cards. */
    @Test fun landingHeaderAndHintBarAtLargestFont() {
        show(1.3f, SettingsRoute())
        shot("settings-large-13x-landing")
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val hint = compose.onNodeWithText("Close").fetchSemanticsNode().boundsInRoot
        check(hint.bottom <= root.bottom + 0.5f && hint.right <= root.right + 0.5f) { "hint bar off screen: $hint in $root" }
        val card = compose.onNodeWithText("My Thor").fetchSemanticsNode().boundsInRoot
        check(card.bottom <= hint.top + 0.5f || card.right < hint.left || hint.right < card.left) { "hint bar overlaps the cards: card $card hint $hint" }
        val header = compose.onNodeWithText("Settings").fetchSemanticsNode().boundsInRoot
        check(header.bottom <= card.top + 0.5f) { "header $header overlaps the cards $card" }
    }

    @Test fun cardPageHeaderAtLargestFontDark() {
        show(1.3f, SettingsRoute("thor", "battery"), dark = true)
        shot("settings-large-13x-card-dark")
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val hint = compose.onNodeWithText("Back").fetchSemanticsNode().boundsInRoot
        check(hint.bottom <= root.bottom + 0.5f) { "hint bar off screen" }
    }

    private fun bigNameWhole(ssid: String, scale: Float, tag: String) {
        show(scale, SettingsRoute("thor", "wifi"), ssid = ssid)
        shot("settings-large-wifi-$tag")
        val l = layoutOf(ssid, last = true)
        check(!l.hasVisualOverflow) { "'$ssid' is cut at ${scale}x: ${l.lineCount} line(s)" }
    }

    @Test fun emojiNetworkNameAtFontScale13() = bigNameWhole("Café ☕ Wi-Fi 🎮🎮🎮 Lounge", 1.3f, "emoji-13")
    @Test fun rtlNetworkNameAtFontScale13() = bigNameWhole("شبكة المنزل السريعة 5G", 1.3f, "rtl-13")
    @Test fun mixedNameAtFontScale13() = bigNameWhole("בית-Home-5G-Guest", 1.3f, "mixed-13")
    @Test fun longAsciiNameAtFontScale13() = bigNameWhole("The-Quick-Brown-Fox-Jumps-Over-1", 1.3f, "long-13")
}
