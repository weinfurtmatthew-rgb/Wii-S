@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.Game
import app.wiis.launcher.home.MenuEntry
import app.wiis.launcher.home.MenuRow
import androidx.compose.foundation.layout.width
import app.wiis.launcher.home.QuickMenu
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.launcher.ui.CoverName
import app.wiis.system.AppEntry
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Tester, round 2, sixth pass (7557efd, 2e3dca3), on the bottom screen's size: a Thai run that no
 * dictionary breaks wraps between its letters at the usual size, and a menu row's round badge
 * keeps its width at least its height.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi")
class TesterR2Pass6Test {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private val noArt = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun render(dark: Boolean = false, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = ThemeSpec().resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalImageSource provides noArt, LocalSettingsMotion provides MotionLevel.Off) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { content() }
                }
            }
        }
        compose.mainClock.advanceTimeBy(2000)
        compose.waitForIdle()
    }

    /** The drawn texts whose text or content description is [title], with their layouts. */
    private fun drawn(title: String): List<TextLayoutResult> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        .fetchSemanticsNodes().filter { n ->
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() == title ||
                n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == title
        }.map { n -> mutableListOf<TextLayoutResult>().also { n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(it) }.first() }

    private val thaiRun = "ฟภมยรลวศษสหฬอฮฯ"

    /**
     * A Thai run wider than the cover, with no word break the dictionary finds, wraps between its letters
     * at the usual size (13 sp here), and the name behind it is kept: it is not set smaller first.
     */
    private fun thaiRunWraps(scale: Float, tag: String) {
        RuntimeEnvironment.setFontScale(scale)
        val name = "$thaiRun Zelda"
        render { Box(Modifier.size(64.dp, 96.dp)) { CoverName(name, TextStyle(fontSize = 13.sp), Modifier.fillMaxSize()) } }
        compose.onRoot().captureRoboImage(File(outDir, "tester-r2-6-thai-run-$tag.png").path)
        val l = drawn(name).single()
        assertTrue("$tag: the run is set at ${l.layoutInput.style.fontSize.value} sp, not the usual 13 sp", l.layoutInput.style.fontSize.value == 13f)
        assertTrue("$tag: the run does not wrap (${l.lineCount} line)", l.lineCount >= 2)
        val shown = l.layoutInput.text.text
        assertTrue("$tag: the name is cut before the run's end: '$shown'", shown.contains("Zelda") || shown.endsWith("…"))
        assertTrue("$tag: the first line is not a part of the run: '$shown'", shown.startsWith(thaiRun.take(2)))
    }

    @Test fun thaiRunWrapsBetweenLettersAt1x() = thaiRunWraps(1f, "1x")
    @Test fun thaiRunWrapsBetweenLettersAt13x() = thaiRunWraps(1.3f, "1.3x")

    /**
     * The round badge at the end of a menu row keeps its width at least its height: the letter's box
     * is inside the badge, so the badge is the letter's parent. The label's badge is checked at each size.
     */
    private fun menuBadgeRound(scale: Float, tag: String, dark: Boolean = false) {
        RuntimeEnvironment.setFontScale(scale)
        render(dark = dark) { QuickMenu("Echo Run", "Nintendo DS", listOf(MenuEntry("Pin", "pin", "X") {}), {}) }
        compose.onRoot().captureRoboImage(File(outDir, "tester-r2-6-menu-badge-$tag${if (dark) "-dark" else ""}.png").path)
        // Only what is placed: the Select menu also measures an unplaced copy of itself.
        val letter = compose.onAllNodes(hasText("X"), useUnmergedTree = true).fetchSemanticsNodes().single { it.layoutInfo.isPlaced }
        val badge = letter.layoutInfo.parentInfo!!
        assertTrue("$tag: the badge is ${badge.width} x ${badge.height} px; it must be at least as wide as tall", badge.width >= badge.height)
    }

    @Test fun menuBadgeRoundAt1x() = menuBadgeRound(1f, "1x")
    @Test fun menuBadgeRoundAt13x() = menuBadgeRound(1.3f, "1.3x")
    @Test fun menuBadgeRoundAt13xDark() = menuBadgeRound(1.3f, "13x-dark", dark = true)

    /** The badge with a word ("Start") is fully round too: its colour stops where a half circle's corner does, at all four corners. */
    private fun startBadgeFullyRound(scale: Float, tag: String, dark: Boolean = false) {
        RuntimeEnvironment.setFontScale(scale)
        render(dark = dark) { QuickMenu("Echo Run", "Nintendo DS", listOf(MenuEntry("Pin", "pin", "X") {}, MenuEntry("Wii-s settings", "settings", "Start") {}), {}) }
        val file = File(outDir, "newlook-start-badge-$tag.png")
        compose.onRoot().captureRoboImage(file.path)
        val picture = android.graphics.BitmapFactory.decodeFile(file.path)
        val word = compose.onAllNodes(hasText("Start"), useUnmergedTree = true).fetchSemanticsNodes().single { it.layoutInfo.isPlaced }
        // The coordinates are of what is inside the badge's padding, the size is the whole badge's: the same centre.
        val info = word.layoutInfo.parentInfo!!
        val middle = info.coordinates.boundsInRoot().center
        val b = Rect(Offset(middle.x - info.width / 2f, middle.y - info.height / 2f), Size(info.width.toFloat(), info.height.toFloat()))
        // From a corner, along its diagonal: a half circle's edge is at 0.146 of the height; 7 dp corners' was at 0.093.
        fun at(part: Float) = listOf(b.left + part * b.height, b.right - part * b.height).flatMap { x ->
            listOf(b.top + part * b.height, b.bottom - part * b.height).map { y -> picture.getPixel(x.toInt(), y.toInt()) }
        }
        val badge = picture.getPixel((b.left + 0.2f * b.height).toInt(), b.center.y.toInt())
        assertTrue("$tag: the badge's colour is not inside its corners: ${at(0.22f)}, not $badge", at(0.22f).all { it == badge })
        assertTrue("$tag: a corner is still filled where a half circle is not", at(0.115f).none { it == badge })
    }

    @Test fun startBadgeFullyRoundAt1x() = startBadgeFullyRound(1f, "1x")
    @Test fun startBadgeFullyRoundAt13x() = startBadgeFullyRound(1.3f, "1.3x")
    @Test fun startBadgeFullyRoundDark() = startBadgeFullyRound(1f, "1x-dark", dark = true)

    private fun placedWith(text: String) = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
        .filter { n -> n.layoutInfo.isPlaced && n.config[SemanticsProperties.Text].any { it.text == text } }

    /** A menu row's second text where it fits beside the label: shown whole, with 10 dp between them. */
    private fun menuRowShowsDetailThatFits(scale: Float) {
        RuntimeEnvironment.setFontScale(scale)
        render { Box(Modifier.width(420.dp)) { MenuRow(label = "Shortcuts", button = null, modifier = Modifier.width(420.dp), detail = "5", onClick = {}) } }
        val d = compose.density.density
        val label = placedWith("Shortcuts").single().boundsInRoot
        val detail = placedWith("5").single().boundsInRoot
        assertTrue("$scale: the detail is ${(detail.left - label.right) / d} dp from the label, not 10", detail.left - label.right >= 10f * d - 1f)
    }

    @Test fun menuRowShowsDetailThatFitsAt1x() = menuRowShowsDetailThatFits(1f)
    @Test fun menuRowShowsDetailThatFitsAt13x() = menuRowShowsDetailThatFits(1.3f)

    /**
     * Where the label and the detail don't both fit on the row, the detail is left out and the label stays whole;
     * the detail is still in the tree for a screen reader (it has no content description of its own).
     */
    @Test fun menuRowLeavesOutADetailThatDoesNotFit() {
        RuntimeEnvironment.setFontScale(1.3f)
        render { Box(Modifier.width(240.dp)) { MenuRow(label = "Shortcuts", button = null, modifier = Modifier.width(240.dp), detail = "Android settings", onClick = {}) } }
        compose.onRoot().captureRoboImage(File(outDir, "tester-r2-6-menu-row-left-out-13x.png").path)
        val label = placedWith("Shortcuts").single()
        val l = mutableListOf<TextLayoutResult>().also { label.config[SemanticsActions.GetTextLayoutResult].action?.invoke(it) }.first()
        assertTrue("the label is cut: '${l.layoutInput.text.text}'", !l.isLineEllipsized(0) && l.multiParagraph.maxIntrinsicWidth <= l.size.width + 1.5f)
        assertTrue("the detail is drawn beside a label that is too long for it", placedWith("Android settings").isEmpty())
        val spoken = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .any { n -> n.config[SemanticsProperties.Text].any { it.text == "Android settings" } }
        assertTrue("the detail is not in the tree, so a screen reader does not get it", spoken)
    }
}
