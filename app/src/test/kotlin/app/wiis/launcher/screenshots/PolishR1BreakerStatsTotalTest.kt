package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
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
import app.wiis.launcher.companion.GameStatsPage
import app.wiis.launcher.companion.hours
import app.wiis.launcher.stats.GameStats
import app.wiis.launcher.stats.History
import app.wiis.launcher.stats.Played
import app.wiis.launcher.stats.Week
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Breaker on 0.8.5 polish round 1 (08a2f2c): the big Stats total (one line, never wrapped) from a minute to
 * a million hours, at 1x, 1.3x, 1.6x and 2x, on the Stats page at 500, 538 and 580 dp and with the border at 1 and 8 dp.
 * The total must stay one whole line inside the page; the label under it must not be pushed over.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class PolishR1BreakerStatsTotalTest {
    @get:Rule val compose = createComposeRule()

    private var total by mutableStateOf(0L)
    private var scale by mutableStateOf(1f)
    private var border by mutableStateOf(1f)
    private var width by mutableStateOf(538)

    private fun show() = compose.setContent {
        val d = LocalDensity.current
        val spec = ThemeSpec().let { it.copy(glass = it.glass.copy(borderWidth = border)) }.resolve(false)
        CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
            WiisTheme(spec = spec, fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) {
                    key(total) { Box(Modifier.width(width.dp).fillMaxHeight()) { GameStatsPage(stats(total), Color.Blue) } }
                }
            }
        }
    }

    private fun placed(n: SemanticsNode): Boolean = generateSequence(n.layoutInfo as LayoutInfo?) { it.parentInfo }.all { it.isPlaced }

    private fun layout(n: SemanticsNode): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        n.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.first()
    }

    @Test fun theTotalStaysOneWholeLine() {
        show()
        val bad = mutableListOf<String>()
        var seen = 0
        val min = 60_000L
        val totals = listOf(1 * min, 59 * min, 60 * min, 123 * 60 * min + 24 * min, 9_999L * 60 * min, 99_999L * 60 * min, 1_000_000L * 60 * min)
        for (b in listOf(1f, 8f)) for (s in listOf(0.85f, 1f, 1.3f, 1.6f, 2f)) for (w in listOf(500, 538, 580)) for (t in totals) {
            border = b; scale = s; width = w; total = t
            compose.waitForIdle()
            val px = compose.density.density
            val what = "border ${b.toInt()} ${s}x ${w}dp total ${t / min} min"
            val all = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().filter { placed(it) }
            val big = all.filter { layout(it).layoutInput.text.text == hours(t) }
            if (big.isEmpty()) { bad += "$what: the total '${hours(t)}' is not on the page"; continue }
            val n = big.maxBy { it.boundsInRoot.height }
            seen++
            val l = layout(n)
            val cut = l.size.width < l.multiParagraph.intrinsics.maxIntrinsicWidth - 1
            if (l.lineCount != 1 || cut) bad += "$what: '${l.layoutInput.text.text}' is ${l.lineCount} lines, cut=$cut, box ${n.boundsInRoot.width / px} dp, wants ${l.multiParagraph.intrinsics.maxIntrinsicWidth / px} dp"
            if (n.boundsInRoot.right > w * px + 1) bad += "$what: total runs past the ${w} dp screen at ${n.boundsInRoot.right / px} dp"
            val label = all.singleOrNull { layout(it).layoutInput.text.text == "Played in total" }
            if (label != null) {
                val a = n.boundsInRoot
                val c = label.boundsInRoot
                val y = minOf(a.bottom, c.bottom) - maxOf(a.top, c.top)
                if (y > 1 * px && a.left < c.right && c.left < a.right && n.positionInRoot.y + n.layoutInfo.height > label.positionInRoot.y + 1 * px) bad += "$what: total box lies over its label by ${y / px} dp"
            }
        }
        assertTrue("the test looked at only $seen totals", seen == 2 * 5 * 3 * 7)
        assertTrue("${bad.size} faults, first 30:\n${bad.take(30).joinToString("\n")}", bad.isEmpty())
    }

    private fun stats(total: Long): GameStats {
        val min = 60_000L
        val now = 1_798_804_800_000L
        val played = List(4) { i -> Played("k", "nds", now - (i + 1) * 86_400_000L, now - (i + 1) * 86_400_000L + (20 + 30 * i) * min) }
        return GameStats(total, 123, 75 * min, 90 * min, 0, now, Week(listOf(30 * min, 0, 60 * min, 0, 0, 10 * min, 0), 2), History.EMPTY, played)
    }
}
