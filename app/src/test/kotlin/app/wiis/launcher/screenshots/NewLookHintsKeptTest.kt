@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package app.wiis.launcher.screenshots

import android.content.ComponentName
import android.os.Process
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.home.Board
import app.wiis.launcher.home.BoardTile
import app.wiis.launcher.home.BoardUi
import app.wiis.launcher.home.CollectionEntry
import app.wiis.launcher.home.HeroFocus
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.HomeView
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.SystemEntry
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The new look, acceptance check 11: the hints shown on Home are the same list as before the pill, at 1x, 1.15x and
 * 1.3x, with no dock apps and with five, including "Continue" with "Select Menu"; and the pill never runs closer than
 * 12 dp to the screen's edge. [EXPECTED] was recorded by running this same test on the commit before the new look, with one
 * accepted change: at 1.3x with five dock apps and an open game the pill's room fits "A Continue, Select Menu" where "A Continue,
 * X Pin" was, which is the owner's Continue rule ("Drop 'X Pin'", docs/DESIGN.md, Continue playing).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class NewLookHintsKeptTest {
    @get:Rule val compose = createComposeRule()

    private var state by mutableStateOf(HomeUiState())
    private var scale by mutableStateOf(1f)

    private val title = "Star Courier"
    private fun game(system: String) = Game("sample:$system/$title", "sample", title, title, "$title.rom", system, 1)
    private val hero = game("gba")
    private val pin = game("nds")

    private fun base(apps: Int) = HomeUiState(
        library = LibraryStatus.Ready,
        hero = hero,
        heroPlayedMillis = 3 * 3_600_000L,
        pinned = listOf(pin),
        systems = listOf(SystemEntry("gba", "Game Boy Advance", 3), SystemEntry("nds", "Nintendo DS", 5)),
        games = listOf(hero, pin),
        dock = listOf("Browser", "Video", "Store", "Music", "Files").take(apps)
            .map { AppEntry(it, ComponentName("sample.${it.lowercase()}", "sample.Main"), Process.myUserHandle()) },
    )

    private fun places(apps: Int): Map<String, HomeUiState> {
        val base = base(apps)
        fun tile(kind: String): HomeUiState {
            val tiles = Board.normalize(listOf(BoardTile(1, kind, if (kind == Board.GAME) hero.uri else "", "2x2")), 6, 3)
            return base.copy(heroFocus = HeroFocus(HomeViewModel.boardKey(1), 1L), board = BoardUi(tiles = tiles, games = mapOf(hero.uri to hero), random = hero))
        }
        val c = CollectionEntry("c", "Favourites", listOf(hero), false)
        return linkedMapOf(
            "hero" to base.copy(heroFocus = HeroFocus(HomeViewModel.KEY_HERO, 1L)),
            "pinned" to base.copy(heroFocus = HeroFocus(HomeViewModel.pinKey(pin), 1L)),
            "console" to base.copy(heroFocus = HeroFocus(HomeViewModel.sysKey("nds"), 1L)),
            "grid" to base.copy(view = HomeView.InSystem("gba"), viewGames = listOf(hero), heroFocus = HeroFocus(HomeViewModel.gridKey(hero), 1L)),
            "collection" to base.copy(collections = listOf(c), view = HomeView.InCollection("c"), viewGames = listOf(hero), heroFocus = HeroFocus(HomeViewModel.gridKey(hero), 1L)),
            "gametile" to tile(Board.GAME),
            "lastplayed" to tile(Board.LAST_PLAYED),
        )
    }

    private fun setUp() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                    WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        androidx.compose.runtime.key(state.view, state.board.tiles, state.heroFocus, state.dock.size) {
                            HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), NoActions) { _, _ -> }
                        }
                    }
                }
            }
        }
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }
    private fun go(s: HomeUiState) { compose.runOnUiThread { state = HomeUiState() }; settle(); compose.runOnUiThread { state = s }; settle() }

    /** The words placed in the bottom 60 dp (the dock and hint row), left to right. */
    private fun bottomRow(): List<SemanticsNode> {
        val root = compose.onRoot().fetchSemanticsNode().size
        val from = root.height - 60 * compose.density.density
        return compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .filter { it.layoutInfo.isPlaced && it.boundsInRoot.top >= from && it.boundsInRoot.height > 0f }
            .sortedBy { it.boundsInRoot.left }
    }

    @Test fun `the hints shown on Home are the ones shown before the pill`() {
        setUp()
        val got = StringBuilder()
        val width = 833
        var tightest = width.toFloat()
        for (s in listOf(1f, 1.15f, 1.3f)) for (apps in listOf(0, 5)) for (open in listOf(false, true)) {
            compose.runOnUiThread { scale = s }
            for ((name, place) in places(apps)) {
                go(if (open) place.copy(openGames = mapOf(hero.stableKey to true, pin.stableKey to true)) else place)
                val row = bottomRow()
                val words = row.joinToString(" ") { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text } }
                got.appendLine("$s apps=$apps ${if (open) "open" else "shut"} $name: $words")
                row.maxOfOrNull { it.boundsInRoot.right }?.let { tightest = minOf(tightest, width - it / compose.density.density) }
            }
        }
        File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
            .resolve("newlook-hint-lists.txt").writeText(got.toString())
        // The pill runs 10 dp past the last word and keeps 12 dp from the edge.
        assertTrue("the last word is $tightest dp from the edge", tightest >= 22f - 0.5f)
        assertEquals(EXPECTED.trim(), got.toString().trim())
    }

    /** Acceptance check 10: tiles keep their place and size; only what is drawn on them changed. */
    @Test fun `tiles keep the bounds they had before the new look`() {
        setUp()
        val got = StringBuilder()
        for (s in listOf(1f, 1.3f)) {
            compose.runOnUiThread { scale = s }
            for ((name, place) in places(5).filterKeys { it == "hero" || it == "grid" || it == "collection" }) {
                go(place)
                val d = compose.density.density
                val bottom = compose.onRoot().fetchSemanticsNode().size.height - 60 * d
                val boxes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.OnClick))
                    .fetchSemanticsNodes()
                    .filter { it.layoutInfo.isPlaced && it.boundsInRoot.top < bottom && it.boundsInRoot.top > 70 * d && it.boundsInRoot.width > 0f }
                    .map { it.boundsInRoot }.sortedWith(compareBy({ it.top }, { it.left }))
                    .joinToString(" ") { "${(it.left / d).toInt()},${(it.top / d).toInt()},${(it.width / d).toInt()}x${(it.height / d).toInt()}" }
                got.appendLine("$s $name: $boxes")
            }
        }
        File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
            .resolve("newlook-bounds.txt").writeText(got.toString())
        assertEquals(BOUNDS.trim(), got.toString().trim())
    }

    private val BOUNDS = """
1.0 hero: 28,78,360x210 406,78,115x96 539,78,115x96 28,306,96x88
1.0 grid: 28,129,114x114
1.0 collection: 28,129,114x114
1.3 hero: 28,83,360x192 406,83,115x87 539,83,115x87 28,293,96x96 69,407,112x43
1.3 grid: 28,134,111x111 69,407,112x43
1.3 collection: 28,134,111x111 69,407,112x43
"""

    private val EXPECTED = """
1.0 apps=0 shut hero: L1 Home Add a tile Game, app or widget R1 A Play X Pin Select Menu
1.0 apps=0 shut pinned: L1 Home Add a tile Game, app or widget R1 A Play X Unpin Select Menu
1.0 apps=0 shut console: L1 Home Add a tile Game, app or widget R1 A Open Select Menu
1.0 apps=0 shut grid: L1 Home R1 A Play X Pin Select Menu B Back
1.0 apps=0 shut collection: L1 Home R1 A Play X Pin Select Menu B Back
1.0 apps=0 shut gametile: L1 Home R1 A Play Y Emulator X Pin Hold A Arrange Select Menu
1.0 apps=0 shut lastplayed: L1 Home R1 A Play Y Emulator X Pin Hold A Arrange Select Menu
1.0 apps=0 open hero: L1 Home Add a tile Game, app or widget R1 A Continue X Pin Select Menu
1.0 apps=0 open pinned: L1 Home Add a tile Game, app or widget R1 A Continue X Unpin Select Menu
1.0 apps=0 open console: L1 Home Add a tile Game, app or widget R1 A Open Select Menu
1.0 apps=0 open grid: L1 Home R1 A Continue X Pin Select Menu B Back
1.0 apps=0 open collection: L1 Home R1 A Continue X Pin Select Menu B Back
1.0 apps=0 open gametile: L1 Home R1 A Continue Y Emulator X Pin Hold A Arrange Select Menu
1.0 apps=0 open lastplayed: L1 Home R1 A Continue Y Emulator X Pin Hold A Arrange Select Menu
1.0 apps=5 shut hero: L1 Home Add a tile Game, app or widget R1 A Play X Pin Select Menu
1.0 apps=5 shut pinned: L1 Home Add a tile Game, app or widget R1 A Play X Unpin Select Menu
1.0 apps=5 shut console: L1 Home Add a tile Game, app or widget R1 A Open Select Menu
1.0 apps=5 shut grid: L1 Home R1 A Play X Pin Select Menu
1.0 apps=5 shut collection: L1 Home R1 A Play X Pin Select Menu
1.0 apps=5 shut gametile: L1 Home R1 A Play Y Emulator X Pin
1.0 apps=5 shut lastplayed: L1 Home R1 A Play Y Emulator X Pin
1.0 apps=5 open hero: L1 Home Add a tile Game, app or widget R1 A Continue X Pin Select Menu
1.0 apps=5 open pinned: L1 Home Add a tile Game, app or widget R1 A Continue Select Menu
1.0 apps=5 open console: L1 Home Add a tile Game, app or widget R1 A Open Select Menu
1.0 apps=5 open grid: L1 Home R1 A Continue X Pin Select Menu
1.0 apps=5 open collection: L1 Home R1 A Continue X Pin Select Menu
1.0 apps=5 open gametile: L1 Home R1 A Continue Y Emulator X Pin
1.0 apps=5 open lastplayed: L1 Home R1 A Continue Y Emulator X Pin
1.15 apps=0 shut hero: L1 Home Add a tile Game, app or widget R1 A Play X Pin Select Menu
1.15 apps=0 shut pinned: L1 Home Add a tile Game, app or widget R1 A Play X Unpin Select Menu
1.15 apps=0 shut console: L1 Home Add a tile Game, app or widget R1 A Open Select Menu
1.15 apps=0 shut grid: L1 Home R1 A Play X Pin Select Menu B Back
1.15 apps=0 shut collection: L1 Home R1 A Play X Pin Select Menu B Back
1.15 apps=0 shut gametile: L1 Home R1 A Play Y Emulator X Pin Hold A Arrange
1.15 apps=0 shut lastplayed: L1 Home R1 A Play Y Emulator X Pin Hold A Arrange
1.15 apps=0 open hero: L1 Home Add a tile Game, app or widget R1 A Continue X Pin Select Menu
1.15 apps=0 open pinned: L1 Home Add a tile Game, app or widget R1 A Continue X Unpin Select Menu
1.15 apps=0 open console: L1 Home Add a tile Game, app or widget R1 A Open Select Menu
1.15 apps=0 open grid: L1 Home R1 A Continue X Pin Select Menu B Back
1.15 apps=0 open collection: L1 Home R1 A Continue X Pin Select Menu B Back
1.15 apps=0 open gametile: L1 Home R1 A Continue Y Emulator Hold A Arrange Select Menu
1.15 apps=0 open lastplayed: L1 Home R1 A Continue Y Emulator Hold A Arrange Select Menu
1.15 apps=5 shut hero: L1 Home Add a tile Game, app or widget R1 A Play X Pin
1.15 apps=5 shut pinned: L1 Home Add a tile Game, app or widget R1 A Play X Unpin
1.15 apps=5 shut console: L1 Home Add a tile Game, app or widget R1 A Open Select Menu
1.15 apps=5 shut grid: L1 Home R1 A Play X Pin
1.15 apps=5 shut collection: L1 Home R1 A Play X Pin
1.15 apps=5 shut gametile: L1 Home R1 A Play Y Emulator X Pin
1.15 apps=5 shut lastplayed: L1 Home R1 A Play Y Emulator X Pin
1.15 apps=5 open hero: L1 Home Add a tile Game, app or widget R1 A Continue Select Menu
1.15 apps=5 open pinned: L1 Home Add a tile Game, app or widget R1 A Continue Select Menu
1.15 apps=5 open console: L1 Home Add a tile Game, app or widget R1 A Open Select Menu
1.15 apps=5 open grid: L1 Home R1 A Continue Select Menu
1.15 apps=5 open collection: L1 Home R1 A Continue Select Menu
1.15 apps=5 open gametile: L1 Home R1 A Continue Y Emulator
1.15 apps=5 open lastplayed: L1 Home R1 A Continue Y Emulator
1.3 apps=0 shut hero: L1 Home Add a tile Game, app or widget R1 A Play X Pin Select Menu
1.3 apps=0 shut pinned: L1 Home Add a tile Game, app or widget R1 A Play X Unpin Select Menu
1.3 apps=0 shut console: L1 Home Add a tile Game, app or widget R1 A Open Select Menu
1.3 apps=0 shut grid: L1 Home R1 A Play X Pin Select Menu B Back
1.3 apps=0 shut collection: L1 Home R1 A Play X Pin Select Menu B Back
1.3 apps=0 shut gametile: L1 Home R1 A Play Y Emulator X Pin Hold A Arrange
1.3 apps=0 shut lastplayed: L1 Home R1 A Play Y Emulator X Pin Hold A Arrange
1.3 apps=0 open hero: L1 Home Add a tile Game, app or widget R1 A Continue X Pin Select Menu
1.3 apps=0 open pinned: L1 Home Add a tile Game, app or widget R1 A Continue X Unpin Select Menu
1.3 apps=0 open console: L1 Home Add a tile Game, app or widget R1 A Open Select Menu
1.3 apps=0 open grid: L1 Home R1 A Continue X Pin Select Menu B Back
1.3 apps=0 open collection: L1 Home R1 A Continue X Pin Select Menu B Back
1.3 apps=0 open gametile: L1 Home R1 A Continue Y Emulator X Pin Hold A Arrange
1.3 apps=0 open lastplayed: L1 Home R1 A Continue Y Emulator X Pin Hold A Arrange
1.3 apps=5 shut hero: L1 Home Add a tile Game, app or widget R1 A Play X Pin
1.3 apps=5 shut pinned: L1 Home Add a tile Game, app or widget R1 A Play X Unpin
1.3 apps=5 shut console: L1 Home Add a tile Game, app or widget R1 A Open Select Menu
1.3 apps=5 shut grid: L1 Home R1 A Play X Pin
1.3 apps=5 shut collection: L1 Home R1 A Play X Pin
1.3 apps=5 shut gametile: L1 Home R1 A Play Y Emulator
1.3 apps=5 shut lastplayed: L1 Home R1 A Play Y Emulator
1.3 apps=5 open hero: L1 Home Add a tile Game, app or widget R1 A Continue Select Menu
1.3 apps=5 open pinned: L1 Home Add a tile Game, app or widget R1 A Continue Select Menu
1.3 apps=5 open console: L1 Home Add a tile Game, app or widget R1 A Open Select Menu
1.3 apps=5 open grid: L1 Home R1 A Continue Select Menu
1.3 apps=5 open collection: L1 Home R1 A Continue Select Menu
1.3 apps=5 open gametile: L1 Home R1 A Continue Y Emulator
1.3 apps=5 open lastplayed: L1 Home R1 A Continue Y Emulator
"""
}
