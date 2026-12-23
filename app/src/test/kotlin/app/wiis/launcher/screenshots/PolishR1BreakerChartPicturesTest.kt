package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.companion.GameStatsPage
import app.wiis.launcher.stats.GameStats
import app.wiis.launcher.stats.History
import app.wiis.launcher.stats.Played
import app.wiis.launcher.stats.Week
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Breaker on 0.8.5 polish round 1 (08a2f2c): the play-time chart's x labels, 12 weeks and 12 months, on the Stats page
 * at 500, 538 and 580 dp, at 1x, 1.3x and 2x. Pictures for a person to look at (the labels are drawn on a canvas, so
 * they are not in the semantics tree). Written to the screenshots folder as breaker-chart-*.png.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class PolishR1BreakerChartPicturesTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private var scale by mutableStateOf(1f)
    private var width by mutableStateOf(538)

    private fun show() = compose.setContent {
        val d = LocalDensity.current
        val spec = ThemeSpec().resolve(false)
        CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
            WiisTheme(spec = spec, fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) {
                    Box(Modifier.width(width.dp).fillMaxHeight()) { GameStatsPage(stats(), Color.Blue) }
                }
            }
        }
    }

    @Test fun twelveWeeksAndTwelveMonthsAtEverySizeAndScale() {
        show()
        for (w in listOf(500, 538, 580)) for (s in listOf(1f, 1.3f, 2f)) {
            width = w; scale = s
            compose.waitForIdle()
            compose.onRoot().captureRoboImage(File(outDir, "breaker-chart-12w-${w}dp-${s}x.png").path)
        }
        // Then "Last 12 months" from the range menu, at the sizes that show the most labels (the menu stays on this range).
        compose.onAllNodesWithText("Last 12 weeks")[0].performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Last 12 months")[0].performClick()
        compose.waitForIdle()
        for (w in listOf(538, 580)) for (s in listOf(1f, 1.3f, 2f)) {
            width = w; scale = s
            compose.waitForIdle()
            compose.onRoot().captureRoboImage(File(outDir, "breaker-chart-12m-${w}dp-${s}x.png").path)
        }
    }

    private fun stats(): GameStats {
        val min = 60_000L
        val now = 1_798_804_800_000L
        val weeks = List(12) { i -> (i * 37 % 11 + 3) * 20 * min }
        val months = List(12) { i -> (i * 53 % 17 + 5) * 90 * min }
        val played = List(4) { i -> Played("k", "nds", now - (i + 1) * 86_400_000L, now - (i + 1) * 86_400_000L + (20 + 30 * i) * min) }
        val history = History(weeks, List(12) { 2 }, List(12) { 1 }, months)
        return GameStats(weeks.sum(), 123, 75 * min, 90 * min, 0, now, Week(listOf(30 * min, 0, 60 * min, 0, 0, 10 * min, 0), 2), history, played)
    }
}
