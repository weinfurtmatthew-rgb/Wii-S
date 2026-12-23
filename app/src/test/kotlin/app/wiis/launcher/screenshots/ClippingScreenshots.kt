package app.wiis.launcher.screenshots

import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import app.wiis.launcher.stats.Week
import app.wiis.launcher.stats.History
import app.wiis.launcher.stats.GameStats
import app.wiis.launcher.companion.GameStatsPage
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import app.wiis.launcher.home.PlacedTile
import app.wiis.launcher.home.ClockFace
import app.wiis.launcher.home.BoardTile
import app.wiis.launcher.home.Board
import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.ra.RaAchievement
import app.wiis.emulator.ra.RaCompletionEntry
import app.wiis.emulator.ra.RaGameProgress
import app.wiis.emulator.ra.RaResult
import app.wiis.launcher.companion.AchievementsPage
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.companion.PageIcon
import app.wiis.launcher.companion.PlayFact
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Nothing cut on the bottom screen at 1x, 1.3x and 2x: the page tabs, the clock and the achievements page. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class ClippingScreenshots {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val three = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements)
    private val four = three + CompanionPage.Quick

    private val progress = RaGameProgress(1, "Star Courier", "Nintendo DS", null, List(12) { i ->
        RaAchievement(i, "Achievement ${i + 1}", "Deliver a parcel in a thunderstorm", 10, "b$i", i, if (i < 6) "2026-11-0${6 - i} 18:00:00" else null, null, numAwarded = 100 - i * 8)
    }, numDistinctPlayers = 200)
    private val facts = listOf(PlayFact(PageIcon.Clock, "Total time", "3.2 h"), PlayFact(PageIcon.Play, "Sessions", "9"), PlayFact(PageIcon.Calendar, "Last played", "Today"))

    private fun show(scale: Float, dark: Boolean, pages: List<CompanionPage>, current: Int, body: @Composable () -> Unit) {
        val theme = ThemeSpec().resolve(dark)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                WiisTheme(spec = theme, fonts = settingsFonts(), feedback = UiFeedback.None) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) {
                        val state = rememberPagerState(current) { pages.size }
                        CompanionPager(pages, state, showClock = true) { p -> if (p == pages[current]) body() }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    private fun layout(node: SemanticsNode): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
        return out.first()
    }

    /** Every letter is there: nothing past the edge, no "…", no word broken over two lines. */
    private fun assertWhole(what: String, node: SemanticsNode) {
        val l = layout(node)
        val text = l.layoutInput.text.text
        for (i in 0 until l.lineCount) {
            assertTrue("$what: '$text' line $i runs past its box", l.getLineRight(i) - l.getLineLeft(i) <= l.size.width + 1)
            assertTrue("$what: '$text' is shortened", !l.isLineEllipsized(i))
            if (i > 0) assertTrue("$what: '$text' breaks inside a word", text[l.getLineStart(i) - 1].isWhitespace() || text[l.getLineStart(i) - 1] == '-')
        }
        assertTrue("$what: '$text' is taller than its box", !l.didOverflowHeight)
        assertTrue("$what: '$text' is clipped by what holds it", node.boundsInRoot.height >= node.size.height - 1 && node.boundsInRoot.width >= node.size.width - 1)
    }

    // Only what is placed: a layout that measures a form to see whether it fits leaves it unplaced.
    private fun nodes(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
        .filter { n -> generateSequence(n.layoutInfo) { it.parentInfo }.all { it.isPlaced } }

    // ---- Page tabs ----

    private fun tabs(scale: Float, dark: Boolean, pages: List<CompanionPage>, current: Int, name: String) {
        show(scale, dark, pages, current) {}
        shot(name)
        val density = compose.density.density
        val labelled = pages.filter { nodes(it.label).isNotEmpty() }
        for (p in pages) {
            val tab = compose.onAllNodes(hasText(p.label) or hasContentDescription(p.label)).fetchSemanticsNodes()
            assertEquals("$name: one tab called ${p.label}", 1, tab.size)
            val box = tab.single().size
            assertTrue("$name: ${p.label} is ${box.width / density} x ${box.height / density} dp (drawn ${tab.single().boundsInRoot})", box.width / density >= 43.9f && box.height / density >= 43.9f)
            nodes(p.label).forEach { assertWhole(name, it) }
        }
        assertTrue("$name: all labels, the open tab's, or none: $labelled", labelled.size == pages.size || labelled.isEmpty() || labelled == listOf(pages[current]))
        val clock = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("a time") { n ->
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.any { Regex("\\d?\\d:\\d\\d.*").matches(it.text) } == true
        }, useUnmergedTree = true).fetchSemanticsNodes().single()
        assertWhole("$name: clock", clock)
    }

    @Test fun tabsThreeOnAchievements() = tabs(1f, false, three, 2, "clip-tabs-achievements-1x")
    @Test fun tabsThreeOnAchievementsDark() = tabs(1f, true, three, 2, "clip-tabs-achievements-1x-dark")
    @Test fun tabsThreeOnDetails() = tabs(1f, false, three, 0, "clip-tabs-details-1x")
    @Test fun tabsFour() = tabs(1f, false, four, 0, "clip-tabs-four-1x")
    @Test fun tabsLarge() = tabs(1.3f, false, three, 2, "clip-tabs-achievements-1.3x")
    @Test fun tabsLargeDark() = tabs(1.3f, true, four, 2, "clip-tabs-four-1.3x-dark")
    @Test fun tabsLargest() = tabs(2f, false, three, 2, "clip-tabs-achievements-2x")
    @Test fun tabsLargestDark() = tabs(2f, true, four, 2, "clip-tabs-four-2x-dark")
    @Test fun tabsLargestStats() = tabs(2f, false, three, 1, "clip-tabs-stats-2x")

    /** Two tabs with short names have room for both labels. */
    @Test fun tabsTwoShowBothLabels() {
        tabs(1f, false, listOf(CompanionPage.Details, CompanionPage.Quick), 0, "clip-tabs-two-1x")
        assertTrue(nodes("Details").isNotEmpty() && nodes("Quick").isNotEmpty())
    }

    // ---- The achievements page ----

    private fun achievements(scale: Float, dark: Boolean, name: String, result: RaResult = RaResult.OfGame(progress), side: List<PlayFact> = facts) {
        show(scale, dark, three, 2) { AchievementsPage(result, LocalWiis.current.systemColor("nds"), {}, {}, facts = side) }
        shot(name)
        // Whole or not at all.
        for (t in listOf("RetroAchievements", "Unlocked of total, by rarity", "All", "In progress", "Finished")) nodes(t).filter { it.boundsInRoot.height > 0 }.forEach { assertWhole(name, it) }
        // A fact's card that isn't wholly in its list is not drawn (the pictures show it); the ones that are have every letter.
        for (t in side.flatMap { listOf(it.label, it.value) }) nodes(t).filter { it.boundsInRoot.height >= it.size.height - 1 }.forEach { assertWhole(name, it) }
    }

    /** One drag up the list, then the picture at rest. */
    private fun dragged(name: String, times: Int = 1) {
        repeat(times) {
            compose.onRoot().performTouchInput { swipe(Offset(width * 0.3f, height * 0.85f), Offset(width * 0.3f, height * 0.45f), 600) }
            settle()
        }
        shot(name)
    }

    @Test fun achievements1x() { achievements(1f, false, "clip-achievements-1x"); assertTrue(nodes("All").isNotEmpty()) }
    @Test fun achievements1xDark() = achievements(1f, true, "clip-achievements-1x-dark")
    @Test fun achievements13x() { achievements(1.3f, false, "clip-achievements-1.3x"); dragged("clip-achievements-1.3x-dragged") }
    @Test fun achievements13xDark() = achievements(1.3f, true, "clip-achievements-1.3x-dark")
    @Test fun achievements2x() {
        achievements(2f, false, "clip-achievements-2x")
        assertTrue("the rows below are counted", compose.onAllNodesWithText(" more", substring = true).fetchSemanticsNodes().isNotEmpty())
        dragged("clip-achievements-2x-dragged", 2)
        dragged("clip-achievements-2x-dragged-more", 3)
        // To the end of the one list: the facts and the ring, which found no room beside it, are its last cards.
        dragged("clip-achievements-2x-end", 14)
        assertWhole("clip-achievements-2x-end", nodes("6 of 12").single())
    }
    /** The page as it opens: one whole achievement over the "N more" line. */
    private fun firstRowWhole(name: String, first: String = "Achievement 1") {
        val row = nodes(first).single()
        val more = compose.onAllNodesWithText(" more", substring = true, useUnmergedTree = true).fetchSemanticsNodes().first()
        // The title, two lines of description under it and the card's own edge: all above the line.
        val description = nodes("Deliver a parcel in a thunderstorm").first()
        assertTrue("$name: '$first' is at ${row.boundsInRoot}, its text ends at ${description.boundsInRoot.bottom}, the line starts at ${more.boundsInRoot.top}",
            row.boundsInRoot.height >= row.size.height - 1 && description.boundsInRoot.bottom + 8 * compose.density.density <= more.boundsInRoot.top)
    }

    @Test fun achievements2xOpensOnARow() { achievements(2f, false, "clip-achievements-2x-first"); firstRowWhole("2x") }

    @Test fun achievements2xDark() { achievements(2f, true, "clip-achievements-2x-dark"); firstRowWhole("2x dark"); dragged("clip-achievements-2x-dark-dragged", 2) }

    @Test fun achievementsConsole2x() {
        val games = RaResult.OfSystem("Nintendo DS", List(8) { RaCompletionEntry(it, "Game number ${it + 1}", null, 18, "Nintendo DS", 12, it, 0, "2026-11-10 10:00:00", highestAwardKind = null) })
        achievements(2f, false, "clip-achievements-console-2x", games, listOf(PlayFact(PageIcon.Clock, "Total time", "6.1 h"), PlayFact(PageIcon.Games, "Games played", "12 of 22"), PlayFact(PageIcon.Calendar, "Last played", "Today")))
        dragged("clip-achievements-console-2x-dragged", 2)
        dragged("clip-achievements-console-2x-end", 12)
    }

    // ---- The Clock widget's AM/PM word ----

    private fun clock(language: java.util.Locale, name: String) {
        val before = java.util.Locale.getDefault()
        java.util.Locale.setDefault(language)
        try {
            val date = java.util.Date()
            val word = java.text.SimpleDateFormat("a", language).format(date)
            compose.mainClock.autoAdvance = false
            compose.setContent {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, 2f)) {
                    WiisTheme(spec = ThemeSpec().resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        Box(Modifier.size(230.dp, 200.dp).wiisBackground(LocalWiis.current)) {
                            ClockFace(PlacedTile(BoardTile(1, Board.CLOCK, size = "2x2"), 0, 0, 2, 2))
                        }
                    }
                }
            }
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
            val node = nodes(word).single()
            // Not assertWhole: the layout read back for a word in a fallback font reports a height overflow it doesn't draw.
            val l = layout(node)
            assertTrue("$name: '$word' needs ${l.multiParagraph.intrinsics.maxIntrinsicWidth} px and has ${node.size.width}", node.size.width >= l.multiParagraph.intrinsics.maxIntrinsicWidth - 1)
            assertTrue("$name: '$word' is squeezed", node.boundsInRoot.width >= node.size.width - 1)
            assertTrue("$name: '$word' ends at ${node.boundsInRoot.right} of ${230 * compose.density.density}", node.boundsInRoot.right <= 230 * compose.density.density)
        } finally {
            java.util.Locale.setDefault(before)
        }
    }

    @Test fun clockWordEnglish2x() = clock(java.util.Locale.US, "clip-clock-en-2x")
    @Test fun clockWordTamil2x() = clock(java.util.Locale("ta", "IN"), "clip-clock-ta-2x")

    // ---- The play-time chart's range menu ----

    private fun rangeMenu(scale: Float, dark: Boolean, name: String) {
        val stats = GameStats(3_600_000L * 20, 9, 3_600_000L, 3_600_000L, 0, 0, Week(listOf(0L, 0, 0, 0, 0, 0, 0), 0), History.EMPTY, emptyList())
        show(scale, dark, three, 1) { GameStatsPage(stats, LocalWiis.current.systemColor("nds")) }
        compose.onNodeWithText("Last 12 weeks").performClick()
        settle()
        shot(name)
        for (option in listOf("This week", "Last 12 months")) assertWhole(name, nodes(option).single())
    }

    @Test fun rangeMenu1x() = rangeMenu(1f, false, "clip-range-1x")
    @Test fun rangeMenu13xDark() = rangeMenu(1.3f, true, "clip-range-1.3x-dark")
    @Test fun rangeMenu2x() = rangeMenu(2f, false, "clip-range-2x")
    @Test fun rangeMenu2xDark() = rangeMenu(2f, true, "clip-range-2x-dark")

    // ---- Stats with nothing recorded ----

    private fun noSessions(scale: Float, name: String, card: Boolean) {
        val stats = GameStats(3_600_000L * 20, 9, 3_600_000L, 3_600_000L, 0, 0, Week(listOf(0L, 0, 0, 0, 0, 0, 0), 0), History.EMPTY, emptyList())
        show(scale, false, three, 1) { GameStatsPage(stats, LocalWiis.current.systemColor("nds")) }
        shot(name)
        assertTrue("$name: the card", nodes("Recent sessions").isNotEmpty() == card)
        if (card) assertWhole(name, nodes("Sessions are counted from Wii-S 0.4.0 on.").single())
    }

    @Test fun noSessions1x() = noSessions(1f, "clip-stats-none-1x", true)
    @Test fun noSessions2x() = noSessions(2f, "clip-stats-none-2x", false)
}
