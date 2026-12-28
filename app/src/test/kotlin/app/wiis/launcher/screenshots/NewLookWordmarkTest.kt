@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package app.wiis.launcher.screenshots

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.Focus
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.HomeScreen
import app.wiis.launcher.home.HomeViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The new look, acceptance check 16: "Wii-s" shows on the bottom screen's idle page and on the older Home layout, and
 * at 1.3x it stays above what comes under it (the Home header's own site is covered by HeroScreenshots).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi")
class NewLookWordmarkTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val dir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private fun show(name: String, dark: Boolean, scale: Float, content: @androidx.compose.runtime.Composable () -> Unit) {
        graph.setAppearance(if (dark) "dark" else "light")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) { content() }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
        compose.onRoot().captureRoboImage(File(dir, "$name.png").path)
    }

    private fun box(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot

    private fun idle(name: String, dark: Boolean, scale: Float) {
        graph.shared.setFocus(Focus.None)
        show(name, dark, scale) {
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) { app.wiis.launcher.companion.CompanionScreen() }
        }
        val word = box("Wii-s")
        val line = box("Highlight a game on the top screen to see it here.")
        // The curve ends about 10 dp under the baseline, which is within the word's own line box.
        assertTrue("the wordmark ($word) stays above the line under it ($line)", word.bottom <= line.top)
    }

    @Test fun idle1x() = idle("newlook-idle-1x", false, 1f)
    @Test fun idle13xDark() = idle("newlook-idle-13x-dark", true, 1.3f)

    private fun older(name: String, dark: Boolean, scale: Float) {
        val model = HomeViewModel(graph)
        show(name, dark, scale) {
            WiisTheme(spec = ThemeSpec().let { it.copy(layout = it.layout.copy(games = "grid")) }.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                HomeScreen(model)
            }
        }
        assertTrue(box("Wii-s").height > 0f)
    }

    @Config(qualifiers = "w833dp-h468dp-land-xhdpi")
    @Test fun olderLayout13x() = older("newlook-older-13x", false, 1.3f)
}
