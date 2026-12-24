@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package app.wiis.launcher.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.emulator.Game
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.settings.TextEntry
import app.wiis.launcher.settings.controls.LocalSettingsHost
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.controls.PreviewSettingsHost
import app.wiis.launcher.settings.keyboard.KeyboardPanel
import app.wiis.launcher.settings.quick.QuickPage
import app.wiis.launcher.settings.quick.QuickPanel
import app.wiis.launcher.ui.Cover
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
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
import kotlin.math.abs

/** Round 2, the reviewer's findings: the quick panel, the Quick page, the keyboard and covers without art. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class PolishRound2FixesTest {
    @get:Rule val compose = createComposeRule()
    private val spec = ThemeSpec()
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
    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    private fun dp(px: Float) = px / compose.density.density
    private fun node(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
    private fun layout(text: String): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        node(text).config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
        return out.first()
    }

    // ---- The quick panel and the Quick page ------------------------------------------------------

    /** At the default size the panel holds all it has: nothing to scroll, so no fade lies over "All settings". */
    @Config(qualifiers = "w833dp-h468dp-land-xhdpi")
    @Test fun theQuickPanelFitsTheThorAt1x() {
        render { QuickPanel(onClose = {}, onOpenSettings = {}) }
        shot("r2-quick-panel-833")
        val range = compose.onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals("the panel scrolls by ${dp(range.maxValue())} dp", 0f, range.maxValue(), 0f)
    }

    @Test fun motionOffTheQuickPanelDoesNotGlide() {
        RuntimeEnvironment.setFontScale(1.3f)
        render { QuickPanel(onClose = {}, onOpenSettings = {}) }
        var moved = 0
        for (key in List(10) { Key.DirectionDown } + List(10) { Key.DirectionUp }) {
            val before = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
            compose.onNode(isFocused()).performKeyInput { pressKey(key) }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(48)
            compose.waitForIdle()
            val early = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
            settle()
            val late = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
            assertTrue("$key glided: $early -> $late", (early.center - late.center).getDistance() < 1f)
            if (before != late) moved++
        }
        assertTrue("focus never moved", moved > 0)
    }

    private fun quickPage() {
        render {
            val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements, CompanionPage.Quick)
            CompanionPager(pages, rememberPagerState(initialPage = 3) { pages.size }, showClock = true) { p -> if (p == CompanionPage.Quick) QuickPage() }
        }
    }

    @Test fun quickPageAt13xKeepsTheStateUnderItsNameAndTheTracksLevel() {
        RuntimeEnvironment.setFontScale(1.3f)
        quickPage()
        shot("r2-quick-page-13x-fixes")
        val state = layout("Off · Android's panel")
        val name = layout("Airplane mode")
        assertTrue("the state takes ${state.lineCount} lines", state.lineCount <= 2 && !state.isLineEllipsized(state.lineCount - 1))
        assertTrue("the state is larger than the name", state.layoutInput.style.fontSize.value <= name.layoutInput.style.fontSize.value)
        // Each track starts after its name's room: the two rooms end at the same place.
        val ends = listOf("Brightness", "Volume").map { dp(node(it).boundsInRoot.right) }
        assertTrue("the names' rooms end at $ends, so the tracks don't start together", abs(ends[0] - ends[1]) < 0.5f)
    }

    @Test fun quickPanelDateKeepsItsDayWithItsMonthAt13x() {
        RuntimeEnvironment.setFontScale(1.3f)
        render { QuickPanel(onClose = {}, onOpenSettings = {}) }
        shot("r2-quick-panel-13x-fixes")
        val date = app.wiis.launcher.ui.regionalDate("EEEEdMMMM", System.currentTimeMillis()).let { d ->
            compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
                .map { it.config[SemanticsProperties.Text].first().text }.first { t -> t.replace('\u00a0', ' ').contains("day") }
        }
        val l = layout(date)
        val last = l.layoutInput.text.text.substring(l.getLineStart(l.lineCount - 1)).trim()
        assertTrue("'$date' leaves '$last' on a line", ' ' in last.replace('\u00a0', ' '))
    }

    // ---- The keyboard ----------------------------------------------------------------------------

    private fun keyboard(entry: TextEntry) = render {
        var shown by remember { mutableStateOf(entry) }
        KeyboardPanel(shown, onEdit = { shown = it(shown) }, onCancel = {})
    }

    private val password = TextEntry("wifi.password", "Password for Home-5G", "correct horse", masked = false, action = "Join")

    @Test fun deleteAndShiftAreNamedForScreenReaders() {
        keyboard(password)
        compose.onNodeWithContentDescription("Delete").performClick()
        settle()
        compose.onNodeWithText("correct hors").assertExists()
        fun shift() = compose.onNodeWithContentDescription("Shift").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertEquals("Off", shift())
        compose.onNodeWithContentDescription("Shift").performClick()
        settle()
        assertEquals("On", shift())
    }

    @Test fun cancelAndShowAreButtonsThatShowThePress() {
        keyboard(password.copy(masked = true))
        for (name in listOf("Cancel", "Show")) {
            val pill = compose.onNode(hasText(name) and hasClickAction())
            assertEquals(name, Role.Button, pill.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))
        }
        fun pixels(file: String): IntArray {
            shot(file)
            val b = android.graphics.BitmapFactory.decodeFile(File(outDir, "$file.png").path)
            val r = compose.onNode(hasText("Cancel") and hasClickAction()).fetchSemanticsNode().boundsInRoot
            return IntArray(r.width.toInt() * r.height.toInt()).also { b.getPixels(it, 0, r.width.toInt(), r.left.toInt(), r.top.toInt(), r.width.toInt(), r.height.toInt()) }
        }
        val rest = pixels("r2-keyboard-cancel")
        compose.onNode(hasText("Cancel") and hasClickAction()).performTouchInput { down(center) }
        settle()
        assertTrue("Cancel looks the same while pressed", !rest.contentEquals(pixels("r2-keyboard-cancel-pressed")))
    }

    @Config(qualifiers = "w538dp-h360dp-land-xhdpi")
    @Test fun keysStayAtLeast44OnAShortScreen() {
        keyboard(password)
        shot("r2-keyboard-short-fixes")
        val key = dp(compose.onNodeWithContentDescription("Delete").fetchSemanticsNode().boundsInRoot.height)
        assertTrue("keys are $key dp", key >= 43.9f)
        assertTrue("the last row is off the screen", dp(compose.onNodeWithText("Join").fetchSemanticsNode().boundsInRoot.bottom) <= 360f)
    }

    // ---- Covers without art ----------------------------------------------------------------------

    @Test fun aCoverNameTooLongIsCutAfterAWord() {
        RuntimeEnvironment.setFontScale(1.3f)
        val title = "The Legend of the Long Game: A Very Extended Anniversary Collection Edition"
        render { Box(Modifier.size(120.dp, 140.dp)) { Cover(Game("t:long", "t", title, title, "long.nds", "nds", 1), 200, Color(0xFF3355AA), titleSize = 13) } }
        shot("r2-cover-long-13x")
        val cut = compose.onNode(hasText("…", substring = true), useUnmergedTree = true).fetchSemanticsNode()
        val shown = cut.config[SemanticsProperties.Text].first().text.removeSuffix("…")
        assertTrue("cut inside a word: '$shown'", title.startsWith(shown) && title.removePrefix(shown).first() in " :")
        assertEquals(title, cut.config[SemanticsProperties.ContentDescription].first())
    }
}
