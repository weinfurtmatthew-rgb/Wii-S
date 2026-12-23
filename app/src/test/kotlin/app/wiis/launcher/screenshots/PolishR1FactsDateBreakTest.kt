package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.ra.RaAchievement
import app.wiis.emulator.ra.RaGameProgress
import app.wiis.emulator.ra.RaResult
import app.wiis.launcher.companion.AchievementsPage
import app.wiis.launcher.companion.CompanionPage
import app.wiis.launcher.companion.CompanionPager
import app.wiis.launcher.companion.PageIcon
import app.wiis.launcher.companion.PlayFact
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/**
 * The play-time facts beside the achievements: a value only a hair narrower than the room is taken to
 * fit one line, but the card's border leaves it less, so it wraps inside the one-line box and its first
 * line is drawn over the label above. The dates are fixed, so today's date doesn't matter.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class PolishR1FactsDateBreakTest {
    @get:Rule val compose = createComposeRule()

    private val pages = listOf(CompanionPage.Details, CompanionPage.Stats, CompanionPage.Achievements)
    private var case by mutableStateOf(Triple(1f, "3.2 h", "Today")) // text size, total time, last played

    private fun show() {
        compose.setContent {
            key(case) {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, case.first)) {
                    WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        Box(Modifier.fillMaxSize()) {
                            CompanionPager(pages, rememberPagerState(2) { pages.size }, showClock = true) { p ->
                                if (p == CompanionPage.Achievements) AchievementsPage(
                                    RaResult.OfGame(RaGameProgress(1, "Star Courier", "Nintendo DS", null, List(3) { RaAchievement(it, "Award $it", "Deliver.", 10, "b$it", it, null, null, numAwarded = 50) }, numDistinctPlayers = 200)),
                                    Color.Blue, {}, {},
                                    facts = listOf(PlayFact(PageIcon.Clock, "Total time", case.second), PlayFact(PageIcon.Play, "Sessions", "9"), PlayFact(PageIcon.Calendar, "Last played", case.third)),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** The texts among [cases] that are taller than the box laid out for them, so drawn over their neighbours. */
    private fun spilling(cases: List<Triple<Float, String, String>>, pick: (Triple<Float, String, String>) -> String): List<String> {
        val was = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            show()
            return cases.mapNotNull { c ->
                case = c
                compose.waitForIdle()
                // The card on screen, not the unplaced copies used to measure the layout.
                val node = compose.onAllNodes(hasText(pick(c)), useUnmergedTree = true).fetchSemanticsNodes().single { it.layoutInfo.isPlaced }
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
                val text = layouts.first()
                if (text.lineCount > 1 && text.size.height > node.layoutInfo.height + 1) "${c.first}x '${pick(c)}': ${text.lineCount} lines, ${text.size.height} px in a ${node.layoutInfo.height} px box" else null
            }
        } finally {
            Locale.setDefault(was)
        }
    }

    @Test
    fun `a last-played date never lies over its label`() {
        val cases = listOf(1f to "Aug 20, 2026", 1f to "Dec 24, 2026", 1f to "Mar 25, 2026", 1.15f to "Feb 2, 2026").map { Triple(it.first, "3.2 h", it.second) }
        assertEquals(emptyList<String>(), spilling(cases) { it.third })
    }
}
