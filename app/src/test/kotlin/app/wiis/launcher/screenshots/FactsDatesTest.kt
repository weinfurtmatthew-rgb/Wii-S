package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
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
import app.wiis.launcher.companion.FactsCard
import app.wiis.launcher.companion.PageIcon
import app.wiis.launcher.companion.PlayFact
import app.wiis.launcher.ui.regionalDate
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The play-time facts with every date of a year as "Last played": no line over another, nothing cut. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class FactsDatesTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private var scale by mutableStateOf(1f)
    private var last by mutableStateOf("Today")

    private fun show() = compose.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
            WiisTheme(spec = ThemeSpec().resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) {
                    // The column the Achievements page gives it.
                    Box(Modifier.width(150.dp).fillMaxHeight()) {
                        FactsCard(listOf(PlayFact(PageIcon.Clock, "Total time", "3.2 h"), PlayFact(PageIcon.Play, "Sessions", "9"), PlayFact(PageIcon.Calendar, "Last played", last)))
                    }
                }
            }
        }
    }

    private fun texts(): List<SemanticsNode> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()

    private fun layout(n: SemanticsNode): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        n.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.first()
    }

    private fun check(what: String, bad: MutableList<String>) {
        val px = compose.density.density
        val nodes = texts()
        val shown = nodes.map { layout(it).layoutInput.text.text }
        for ((label, value) in listOf("Total time" to "3.2 h", "Sessions" to "9", "Last played" to last)) {
            if (label in shown && value !in shown) bad += "$what: '$label' is shown without '$value'"
            if (value !in shown || label !in shown) bad += "$what: '$label' or '$value' left out"
        }
        var boxBottom = 0f
        var inkBottom = 0f
        for (n in nodes) {
            val l = layout(n)
            val text = l.layoutInput.text.text
            // The line's box (lineBox: shorter than one line's text, which sits in its middle) and the text's own.
            val top = n.positionInRoot.y
            val boxTop = top + (l.size.height - n.layoutInfo.height) / 2f
            if (l.lineCount > 1 && l.size.height > n.layoutInfo.height + 1) bad += "$what: '$text' has ${l.lineCount} lines in ${n.layoutInfo.height} px"
            if (boxTop < boxBottom - 1) bad += "$what: '$text' lies over the line above, by ${boxBottom - boxTop}"
            if (top < inkBottom - 4 * px * maxOf(1f, scale)) bad += "$what: '$text' is drawn over the text above"
            boxBottom = boxTop + n.layoutInfo.height
            inkBottom = top + l.size.height
            val narrow = l.lineCount == 1 && l.size.width < l.multiParagraph.intrinsics.maxIntrinsicWidth - 1
            if (narrow || l.size.height < l.multiParagraph.height - 1) bad += "$what: '$text' is cut"
            // Wrapped between words only (Thai has none to see).
            if (!what.startsWith("th")) (0 until l.lineCount - 1).forEach { line ->
                val end = l.getLineEnd(line)
                if (!text[end - 1].isWhitespace() && !text[end].isWhitespace()) bad += "$what: '$text' is broken inside a word"
            }
        }
        val card = nodes.first().layoutInfo.parentInfo!!.parentInfo!!.parentInfo!!.coordinates.boundsInRoot()
        if (boxBottom > card.bottom + 1) bad += "$what: under the card, $boxBottom of ${card.bottom}"
    }

    @Test fun everyDateOfAYear() {
        show()
        val bad = mutableListOf<String>()
        // 1 January 2026, noon UTC.
        val first = 1_767_268_800_000L
        for (locale in listOf(Locale.US, Locale.UK, Locale.FRANCE, Locale("es", "ES"), Locale.GERMANY, Locale("pt", "BR"), Locale("th", "TH"))) {
            // The words for a recent day are English in every locale.
            val dates = listOf("Today", "Yesterday", "6 days ago", "Never") + (0 until 365).map { regionalDate("yMMMd", first + it * 86_400_000L, locale) }.distinct()
            for (s in listOf(0.85f, 1f, 1.15f, 1.3f, 1.6f, 2f)) {
                scale = s
                for (date in dates) {
                    last = date
                    compose.waitForIdle()
                    check("$locale ${s}x '$date'", bad)
                }
            }
        }
        assertTrue("${bad.size} bad: ${bad.take(20)}", bad.isEmpty())
    }

    @Test fun picturesAtTheDatesThatLayOverTheirLabel() {
        show()
        for ((date, name) in listOf("Dec 20, 2026" to "dec-20", "Aug 20, 2026" to "aug-20", "Yesterday" to "yesterday")) for (s in listOf(1f, 1.3f, 2f)) {
            last = date
            scale = s
            compose.waitForIdle()
            compose.onRoot().captureRoboImage(File(outDir, "fix-facts-date-$name-${s}x.png").path)
        }
    }
}
