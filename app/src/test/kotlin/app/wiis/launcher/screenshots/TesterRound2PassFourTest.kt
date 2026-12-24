@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.Game
import app.wiis.launcher.Focus
import app.wiis.launcher.Session
import app.wiis.launcher.graph
import app.wiis.launcher.companion.CompanionScreen
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Tester, round 2, fourth pass: the bottom screen's Details and Now playing headings with and without
 * box art, at 1x, 1.3x and 2x, with short, very long, CJK, emoji and space-free names.
 * Pictures land in app/build/screenshots/tester-r2-4-*.png.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi")
class TesterRound2PassFourTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private val names = listOf(
        "Castlevania",
        "Castlevania Dawn of Sorrow Ultimate Deluxe Complete Edition Remastered",
        "ドラゴンクエストモンスターズテリーのワンダーランド",
        "Rocket 🚀 Dream 🌙 Lunar",
        "Wiisolongword".repeat(5).take(60),
    )

    private val noArt = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    private val withArt = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = Bitmap.createBitmap(64, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3355AA.toInt()) }
        override suspend fun icon(app: AppEntry): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    @org.junit.After fun reset() {
        RuntimeEnvironment.setFontScale(1f)
        ApplicationProvider.getApplicationContext<Application>().graph.shared.endSession()
    }

    private fun game(title: String) = Game("t:$title", "nds", title, title, "x.nds", "nds", 1)

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }

    private fun render(images: ImageSource, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = ThemeSpec().resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalImageSource provides images, LocalSettingsMotion provides MotionLevel.Off) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { content() }
                }
            }
        }
        settle()
    }

    /** Every node that draws [title] as a heading: its own text, or its spoken name when it is cut. */
    private fun headingNodes(title: String) = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        .fetchSemanticsNodes().filter { n ->
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() == title ||
                n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == title
        }

    private fun layoutOf(node: androidx.compose.ui.semantics.SemanticsNode): TextLayoutResult =
        mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(it) }.first()

    /** A break between two lines is only ever at a space, or between two characters where one is not a Latin letter (CJK, emoji). */
    private fun breaksInsideWord(text: String, at: Int): Boolean {
        val prev = text[at - 1]
        val cur = text[at]
        fun latin(c: Char) = c.code < 0x2E80 && !Character.isSurrogate(c) && c.isLetterOrDigit()
        return prev != ' ' && cur != ' ' && latin(prev) && latin(cur)
    }

    /**
     * Every drawing of [title] on the bottom screen (the heading, and the cover's name where the layout has one): whole, or cut
     * after a word with "…"; never broken inside a word, never clipped, and with [below] set, never over the line below it.
     */
    private fun checkHeading(title: String, where: String, below: String?) {
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val nodes = headingNodes(title)
        check(nodes.isNotEmpty()) { "$where: the heading for '$title' is not drawn at all" }
        val line = below?.let { t ->
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
                .firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == t }
                ?: error("$where: '$t' is not drawn")
        }
        for (node in nodes) {
            val l = layoutOf(node)
            val text = l.layoutInput.text.text
            check(!l.didOverflowHeight) { "$where: '$title' is taller than its box ('$text')" }
            for (at in (1 until l.lineCount).map { l.getLineStart(it) }) {
                check(!breaksInsideWord(text, at)) { "$where: '$title' breaks inside a word: '${text.substring(0, at)}|${text.substring(at)}'" }
            }
            if (text != title) check(text.endsWith("…")) { "$where: '$title' is cut but does not end with an ellipsis: '$text'" }
            val b = node.boundsInRoot
            check(b.left >= root.left - 0.5f && b.right <= root.right + 0.5f && b.top >= root.top - 0.5f && b.bottom <= root.bottom + 0.5f) { "$where: '$title' is drawn outside the screen: $b" }
            // The heading shares its column's left edge with the line below it; the cover's name does not.
            if (line != null && kotlin.math.abs(b.left - line.boundsInRoot.left) < 2f) {
                check(b.bottom <= line.boundsInRoot.top + 0.5f) { "$where: '$title' runs into '$below'" }
            }
        }
    }

    /** One render per test (a test can set its content once): the flows under it change the focus and the session. */
    private fun nowPlaying(scale: Float, art: Boolean, tag: String) {
        RuntimeEnvironment.setFontScale(scale)
        val graph = ApplicationProvider.getApplicationContext<Application>().graph
        val kind = if (art) "art" else "noart"
        val problems = mutableListOf<String>()
        render(if (art) withArt else noArt) { CompanionScreen() }
        for ((i, title) in names.withIndex()) {
            val g = game(title)
            graph.shared.endSession()
            graph.shared.setFocus(Focus.OnGame(g))
            graph.shared.startSession(Session(g, "melonDS", false, System.currentTimeMillis()))
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "tester-r2-4-nowplaying-$tag-$kind-$i.png").path)
            problems += runCatching { checkHeading(title, "now playing $tag $kind $i", below = "on melonDS") }.exceptionOrNull()?.message.orEmpty()
        }
        graph.shared.endSession()
        check(problems.none { it.isNotEmpty() }) { problems.filter { it.isNotEmpty() }.joinToString("\n") }
    }

    private fun details(scale: Float, art: Boolean, tag: String) {
        RuntimeEnvironment.setFontScale(scale)
        val graph = ApplicationProvider.getApplicationContext<Application>().graph
        val kind = if (art) "art" else "noart"
        val problems = mutableListOf<String>()
        render(if (art) withArt else noArt) { CompanionScreen() }
        for ((i, title) in names.withIndex()) {
            graph.shared.setFocus(Focus.OnGame(game(title)))
            settle()
            compose.onRoot().captureRoboImage(File(outDir, "tester-r2-4-details-$tag-$kind-$i.png").path)
            problems += runCatching { checkHeading(title, "details $tag $kind $i", below = null) }.exceptionOrNull()?.message.orEmpty()
            // Play and Pin are the last controls of the column: Pin must still be on the screen.
            val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
            val pin = compose.onAllNodes(androidx.compose.ui.test.hasText("Pin"), useUnmergedTree = true).fetchSemanticsNodes()
            if (pin.isEmpty() || pin.first().boundsInRoot.bottom > root.bottom + 0.5f) problems += "details $tag $kind $i: Pin is not on the screen"
        }
        check(problems.none { it.isNotEmpty() }) { problems.filter { it.isNotEmpty() }.joinToString("\n") }
    }

    @Test fun nowPlayingNoArtAt1x() = nowPlaying(1f, false, "1x")
    @Test fun nowPlayingNoArtAt13x() = nowPlaying(1.3f, false, "1.3x")
    @Test fun nowPlayingNoArtAt2x() = nowPlaying(2f, false, "2x")
    @Test fun nowPlayingArtAt1x() = nowPlaying(1f, true, "1x")
    @Test fun nowPlayingArtAt13x() = nowPlaying(1.3f, true, "1.3x")
    @Test fun nowPlayingArtAt2x() = nowPlaying(2f, true, "2x")

    @Test fun detailsNoArtAt1x() = details(1f, false, "1x")
    @Test fun detailsNoArtAt13x() = details(1.3f, false, "1.3x")
    @Test fun detailsNoArtAt2x() = details(2f, false, "2x")
    @Test fun detailsArtAt1x() = details(1f, true, "1x")
    @Test fun detailsArtAt13x() = details(1.3f, true, "1.3x")
    @Test fun detailsArtAt2x() = details(2f, true, "2x")
}
