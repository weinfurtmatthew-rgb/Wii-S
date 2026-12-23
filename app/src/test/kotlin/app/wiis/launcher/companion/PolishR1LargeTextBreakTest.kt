package app.wiis.launcher.companion

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.emulator.ra.RaAchievement
import app.wiis.emulator.ra.RaGameProgress
import app.wiis.emulator.ra.RaResult
import app.wiis.launcher.stats.GameStats
import app.wiis.launcher.stats.History
import app.wiis.launcher.stats.Week
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Production polish, round 1, on the bottom screen at large text: nothing may become unreachable. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-mdpi", application = Application::class)
class PolishR1LargeTextBreakTest {
    @get:Rule val compose = createComposeRule()
    private val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements)

    /** One flat colour per badge, so a drawn row can be told from a hidden one in the pixels. */
    private val colours = intArrayOf(
        0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFF00.toInt(),
        0xFFFF00FF.toInt(), 0xFF00FFFF.toInt(), 0xFF804000.toInt(), 0xFF008040.toInt(),
    )
    private val progress = RaGameProgress(
        1, "Star Courier", "Nintendo DS", null,
        colours.indices.map { i ->
            RaAchievement(
                i, "Award $i",
                if (i % 2 == 0) "Win." else "Deliver every parcel in every town without a single late one, then go back.",
                10, "b$i", i, "2026-11-0${8 - i} 18:00:00", null, numAwarded = 50,
            )
        },
        numDistinctPlayers = 200,
    )
    private val facts = listOf(
        PlayFact(PageIcon.Clock, "Total time", "3.2 h"), PlayFact(PageIcon.Play, "Sessions", "9"), PlayFact(PageIcon.Calendar, "Last played", "Today"),
    )

    private val images = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap? = null
        override suspend fun remote(url: String, sizePx: Int): Bitmap {
            val i = Regex("b(\\d)").find(url.substringAfterLast('/'))?.groupValues?.get(1)?.toInt()
            return Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also { it.eraseColor(if (i == null) 0xFF777777.toInt() else colours[i]) }
        }
    }

    private fun show(page: Int, scale: Float, content: @Composable () -> Unit) {
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                WiisTheme(spec = ThemeSpec(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalImageSource provides images) {
                        Box(Modifier.fillMaxSize()) {
                            val state = rememberPagerState(initialPage = page) { pages.size }
                            CompanionPager(pages, state, showClock = true) { p -> if (pages.indexOf(p) == page) content() }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun achievements() = show(2, 2f) {
        AchievementsPage(RaResult.OfGame(progress), LocalWiis.current.systemColor("nds"), {}, {}, Game("sample:nds/s", "sample", "Star Courier", "Star Courier", "s.rom", "nds", 1), facts = facts)
    }

    @Test fun `at 2x the N more line is not cut`() {
        achievements()
        val node = compose.onNode(hasText(" more", substring = true)).fetchSemanticsNode()
        val layout = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layout)
        assertTrue("'N more' needs ${layout.first().multiParagraph.height} px and has ${node.size.height}", !layout.first().didOverflowHeight)
    }

    private fun rangeMenu(scale: Float) {
        val stats = GameStats(3_600_000L * 20, 9, 3_600_000L, 3_600_000L, 0, 0, Week(listOf(0L, 0, 0, 0, 0, 0, 0), 0), History.EMPTY, emptyList())
        show(1, scale) { GameStatsPage(stats, LocalWiis.current.systemColor("nds")) }
        compose.onNodeWithText("Last 12 weeks").performClick()
        compose.waitForIdle()
        for (option in listOf("This week", "Last 12 months")) {
            val node = compose.onNodeWithText(option).fetchSemanticsNode()
            assertTrue("$option at ${scale}x is ${node.boundsInRoot.height} px tall on screen; a touch target needs 44", node.boundsInRoot.height >= 44f)
        }
    }

    @Test fun `at 1x the chart's range menu offers every range`() = rangeMenu(1f)
    @Test fun `at 1_5x the chart's range menu offers every range`() = rangeMenu(1.5f)
    @Test fun `at 2x the chart's range menu offers every range`() = rangeMenu(2f)
}
