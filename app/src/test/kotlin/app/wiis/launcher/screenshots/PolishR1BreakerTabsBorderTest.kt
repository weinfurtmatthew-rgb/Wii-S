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
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import java.util.TimeZone

/**
 * Breaker on 0.8.5 polish round 1 (08a2f2c): the bottom tabs with the date shown, at every whole dp from 500 to 580
 * for four pages (every open tab), and for two and three pages, with the glass border at 0, 1, 4 and 8 dp, at 1x,
 * 1.3x and 2x. Each tab must be 44 dp or more, must hold its whole label (or its name when it is icon only), and
 * the label must sit inside its own tab. The clock is fixed in the test: nothing depends on the day it is run.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class, instrumentedPackages = ["app.wiis.launcher.ui", "app.wiis.launcher.companion"])
class PolishR1BreakerTabsBorderTest {
    @get:Rule val compose = createComposeRule()
    private val localeBefore = Locale.getDefault()
    private val zoneBefore = TimeZone.getDefault()
    /** 2027-01-01 12:00 UTC. */
    private val newYear = 1_798_804_800_000L

    private var scale by mutableStateOf(1f)
    private var border by mutableStateOf(1f)
    private var width by mutableStateOf(538)
    private var open by mutableStateOf(0)
    private var count by mutableStateOf(4)

    @Before fun fixTheClock() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Locale.setDefault(Locale.US)
        SystemClock.setCurrentTimeMillis(newYear)
    }

    @After fun restore() {
        Locale.setDefault(localeBefore)
        TimeZone.setDefault(zoneBefore)
    }

    private fun show() = compose.setContent {
        val d = LocalDensity.current
        val base = ThemeSpec().let { it.copy(header = it.header.copy(showDate = true, clock24h = false), glass = it.glass.copy(borderWidth = border)) }
        CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
            WiisTheme(spec = base.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.width(width.dp).fillMaxHeight().wiisBackground(LocalWiis.current)) { pager() }
                }
            }
        }
    }

    @Composable
    private fun pager() {
        val n = count
        val o = open
        key(n, o, width, border, scale) {
            CompanionPager(CompanionPage.entries.take(n), rememberPagerState(o) { n }, showClock = true) { }
        }
    }

    private fun placed(n: SemanticsNode): Boolean = generateSequence(n.layoutInfo as LayoutInfo?) { it.parentInfo }.all { it.isPlaced }

    private fun layout(n: SemanticsNode): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        n.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.first()
    }

    private var tabsSeen = 0
    private var labelsSeen = 0

    private fun check(what: String, bad: MutableList<String>) {
        val px = compose.density.density
        val tabs = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick), useUnmergedTree = true)
            .fetchSemanticsNodes().filter { it.boundsInRoot.top < 60 * px && it.boundsInRoot.width > 0 }
            .sortedBy { it.boundsInRoot.left }
        if (tabs.size != count) { bad += "$what: ${tabs.size} tabs for $count pages"; return }
        val labels = CompanionPage.entries.take(count).map { it.label }
        val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().filter { placed(it) }
        for ((i, tab) in tabs.withIndex()) {
            tabsSeen++
            val r = tab.boundsInRoot
            if (r.width / px < 43.9f || r.height / px < 43.9f) bad += "$what: tab '${labels[i]}' is ${r.width / px} x ${r.height / px} dp"
            val inside = texts.filter { t -> val c = t.boundsInRoot.center; c.x in r.left..r.right && c.y in r.top..r.bottom && layout(t).layoutInput.text.text == labels[i] }
            if (inside.isEmpty()) {
                val named = tab.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
                if (named != labels[i]) bad += "$what: tab ${i + 1} shows no label and is not named '${labels[i]}' (named '$named')"
            }
            for (t in inside) {
                labelsSeen++
                val l = layout(t)
                val b = t.boundsInRoot
                val cut = l.lineCount == 1 && l.size.width < l.multiParagraph.intrinsics.maxIntrinsicWidth - 1
                if (cut || b.left < r.left - 1 || b.right > r.right + 1) bad += "$what: label '${labels[i]}' is ${b.width / px} dp in a ${r.width / px} dp tab (${b.left / px} to ${b.right / px}, tab ${r.left / px} to ${r.right / px}, cut=$cut)"
            }
        }
    }

    private fun settle(what: String, bad: MutableList<String>) {
        compose.waitForIdle()
        check(what, bad)
    }

    @Test fun everyTabKeepsItsFingerAndItsLabelAtEveryBorderScaleAndWidth() {
        show()
        val bad = mutableListOf<String>()
        for (b in listOf(0f, 1f, 4f, 8f)) for (s in listOf(1f, 1.3f, 2f)) {
            border = b; scale = s
            for (n in 2..4) for (o in 0 until n) for (w in 500..580 step if (n == 4) 1 else 7) {
                count = n; open = o; width = w
                settle("border ${b.toInt()} ${s}x ${n} pages open ${o + 1} width ${w}dp", bad)
            }
        }
        println("TABS CHECKED: $tabsSeen tabs, $labelsSeen labels")
        assertTrue("the test looked at no tabs or labels", tabsSeen > 1000 && labelsSeen > 1000)
        assertTrue("${bad.size} faults, first 30:\n${bad.take(30).joinToString("\n")}", bad.isEmpty())
    }
}
