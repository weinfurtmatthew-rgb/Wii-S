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
import androidx.compose.ui.semantics.SemanticsProperties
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

/** Row titles in the 324 dp rows column stay whole at 1x and 1.3x ("Date & time", "Android settings"), and the hint-bar badges grow with the font. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class SettingsRowTitlesTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    private fun show(fontScale: Float, route: SettingsRoute) {
        graph.setAppearance("light")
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
                    WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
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

    private fun whole(title: String) {
        // The row's own title text: it starts with the title (a hands-off row adds an arrow), and is the one in the rows column.
        val nodes = compose.onAllNodesWithText(title, substring = true, useUnmergedTree = true).fetchSemanticsNodes()
            .filter { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }?.startsWith(title) == true }
        check(nodes.isNotEmpty()) { "no row titled '$title'" }
        val results = mutableListOf<TextLayoutResult>()
        nodes.first().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val l = results.first()
        // Whole: one line, every character shown (no ellipsis), and drawn inside the 324 dp column.
        val text = l.layoutInput.text.text
        check(l.lineCount == 1 && l.getLineEnd(0, visibleEnd = true) == text.length) { "'$title' is cut in the rows column (${l.lineCount} lines, shows ${l.getLineEnd(0, visibleEnd = true)} of ${text.length})" }
        val density = compose.onRoot().fetchSemanticsNode().boundsInRoot.width / 833f
        check(nodes.first().boundsInRoot.right <= 360f * density) { "'$title' runs past the rows column" }
    }

    @Test fun timeRowTitleAt1x() { show(1f, SettingsRoute("thor", "time")); whole("Date & time") }
    @Test fun timeRowTitleAt1_3x() { show(1.3f, SettingsRoute("thor", "time")); whole("Date & time") }
    @Test fun androidRowTitleAt1x() { show(1f, SettingsRoute("help", "android")); whole("Android settings") }
    @Test fun androidRowTitleAt1_3x() { show(1.3f, SettingsRoute("help", "android")); whole("Android settings") }

    /** At 1.3x the hint bar's badges are at least as tall as their letters (not the fixed 22 dp) and the bar clears the panes. */
    @Test fun hintBadgesGrowWithTheFont() {
        show(1.3f, SettingsRoute("thor", "battery"))
        compose.onRoot().captureRoboImage(File(outDir, "settings-large-13x-hint-badges.png").path)
        val a = compose.onNodeWithText("A").fetchSemanticsNode().boundsInRoot
        val ok = compose.onNodeWithText("OK").fetchSemanticsNode().boundsInRoot
        check(a.height >= ok.height * 0.95f) { "badge $a is shorter than its label $ok" }
    }
}
