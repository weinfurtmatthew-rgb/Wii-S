package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.emulator.ra.RaAchievement
import app.wiis.emulator.ra.RaGameProgress
import app.wiis.emulator.ra.RaResult
import app.wiis.launcher.companion.AchievementsPage
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.companion.PageIcon
import app.wiis.launcher.companion.PlayFact
import app.wiis.launcher.ui.WholeCardsColumn
import app.wiis.launcher.ui.WholeRowsList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Production polish, round 1, breaker round 2: touch on the whole-rows lists. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-mdpi", application = Application::class)
class PolishR1WholeRowsTouchBreakTest {
    @get:Rule val compose = createComposeRule()

    // ---- A drag from a hidden row, with the sideways wobble every finger has -------------------

    /** 200 px of finger travel upwards from [y], with one 1 px sideways report after [before] moves. */
    private fun dragUp(tag: String, y: Float, wobble: Boolean, before: Int = 6) {
        compose.onNodeWithTag(tag).performTouchInput {
            down(Offset(150f, y))
            repeat(before) { moveBy(Offset(0f, -10f)) }
            if (wobble) moveBy(Offset(1f, 0f))
            repeat(20 - before) { moveBy(Offset(0f, -10f)) }
            advanceEventTime(400)
            up()
        }
        compose.waitForIdle()
    }

    /** Rows of 60 in 300: four whole rows and the "N more" line; the fifth, from 264, is not drawn. */
    private fun listRowAfter(y: Float, wobble: Boolean): Int {
        val state = LazyListState()
        compose.setContent {
            WholeRowsList(
                (0 until 40).toList(), { it }, jump = true, moreText = { "$it more" }, moreStyle = TextStyle.Default,
                modifier = Modifier.width(300.dp).height(300.dp).testTag("list"), state = state, spacing = 6.dp,
            ) { Box(Modifier.fillMaxWidth().height(60.dp)) }
        }
        compose.waitForIdle()
        dragUp("list", y, wobble)
        return state.firstVisibleItemIndex
    }

    @Test fun `control - list, from a shown row, with a wobble`() = assertEquals(3, listRowAfter(230f, true))
    @Test fun `control - list, from a hidden row, no wobble`() = assertEquals(3, listRowAfter(285f, false))
    @Test fun `list - a drag from a hidden row follows the finger past a wobble`() = assertEquals(3, listRowAfter(285f, true))

    /** How far a Settings rows column (cards of 60 in 300) moved; the fifth card, from 256, is not drawn. */
    private fun columnMoved(y: Float, wobble: Boolean): Float {
        compose.setContent {
            WholeCardsColumn(Modifier.width(300.dp).height(300.dp).testTag("column"), spacing = 4.dp, padding = 0.dp) {
                repeat(14) { Box(Modifier.fillMaxWidth().height(60.dp).testTag("card$it")) }
            }
        }
        compose.waitForIdle()
        dragUp("column", y, wobble)
        return -compose.onNodeWithTag("card0", useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y
    }

    @Test fun `control - column, from a shown card, with a wobble`() = assertTrue(columnMoved(230f, true) > 150f)
    @Test fun `control - column, from a hidden card, no wobble`() = assertTrue(columnMoved(285f, false) > 150f)
    @Test fun `column - a drag from a hidden card follows the finger past a wobble`() {
        val moved = columnMoved(285f, true)
        assertTrue("200 px of finger moved the column $moved px", moved > 150f)
    }

    // ---- Achievements at large text --------------------------------------------------------------

    private val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements)
    private val facts = listOf(
        PlayFact(PageIcon.Clock, "Total time", "3.2 h"), PlayFact(PageIcon.Play, "Sessions", "9"), PlayFact(PageIcon.Calendar, "Last played", "Today"),
    )

    private fun achievements(scale: Float, count: Int, earned: Int) {
        val progress = RaGameProgress(
            1, "Star Courier", "Nintendo DS", null,
            (0 until count).map { RaAchievement(it, "Award $it", "Deliver every parcel.", 10, "b$it", it, if (it < earned) "2026-11-01 18:00:00" else null, null, numAwarded = 50) },
            numDistinctPlayers = 200,
        )
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    Box(Modifier.fillMaxSize()) {
                        val state = rememberPagerState(initialPage = 2) { pages.size }
                        CompanionPager(pages, state, showClock = true) { p ->
                            if (p == CompanionPage.Achievements) {
                                AchievementsPage(
                                    RaResult.OfGame(progress), LocalWiis.current.systemColor("nds"), {}, {},
                                    Game("sample:nds/s", "sample", "Star Courier", "Star Courier", "s.rom", "nds", 1), facts = facts,
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** The "N more" lines on the page; "0 more" is only the unplaced probes that measure it. */
    private fun moreLines(): List<String> = compose.onAllNodes(hasText(" more", substring = true), useUnmergedTree = true)
        .fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString() }.filter { it != "0 more" }

    private fun below(): Int = moreLines().single().substringBefore(' ').toInt()

    /** Rows passed by 150 px of finger travel taking [millis]. */
    private fun passed(millis: Long): Int {
        val before = below()
        compose.onRoot().performTouchInput { swipe(Offset(150f, 440f), Offset(150f, 290f), millis) }
        compose.waitForIdle()
        return before - below()
    }

    private fun flickCarries(scale: Float) {
        achievements(scale, count = 60, earned = 3)
        val slow = passed(1_500)
        val flick = passed(60)
        assertTrue("at ${scale}x a flick passed $flick rows, the same drag done slowly $slow", flick > slow + 1)
    }

    @Test fun `control - at 1x a flick carries on`() = flickCarries(1f)
    @Test fun `at 13x a flick carries on`() = flickCarries(1.3f)

    @Test fun `at 13x choosing an empty filter leaves its chip under the finger`() {
        achievements(1.3f, count = 12, earned = 0)
        val before = compose.onNodeWithText("Unlocked").fetchSemanticsNode().positionInRoot.y
        compose.onNodeWithText("Unlocked").performClick()
        compose.waitForIdle()
        val after = compose.onNodeWithText("Unlocked").fetchSemanticsNode().positionInRoot.y
        assertEquals("the Unlocked chip's top, before and after tapping it", before, after, 4f)
    }

    @Test fun `at 13x Nothing here is not followed by N more`() {
        achievements(1.3f, count = 12, earned = 0)
        compose.onNodeWithText("Unlocked").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nothing here").assertExists()
        assertEquals("lines under Nothing here", emptyList<String>(), moreLines())
    }
}
