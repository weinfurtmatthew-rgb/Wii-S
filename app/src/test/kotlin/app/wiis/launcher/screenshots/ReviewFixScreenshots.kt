package app.wiis.launcher.screenshots

import android.app.Application
import android.content.Context
import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.ra.RaAchievement
import app.wiis.emulator.ra.RaGameProgress
import app.wiis.emulator.ra.RaResult
import app.wiis.launcher.companion.AchievementsPage
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.companion.GameStatsPage
import app.wiis.launcher.companion.PageIcon
import app.wiis.launcher.companion.PlayFact
import app.wiis.launcher.companion.SystemStatsPage
import app.wiis.launcher.home.Board
import app.wiis.launcher.home.BoardTile
import app.wiis.launcher.home.ClockFace
import app.wiis.launcher.home.PlacedTile
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRow
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.settings.SettingsRowItem
import app.wiis.launcher.settings.controls.SettingChoiceRow
import app.wiis.launcher.settings.controls.SettingFact
import app.wiis.launcher.settings.controls.SettingSlider
import app.wiis.launcher.settings.controls.LocalTouchScreen
import app.wiis.launcher.stats.GameStats
import app.wiis.launcher.stats.History
import app.wiis.launcher.stats.Played
import app.wiis.launcher.stats.SystemStats
import app.wiis.launcher.stats.Week
import app.wiis.launcher.ui.WholeCardsColumn
import app.wiis.launcher.ui.WholeRowsList
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.util.SimpleTimeZone
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The findings of the last review of round 1: text styles, tabs, Stats, Achievements and hidden rows. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class ReviewFixScreenshots {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val facts = listOf(PlayFact(PageIcon.Clock, "Total time", "3.2 h"), PlayFact(PageIcon.Play, "Sessions", "9"), PlayFact(PageIcon.Calendar, "Last played", "Today"))
    private var view: View? = null
    private var input: InputModeManager? = null

    private fun set(scale: Float = 1f, body: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            view = LocalView.current
            input = LocalInputModeManager.current
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                WiisTheme(spec = ThemeSpec().resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { body() }
                }
            }
        }
        settle()
    }

    private fun page(pages: List<CompanionPage>, current: Int, scale: Float = 1f, body: @Composable () -> Unit) = set(scale) {
        val state = rememberPagerState(current) { pages.size }
        CompanionPager(pages, state, showClock = true) { p -> if (p == pages[current]) body() }
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    private fun nodes(text: String, substring: Boolean = false) = compose.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes()
        .filter { n -> generateSequence(n.layoutInfo) { it.parentInfo }.all { it.isPlaced } }

    private fun layout(node: SemanticsNode): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
        return out.first()
    }

    /** Drawn with no letter spacing and the font's own line height, as in 0.8.4. */
    private fun assertBare(vararg texts: String, lineHeight: Boolean = false) {
        for (text in texts) {
            val found = nodes(text)
            assertTrue("no '$text'", found.isNotEmpty())
            for (n in found) {
                val s = layout(n).layoutInput.style
                assertTrue("'$text' letter spacing ${s.letterSpacing}", !s.letterSpacing.isSpecified || s.letterSpacing.value == 0f)
                if (!lineHeight) assertTrue("'$text' line height ${s.lineHeight}", !s.lineHeight.isSpecified)
            }
        }
    }

    // ---- 1: drawn styles ----

    private val progress = RaGameProgress(1, "Star Courier", "Nintendo DS", null, List(12) { i ->
        RaAchievement(i, "Row ${i + 1}", "Deliver a parcel in a thunderstorm", 10, "b$i", i, null, null, numAwarded = 100 - i * 8)
    }, numDistinctPlayers = 200)

    @Test fun achievementsTextsHaveNoLetterSpacing() {
        page(listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements), 2) {
            AchievementsPage(RaResult.OfGame(progress), LocalWiis.current.systemColor("nds"), {}, {}, facts = facts)
        }
        shot("fix-achievements-1x")
        assertBare("Achievements", "RetroAchievements", "Total time", "Sessions", "Last played")
        assertBare("3.2 h", "Today", lineHeight = true)
    }

    @Test fun clockWidgetHasNoLetterSpacing() {
        set { Box(Modifier.size(230.dp, 200.dp)) { ClockFace(PlacedTile(BoardTile(1, Board.CLOCK, size = "2x2"), 0, 0, 2, 2)) } }
        shot("fix-clock-widget")
        val all = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("text") { androidx.compose.ui.semantics.SemanticsProperties.Text in it.config }, useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(all.size >= 2)
        for (n in all) assertTrue(layout(n).layoutInput.style.letterSpacing.let { !it.isSpecified || it.value == 0f })
    }

    // ---- 4: three tabs ----

    private fun threeTabs(pages: List<CompanionPage>, current: Int, name: String) {
        val before = TimeZone.getDefault()
        // The widest hour: "12:00 PM".
        val day = 86_400_000L
        TimeZone.setDefault(SimpleTimeZone((Math.floorMod(day / 2 - System.currentTimeMillis(), day)).toInt(), "noon"))
        try {
            page(pages, current) {}
            shot(name)
            assertEquals(1, nodes("12:0", substring = true).size)
            for (p in pages) nodes(p.label).single().let { n ->
                assertTrue("$name: ${p.label} has ${n.size.width} px", n.size.width >= layout(n).multiParagraph.intrinsics.maxIntrinsicWidth)
            }
        } finally {
            TimeZone.setDefault(before)
        }
    }

    @Test fun threeTabsWithoutStats() = threeTabs(listOf(CompanionPage.Details, CompanionPage.Achievements, CompanionPage.Quick), 1, "fix-tabs-nostats")
    @Test fun threeTabsWithoutStatsOnDetails() = threeTabs(listOf(CompanionPage.Details, CompanionPage.Achievements, CompanionPage.Quick), 0, "fix-tabs-nostats-details")
    @Test fun threeTabsWithoutAchievements() = threeTabs(listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Quick), 1, "fix-tabs-noachievements")
    @Test fun threeTabsWithoutQuick() = threeTabs(listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements), 2, "fix-tabs-noquick")

    // ---- 5: the first view of Achievements at 2x ----

    private val long = progress.copy(achievements = progress.achievements.mapIndexed { i, a ->
        if (i == 0) a.copy(title = "Row 1 with a very long title that goes on and on and on past the end of the row") else a
    })

    private fun firstView(height: Dp?, name: String) {
        page(listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements), 2, 2f) {
            Box(if (height == null) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(height)) {
                AchievementsPage(RaResult.OfGame(long), LocalWiis.current.systemColor("nds"), {}, {})
            }
        }
        shot(name)
    }

    @Test fun aWholeAchievementShowsAt2xWithPlayFactsOff() {
        firstView(null, "fix-achievements-long-2x")
        val row = nodes("Row 1 with", substring = true).single()
        val bottom = nodes("Deliver a parcel", substring = true).first().boundsInRoot
        assertTrue("${row.boundsInRoot} $bottom", row.boundsInRoot.height >= row.size.height - 1 && bottom.height > 0 && bottom.bottom < 468 * compose.density.density)
    }

    /** Too short even with the ring at the end: the first row is drawn, cut, and no "more" line covers it. */
    @Test fun theFirstAchievementIsDrawnCutWhereNoneCanShow() {
        firstView(230.dp, "fix-achievements-cut-2x")
        assertEquals(1, nodes("Row 1 with", substring = true).size)
        assertEquals(0, nodes(" more", substring = true).size)
    }

    // ---- 6, 7, 8: Stats ----

    private val week = Week(listOf(0L, 0, 0, 0, 0, 0, 0), 0)
    private val min = 60_000L

    @Test fun statsFactsKeepApartAt13x() {
        val stats = GameStats(3_600_000L * 20, 123, 3_600_000L, 3_600_000L, 0, 0, week, History.EMPTY, emptyList())
        page(listOf(CompanionPage.Details, CompanionPage.Stats), 1, 1.3f) { GameStatsPage(stats, LocalWiis.current.systemColor("nds")) }
        shot("fix-stats-facts-1.3x")
    }

    /** The approved picture: both top cards 88 dp; with large text they grow and nothing is cut. */
    @Test fun statsTopCardsAreEightyEight() = statsCards(1f)
    @Test fun statsTopCardsGrowAt13x() = statsCards(1.3f)
    @Test fun statsTopCardsStackAt2x() = statsCards(2f)

    private fun statsCards(scale: Float) {
        val stats = GameStats(3_600_000L * 3, 9, 21 * min, 32 * min, 0, 0, week, History.EMPTY, emptyList())
        page(listOf(CompanionPage.Details, CompanionPage.Stats), 1, scale) { GameStatsPage(stats, LocalWiis.current.systemColor("nds")) }
        shot("fix-stats-cards-${scale}x")
        val px = compose.density.density
        // The card's own box: its coordinates are inside its padding, which is the same above and below.
        fun card(text: String, up: Int): androidx.compose.ui.geometry.Rect {
            val info = generateSequence(nodes(text).single().layoutInfo) { it.parentInfo }.elementAt(up)
            val inner = info.coordinates.boundsInRoot()
            val pad = (info.height - inner.height) / 2
            return androidx.compose.ui.geometry.Rect(inner.left, inner.top - pad, inner.right, inner.bottom + pad)
        }
        val lead = card("Played in total", 2)
        val factsCard = card("Time per week", 2)
        println("stats ${scale}x: lead ${lead.height / px}, facts ${factsCard.height / px}, chart starts ${nodes("Last 12 weeks").single().boundsInRoot.top / px}")
        if (scale == 1f) {
            assertEquals(88f, lead.height / px, 0.5f)
            assertEquals(88f, factsCard.height / px, 0.5f)
        }
        for (t in listOf("3.0 h", "Played in total", "Sessions", "Time per session", "Time per week", "21 min", "0 min")) {
            val n = nodes(t).single()
            val card = if (t in listOf("3.0 h", "Played in total")) lead else factsCard
            val l = layout(n)
            // A fact's name may wrap; a value never does.
            val wide = !t.startsWith("Time per") && t != "Sessions"
            assertTrue("$t cut: ${n.size} ${l.multiParagraph.height}", n.size.height >= l.multiParagraph.height - 1 && (!wide || n.size.width >= l.multiParagraph.intrinsics.maxIntrinsicWidth - 1))
            assertTrue("$t outside its card: ${n.boundsInRoot} $card", n.boundsInRoot.top >= card.top && n.boundsInRoot.bottom <= card.bottom)
        }
    }

    /** As the approved picture: a label's line 14.3 dp and a value's 18 dp, so three facts take 145 dp. */
    @Test fun playTimeFactsHaveTheApprovedLineHeights() {
        page(listOf(CompanionPage.Details, CompanionPage.Achievements), 1) {
            AchievementsPage(RaResult.OfGame(RaGameProgress(1, "Star Courier", "Nintendo DS", null, listOf(RaAchievement(1, "Row 1", "Deliver a parcel.", 10, "b", 1, null, null, numAwarded = 1)), numDistinctPlayers = 2)), Color.Blue, {}, {}, facts = facts)
        }
        val px = compose.density.density
        assertEquals(18f, nodes("9").single().layoutInfo.height / px, 0.5f)
        assertEquals(14.3f, nodes("Sessions").single().layoutInfo.height / px, 0.5f)
    }

    @Test fun topGamesTitlesTakeTwoLines() {
        val top = listOf("The Legend of the Very Long Courier and the Parcel", "Puzzle Parade", "Garden Days").mapIndexed { i, t -> app.wiis.emulator.Game("sample:nds/$t", "sample", t, t, "$t.rom", "nds", 1) to (192L - 60 * i) * min }
        page(listOf(CompanionPage.Details, CompanionPage.Stats), 1, 1.3f) {
            SystemStatsPage(SystemStats(366 * min, 4, 6, top, week, History.EMPTY, 18, System.currentTimeMillis()), "Nintendo DS", LocalWiis.current.systemColor("nds"))
        }
        shot("fix-stats-top-1.3x")
        assertEquals(2, layout(nodes("The Legend", substring = true).single()).lineCount)
    }

    @Config(qualifiers = "w538dp-h800dp-port-xhdpi")
    @Test fun aWrappedSessionLengthStaysAtTheEnd() {
        val now = System.currentTimeMillis()
        val played = List(3) { i -> Played("k", "nds", now - (i + 1) * 86_400_000L, now - (i + 1) * 86_400_000L + 20 * min) }
        val stats = GameStats(3_600_000L * 20, 9, 3_600_000L, 3_600_000L, 0, 0, week, History.EMPTY, played)
        page(listOf(CompanionPage.Details, CompanionPage.Stats), 1, 2f) { GameStatsPage(stats, LocalWiis.current.systemColor("nds")) }
        shot("fix-stats-sessions-2x")
        assertTrue("no sessions shown", nodes("20 min").isNotEmpty())
        val title = nodes("Recent sessions").single()
        val card = title.layoutInfo.parentInfo!!.coordinates
        val right = card.localToRoot(Offset(card.size.width.toFloat(), 0f)).x
        for (length in nodes("20 min")) assertTrue("${length.boundsInRoot.right} of $right", right - length.boundsInRoot.right <= 15 * compose.density.density)
    }

    // ---- 9: hidden rows ----

    private var clicks = mutableListOf<Int>()
    private val first = FocusRequester()

    private fun row(i: Int): @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().height(100.dp).then(if (i == 0) Modifier.focusRequester(first) else Modifier).testTag("row$i").clickable { clicks += i }) {
            BasicText("Item $i", style = TextStyle(fontSize = 20.sp))
        }
    }

    /** Whether a screen reader is told the node is on screen. */
    private fun readOut(node: SemanticsNode): Boolean {
        val manager = ApplicationProvider.getApplicationContext<Context>().getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
        val provider = view!!.accessibilityNodeProvider
        return provider.createAccessibilityNodeInfo(node.id)!!.isVisibleToUser
    }

    private fun focusFirst() {
        compose.runOnIdle { input!!.requestInputMode(InputMode.Keyboard); first.requestFocus() }
        settle()
    }

    private fun down() {
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        settle()
    }

    private fun tap(y: Dp) {
        compose.onRoot().performTouchInput { click(Offset(100f, y.toPx())) }
        settle()
    }

    @Test fun aHiddenCardTakesNoTapAndFocusStillReachesIt() {
        set { WholeCardsColumn(Modifier.width(300.dp).height(250.dp), spacing = 0.dp, padding = 0.dp) { repeat(4) { row(it)() } } }
        tap(150.dp)
        assertEquals(listOf(1), clicks)
        tap(225.dp)
        assertEquals("the third row isn't drawn", listOf(1), clicks)
        assertTrue("a row that shows is read out", readOut(nodes("Item 0").single()))
        assertTrue("a hidden one isn't", !readOut(nodes("Item 2").single()))
        focusFirst()
        down()
        down()
        compose.onNodeWithTag("row2").performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
        assertEquals("D-pad down reaches it and presses it", listOf(1, 2), clicks)
        tap(150.dp)
        assertEquals("and now it takes a tap", listOf(1, 2, 2), clicks)
    }

    @Test fun aHiddenListRowTakesNoTapAndCanStillBeDragged() {
        set { WholeRowsList(List(6) { it }, { it }, jump = true, moreText = { "$it more" }, moreStyle = TextStyle(fontSize = 12.sp), modifier = Modifier.width(300.dp).height(250.dp), spacing = 0.dp) { row(it)() } }
        tap(150.dp)
        tap(210.dp)
        assertEquals("the third row isn't drawn", listOf(1), clicks)
        assertTrue("a hidden one isn't read out", !readOut(nodes("Item 2").single()))
        focusFirst()
        down()
        down()
        compose.onNodeWithTag("row2").performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
        assertEquals(listOf(1, 2), clicks)
        // A drag that starts on the hidden row below still scrolls.
        compose.onRoot().performTouchInput { swipe(Offset(100f, 210.dp.toPx()), Offset(100f, 40.dp.toPx()), 300) }
        settle()
        tap(150.dp)
        assertTrue("scrolled past: $clicks", clicks.last() > 2)
    }

    // ---- 2: measured is drawn ----

    @Test fun aFactStaysOnOneLineWhenItJustFits() {
        var width by mutableStateOf(500.dp)
        set { Box(Modifier.width(width)) { SettingFact("A rather long name for a fact", "And its long value") } }
        fun sizes() = listOf("A rather long name for a fact", "And its long value").map { layout(nodes(it).single()) }
        val (name, value) = sizes()
        width = (name.multiParagraph.maxIntrinsicWidth / compose.density.density + value.multiParagraph.maxIntrinsicWidth / compose.density.density + 14f).dp
        settle()
        val a = nodes("A rather long name for a fact").single().boundsInRoot
        val b = nodes("And its long value").single().boundsInRoot
        assertEquals("one line: $a $b", a.center.y, b.center.y, 2f)
    }

    /** A width where the name fits as drawn, and wouldn't have with the letter spacing it was once measured with. */
    @Test fun aSettingsRowKeepsItsValueWhenTheNameJustFits() {
        val title = "A rather long name for one of the settings rows"
        var width by mutableStateOf(520.dp)
        set { Box(Modifier.width(width)) { SettingsRowItem(SettingsRow("x", title, "theme"), "1", false, Modifier) {} } }
        val name = layout(nodes(title).single()).multiParagraph.maxIntrinsicWidth
        // The value has no semantics of its own: it is found by its tag.
        fun value() = compose.onNodeWithTag("rowValue", useUnmergedTree = true).fetchSemanticsNode()
        // 12 dp at each side, the 20 dp icon and 10 dp after it, the name, the value with 8 dp before it, and 3 dp over.
        width = ((name + value().size.width) / compose.density.density + 65f).dp
        settle()
        shot("fix-settings-row-just-fits")
        assertEquals(1, layout(nodes(title).single()).lineCount)
        assertTrue("the value stays", generateSequence(value().layoutInfo) { it.parentInfo }.all { it.isPlaced })
    }

    @Test fun aChoiceRowStaysOnOneLineWhenItJustFits() {
        var width by mutableStateOf(500.dp)
        set { Box(Modifier.width(width)) { SettingChoiceRow("A rather long name for a choice", "And its long value", {}) } }
        fun at(): Pair<Float, Float> = nodes("A rather long name for a choice").single().boundsInRoot.center.y to nodes("And its long value").single().boundsInRoot.center.y
        var narrowest = 0
        for (w in 500 downTo 200) {
            width = w.dp
            settle()
            val (a, b) = at()
            if (kotlin.math.abs(a - b) > 4) break
            narrowest = w
        }
        val name = layout(nodes("A rather long name for a choice").single())
        width = narrowest.dp
        settle()
        val label = nodes("A rather long name for a choice").single().boundsInRoot
        val value = nodes("And its long value").single().boundsInRoot
        // At the narrowest one-line width nothing is left over but the gap: the measure is the drawn text's.
        val left = value.left - label.left - name.multiParagraph.maxIntrinsicWidth
        assertTrue("$left px spare at $narrowest dp", left <= 14 * compose.density.density)
    }

    // ---- "N more" counts achievements only ----

    @Test fun nMoreCountsOnlyTheRowsOfTheFilter() {
        val some = progress.copy(achievements = progress.achievements.mapIndexed { i, a -> if (i < 5) a.copy(dateEarned = "2026-11-01 18:00:00") else a })
        page(listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements), 2, 1.6f) {
            AchievementsPage(RaResult.OfGame(some), LocalWiis.current.systemColor("nds"), {}, {}, facts = facts)
        }
        compose.onAllNodesWithText("Unlocked")[0].performClick()
        settle()
        shot("fix-achievements-filter-1.6x")
        // Rows of the five that lie whole on the page, and the number said to be below.
        val line = nodes(" more", substring = true).single { layout(it).layoutInput.text.text != "0 more" }
        // Rows of the five that lie above the line: with the number on it, all five and no card.
        val whole = (1..5).count { i -> nodes("Row $i").any { it.boundsInRoot.height > 0 && it.boundsInRoot.bottom <= line.boundsInRoot.top } }
        val more = layout(line).layoutInput.text.text
        assertEquals("$whole whole, then $more", 5, whole + more.substringBefore(' ').toInt())
    }

    // ---- The clock gives way to the tabs ----

    private fun dated(scale: Float, locale: java.util.Locale, name: String) {
        val before = java.util.Locale.getDefault()
        java.util.Locale.setDefault(locale)
        try {
            val spec = ThemeSpec().let { it.copy(header = it.header.copy(showDate = true)) }
            compose.mainClock.autoAdvance = false
            compose.setContent {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                    WiisTheme(spec = spec, fonts = settingsFonts(), feedback = UiFeedback.None) {
                        Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) {
                            val pages = CompanionPage.entries
                            CompanionPager(pages, rememberPagerState { pages.size }, showClock = true) { }
                        }
                    }
                }
            }
            settle()
            shot(name)
        } finally {
            java.util.Locale.setDefault(before)
        }
    }

    @Test fun datedTabs1x() = dated(1f, java.util.Locale.US, "fix-tabs-date-1x")
    @Test fun datedTabs16x() = dated(1.6f, java.util.Locale.US, "fix-tabs-date-1.6x")
    @Test fun datedTabs2x() = dated(2f, java.util.Locale.US, "fix-tabs-date-2x")
    @Test fun datedTabs16xPortuguese() = dated(1.6f, java.util.Locale("pt", "BR"), "fix-tabs-date-1.6x-pt")

    // ---- Motion Off: a fling lands at once ----

    /** The rows below, as the line under the list says; 0 where it is blank. */
    private fun below(): Int = nodes(" more", substring = true).map { layout(it).layoutInput.text.text }.filter { it != "0 more" }.singleOrNull()?.substringBefore(' ')?.toInt() ?: 0

    private fun positions(): List<Pair<String, Float>> = nodes("Row ", substring = true).map { layout(it).layoutInput.text.text to it.positionInRoot.y }

    /** 75 dp up in 60 ms from the lower part of the page, without waiting for what follows. */
    private fun flick() {
        compose.onRoot().performTouchInput { swipe(Offset(300f, 430.dp.toPx()), Offset(300f, 355.dp.toPx()), 60) }
    }

    /** Where the rows were after each frame following a release. */
    private fun frames(): List<List<Pair<String, Float>>> = List(30) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        positions()
    }

    /** The topmost row is whole, at the top of the list: no part of one above it shows. */
    private fun assertOnAWholeRow(what: String) {
        val top = nodes("Row ", substring = true).filter { it.boundsInRoot.height > 0 }.minByOrNull { it.positionInRoot.y } ?: return
        assertTrue("$what: ${top.boundsInRoot} of ${top.size}", top.boundsInRoot.height >= top.size.height - 1)
    }

    private fun flickWithMotionOff(scale: Float) {
        var motion by mutableStateOf(MotionLevel.Normal)
        val many = progress.copy(achievements = List(60) { i ->
            RaAchievement(i, "Row ${i + 1}", "Deliver a parcel.", 10, "b$i", i, null, null, numAwarded = 100)
        })
        var subject by mutableStateOf(many)
        set(scale) {
            CompositionLocalProvider(LocalSettingsMotion provides motion) {
                val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements)
                CompanionPager(pages, rememberPagerState(2) { 3 }, showClock = true) { p ->
                    if (p == CompanionPage.Achievements) AchievementsPage(RaResult.OfGame(subject), Color.Red, {}, {}, facts = facts)
                }
            }
        }
        fun passed(): Int {
            val before = below()
            flick()
            settle()
            return before - below()
        }
        val normal = passed()
        motion = MotionLevel.Off
        // Another game: the list from the top again.
        subject = many.copy(id = 2)
        settle()
        val start = below()
        flick()
        val after = frames()
        val off = start - below()
        shot("fix-motion-off-flick-$scale")
        assertTrue("at ${scale}x a flick passed $off rows with Motion Off, $normal with Normal", off > 2 && kotlin.math.abs(off - normal) <= 2)
        // At once: it is there with the first frame and stays.
        assertEquals("no frame in between", 1, after.distinct().size)
        assertOnAWholeRow("after a flick")
        // On to the end: it stops at the last row.
        repeat(30) { flick(); settle() }
        assertEquals(0, below())
        // The last row, or past it the side cards where those are the end of the list.
        assertTrue("${positions()}", nodes("Row 60").size == 1 || nodes("unlocked").isNotEmpty())
        assertOnAWholeRow("at the end")
        val end = positions()
        flick()
        settle()
        assertEquals("no further", end, positions())
        // And back: it stops at the top.
        repeat(30) {
            compose.onRoot().performTouchInput { swipe(Offset(300f, 330.dp.toPx()), Offset(300f, 440.dp.toPx()), 60) }
            settle()
        }
        assertEquals(1, nodes("Row 1").size)
    }

    @Test fun motionOffFlickAt1x() = flickWithMotionOff(1f)
    @Test fun motionOffFlickAt2x() = flickWithMotionOff(2f)

    /** A fling from near the end stops at the last row, on a whole row, in no more than the one layout the end needs. */
    @Test fun motionOffStopsAtTheLastRow() {
        set { WholeRowsList(List(12) { it }, { it }, jump = true, moreText = { "$it more" }, moreStyle = TextStyle(fontSize = 12.sp), modifier = Modifier.width(300.dp).height(300.dp), spacing = 0.dp) { row(it)() } }
        compose.onRoot().performTouchInput { swipe(Offset(100f, 180.dp.toPx()), Offset(100f, 20.dp.toPx()), 30) }
        val seen = List(30) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            nodes("Item 11").map { it.positionInRoot.y }
        }
        assertEquals("rows of 100 dp in 300: the last two rest at the top", 100.dp.value * compose.density.density, seen.last().single(), 1f)
        assertTrue("${seen.distinct()}", seen.distinct().size <= 2)
    }

    /** A slider is the one control in a row that drags sideways: hidden, it mustn't. */
    @Test fun aHiddenSliderTakesNoDrag() {
        var values by mutableStateOf(listOf(0.5f, 0.5f))
        set {
            CompositionLocalProvider(LocalTouchScreen provides true) {
                WholeCardsColumn(Modifier.width(500.dp).height(90.dp), spacing = 0.dp, padding = 0.dp) {
                    values.forEachIndexed { i, v ->
                        Box(Modifier.fillMaxWidth().height(60.dp)) { SettingSlider("Level $i", v, { new -> values = values.toMutableList().also { it[i] = new } }, "${(v * 100).toInt()}%") }
                    }
                }
            }
        }
        fun drag(y: Dp) {
            compose.onRoot().performTouchInput { swipe(Offset(150.dp.toPx(), y.toPx()), Offset(420.dp.toPx(), y.toPx()), 200) }
            settle()
        }
        drag(80.dp)
        assertEquals("the second row isn't drawn", listOf(0.5f, 0.5f), values)
        drag(24.dp)
        assertTrue("the one that shows drags: $values", values[0] > 0.5f && values[1] == 0.5f)
    }

    /** Every short and long drag with a flick on it, both ways: a row at the top, never back where it started. */
    @Test fun motionOffNeverSwallowsAFlick() {
        val state = LazyListState()
        set { WholeRowsList(List(20) { it }, { it }, jump = true, moreText = { "$it more" }, moreStyle = TextStyle(fontSize = 12.sp), modifier = Modifier.width(300.dp).height(300.dp), state = state, spacing = 6.dp) { row(it)() } }
        fun flick(dp: Int, millis: Long) {
            compose.onRoot().performTouchInput { swipe(Offset(100f, 200.dp.toPx()), Offset(100f, (200 - dp).dp.toPx()), millis) }
            settle()
        }
        /** The row at the top, which must be exactly there. */
        fun top(what: String): Int {
            assertEquals("$what: on a row", 0, state.firstVisibleItemScrollOffset)
            return state.firstVisibleItemIndex
        }
        // Rows of 100 in 300: the last two rest at the top at the end.
        val last = 18
        for (dp in listOf(30, 40, 60, 90, 150)) for (millis in listOf(50L, 90L, 150L)) {
            var at = top("start")
            var steps = 0
            while (at < last) {
                flick(dp, millis)
                val now = top("$dp dp in $millis ms from $at")
                assertTrue("$dp dp in $millis ms stayed at $at (now $now)", now > at)
                at = now
                assertTrue(++steps < 30)
            }
            flick(dp, millis)
            assertEquals("no further than the end", last, top("at the end"))
            while (at > 0) {
                flick(-dp, millis)
                val now = top("back $dp dp in $millis ms from $at")
                assertTrue("back $dp dp in $millis ms stayed at $at (now $now)", now < at)
                at = now
            }
            flick(-dp, millis)
            assertEquals(0, top("at the top"))
        }
        // A drag one way with a flick back the other way returns, and goes no further.
        flick(150, 90)
        val from = top("from")
        compose.onRoot().performTouchInput {
            down(Offset(100f, 200.dp.toPx()))
            repeat(10) { moveBy(Offset(0f, -8.dp.toPx()), 100) }
            repeat(3) { moveBy(Offset(0f, 10.dp.toPx()), 16) }
            up()
        }
        settle()
        assertTrue("drag on, flick back from $from: ${state.firstVisibleItemIndex}", top("flick back") >= from)
    }

    /** What is hidden is decided by the list as it is now, not as it was when the row first appeared. */
    @Test fun aRowHiddenByAShorterListTakesNoTapAndIsNotDrawn() {
        var height by mutableStateOf(300.dp)
        set { WholeRowsList(List(6) { it }, { it }, jump = true, moreText = { "$it more" }, moreStyle = TextStyle(fontSize = 12.sp), modifier = Modifier.width(300.dp).height(height), spacing = 0.dp) { Box(Modifier.background(Color.Red)) { row(it)() } } }
        // Inside the second row, clear of its words.
        fun red(): Boolean {
            val file = File.createTempFile("rows", ".png")
            compose.onRoot().captureRoboImage(file.path)
            val px = compose.density.density
            val pixel = android.graphics.BitmapFactory.decodeFile(file.path).getPixel((280 * px).toInt(), (150 * px).toInt())
            file.delete()
            return pixel == android.graphics.Color.RED
        }
        assertTrue("the second row is drawn", red())
        tap(150.dp)
        height = 220.dp
        settle()
        shot("fix-rows-shorter")
        assertTrue("the second row no longer fits, so it is not drawn", !red())
        tap(150.dp)
        assertEquals("the second row no longer fits", listOf(1), clicks)
        height = 300.dp
        settle()
        assertTrue("and is drawn again", red())
        tap(150.dp)
        assertEquals("and fits again", listOf(1, 1), clicks)
    }
}

