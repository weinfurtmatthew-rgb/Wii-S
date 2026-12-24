@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.Game
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.controls.LocalSettingsHost
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.controls.PreviewSettingsHost
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.ui.Cover
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.launcher.ui.LocalLaunching
import app.wiis.launcher.ui.TileFace
import app.wiis.launcher.ui.LaunchVeil
import app.wiis.launcher.ui.namePieces
import app.wiis.emulator.oneSpaced
import app.wiis.launcher.home.wholeWords
import app.wiis.launcher.graph
import app.wiis.launcher.Focus
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import androidx.compose.foundation.layout.size
import app.wiis.system.AppEntry
import app.wiis.system.controls.PreviewSystemControls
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

/** A name where there is no cover art, on the surfaces the other tests don't draw, and the cases of the third pass. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi")
class CoverNameTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private val noArt = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    private val names = listOf("Castlevania Dawn of Sorrow", "Wiisolongword".repeat(5).take(60), "ドラゴンクエストモンスターズテリーのワンダーランド", "Two\nLines of a Name")

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun render(spec: ThemeSpec = ThemeSpec(), dark: Boolean = false, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalImageSource provides noArt, LocalSettingsMotion provides MotionLevel.Off) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { content() }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }
    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    private fun game(title: String) = Game("t:$title", "t", title, title, "x.nds", "nds", 1)

    private fun drawn(title: String): List<TextLayoutResult> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        .fetchSemanticsNodes().filter { n ->
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() == title ||
                n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == title
        }.map { n -> mutableListOf<TextLayoutResult>().also { n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(it) }.first() }

    /** A cell the console tab leaves no line in draws no name, rather than one under the tab; a screen reader still gets it. */
    @Test fun aCellTooSmallForTheTabDrawsNoName() {
        render { Box(Modifier.size(40.dp)) { Cover(game("Echo Run"), 80, Color(0xFF3355AA), titleSize = 11, marked = true) } }
        assertEquals("", drawn("Echo Run").single().layoutInput.text.text)
    }

    @Test fun anyWhiteSpaceIsOneSpace() {
        assertEquals("a b c d", oneSpaced(" a\n\tb\u2028c\u3000d "))
        assertEquals(listOf("Super", "ド", "ラ", "Mario"), namePieces("Super\nドラ Mario").map { it.text })
        assertEquals("ドラゴン…", wholeWords("ドラゴンクエスト") { it.length <= 5 })
        assertEquals("Two Lines…", wholeWords("Two\nLines of names") { it.length <= 10 })
    }

    /** The Select menu's button badge grows with its letter, as the hint badges do. */
    @Test fun menuBadgeLetterIsWholeAt2x() {
        RuntimeEnvironment.setFontScale(2f)
        render { app.wiis.launcher.home.QuickMenu("Echo Run", "Nintendo DS", listOf(app.wiis.launcher.home.MenuEntry("Pin", "X") {}), {}) }
        shot("r2-menu-badge-2x")
        val letter = drawn("X").single()
        assertTrue("the letter is cut: ${letter.size} for ${letter.multiParagraph.height}", !letter.didOverflowHeight && letter.size.height >= letter.multiParagraph.height.toInt())
    }

    /** Thai is cut between words, as its dictionary finds them, never inside one. */
    @Test fun thaiBreaksBetweenWords() {
        // "Adventure in the big forest": adventure is two words, then "in", "forest", "big".
        val title = "ผจญภัยในป่าใหญ่"
        assertEquals(listOf("ผจญ", "ภัย", "ใน", "ป่า", "ใหญ่"), namePieces(title).map { it.text })
        assertEquals("ผจญภัยใน…", wholeWords(title) { it.length <= 11 })
        assertEquals(listOf("Zelda", "ป่า"), namePieces("Zelda ป่า").map { it.text })
    }

    /** Tester, round 2, fifth pass: the menu row's badge letter at 1x and 1.3x; the badge grows with it, the letter is never cut. */
    private fun menuBadge(scale: Float, tag: String, dark: Boolean = false) {
        RuntimeEnvironment.setFontScale(scale)
        render(dark = dark) { app.wiis.launcher.home.QuickMenu("Echo Run", "Nintendo DS", listOf(app.wiis.launcher.home.MenuEntry("Pin", "X") {}), {}) }
        shot("tester-r2-5-menu-badge-$tag")
        val letter = drawn("X").single()
        assertTrue("$tag: the letter is cut: ${letter.size} for ${letter.multiParagraph.height}", !letter.didOverflowHeight && letter.size.height >= letter.multiParagraph.height.toInt())
    }

    @Test fun menuBadgeAt1x() = menuBadge(1f, "1x")
    @Test fun menuBadgeAt13x() = menuBadge(1.3f, "1.3x")
    @Test fun menuBadgeDarkAt1x() = menuBadge(1f, "1x-dark", dark = true)

    /** Tester, round 2, fifth pass: Thai names on the tiles at each text size, cut only between words the dictionary finds, one space for white space. */
    private val thai = listOf("ผจญภัยในป่าใหญ่ Zelda", "ตำนานแห่งซีลดาเพ็นกวิน", "ไทย  \n  เกม ที่ยาวมากมายจริงๆ")

    /** Where Android's own dictionary (ICU, the one its text breaks lines with) allows a line to start in [text]. */
    private fun icuLineStarts(text: String): Set<Int> {
        val at = android.icu.text.BreakIterator.getLineInstance(android.icu.util.ULocale("th"))
        at.setText(text)
        val out = mutableSetOf<Int>()
        var b = at.next()
        while (b != android.icu.text.BreakIterator.DONE) {
            out += b
            b = at.next()
        }
        return out
    }

    private fun thaiShelves(scale: Float, tag: String, dark: Boolean = false) {
        RuntimeEnvironment.setFontScale(scale)
        render(dark = dark) {
            val spec = LocalWiis.current.spec
            Row { thai.forEach { Box(Modifier.size(spec.shape.tileWidth.dp, spec.shape.tileHeight.dp)) { TileFace(game(it), inRecent = false, focused = false) } } }
        }
        shot("tester-r2-5-thai-$tag")
        val all = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
        var checked = 0
        for (n in all) {
            val l = mutableListOf<TextLayoutResult>().also { n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(it) }.firstOrNull() ?: continue
            val text = l.layoutInput.text.text
            if (text.isEmpty()) continue
            thai.firstOrNull { oneSpaced(it).startsWith(text.trimEnd('…')) } ?: continue
            checked++
            // White space in a name is one space, new lines and doubled spaces gone.
            assertTrue("$tag: '$text' keeps a run of white space", !text.contains("  ") && !text.contains('\n'))
            val allowed = icuLineStarts(text)
            for (line in 1 until l.lineCount) {
                val at = l.getLineStart(line)
                assertTrue("$tag: '$text' breaks at $at, where Android's Thai dictionary has no word break", at in allowed)
            }
        }
        assertTrue("$tag: no Thai name was drawn", checked >= thai.size)
    }

    @Test fun thaiShelvesAt1x() = thaiShelves(1f, "1x")
    @Test fun thaiShelvesAt13x() = thaiShelves(1.3f, "1.3x")
    @Test fun thaiShelvesAt2x() = thaiShelves(2f, "2x")
    @Test fun thaiShelvesDarkAt1x() = thaiShelves(1f, "1x-dark", dark = true)

    private fun shelves(scale: Float, tag: String) {
        RuntimeEnvironment.setFontScale(scale)
        render {
            Column {
                for (art in listOf("art", "card", "title")) {
                    val spec = LocalWiis.current.spec
                    WiisTheme(spec = spec.copy(tile = spec.tile.copy(artStyle = art)).resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        Row { names.forEach { Box(Modifier.size(spec.shape.tileWidth.dp, spec.shape.tileHeight.dp)) { TileFace(game(it), inRecent = false, focused = false) } } }
                    }
                }
            }
        }
        shot("r2-names-shelves-$tag")
        assertTrue("a long word is drawn cut, not broken", drawn(names[1]).all { it.lineCount == 1 })
    }

    @Test fun shelvesAt1x() = shelves(1f, "1x")
    @Test fun shelvesAt13x() = shelves(1.3f, "1.3x")
    @Test fun shelvesAt2x() = shelves(2f, "2x")

    /** The launch label over a pinned tile, a small tile and the Jump back in card: no word of it is broken. */
    private fun veil(scale: Float, tag: String) {
        RuntimeEnvironment.setFontScale(scale)
        val long = game(names[1])
        val short = game("Castlevania")
        render {
            Column {
                for ((g, w) in listOf(short to 96, long to 96)) Box(Modifier.size(w.dp)) { CompositionLocalProvider(LocalLaunching provides g) { LaunchVeil(g) } }
                for (g in listOf(short, long)) Box(Modifier.size(360.dp, 100.dp)) { CompositionLocalProvider(LocalLaunching provides g) { LaunchVeil(g, withTitle = true) } }
            }
        }
        shot("r2-names-launch-$tag")
        val all = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
        for (n in all) {
            val l = mutableListOf<TextLayoutResult>().also { n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(it) }.first()
            val text = l.layoutInput.text.text
            for (i in 1 until l.lineCount) assertTrue("'$text' breaks inside a word", text[l.getLineStart(i) - 1] == ' ')
        }
    }

    @Test fun launchLabelAt1x() = veil(1f, "1x")
    @Test fun launchLabelAt13x() = veil(1.3f, "1.3x")
    @Test fun launchLabelAt2x() = veil(2f, "2x")

    /** The bottom screen: the game's cover beside its details, and the large art of the art-and-dock layout. */
    private fun bottom(scale: Float, tag: String, layout: String?) {
        RuntimeEnvironment.setFontScale(scale)
        val graph = ApplicationProvider.getApplicationContext<android.app.Application>().graph
        graph.shared.setFocus(Focus.OnGame(game(names[0])))
        val spec = ThemeSpec().let { if (layout == null) it else it.copy(companion = it.companion.copy(layout = layout)) }
        render(spec) { app.wiis.launcher.companion.CompanionScreen() }
        val kind = if (layout == null) "details" else "dock"
        for ((i, name) in names.withIndex()) {
            graph.shared.setFocus(Focus.OnGame(game(name)))
            settle()
            shot("r2-names-bottom-$kind-$tag-$i")
            if (layout == null) {
                val pin = compose.onAllNodes(androidx.compose.ui.test.hasText("Pin"), useUnmergedTree = true).fetchSemanticsNodes().single()
                assertTrue("$tag: '$name' pushes Pin off the screen", pin.boundsInRoot.height >= pin.size.height - 1 && pin.size.height > 0)
            }
            // No word of the name, or of a fact's label, is broken over two lines.
            for (n in compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) {
                val l = mutableListOf<TextLayoutResult>().also { n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(it) }.first()
                val text = l.layoutInput.text.text
                for (line in 1 until l.lineCount) {
                    val at = l.getLineStart(line)
                    assertTrue("$kind $tag: '$text' breaks inside a word", text[at - 1] == ' ' || at < text.length && text[at].code >= 0x2600)
                }
            }
        }
    }

    @Test fun bottomDetailsAt1x() = bottom(1f, "1x", null)
    @Test fun bottomDetailsAt13x() = bottom(1.3f, "1.3x", null)
    @Test fun bottomDetailsAt2x() = bottom(2f, "2x", null)
    @Test fun bottomArtDockAt1x() = bottom(1f, "1x", "artDock")
    @Test fun bottomArtDockAt2x() = bottom(2f, "2x", "artDock")
}
