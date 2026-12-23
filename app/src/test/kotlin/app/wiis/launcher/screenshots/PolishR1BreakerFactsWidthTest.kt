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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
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
import app.wiis.emulator.ra.RaGameProgress
import app.wiis.emulator.ra.RaResult
import app.wiis.launcher.companion.AchievementsPage
import app.wiis.launcher.companion.PageIcon
import app.wiis.launcher.companion.PlayFact
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Breaker on 0.8.5 polish round 1 (08a2f2c): the facts card, the header and the ring on Achievements, at every
 * whole dp from 500 to 580, with the glass border at 0, 1, 4 and 8 dp, at 1x, 1.3x and 2x. Values are fixed.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class PolishR1BreakerFactsWidthTest {
    @get:Rule val compose = createComposeRule()

    private var width by mutableStateOf(538)
    private var scale by mutableStateOf(1f)
    private var border by mutableStateOf(1f)
    private var facts by mutableStateOf(FACT_SETS[0])
    private var earned by mutableStateOf(3)

    private fun show() = compose.setContent {
        val d = LocalDensity.current
        val spec = ThemeSpec().let { it.copy(glass = it.glass.copy(borderWidth = border)) }.resolve(false)
        CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
            WiisTheme(spec = spec, fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) {
                    Box(Modifier.width(width.dp).fillMaxHeight()) {
                        AchievementsPage(achievements(earned), Color.Blue, {}, {}, facts = facts)
                    }
                }
            }
        }
    }

    private fun texts(): List<SemanticsNode> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        .fetchSemanticsNodes().filter { n -> generateSequence(n.layoutInfo as androidx.compose.ui.layout.LayoutInfo?) { it.parentInfo }.all { it.isPlaced } }

    private fun layout(n: SemanticsNode): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        n.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.first()
    }

    private class Box2(val text: String, val r: Rect)

    private var textsSeen = 0

    private fun check(what: String, bad: MutableList<String>, left: MutableList<String>) {
        val px = compose.density.density
        val nodes = texts().filter { it.boundsInRoot.width > 0 && it.boundsInRoot.height > 0 }
        val boxes = mutableListOf<Box2>()
        val factText = facts.flatMap { listOf(it.label, it.value) }.toSet()
        for (n in nodes) {
            textsSeen++
            val l = layout(n)
            val t = l.layoutInput.text.text
            val b = n.boundsInRoot
            if (b.left < -1 || b.right > width * px + 1) bad += "$what: '$t' runs out of the ${width} dp screen (${b.left / px}..${b.right / px} dp)"
            if (l.lineCount == 1 && l.size.width < l.multiParagraph.intrinsics.maxIntrinsicWidth - 1) bad += "$what: '$t' is cut (${l.size.width / px} of ${l.multiParagraph.intrinsics.maxIntrinsicWidth / px} dp)"
            if (t in factText && l.isLineEllipsized(l.lineCount - 1)) bad += "$what: '$t' is cut with dots"
            if (t.endsWith("%") && (l.lineCount > 1 || b.width > 100 * px + 1)) bad += "$what: ring '$t' is ${l.lineCount} lines, ${b.width / px} dp wide (ring is 100 dp)"
            if (l.lineCount > 1 && l.size.height > n.layoutInfo.height + 1) bad += "$what: '$t' has ${l.lineCount} lines in a ${n.layoutInfo.height} px box"
            // The box a text is laid out in (lineBox centres one line in its height; a wrapped text keeps its own).
            val top = n.positionInRoot.y + (l.size.height - n.layoutInfo.height) / 2f
            boxes += Box2(t, Rect(b.left, top, b.right, top + n.layoutInfo.height))
            if (!t.contains(' ') && l.lineCount > 1) continue
            if (l.lineCount > 1) (0 until l.lineCount - 1).forEach { line ->
                val end = l.getLineEnd(line)
                if (end in 1 until t.length && !t[end - 1].isWhitespace() && !t[end].isWhitespace()) bad += "$what: '$t' is broken inside a word"
            }
        }
        // The list's rows under its own scroll are placed even where the list clips them, so only the facts, the header and the ring are compared.
        val watched = boxes.filter { it.text in factText || it.text == "RetroAchievements" || it.text == "Star Courier" || it.text.endsWith("%") }
        for (i in watched.indices) for (j in i + 1 until watched.size) {
            val a = watched[i].r
            val c = watched[j].r
            val x = minOf(a.right, c.right) - maxOf(a.left, c.left)
            val y = minOf(a.bottom, c.bottom) - maxOf(a.top, c.top)
            if (x > px && y > px) bad += "$what: '${watched[i].text}' and '${watched[j].text}' overlap by ${x / px} x ${y / px} dp"
        }
        factText.filter { t -> boxes.none { it.text == t } }.forEach { left += "$what: '$it' left out" }
    }

    @Test fun factsRingAndTitleAtEveryWidthBorderAndScale() {
        show()
        val bad = mutableListOf<String>()
        val left = mutableListOf<String>()
        for (b in listOf(0f, 1f, 4f, 8f)) for (s in listOf(0.85f, 1f, 1.3f, 2f)) for (w in 500..580) {
            border = b; scale = s; width = w; facts = FACT_SETS[w % FACT_SETS.size]; earned = w % 7
            compose.waitForIdle()
            check("border ${b.toInt()} ${s}x ${w}dp", bad, left)
        }
        println("FACTS CHECKED: $textsSeen texts")
        assertTrue("the test looked at no facts", textsSeen > 5000)
        println("LEFT OUT (${left.size}): ${left.take(40).joinToString("\n")}")
        assertTrue("${bad.size} faults, first 25:\n${bad.take(25).joinToString("\n")}", bad.isEmpty())
    }


    /**
     * A "Last played" that reads Yesterday (or Today) beside the 150 dp facts column: when the card is there and the label
     * is shown, the value must be too, at every font size a person might pick.
     */
    @Test fun aLastPlayedValueIsNotDroppedWhileItsLabelStays() {
        show()
        val bad = mutableListOf<String>()
        var cases = 0
        for (s in listOf(1f, 1.15f, 1.3f, 1.6f, 2f)) for (w in listOf(500, 512, 524, 538, 552, 580)) for (v in listOf("Today", "Yesterday")) {
            border = 1f; scale = s; width = w; earned = 3
            facts = listOf(PlayFact(PageIcon.Clock, "Total time", "3.2 h"), PlayFact(PageIcon.Play, "Sessions", "9"), PlayFact(PageIcon.Calendar, "Last played", v))
            compose.waitForIdle()
            val shown = texts().map { layout(it).layoutInput.text.text }
            if ("3.2 h" in shown && "Last played" in shown) {
                cases++
                if (v !in shown) bad += "${s}x ${w}dp: 'Last played' is shown without its value '$v'"
            }
        }
        println("LAST PLAYED CASES BESIDE: $cases")
        assertTrue("the card was never beside the list", cases > 0)
        assertTrue("${bad.size} cases, first 30:\n${bad.take(30).joinToString("\n")}", bad.isEmpty())
    }

    /** Pictures of the cases a person would look at: 2x with no border, the facts that went missing at 503 and 504 dp. */
    @Test fun picturesOfTheMissingFacts() {
        show()
        val outDir = java.io.File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
        for ((w, f) in listOf(504 to 0, 503 to 0)) {
            border = 0f; scale = 2f; width = w; facts = FACT_SETS[f]; earned = w % 7
            compose.waitForIdle()
            compose.onRoot().captureRoboImage(java.io.File(outDir, "breaker-facts-missing-b0-2x-${w}dp-set$f.png").path)
        }
    }

    private fun achievements(n: Int) = RaResult.OfGame(
        RaGameProgress(1, "Star Courier", "Nintendo DS", null, List(6) { RaAchievement(it, "Row ${it + 1}", "Deliver a parcel.", 10, "b$it", it, if (it < n) "2026-11-01 18:00:00" else null, null, numAwarded = 100) }, numDistinctPlayers = 200),
    )

    private companion object {
        val FACT_SETS = listOf(
            listOf(PlayFact(PageIcon.Clock, "Total time", "3.2 h"), PlayFact(PageIcon.Play, "Sessions", "9"), PlayFact(PageIcon.Calendar, "Last played", "Dec 24, 2026")),
            listOf(PlayFact(PageIcon.Clock, "Total time", "123456.7 h"), PlayFact(PageIcon.Play, "Sessions", "1234567"), PlayFact(PageIcon.Calendar, "Last played", "Wednesday, September 30, 2026 at 11:59 PM")),
            listOf(PlayFact(PageIcon.Clock, "Total time", "\u0661\u0662\u0663 \u0633\u0627\u0639\u0629"), PlayFact(PageIcon.Play, "Sessions", "\u09EF\u09EF"), PlayFact(PageIcon.Calendar, "Last played", "\uD83C\uDFAE\uD83C\uDFC6 Yesterday")),
            listOf(PlayFact(PageIcon.Clock, "Total time", "\u0E17\u0E35\u0E48\u0E1C\u0E39\u0E49\u0E1B\u0E31\u0E4A\u0E21 \u0E0A\u0E31\u0E48\u0E27\u0E42\u0E21\u0E07"), PlayFact(PageIcon.Play, "Sessions", "\u1EC4 \u1ED9 \u1EE0 \u1EF5 \u00C5\u00C9"), PlayFact(PageIcon.Calendar, "Last played", "Supercalifragilisticexpialidocious-and-more-words")),
            listOf(PlayFact(PageIcon.Clock, "Total time", "0 min"), PlayFact(PageIcon.Play, "Sessions", "0"), PlayFact(PageIcon.Calendar, "Last played", "\u2014")),
            listOf(PlayFact(PageIcon.Clock, "Total time", ""), PlayFact(PageIcon.Play, "Sessions", ""), PlayFact(PageIcon.Calendar, "Last played", "")),
            listOf(PlayFact(PageIcon.Clock, "Total time", "99999.9 h"), PlayFact(PageIcon.Play, "Sessions", "12"), PlayFact(PageIcon.Calendar, "Last played", "Mon 7 Sep 2026 14:05 \u0645\u0633\u0627\u0621")),
        )
    }
}
