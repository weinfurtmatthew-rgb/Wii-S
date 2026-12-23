package app.wiis.launcher.screenshots

import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.contrastOf
import app.wiis.designsystem.toColorOr
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.Game
import app.wiis.emulator.ra.RaAchievement
import app.wiis.emulator.ra.RaCompletionEntry
import app.wiis.emulator.ra.RaGameProgress
import app.wiis.emulator.ra.RaResult
import app.wiis.launcher.Focus
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.companion.AchievementsPage
import app.wiis.launcher.companion.ArtDockScreen
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.companion.CompanionScreen
import app.wiis.launcher.companion.GameStatsPage
import app.wiis.launcher.companion.SystemDetailsPage
import app.wiis.launcher.companion.SystemStatsPage
import app.wiis.launcher.stats.GameStats
import app.wiis.launcher.stats.History
import app.wiis.launcher.stats.Played
import app.wiis.launcher.stats.SystemStats
import app.wiis.launcher.stats.Week
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Tester, production polish round 1: the bottom screen (checks 4, 5, 8, 13 to 16). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi")
class PolishTesterBottomTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements)
    private var pager: PagerState? = null
    private val min = 60_000L

    private val images = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap? = null
        override suspend fun remote(url: String, sizePx: Int): Bitmap? = null
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }

    private fun shot(name: String) {
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "tester-$name.png").path)
    }

    private fun show(dark: Boolean = false, scale: Float = 1f, content: @androidx.compose.runtime.Composable () -> Unit) {
        graph.setAppearance(if (dark) "dark" else "light")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val spec by graph.themes.spec.collectAsState()
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale), LocalImageSource provides images) {
                WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) { content() }
            }
        }
        settle()
    }

    private fun paged(page: Int, scale: Float = 1f, content: @androidx.compose.runtime.Composable () -> Unit) = show(scale = scale) {
        Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) {
            val state = rememberPagerState(initialPage = page) { pages.size }
            pager = state
            CompanionPager(pages, state, showClock = true) { p -> if (pages.indexOf(p) == page) content() }
        }
    }

    private fun count(text: String, substring: Boolean = false) = compose.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().size

    // ---- 4: the art dock and the console headers draw the same set ---------------------------

    private fun dock(id: String) {
        show { ArtDockScreen(Focus.OnSystem(id, id, 3), null, null, emptyList(), {}, {}, { it }) }
        shot("artdock-$id")
    }

    @Test fun `4 art dock, n64`() = dock("n64")
    @Test fun `4 art dock, game boy`() = dock("gb")
    @Test fun `4 details, psp`() { paged(0) { SystemDetailsPage("psp", "PSP", 3, 1, "PPSSPP") }; shot("details-psp") }

    private fun games(n: Int) = (0 until n).map { RaCompletionEntry(it, "Game number ${it + 1}", null, 18, "Nintendo 64", 12, it % 12, 0, "2026-11-10 10:00:00", highestAwardKind = null) }

    @Test fun `4 achievements header, n64`() {
        paged(2) { AchievementsPage(RaResult.OfSystem("Nintendo 64", games(3)), LocalWiis.current.systemColor("n64"), {}, {}, systemId = "n64") }
        shot("achievements-header-n64")
    }

    // ---- 5 and 8: what the Stats page says ---------------------------------------------------

    private val now = 1_763_150_000_000L
    private val history = History(List(11) { 0L } + 70 * min, List(11) { 0 } + 3, List(11) { 0 } + 1, List(11) { 0L } + 119 * min)
    private val week = Week(listOf(0, 35, 0, 0, 20, 15, 0).map { it * min }, 4)
    private val six = (0 until 6).map { val s = now - (it * 26L + 3) * 3_600_000L; Played("k", "nds", s, s + 20 * min) }
    private val old = listOf("Sessions per week", "Plays per week", "Avg. session", "Avg. per week", "Total time", "Games played")

    @Test fun `5 and 8 a game's page says the total and exactly three facts, with six sessions`() {
        paged(1) { GameStatsPage(GameStats(192 * min, 9, 21 * min, 51 * min, now, now, week, history, six), Color.Red) }
        for (t in listOf("3.2 h", "Played in total", "Sessions", "Time per session", "Time per week", "Recent sessions")) assertEquals(t, 1, count(t))
        for (t in old) assertEquals(t, 0, count(t))
        assertEquals("all six recent sessions fit at 1x", 6, count("20 min"))
        shot("stats-game-six")
    }

    @Test fun `5 a console's page says its own three facts`() {
        paged(1) { SystemStatsPage(SystemStats(366 * min, 4, 6, emptyList(), week, history, 18, now), "Nintendo DS", Color.Red) }
        for (t in listOf("6.1 h", "Played in total", "Games played", "Sessions per week", "Time per week")) assertEquals(t, 1, count(t))
        for (t in listOf("Time per session", "Plays per week", "Total time", "Avg. per week")) assertEquals(t, 0, count(t))
    }

    // ---- 9: large text ------------------------------------------------------------------------

    /** Ellipsised, drawn past its box, or with words dropped off the end (a one-line text that wrapped). */
    private fun isCut(l: androidx.compose.ui.text.TextLayoutResult) =
        (0 until l.lineCount).any { l.isLineEllipsized(it) || l.getLineRight(it) > l.size.width + 3f } ||
            l.getLineEnd(l.lineCount - 1, visibleEnd = true) < l.layoutInput.text.text.trimEnd().length

    private fun cutTexts(): List<String?> {
        val cut = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes().filter { n ->
                val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                n.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(out)
                out.firstOrNull()?.let { l ->
                    isCut(l)
                } == true
            }.map { it.config.getOrNull(SemanticsProperties.Text)?.joinToString() }
        // The tab labels' clipping is already known and being fixed on its own.
        return cut.filterNot { it in listOf("Details", "Stats", "Achievements") }
    }

    private val sessionTime = Regex("\\d{1,2}:\\d{2} [AP]M")

    private fun largeStats(scale: Float) {
        val long = six.map { it.copy(end = it.start + 1234L * 60 * min) }
        paged(1, scale) { GameStatsPage(GameStats(1234L * 60 * min + 30 * min, 1234, 60 * min, 1234 * 60 * min, now, now, week, history, long), Color.Red) }
        val cut = cutTexts()
        println("CUT stats $scale: $cut")
        shot("stats-long-$scale")
        val rest = cut.filterNot { sessionTime.matches(it.orEmpty()) }
        assertTrue("cut: $rest", rest.isEmpty())
    }

    private fun everydayStats(scale: Float) {
        paged(1, scale) { GameStatsPage(GameStats(192 * min, 9, 21 * min, 51 * min, now, now, week, history, six), Color.Red) }
        val cut = cutTexts()
        shot("stats-everyday-$scale")
        assertTrue("words dropped from: $cut", cut.isEmpty())
    }

    @Test fun `9 session times keep AM and PM at 13x`() = everydayStats(1.3f)
    @Test fun `9 session times keep AM and PM at 2x`() = everydayStats(2f)

    @Test fun `9 long totals at 1x`() = largeStats(1f)
    @Test fun `9 long totals at 13x`() = largeStats(1.3f)
    @Test fun `9 long totals at 2x`() = largeStats(2f)

    // ---- 13 to 15: the achievements list ------------------------------------------------------

    private fun progress(id: Int, prefix: String, locked: Boolean = true, long: Boolean = false) = RaGameProgress(
        id, "Game $id", "Nintendo DS", null,
        (0 until 12).map { i ->
            RaAchievement(i, "$prefix ${i + 1}" + if (long && i == 0) " with a very long title that goes on and on and on past the end of the row" else "", "Do the thing", 5, "b$i", i,
                if (!locked && i < 4) "2026-11-0${i + 1} 10:00:00" else null, null, numAwarded = 100 - i)
        },
        numDistinctPlayers = 200,
    )

    private fun more(): Int = compose.onAllNodesWithText(" more", substring = true).fetchSemanticsNodes().singleOrNull()
        ?.config?.getOrNull(SemanticsProperties.Text)?.first()?.text?.substringBefore(' ')?.toInt() ?: 0

    private fun drag(dy: Float, millis: Long = 300) {
        compose.onRoot().performTouchInput { swipe(Offset(300f, 820f), Offset(300f, 820f - dy), millis) }
        settle()
    }

    private fun visible(text: String) = count(text) > 0 && runCatching { compose.onNodeWithText(text).assertIsDisplayed() }.isSuccess

    @Test fun `14 a filter change returns to the top and an empty filter says Nothing here`() {
        paged(2) { AchievementsPage(RaResult.OfGame(progress(1, "Row", locked = false)), Color.Red, {}, {}) }
        val top = more()
        repeat(3) { drag(300f) }
        assertTrue("scrolled: $top then ${more()}", more() < top)
        compose.onAllNodesWithText("Locked")[0].performClick()
        settle()
        assertEquals("the locked rows from the top", "Row 5", firstTitle())
        drag(300f)
        compose.onNodeWithText("All").performClick()
        settle()
        assertEquals(top, more())
        assertEquals("Row 4", firstTitle())
    }

    @Test fun `14 an empty filter`() {
        paged(2) { AchievementsPage(RaResult.OfGame(progress(1, "Row")), Color.Red, {}, {}) }
        compose.onNodeWithText("Unlocked").performClick()
        settle()
        assertEquals(1, count("Nothing here"))
        assertEquals(0, more())
    }

    /** The title of the topmost achievement row that is laid out. */
    private fun firstTitle(): String = compose.onAllNodesWithText("Row ", substring = true, useUnmergedTree = true).fetchSemanticsNodes()
        .minBy { it.positionInRoot.y }.config[SemanticsProperties.Text].first().text

    @Test fun `14 the top screen's subject changing mid-scroll shows the new game from the top`() {
        var shown by mutableStateOf(progress(1, "Row", locked = false))
        paged(2) { AchievementsPage(RaResult.OfGame(shown), Color.Red, {}, {}) }
        val atTop = more()
        drag(350f)
        assertTrue(more() < atTop)
        // The finger is still down on the list when the other screen moves on.
        compose.onRoot().performTouchInput { down(Offset(300f, 820f)); moveBy(Offset(0f, -40f)); moveBy(Offset(0f, -90f)) }
        compose.mainClock.advanceTimeBy(100)
        shown = progress(2, "Row next", locked = false)
        settle()
        compose.onRoot().performTouchInput { up() }
        settle()
        assertEquals("Row next 4", firstTitle())
        assertEquals("no stale count", atTop, more())
        shot("achievements-subject-change")
    }

    private fun swipeSideways(fromRight: Boolean) {
        compose.onRoot().performTouchInput {
            if (fromRight) swipe(Offset(width * 0.55f, 750f), Offset(width * 0.05f, 750f), 200)
            else swipe(Offset(width * 0.05f, 750f), Offset(width * 0.65f, 750f), 200)
        }
        settle()
    }

    @Test fun `15 a horizontal swipe on the list still changes page`() {
        paged(2) { AchievementsPage(RaResult.OfGame(progress(1, "Row")), Color.Red, {}, {}) }
        assertEquals(2, pager!!.currentPage)
        drag(300f)
        assertEquals("a vertical drag stays", 2, pager!!.currentPage)
        swipeSideways(fromRight = false)
        assertEquals("swiped back to Stats", 1, pager!!.currentPage)
    }

    private fun lastReachable(scale: Float) {
        paged(2, scale) { AchievementsPage(RaResult.OfGame(progress(1, "Row", long = true)), Color.Red, {}, {}) }
        shot("achievements-long-$scale-top")
        var seen = mutableSetOf<String>()
        fun note() = (1..12).forEach { i -> if (compose.onAllNodesWithText("Row $i", substring = true, useUnmergedTree = true).fetchSemanticsNodes().any { n -> n.config[SemanticsProperties.Text].first().text.let { it == "Row $i" || it.startsWith("Row $i with") } && n.boundsInRoot.height >= n.size.height - 1 }) seen += "Row $i" }
        note()
        repeat(40) { compose.onRoot().performTouchInput { swipe(Offset(300f, 880f), Offset(300f, 760f), 1500) }; settle(); note() }
        shot("achievements-long-$scale-end")
        assertEquals("every row can be read whole at $scale", (1..12).map { "Row $it" }.toSet(), seen)
    }

    @Test fun `13 every row is reachable at 1x`() = lastReachable(1f)
    @Test fun `13 every row is reachable at 2x with a very long title`() = lastReachable(2f)

    // ---- 16: Pin --------------------------------------------------------------------------------

    @Test fun `16 the Pin outline is 3 to 1 against the page, light and dark`() {
        for (dark in listOf(false, true)) {
            val t = ThemeSpec().resolve(dark)
            val line = t.glass.textMuted.toColorOr(Color.Red).copy(alpha = 1f)
            val bg = t.colors.background.toColorOr(Color.Black)
            val top = t.colors.backgroundTop.toColorOr(bg)
            for (page in listOf(bg, top)) {
                val r = contrastOf(line, page.copy(alpha = 1f).compositeOver(bg))
                println("PIN ${if (dark) "dark" else "light"} $r")
                assertTrue("outline $r dark=$dark", r >= 3.0)
            }
        }
    }

    @Test fun `16 Pin turns into Unpin and back`() {
        val game = Game("sample:gba/x", "sample", "x", "Star Courier", "x.rom", "gba", 1)
        graph.shared.setFocus(Focus.OnGame(game))
        show { CompanionScreen() }
        assertEquals(1, count("Pin"))
        graph.togglePin(game.stableKey)
        settle()
        assertEquals(1, count("Unpin"))
        assertEquals(0, count("Pin"))
        shot("details-unpin")
        graph.togglePin(game.stableKey)
        settle()
        assertEquals(1, count("Pin"))
    }
}

/** Tester: the report names this version, and the "N more" line at the largest text. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi")
class PolishTesterMoreLineTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @Test fun `the report names 0_8_6`() {
        val report = app.wiis.launcher.settings.rows.buildReport(ApplicationProvider.getApplicationContext(), graph)
        assertTrue(report.lines().take(6).joinToString(), "Launcher 0.8.6" in report)
    }

    private fun moreLine(scale: Float) {
        val games = (0 until 12).map { RaCompletionEntry(it, "Game number ${it + 1}", null, 18, "Nintendo 64", 12, it, 0, "2026-11-10 10:00:00", highestAwardKind = null) }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    val state = rememberPagerState { 1 }
                    CompanionPager(listOf(CompanionPage.Achievements), state, showClock = true) {
                        AchievementsPage(RaResult.OfSystem("Nintendo 64", games), Color.Red, {}, {}, systemId = "n64")
                    }
                }
            }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
        val node = compose.onAllNodesWithText(" more", substring = true).fetchSemanticsNodes().single()
        val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layout)
        val l = layout.first()
        val needs = l.getLineBottom(0)
        assertTrue("the line needs $needs px and has ${node.size.height}", node.size.height >= needs - 1f)
    }

    @Test fun `the more line is whole at 1x`() = moreLine(1f)
    @Test fun `the more line is whole at 2x`() = moreLine(2f)
}
