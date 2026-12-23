package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.util.Locale
import java.util.SimpleTimeZone
import java.util.TimeZone
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tester, third pass of production polish round 1: swipes, flicks, Motion Off, the header and the dated clock. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class PolishTesterThirdPassTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val three = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements)
    private var pager: PagerState? = null

    private var scale by mutableStateOf(1f)
    private var motion by mutableStateOf(MotionLevel.Normal)
    private var subject by mutableStateOf(0)

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(2) }

    private fun set(theme: () -> ThemeSpec = { ThemeSpec() }, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale), LocalSettingsMotion provides motion) {
                WiisTheme(spec = theme().resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { content() }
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

    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    private fun game(count: Int, id: Int = 1) = RaResult.OfGame(
        RaGameProgress(
            id, "Star Courier", "Nintendo DS", null,
            List(count) { RaAchievement(it, "Row ${it + 1}", "Deliver a parcel.", 10, "b$it", it, null, null, numAwarded = 100) },
            numDistinctPlayers = 200,
        ),
    )

    private fun console(count: Int) = RaResult.OfSystem("Nintendo DS", List(count) { RaCompletionEntry(it, "Row ${it + 1}", null, 3, "Nintendo DS", 12, it, 0, "2026-11-10 10:00:00", highestAwardKind = null) })

    private fun achievements(result: () -> RaResult) = set {
        key(subject) {
            val state = rememberPagerState(2) { 3 }
            pager = state
            CompanionPager(three, state, showClock = true) { p -> if (p == CompanionPage.Achievements) AchievementsPage(result(), Color.Blue, {}, {}) }
        }
    }

    private fun below() = texts().map { text(it) }.filter { it.endsWith(" more") && it != "0 more" }.singleOrNull()?.substringBefore(' ')?.toInt() ?: 0

    private fun swipeBy(fromX: Float, fromY: Float, dx: Float, dy: Float, millis: Long = 200) {
        compose.onRoot().performTouchInput { swipe(Offset(fromX.dp.toPx(), fromY.dp.toPx()), Offset((fromX + dx).dp.toPx(), (fromY + dy).dp.toPx()), millis) }
        settle()
    }

    // ---- A sideways swipe changes page wherever on the list it starts; a tap under it does nothing ----

    @Test fun swipesOverTheWholeListChangePageAtEverySize() {
        achievements { game(12) }
        val bad = mutableListOf<String>()
        for (s in listOf(1f, 1.3f, 1.6f, 2f)) for (y in 260..450 step 10) {
            scale = s
            subject++
            settle()
            swipeBy(20f, y.toFloat(), 340f, 2f)
            if (pager!!.currentPage != 1) bad += "${s}x y=$y right: page ${pager!!.currentPage}"
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun aTapWhereNothingIsDrawnChangesNothing() {
        achievements { game(12) }
        val start = below()
        for (y in listOf(420f, 440f, 455f)) compose.onRoot().performTouchInput { click(Offset(100.dp.toPx(), y.dp.toPx())) }
        settle()
        assertTrue(below() == start && pager!!.currentPage == 2)
    }

    // ---- Flicks carry, and every release rests on a row's top ----

    /** How far under the list's top the first row title is; the same for every rest on a row. */
    private fun offsets(): Float? {
        val list = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.boundsInRoot.width > 0 && it.boundsInRoot.left >= 0 && it.boundsInRoot.left < 538 }.maxBy { it.boundsInRoot.height }
        val first = texts().filter { text(it).startsWith("Row ") && it.positionInRoot.y >= list.boundsInRoot.top - 1 }.minByOrNull { it.positionInRoot.y } ?: return null
        return first.positionInRoot.y - list.boundsInRoot.top
    }

    private fun flicks(name: String, result: () -> RaResult) {
        achievements(result)
        val bad = mutableListOf<String>()
        for (s in listOf(1f, 1.5f, 1.8f, 2f)) {
            scale = s
            subject++
            settle()
            val rests = mutableListOf<Float>()
            fun rest() {
                // Only once the header and chips are gone is a row the top item.
                if (below() in 1..30) offsets()?.let { rests += it }
            }
            val start = below()
            swipeBy(150f, 440f, 0f, -90f, 60)
            swipeBy(150f, 440f, 0f, -90f, 60)
            val flicked = start - below()
            if (flicked < 3) bad += "${s}x: two flicks passed $flicked rows"
            rest()
            // Slow, moderate and fast releases, each a different length.
            for ((dy, ms) in listOf(30f to 800L, 45f to 100L, 70f to 150L, 55f to 90L, 100f to 600L, 25f to 400L)) {
                val before = below()
                swipeBy(150f, 440f, 0f, -dy, ms)
                if (below() == before && ms < 200) bad += "${s}x: a $dy dp release in $ms ms moved nothing"
                rest()
            }
            val spread = if (rests.size < 2) 0f else rests.max() - rests.min()
            if (spread > 3f) bad += "${s}x: rows rest at ${rests.distinct()}"
            shot("tester3-flick-$name-$s")
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun gameFlicksCarryAndSettle() = flicks("game") { game(40) }
    @Test fun consoleFlicksCarryAndSettle() = flicks("console") { console(40) }

    // ---- Motion Off: a flick lands about where it would with Motion Normal ----

    @Test fun motionOffLandsAsFarAsNormal() {
        achievements { game(80) }
        val bad = mutableListOf<String>()
        val report = mutableListOf<String>()
        for (s in listOf(1f, 1.5f, 2f)) for ((dy, ms) in listOf(30f to 60L, 60f to 90L, 75f to 60L, 140f to 50L, 180f to 40L)) {
            fun passed(level: MotionLevel): Int {
                scale = s
                motion = level
                subject++
                settle()
                // Past the header first, so both start on a row.
                swipeBy(150f, 440f, 0f, -200f, 1500)
                swipeBy(150f, 440f, 0f, -200f, 1500)
                val before = below()
                swipeBy(150f, 440f, 0f, -dy, ms)
                return before - below()
            }
            val normal = passed(MotionLevel.Normal)
            val off = passed(MotionLevel.Off)
            val line = "${s}x ${(dy * 1000 / ms).toInt()} dp/s: Normal $normal, Off $off"
            report += line
            // Within two rows, or a fifth of a long throw.
            if (kotlin.math.abs(off - normal) > maxOf(2, normal / 5)) bad += line
        }
        println(report.joinToString("\n"))
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    // ---- The header keeps its shape whatever the filter shows ----

    @Test fun theHeaderIsTheSameUnderEveryFilter() {
        var console by mutableStateOf(false)
        achievements { if (console) console(6) else game(6) }
        val bad = mutableListOf<String>()
        for (c in listOf(false, true)) for (s in listOf(1f, 1.3f, 1.5f, 1.8f, 2f)) {
            console = c
            scale = s
            subject++
            settle()
            val filters = if (c) listOf("All", "Finished", "In progress", "All") else listOf("All", "Unlocked", "Locked", "All")
            fun chip(f: String) = texts().filter { text(it) == f && it.boundsInRoot.left < 370 * compose.density.density && it.boundsInRoot.top > 70 * compose.density.density }.minBy { it.boundsInRoot.top }.boundsInRoot
            fun chips() = filters.map { f -> chip(f).top }
            val start = chips()
            for (f in filters) {
                val at = chip(f).center
                compose.onRoot().performTouchInput { click(at) }
                settle()
                if (chips() != start) bad += "${if (c) "console" else "game"} ${s}x, $f: chips moved $start to ${chips()}"
                if (texts().any { text(it) == "Nothing here" } && texts().any { text(it).endsWith(" more") && text(it) != "0 more" }) bad += "${s}x $f: N more under Nothing here"
            }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    // ---- The dated clock gives way to the tabs ----

    @Test fun datedClockLeavesEveryTabAFingersWidth() {
        val localeBefore = Locale.getDefault()
        val zoneBefore = TimeZone.getDefault()
        val day = 86_400_000L
        TimeZone.setDefault(SimpleTimeZone((day / 2 - System.currentTimeMillis() % day).toInt(), "noon"))
        try {
            var count by mutableStateOf(4)
            var h24 by mutableStateOf(false)
            var locale by mutableStateOf(Locale.US)
            set({ ThemeSpec().let { it.copy(header = it.header.copy(showDate = true, clock24h = h24)) } }) {
                val n = count
                key(subject, n) {
                    val pages = CompanionPage.entries.take(n)
                    CompanionPager(pages, rememberPagerState { pages.size }, showClock = true) { }
                }
            }
            val bad = mutableListOf<String>()
            val shown = mutableListOf<String>()
            for (l in listOf(Locale.US, Locale.GERMANY, Locale("pt", "BR"), Locale.JAPAN, Locale("fil", "PH"), Locale("es", "ES"), Locale.FRANCE, Locale("ru", "RU"))) for (h in listOf(false, true))
                for (n in 2..4) for (s in listOf(1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f)) {
                    Locale.setDefault(l)
                    locale = l
                    h24 = h
                    count = n
                    scale = s
                    subject++
                    settle()
                    val name = "$l 24h=$h pages=$n ${s}x"
                    val px = compose.density.density
                    val tabs = compose.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.OnClick)).fetchSemanticsNodes()
                        .filter { it.boundsInRoot.top < 70 * px && it.boundsInRoot.width > 0 }
                    if (tabs.size != n) bad += "$name: ${tabs.size} tabs"
                    tabs.filter { it.size.width < 44 * px - 1 }.forEach { bad += "$name: a tab is ${it.size.width / px} dp" }
                    val clock = texts().single { text(it).contains(if (h) "12:" else "12:") }
                    val clockLayout = layout(clock)
                    if (clock.size.width < clockLayout.multiParagraph.intrinsics.maxIntrinsicWidth - 1 || clock.boundsInRoot.right > 538 * px) bad += "$name: clock cut, '${text(clock)}'"
                    for (t in texts().filter { n2 -> CompanionPage.entries.any { it.label == text(n2) } }) {
                        if (t.size.width < layout(t).multiParagraph.intrinsics.maxIntrinsicWidth - 1) bad += "$name: label ${text(t)} cut"
                    }
                    if (s == 1f && !text(clock).contains("2026")) bad += "$name: 1x lost the full date, '${text(clock)}'"
                    shown += "$name: ${text(clock)}"
                    if (l == Locale.US && !h && n == 4) shot("tester3-clock-$s")
                }
            println(shown.filter { " 24h=false pages=4" in it }.joinToString("\n"))
            assertTrue(bad.joinToString("\n"), bad.isEmpty())
        } finally {
            Locale.setDefault(localeBefore)
            TimeZone.setDefault(zoneBefore)
        }
    }

    /** The same over ten dates: how wide a long date is depends on its digits. */
    @Test fun datedClockOverTenDaysInPortuguese() {
        val localeBefore = Locale.getDefault()
        val zoneBefore = TimeZone.getDefault()
        val day = 86_400_000L
        Locale.setDefault(Locale("pt", "BR"))
        try {
            set({ ThemeSpec().let { it.copy(header = it.header.copy(showDate = true)) } }) {
                key(subject) {
                    val pages = CompanionPage.entries
                    CompanionPager(pages, rememberPagerState { pages.size }, showClock = true) { }
                }
            }
            val bad = mutableListOf<String>()
            scale = 1.15f
            for (k in 0..9) {
                TimeZone.setDefault(SimpleTimeZone((day / 2 - System.currentTimeMillis() % day + k * day).toInt(), "noon$k"))
                subject++
                settle()
                val px = compose.density.density
                val widths = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
                    .filter { it.boundsInRoot.top < 70 * px && it.boundsInRoot.width > 0 }.map { it.size.width / px }
                val clock = texts().map { text(it) }.single { it.contains("12:00") }
                println("day $k: '$clock' tabs $widths")
                if (widths.any { it < 44 - 0.5f }) bad += "'$clock': tabs $widths"
                if (k == 0) shot("tester3-clock-pt-1.15x")
            }
            assertTrue(bad.joinToString("\n"), bad.isEmpty())
        } finally {
            Locale.setDefault(localeBefore)
            TimeZone.setDefault(zoneBefore)
        }
    }
}
