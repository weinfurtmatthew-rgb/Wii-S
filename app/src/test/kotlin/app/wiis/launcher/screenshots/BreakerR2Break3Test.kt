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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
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
import app.wiis.launcher.ui.CoverName
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.launcher.ui.nameMeasures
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

/**
 * Breaker, polish round 2, third pass (f8575bc): cover names on a card with no art. Each test here fails
 * until the fault it names is fixed. The console-tab inset and the quick panel's clock held at every size tried.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class BreakerR2Break3Test {
    @get:Rule val compose = createComposeRule()
    private val spec = ThemeSpec()

    private val noArt = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun render(content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(
                        LocalSystemControls provides PreviewSystemControls(), LocalSettingsHost provides PreviewSettingsHost(),
                        LocalSettingsMotion provides MotionLevel.Off, LocalImageSource provides noArt,
                    ) {
                        Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { content() }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }
    private fun game(title: String) = Game("t:$title", "t", title, title, "$title.nds", "nds", 1)

    /** The name a cover draws, found by its full title (a cut name carries it for screen readers) or by its text when whole. */
    private fun nameLayout(title: String): Pair<SemanticsNode, TextLayoutResult> {
        val node = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes().single { n ->
                n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() == title ||
                    n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == title
            }
        val out = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
        return node to out.first()
    }

    /**
     * A title with no spaces (Japanese, or a run of emoji) is one word to the name's layout, so it is never wrapped:
     * it is one line cut at its end. The name could take up to four lines on the card, as a spaced name does.
     */
    @Test fun aCoverNameWithNoSpacesWrapsOverTheCard() {
        val title = "ドラゴンクエストモンスターズテリーのワンダーランド"
        render { Box(Modifier.size(120.dp, 140.dp)) { Cover(game(title), 200, Color(0xFF3355AA), titleSize = 13) } }
        val (_, l) = nameLayout(title)
        assertTrue("the name is ${l.lineCount} line(s), cut to '${l.layoutInput.text.text.substring(0, l.getLineEnd(0, visibleEnd = true))}', though it could wrap over the card", l.lineCount >= 2)
    }

    /**
     * The word check splits on spaces only, so a newline is not a break for it: the name after a newline is lost when a later
     * word doesn't fit, and only the text before the newline is shown.
     */
    @Test fun aCoverNameWithANewlineShowsMoreThanItsFirstLine() {
        val title = "Hi\nSupercalifragilisticexpialidocious Edition"
        render { Box(Modifier.size(120.dp, 140.dp)) { Cover(game(title), 200, Color(0xFF3355AA), titleSize = 13) } }
        val (_, l) = nameLayout(title)
        val visible = l.layoutInput.text.text.substring(0, l.getLineEnd(l.lineCount - 1, visibleEnd = true))
        assertTrue("only '${visible.replace("\n", "\\n")}' of the name is shown", visible.length > title.indexOf('\n') + 1)
    }

    /**
     * The name is measured once per name, style and box, not on every recomposition, and a name of
     * many words takes a bounded number of measurements. Counted, so machine speed doesn't matter.
     * CoverName itself is called, and its alignment changes: it has to run again (a whole Cover
     * would be skipped, and this could not fail), and alignment is no reason to measure.
     */
    @Test fun aCoverWithALongNameDoesNotSlowEveryRecomposition() {
        val title = mutableStateOf("Echo Run")
        val start = mutableStateOf(false)
        render {
            val name = title.value
            val align = if (start.value) Alignment.CenterStart else Alignment.Center
            Column {
                for (r in 0 until 6) Row {
                    for (c in 0 until 5) Box(Modifier.size(100.dp)) {
                        CoverName(name, TextStyle(fontSize = 13.sp), Modifier.fillMaxSize(), align = align)
                    }
                }
            }
        }
        fun measuredBy(change: () -> Unit): Int {
            val before = nameMeasures
            compose.runOnIdle(change)
            settle()
            return nameMeasures - before
        }
        val again = measuredBy { start.value = true }
        assertTrue("redrawing measures the names again: $again times", again == 0)
        val first = measuredBy { title.value = List(127) { "a" }.joinToString(" ") }
        assertTrue("thirty names of 127 words take $first measurements", first in 1..30 * 20)
        val long = measuredBy { start.value = false }
        assertTrue("redrawing measures the long names again: $long times", long == 0)
    }
}
