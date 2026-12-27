@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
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
import app.wiis.emulator.RomScanner
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.ui.CoverName
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Breaker, round 2, fifth pass (a53b76f): Thai names in the cover name, and the title cleaning that now
 * shares oneSpaced with the names. Each test states what the app should do; a failing one is a break.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi")
class BreakerR2Break5Test {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private val noArt = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun render(content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = ThemeSpec().resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalImageSource provides noArt, LocalSettingsMotion provides MotionLevel.Off) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) { content() }
                }
            }
        }
        compose.mainClock.advanceTimeBy(2000)
        compose.waitForIdle()
    }

    /** What is drawn for [title]: the text on screen (a cut name is found by its whole name, which it speaks). */
    private fun drawn(title: String): List<TextLayoutResult> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        // Only what is placed: the Select menu also measures an unplaced copy of itself.
        .fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.filter { n ->
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() == title ||
                n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == title
        }.map { n -> mutableListOf<TextLayoutResult>().also { n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(it) }.first() }

    /**
     * A Thai run that no dictionary breaks (wider than the cover) is one word to the cover name, so the
     * name is cut after it and the words behind it are lost. Before this change every Thai character was
     * its own piece, so the name could wrap inside the run and keep "Zelda" (read from the code; the old
     * commit was not run).
     */
    @Test fun aThaiRunWiderThanTheCoverKeepsTheRestOfTheName() {
        val name = "ฟภมยรลวศษสหฬอ Zelda"
        render { Box(Modifier.size(64.dp, 96.dp)) { CoverName(name, TextStyle(fontSize = 13.sp), Modifier.fillMaxSize()) } }
        val shown = drawn(name).single().layoutInput.text.text
        assertTrue("the cover shows '$shown' and drops the rest of the name", shown.contains("Zelda"))
    }

    /**
     * cleanTitle used to trim with Kotlin's trim(), which takes off the file separator and unit separator
     * controls (U+001C to U+001F) at the ends. oneSpaced removes only white space and the separators, so
     * such a file name now keeps an invisible first character in its title.
     */
    @Test fun aControlCharacterAtTheStartOfAFileNameIsNotPartOfTheTitle() {
        assertEquals("Game", RomScanner.cleanTitle("\u001FGame.sfc"))
    }
    /** The Select menu's badge letter is whole at the odd sizes too (0.85 and 1.3 as well as 2). */
    private fun menuBadgeLetterWhole(scale: Float, tag: String) {
        RuntimeEnvironment.setFontScale(scale)
        render { app.wiis.launcher.home.QuickMenu("Echo Run", "Nintendo DS", listOf(app.wiis.launcher.home.MenuEntry("Pin", "pin", "X") {}), {}) }
        compose.onRoot().captureRoboImage(File(outDir, "r2-break5-menu-badge-$tag.png").path)
        val letter = drawn("X").single()
        assertTrue("the letter is cut at $tag: ${letter.size} for ${letter.multiParagraph.height}", !letter.didOverflowHeight && letter.size.height >= letter.multiParagraph.height.toInt())
    }

    @Test fun menuBadgeLetterIsWholeAt085() = menuBadgeLetterWhole(0.85f, "0.85x")
    @Test fun menuBadgeLetterIsWholeAt13() = menuBadgeLetterWhole(1.3f, "1.3x")
}
