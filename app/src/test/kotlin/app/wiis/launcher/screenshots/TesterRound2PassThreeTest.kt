@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.Game
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.controls.LocalSettingsHost
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.controls.PreviewSettingsHost
import app.wiis.launcher.settings.quick.QuickPanel
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Tester, round 2, third pass: the quick panel on the Thor's screen at 1x, 1.3x and 2x (every row reachable by the D-pad,
 * nothing to scroll at 1x). The cover names are in [HeroScreenshots].
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi", application = Application::class)
class TesterRound2PassThreeTest {
    @get:Rule val compose = createComposeRule()
    private val spec = ThemeSpec()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private val noArt = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun render(dark: Boolean = false, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                WiisTheme(spec = spec.resolve(dark), fonts = app.wiis.designsystem.WiisFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(
                        LocalSystemControls provides PreviewSystemControls(), LocalSettingsHost provides PreviewSettingsHost(),
                        LocalSettingsMotion provides MotionLevel.Off, LocalImageSource provides noArt,
                    ) {
                        Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { content() }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }
    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    private fun label(n: SemanticsNode): String =
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.first()
            ?: n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: "(no label)"

    /** Presses Down [steps] times from the focused row and returns the label of each row focus was on, in order. */
    private fun walkDown(steps: Int): List<String> {
        // The panel's own viewport (the scrolling column): a focused row must lie inside it, not just on the screen.
        val view = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val seen = mutableListOf<String>()
        repeat(steps) { i ->
            val f = compose.onNode(isFocused()).fetchSemanticsNode()
            val b = f.boundsInRoot
            assertTrue("focus on '${label(f)}' is outside the panel's view at step $i: $b in $view", b.top >= view.top - 0.5f && b.bottom <= view.bottom + 0.5f)
            seen += label(f)
            compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
            settle()
        }
        return seen
    }

    private val rows = listOf("Brightness", "Volume", "Wi-Fi", "Bluetooth", "Light or dark", "Menu sounds", "All settings")

    // ---- Check 1 ---------------------------------------------------------------------------------

    @Test fun quickPanelAt833x468Fits_noScroll_allSettingsWhole() {
        RuntimeEnvironment.setFontScale(1f)
        render { QuickPanel(onClose = {}, onOpenSettings = {}) }
        shot("tester-r2-quick-833-light")
        val range = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        // canScrollForward is false exactly when the scroll range's maximum is 0, so no fade is drawn over "All settings".
        assertTrue("the panel scrolls by ${range.maxValue()} px", range.maxValue() == 0f)
        val all = compose.onNode(hasText("All settings"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("All settings $all is not wholly on the screen $root", all.top >= root.top && all.bottom <= root.bottom)
    }

    @Test fun quickPanelAt833x468Dark_noScroll() {
        RuntimeEnvironment.setFontScale(1f)
        render(dark = true) { QuickPanel(onClose = {}, onOpenSettings = {}) }
        shot("tester-r2-quick-833-dark")
        val range = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue("the panel scrolls by ${range.maxValue()} px", range.maxValue() == 0f)
    }

    @Test fun quickPanelEveryRowByDpadAt13x() {
        RuntimeEnvironment.setFontScale(1.3f)
        render { QuickPanel(onClose = {}, onOpenSettings = {}) }
        shot("tester-r2-quick-833-1.3x-top")
        val seen = walkDown(9)
        shot("tester-r2-quick-833-1.3x-bottom")
        val missing = rows.filter { r -> seen.none { it.contains(r) } }
        assertTrue("rows not reached at 1.3x: $missing; focus went to $seen", missing.isEmpty())
    }

    @Test fun quickPanelEveryRowByDpadAt2x() {
        RuntimeEnvironment.setFontScale(2f)
        render { QuickPanel(onClose = {}, onOpenSettings = {}) }
        shot("tester-r2-quick-833-2x-top")
        val seen = walkDown(9)
        shot("tester-r2-quick-833-2x-bottom")
        val missing = rows.filter { r -> seen.none { it.contains(r) } }
        assertTrue("rows not reached at 2x: $missing; focus went to $seen", missing.isEmpty())
    }
}
