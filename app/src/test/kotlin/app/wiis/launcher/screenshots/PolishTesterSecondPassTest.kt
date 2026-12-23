package app.wiis.launcher.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.Game
import app.wiis.emulator.ra.RaAchievement
import app.wiis.emulator.ra.RaCompletionEntry
import app.wiis.emulator.ra.RaGameProgress
import app.wiis.emulator.ra.RaResult
import app.wiis.launcher.companion.AchievementsPage
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.companion.GameStatsPage
import app.wiis.launcher.companion.PageIcon
import app.wiis.launcher.companion.PlayFact
import app.wiis.launcher.companion.SystemStatsPage
import app.wiis.launcher.stats.GameStats
import app.wiis.launcher.stats.History
import app.wiis.launcher.stats.Played
import app.wiis.launcher.stats.SystemStats
import app.wiis.launcher.stats.Week
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.launcher.ui.WholeCardsColumn
import app.wiis.launcher.ui.WholeRowsList
import app.wiis.system.AppEntry
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tester, second pass of production polish round 1: every font size Android offers, long press, sideways swipes. */
@OptIn(ExperimentalFoundationApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class PolishTesterSecondPassTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements, CompanionPage.Quick)
    private var pager: PagerState? = null
    private val scales = listOf(1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f)

    private val images = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap? = null
        override suspend fun remote(url: String, sizePx: Int): Bitmap =
            Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFF0000.toInt()) }
    }

    private fun settle() = repeat(12) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }

    private fun show(scale: () -> Float, theme: () -> ThemeSpec = { ThemeSpec() }, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale()), LocalImageSource provides images) {
                WiisTheme(spec = theme().resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { content() }
                }
            }
        }
        settle()
    }

    private fun placed(n: SemanticsNode) = generateSequence(n.layoutInfo as LayoutInfo?) { it.parentInfo }.all { it.isPlaced }

    private fun texts(): List<SemanticsNode> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        .fetchSemanticsNodes().filter { placed(it) }

    private fun layout(n: SemanticsNode): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
        return out.first()
    }

    private fun text(n: SemanticsNode) = layout(n).layoutInput.text.text

    private fun pixels(name: String? = null): IntArray {
        val file = if (name != null) File(outDir, "$name.png") else File.createTempFile("tester", ".png")
        compose.onRoot().captureRoboImage(file.path)
        val b = android.graphics.BitmapFactory.decodeFile(file.path)
        if (name == null) file.delete()
        return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    }

    // ---- Achievements never open with no row in view ----

    private data class Case(val kind: String, val facts: Boolean, val ring: Boolean, val scale: Float)

    private val longDescription = "Deliver every parcel in every town without a single late one, then go all the way back to the post office"
    private val longTitle = "A very long achievement title that goes on and on past the end of any row"

    private fun result(kind: String): RaResult = when (kind) {
        "console" -> RaResult.OfSystem(
            "Super Nintendo Entertainment System",
            List(9) { RaCompletionEntry(it, "Number $it: $longTitle", "/Images/1.png", 3, "Super Nintendo Entertainment System", 40, it, 0, "2026-11-10 10:00:00", highestAwardKind = if (it == 0) "mastered" else null) },
        )
        else -> RaGameProgress(
            1, "The Legend of the Very Long Courier and the Lost Parcel of the North", "Nintendo DS", null,
            List(12) { RaAchievement(it, "$it $longTitle", longDescription, 10, "b$it", it, "2026-11-01 10:00:00", null, numAwarded = 100 - it) },
            numDistinctPlayers = if (kind == "noplayers") 0 else 200,
        ).let { RaResult.OfGame(it) }
    }

    @Test fun everyFontSizeOpensAchievementsWithARowInView() {
        val cases = scales.flatMap { s -> listOf("game", "noplayers", "console").flatMap { k -> listOf(true, false).flatMap { f -> listOf(true, false).map { r -> Case(k, f, r, s) } } } }
        var case by mutableStateOf(cases.first())
        val facts = listOf(
            PlayFact(PageIcon.Clock, "Total time", "1234.5 h"), PlayFact(PageIcon.Play, "Sessions", "1234"), PlayFact(PageIcon.Calendar, "Last played", "22 September"),
        )
        show({ case.scale }, { ThemeSpec().let { it.copy(companion = it.companion.copy(achievementsRing = case.ring)) } }) {
            key(case) {
                val state = rememberPagerState(2) { pages.size }
                CompanionPager(pages, state, showClock = true) { p ->
                    if (p == CompanionPage.Achievements) AchievementsPage(result(case.kind), Color.Blue, {}, {}, facts = if (case.facts) facts else emptyList())
                }
            }
        }
        val bad = mutableListOf<String>()
        for (c in cases) {
            case = c
            settle()
            val shown = c.kind == "console" && c.scale == 2f && c.ring && c.facts
            val name = if ((c.kind == "game" && !c.facts && c.ring && c.scale > 1.4f) || shown) "tester2-ach-${c.kind}-${c.scale}-facts${c.facts}" else null
            // A whole 40 dp badge (80 px a side here, its corners rounded) is in the picture.
            val red = pixels(name).count { it == 0xFFFF0000.toInt() }
            if (red < 5_800) bad += "$c: $red badge pixels"
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    // ---- Stats at the font sizes between 1.3x and 2x ----

    private fun cut() = texts().filter { n ->
        val l = layout(n)
        n.boundsInRoot.height > 0 && (
            (l.layoutInput.overflow == TextOverflow.Ellipsis && l.isLineEllipsized(l.lineCount - 1)) ||
                (!l.layoutInput.softWrap && l.multiParagraph.intrinsics.maxIntrinsicWidth > n.size.width + 1) ||
                l.getLineEnd(l.lineCount - 1, visibleEnd = true) < text(n).trimEnd().length
            )
    }.map { text(it) }

    @Test fun statsCutNothingAtAnyFontSize() {
        val min = 60_000L
        val now = System.currentTimeMillis()
        val week = Week(listOf(30 * min, 0, 45 * min, 0, 90 * min, 0, 15 * min), 2)
        val history = History(List(12) { it * 40 * min }, List(12) { it }, List(12) { 2 }, List(12) { it * 90 * min })
        val played = List(6) { i -> Played("k", "nds", now - (i + 1) * 86_400_000L, now - (i + 1) * 86_400_000L + 1234L * 60 * min) }
        val top = listOf("Puzzle Parade", "Garden Days", "Star Courier").mapIndexed { i, t -> Game("sample:nds/$t", "sample", t, t, "$t.rom", "nds", 1) to (192L - 60 * i) * min }
        var case by mutableStateOf(true to 1f)
        show({ case.second }) {
            key(case) {
                val state = rememberPagerState(1) { pages.size }
                CompanionPager(pages, state, showClock = true) { p ->
                    if (p != CompanionPage.Stats) return@CompanionPager
                    if (case.first) GameStatsPage(GameStats(1234L * 60 * min + 30 * min, 1234, 60 * min, 1234 * 60 * min, now, now, week, history, played), Color.Blue)
                    else SystemStatsPage(SystemStats(1234L * 60 * min, 4, 6, top, week, history, 18, now), "Nintendo DS", Color.Blue)
                }
            }
        }
        val bad = mutableListOf<String>()
        for (game in listOf(true, false)) for (s in scales) {
            case = game to s
            settle()
            pixels("tester2-stats-${if (game) "game" else "console"}-$s")
            val c = cut()
            if (c.isNotEmpty()) bad += "${if (game) "game" else "console"} $s: $c"
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    // ---- Hidden rows: no long press ----

    private fun row(i: Int, clicks: MutableList<String>): @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().height(100.dp).combinedClickable(onLongClick = { clicks += "long $i" }) { clicks += "tap $i" }) {
            BasicText("Item $i", style = TextStyle(fontSize = 20.sp))
        }
    }

    private fun longPress(y: Dp) {
        compose.onRoot().performTouchInput { longClick(Offset(100f, y.toPx()), 1_500) }
        settle()
    }

    @Test fun aHiddenCardTakesNoLongPress() {
        val clicks = mutableListOf<String>()
        show({ 1f }) { WholeCardsColumn(Modifier.width(300.dp).height(250.dp), spacing = 0.dp, padding = 0.dp) { repeat(4) { row(it, clicks)() } } }
        longPress(150.dp)
        longPress(225.dp)
        assertEquals(listOf("long 1"), clicks)
    }

    @Test fun aHiddenListRowTakesNoLongPress() {
        val clicks = mutableListOf<String>()
        show({ 1f }) {
            WholeRowsList(List(6) { it }, { it }, jump = true, moreText = { "$it more" }, moreStyle = TextStyle(fontSize = 12.sp), modifier = Modifier.width(300.dp).height(250.dp), spacing = 0.dp) { row(it, clicks)() }
        }
        longPress(150.dp)
        longPress(225.dp)
        assertEquals(listOf("long 1"), clicks)
    }

    // ---- Plan check 15: a sideways swipe on the list changes page, wherever on the list it starts ----

    private fun swipeAt(y: Dp): Int {
        compose.onRoot().performTouchInput { swipe(Offset(40f, y.toPx()), Offset(width * 0.75f, y.toPx()), 200) }
        settle()
        return pager!!.currentPage
    }

    private fun achievementsAt1x() {
        val progress = RaGameProgress(
            1, "Star Courier", "Nintendo DS", null,
            List(12) { RaAchievement(it, "Row ${it + 1}", "Deliver a parcel in a thunderstorm", 10, "b$it", it, null, null, numAwarded = 100 - it) },
            numDistinctPlayers = 200,
        )
        show({ 1f }) {
            val state = rememberPagerState(2) { pages.size }
            pager = state
            CompanionPager(pages, state, showClock = true) { p ->
                if (p == CompanionPage.Achievements) AchievementsPage(RaResult.OfGame(progress), Color.Blue, {}, {})
            }
        }
    }

    @Test fun aSwipeOnARowChangesPage() {
        achievementsAt1x()
        assertEquals(1, swipeAt(290.dp))
    }

    @Test fun aSwipeUnderTheMoreLineChangesPage() {
        achievementsAt1x()
        pixels("tester2-ach-swipe-strip")
        // Below "10 more": blank to the eye, the third row's place.
        assertEquals("a sideways swipe in the blank strip under the list", 1, swipeAt(440.dp))
    }
}
