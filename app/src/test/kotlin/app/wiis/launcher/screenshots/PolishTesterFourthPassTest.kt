package app.wiis.launcher.screenshots

import android.app.Application
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.Game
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
import app.wiis.launcher.stats.GameStats
import app.wiis.launcher.stats.History
import app.wiis.launcher.stats.Played
import app.wiis.launcher.stats.SystemStats
import app.wiis.launcher.stats.Week
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tester, fourth pass of production polish round 1: the dated clock over a year of dates and over a range
 * of widths, and the tighter lines on Stats and Achievements. The clock is set by the test: nothing here
 * depends on the day or hour it is run.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class, instrumentedPackages = ["app.wiis.launcher.ui", "app.wiis.launcher.companion"])
class PolishTesterFourthPassTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val localeBefore = Locale.getDefault()
    private val zoneBefore = TimeZone.getDefault()
    /** 2027-01-01 12:00 UTC. */
    private val newYear = 1_798_804_800_000L
    private val day = 86_400_000L

    private var scale by mutableStateOf(1f)
    private var dark by mutableStateOf(false)
    private var h24 by mutableStateOf(false)
    private var width by mutableStateOf(538)
    private var subject by mutableStateOf(0)

    @Before fun fixTheClock() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        SystemClock.setCurrentTimeMillis(newYear)
    }

    @After fun restore() {
        Locale.setDefault(localeBefore)
        TimeZone.setDefault(zoneBefore)
    }

    private fun settle(n: Int = 20) = repeat(n) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }

    private fun set(dated: Boolean, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val d = LocalDensity.current
            val spec = ThemeSpec().let { it.copy(header = it.header.copy(showDate = dated, clock24h = h24)) }.resolve(dark)
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                WiisTheme(spec = spec, fonts = settingsFonts(), feedback = UiFeedback.None) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.width(width.dp).fillMaxHeight().wiisBackground(LocalWiis.current)) { content() }
                    }
                }
            }
        }
        settle()
    }

    private fun texts(): List<SemanticsNode> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        .fetchSemanticsNodes().filter { n -> generateSequence(n.layoutInfo as LayoutInfo?) { it.parentInfo }.all { it.isPlaced } }

    private fun layout(n: SemanticsNode): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
        return out.first()
    }

    private fun text(n: SemanticsNode) = layout(n).layoutInput.text.text

    private fun tabs() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
        .filter { it.boundsInRoot.top < 70 * compose.density.density && it.boundsInRoot.width > 0 }
        .map { it.size.width / compose.density.density }

    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    private var open by mutableStateOf(0)
    private var count by mutableStateOf(4)

    @Composable
    private fun pager() {
        val n = count
        val pages = CompanionPage.entries.take(n)
        key(subject, n) { CompanionPager(pages, rememberPagerState(open) { n }, showClock = true) { } }
    }

    /** A year of days, eight locales, 12 and 24 hour, four pages at 1.15x with the first tab open. */
    @Test fun everyTabIsAFingerWideOnEveryDateOfAYear() {
        scale = 1.15f
        set(dated = true) { pager() }
        val bad = mutableListOf<String>()
        val locales = listOf(Locale.US, Locale("pt", "BR"), Locale("es", "ES"), Locale.FRANCE, Locale("ru", "RU"), Locale.GERMANY, Locale.JAPAN, Locale("fil", "PH"))
        // The clock only goes forward: each case takes the next 365 days.
        var next = newYear
        for (locale in locales) for (hours in listOf(false, true)) {
            Locale.setDefault(locale)
            h24 = hours
            var narrowest = 999f
            val seen = mutableSetOf<String>()
            for (k in 0 until 365) {
                SystemClock.setCurrentTimeMillis(next)
                next += day
                subject++
                settle(2)
                val widths = tabs()
                val clock = texts().map { text(it) }.single { it.contains(":") }
                seen += clock
                narrowest = minOf(narrowest, widths.min())
                if (widths.size != 4 || widths.any { it < 43.6f }) bad += "$locale 24h=$hours '$clock': $widths"
            }
            assertTrue("the date did not change: $seen", seen.size > 300)
            println("$locale 24h=$hours: ${seen.size} dates, narrowest tab $narrowest dp")
        }
        assertTrue("${bad.size} bad, ${bad.take(20)}", bad.isEmpty())
    }

    /**
     * A narrower screen is the same to the tabs as a wider clock: every whole dp from 500 to 580, every
     * size, two to four pages and each open one, so no clock width between dates is left out.
     */
    @Test fun everyTabIsAFingerWideAtEveryWidthAroundTheScreens() {
        set(dated = true) { pager() }
        val bad = mutableListOf<String>()
        var narrowest = 999f
        for (s in listOf(1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f)) for (n in 2..4) for (o in 0 until n) for (w in 500..580) {
            scale = s; count = n; open = o; width = w; subject++
            settle(2)
            val widths = tabs()
            narrowest = minOf(narrowest, widths.min())
            if (widths.size != n || widths.any { it < 43.6f }) bad += "${s}x pages=$n open=$o width=$w: $widths"
        }
        println("narrowest tab over all widths: $narrowest dp")
        assertTrue("${bad.size} bad, ${bad.take(20)}", bad.isEmpty())
    }

    private val min = 60_000L

    private fun gameStats(now: Long): GameStats {
        val played = List(4) { i -> Played("k", "nds", now - (i + 1) * day, now - (i + 1) * day + (20 + 30 * i) * min) }
        return GameStats(3_600_000L * 123, 123, 75 * min, 90 * min, 0, now, Week(listOf(30 * min, 0, 60 * min, 0, 0, 10 * min, 0), 2), History.EMPTY, played)
    }

    private fun systemStats(now: Long): SystemStats {
        val top = listOf("The Legend of the Very Long Courier and the Parcel", "Ấp Ễ Ỗ gjpqy Å", "Garden Days")
            .mapIndexed { i, t -> Game("sample:nds/$t", "sample", t, t, "$t.rom", "nds", 1) to (192L - 60 * i) * min }
        return SystemStats(366 * min, 14, 26, top, Week(listOf(30 * min, 0, 60 * min, 0, 0, 10 * min, 0), 2), History.EMPTY, 118, now)
    }

    private fun achievements() = RaResult.OfGame(
        RaGameProgress(1, "Star Courier", "Nintendo DS", null, List(6) { RaAchievement(it, "Row ${it + 1}", "Deliver a parcel.", 10, "b$it", it, "2026-11-01 18:00:00", null, numAwarded = 100) }, numDistinctPlayers = 200),
    )

    /**
     * Every text placed is whole, and no two text boxes lie on each other by more than the blank leading a tight
     * line leaves over (up to 7 dp of the text's own box, looked at in the pictures: no letter meets another).
     */
    private fun check(what: String, bad: MutableList<String>) {
        val px = compose.density.density
        val shown = texts().filter { it.boundsInRoot.width > 0 && it.boundsInRoot.height > 0 && it.boundsInRoot.left < 538 * px && it.boundsInRoot.right > 0 }
        for (n in shown) {
            val l = layout(n)
            if (n.size.height < l.multiParagraph.height - 1 || l.didOverflowHeight && !l.layoutInput.softWrap) bad += "$what: '${text(n)}' ${n.size} of ${l.multiParagraph.height}"
            if (l.isLineEllipsized(l.lineCount - 1)) println("$what: '${text(n)}' ends with dots")
        }
        for (i in shown.indices) for (j in i + 1 until shown.size) {
            val a = shown[i].boundsInRoot
            val b = shown[j].boundsInRoot
            val x = minOf(a.right, b.right) - maxOf(a.left, b.left)
            val y = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
            if (x > 1 && y > 8 * px) bad += "$what: '${text(shown[i])}' and '${text(shown[j])}' overlap ${x / px} x ${y / px}"
        }
    }

    private fun tighterLines(name: String, page: CompanionPage, content: @Composable () -> Unit) {
        var shown by mutableStateOf(true)
        count = 4
        set(dated = false) {
            key(subject) {
                val pages = listOf(CompanionPage.Details, page)
                if (shown) CompanionPager(pages, rememberPagerState(1) { 2 }, showClock = true) { p -> if (p == page) content() }
            }
        }
        val bad = mutableListOf<String>()
        for (d in listOf(false, true)) for (s in listOf(1f, 1.15f, 1.3f, 1.6f, 2f)) {
            dark = d; scale = s; subject++
            settle()
            val what = "tester4-$name-${s}x-${if (d) "dark" else "light"}"
            shot(what)
            check(what, bad)
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun gameStatsKeepEveryLineWhole() = tighterLines("game-stats", CompanionPage.Stats) { GameStatsPage(gameStats(newYear), Color.Blue) }

    @Test fun consoleStatsKeepEveryLineWhole() = tighterLines("console-stats", CompanionPage.Stats) { SystemStatsPage(systemStats(newYear), "Nintendo DS", Color.Blue) }

    private fun facts(vararg values: String) = listOf(
        PlayFact(PageIcon.Clock, "Total time", values[0]), PlayFact(PageIcon.Play, "Sessions", values[1]), PlayFact(PageIcon.Calendar, "Last played", values[2]),
    )

    @Test fun achievementFactsAndRingKeepEveryLineWhole() = tighterLines("facts", CompanionPage.Achievements) {
        AchievementsPage(achievements(), Color.Blue, {}, {}, facts = facts("123.4 h", "123", "Yesterday"))
    }

    /** Accents above and below, and scripts with marks on both sides, in the facts' 14.3 and 18 dp lines. */
    @Test fun otherScriptsInTheFacts() = tighterLines("scripts", CompanionPage.Achievements) {
        AchievementsPage(achievements(), Color.Blue, {}, {}, facts = facts("ÅÉ gjpqy", "ที่ผู้ปั๊ม", "Ễ ộ Ậ ỵ"))
    }
}
