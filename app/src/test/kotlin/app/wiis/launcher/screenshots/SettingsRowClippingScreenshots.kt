package app.wiis.launcher.screenshots

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.PreviewSystemControls
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** Settings rows at large text: a name is never cut, it takes a second line (needs -Pscreenshots). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class SettingsRowClippingScreenshots {
    @get:Rule val compose = createComposeRule()

    private fun names(row: Pair<String, String>, scale: Float, dark: Boolean, name: String, vararg texts: String) {
            compose.mainClock.autoAdvance = false
            val graph = ApplicationProvider.getApplicationContext<WiisApplication>().graph
            graph.shared.openSettings(SettingsRoute(row.first, row.second))
            compose.mainClock.autoAdvance = false
            compose.setContent {
                val inputMode = LocalInputModeManager.current
                var ready by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
                if (ready) {
                    val spec by graph.themes.spec.collectAsState()
                    val d = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                        WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                            CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                                val r by graph.shared.settings.collectAsState()
                                r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                            }
                        }
                    }
                }
            }
            repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
            compose.onRoot().captureRoboImage(File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots", "$name.png").path)
            for (text in texts) {
                val nodes = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
                assertTrue("$name: no '$text'", nodes.isNotEmpty())
                for (node in nodes) {
                    val out = mutableListOf<TextLayoutResult>()
                    node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
                    val l = out.first()
                    assertTrue("$name: '$text' takes ${l.lineCount} lines", l.lineCount <= 2 || text.length > 40)
                    for (i in 0 until l.lineCount) {
                        assertTrue("$name: '$text' is shortened", !l.isLineEllipsized(i))
                        if (i > 0) assertTrue("$name: '$text' breaks inside a word", text[l.getLineStart(i) - 1].isWhitespace())
                    }
                    assertTrue("$name: '$text' ends early", l.getLineEnd(l.lineCount - 1, visibleEnd = true) == text.length)
                    // The longest word has its width.
                    assertTrue("$name: '$text' has ${node.size.width} px", node.size.width >= l.multiParagraph.intrinsics.minIntrinsicWidth - 1)
                }
            }
    }

    @Test fun about2x() = names("help" to "about", 2f, false, "clip-rows-help-2x", "RetroAchievements", "Report a problem")
    @Test fun theme2x() = names("wiis" to "theme", 2f, false, "clip-rows-wiis-2x", "Clock, hints & motion", "Menu sounds", "Appearance")
    @Test fun theme2xDark() = names("wiis" to "theme", 2f, true, "clip-rows-wiis-2x-dark", "Clock, hints & motion")
    @Test fun theme1x() = names("wiis" to "theme", 1f, false, "clip-rows-wiis-1x", "Clock, hints & motion", "Appearance")
    @Test fun clock2x() = names("wiis" to "clock", 2f, false, "clip-rows-clock-2x", "Clock, hints & motion", "These win over the theme on this Thor; the theme itself stays as it is.")
    @Test fun bottom2x() = names("wiis" to "bottom", 2f, false, "clip-rows-bottom-2x", "Show the bottom screen", "Clock, hints & motion")
    @Test fun bottom13x() = names("wiis" to "bottom", 1.3f, false, "clip-rows-bottom-1.3x", "Show the bottom screen")
    @Test fun screen2x() = names("thor" to "screen", 2f, false, "clip-rows-screen-2x", "Brightness", "Auto-brightness")
}
