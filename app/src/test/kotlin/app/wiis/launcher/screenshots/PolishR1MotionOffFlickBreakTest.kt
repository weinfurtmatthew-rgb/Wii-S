package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.ra.RaAchievement
import app.wiis.emulator.ra.RaGameProgress
import app.wiis.emulator.ra.RaResult
import app.wiis.launcher.companion.AchievementsPage
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.companion.PageIcon
import app.wiis.launcher.companion.PlayFact
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Motion Off at large text: a short, gentle flick must move the achievements list, as it does with Motion on and as a slower drag does. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h360dp-land-mdpi", application = Application::class)
class PolishR1MotionOffFlickBreakTest {
    @get:Rule val compose = createComposeRule()
    private val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements)

    private fun headerTop(): Float? = compose.onAllNodes(hasText("Star Courier"), useUnmergedTree = true).fetchSemanticsNodes()
        .firstOrNull { it.layoutInfo.isPlaced && it.boundsInRoot.height > 0 && it.boundsInRoot.top > 60f }?.boundsInRoot?.top

    /** 40 px of finger travel upwards over [millis], at 1.3x, on a screen low enough for the header to scroll. */
    private fun moves(level: MotionLevel, millis: Long) {
        val progress = RaGameProgress(
            1, "Star Courier", "Nintendo DS", null,
            List(30) { RaAchievement(it, "Award $it", "Deliver every parcel.", 10, "b$it", it, null, null, numAwarded = 100 - it) },
            numDistinctPlayers = 200,
        )
        val facts = listOf(
            PlayFact(PageIcon.Clock, "Total time", "3.2 h"), PlayFact(PageIcon.Play, "Sessions", "9"), PlayFact(PageIcon.Calendar, "Last played", "Today"),
        )
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 1.3f), LocalSettingsMotion provides level) {
                WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    Box(Modifier.fillMaxSize()) {
                        val state = rememberPagerState(2) { pages.size }
                        CompanionPager(pages, state, showClock = true) { p ->
                            if (p == CompanionPage.Achievements) AchievementsPage(RaResult.OfGame(progress), Color.Blue, {}, {}, facts = facts)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val before = headerTop()
        compose.onRoot().performTouchInput { swipe(Offset(150f, 320f), Offset(150f, 280f), millis) }
        compose.waitForIdle()
        val after = headerTop()
        assertTrue("$level, 40 px in $millis ms: the header was at $before and is at $after", after != before)
    }

    @Test fun `control - Motion Calm, a short flick`() = moves(MotionLevel.Calm, 90)
    @Test fun `control - Motion Off, the same drag done slowly`() = moves(MotionLevel.Off, 300)
    @Test fun `Motion Off, a short flick`() = moves(MotionLevel.Off, 90)
}
