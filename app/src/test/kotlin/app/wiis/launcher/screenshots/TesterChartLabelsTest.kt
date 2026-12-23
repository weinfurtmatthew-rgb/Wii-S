package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.companion.GameStatsPage
import app.wiis.launcher.stats.GameStats
import app.wiis.launcher.stats.History
import app.wiis.launcher.stats.Week
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tester, polish round 1 (commit 08a2f2c): the Stats play-time chart with bars in both ranges, so its "0m" guide
 * and the first label (a month) can be looked at together at 1x, 1.3x and 2x, light and dark. The chart is drawn on a
 * canvas, so the pictures are the evidence: nothing here reads the labels back.
 */
@OptIn(ExperimentalComposeUiApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class TesterChartLabelsTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val min = 60_000L
    private val hour = 3_600_000L

    // Bars in most weeks and months, so the first label has a bar above it.
    private val history = History(
        weeks = listOf(0L, 2 * hour, 0, hour, 3 * hour, 0, 0, 30 * min, 4 * hour, hour, 2 * hour, 5 * hour),
        weekSessions = listOf(0, 2, 0, 1, 3, 0, 0, 1, 4, 1, 2, 5),
        weekGames = List(12) { 1 },
        months = listOf(3 * hour, 0, 6 * hour, 2 * hour, 0, 9 * hour, 4 * hour, 1 * hour, 0, 7 * hour, 5 * hour, 12 * hour),
    )
    private val stats = GameStats(
        totalMillis = 40 * hour, sessions = 18, averageMillis = 2 * hour, longestMillis = 5 * hour,
        firstPlayed = 0, lastPlayed = 0, week = Week(listOf(30 * min, 0, 60 * min, 0, 0, 10 * min, 0), 2), history = history,
    )

    private fun show(scale: Float, dark: Boolean, body: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                WiisTheme(spec = ThemeSpec().resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { body() }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }

    private fun chart(scale: Float, dark: Boolean, name: String, year: Boolean) {
        val pages = listOf(CompanionPage.Details, CompanionPage.Stats)
        show(scale, dark) {
            val state = rememberPagerState(1) { pages.size }
            CompanionPager(pages, state, showClock = true) { p -> if (p == pages[1]) GameStatsPage(stats, LocalWiis.current.systemColor("nds")) }
        }
        if (year) {
            compose.onNodeWithText("Last 12 weeks").performClick()
            settle()
            compose.onNodeWithText("Last 12 months").performClick()
            settle()
        }
        assertTrue("the range button is on the page", compose.onAllNodesWithText(if (year) "Last 12 months" else "Last 12 weeks").fetchSemanticsNodes().isNotEmpty())
        compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    }

    @Test fun twelveWeeksAt1x() = chart(1f, false, "tester-chart-12w-1x-light", year = false)
    @Test fun twelveWeeksAt13xDark() = chart(1.3f, true, "tester-chart-12w-1.3x-dark", year = false)
    @Test fun twelveWeeksAt13x() = chart(1.3f, false, "tester-chart-12w-1.3x-light", year = false)
    @Test fun twelveWeeksAt2x() = chart(2f, false, "tester-chart-12w-2x-light", year = false)
    @Test fun twelveMonthsAt1x() = chart(1f, false, "tester-chart-12m-1x-light", year = true)
    @Test fun twelveMonthsAt13x() = chart(1.3f, false, "tester-chart-12m-1.3x-light", year = true)
    @Test fun twelveMonthsAt13xDark() = chart(1.3f, true, "tester-chart-12m-1.3x-dark", year = true)
    @Test fun twelveMonthsAt2x() = chart(2f, false, "tester-chart-12m-2x-light", year = true)
}
