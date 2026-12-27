@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package app.wiis.launcher.screenshots

import android.content.ComponentName
import android.os.Process
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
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
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

private val dir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

/**
 * Continue playing, acceptance checks 12 and 16: every place a game can be focused (hero, pinned, system grid,
 * Game, Last played and Random tiles) offers Start over, and an open game loses no hint that fitted before.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class ContinueTesterTest {
    @get:Rule val compose = createComposeRule()

    private var state by mutableStateOf(HomeUiState())
    private var scale by mutableStateOf(1f)
    private var dark by mutableStateOf(false)

    private var title = "Star Courier"
    private fun game(system: String) = Game("sample:$system/$title", "sample", title, title, "$title.rom", system, 1)
    private val hero get() = game("gba")
    private val pin get() = game("nds")
    private val all get() = listOf(hero, pin)

    private val base get() = HomeUiState(
        library = LibraryStatus.Ready,
        hero = hero,
        heroPlayedMillis = 3 * 3_600_000L,
        pinned = listOf(pin),
        systems = listOf(SystemEntry("gba", "Game Boy Advance", 3), SystemEntry("nds", "Nintendo DS", 5)),
        games = all,
        dock = listOf("Browser", "Video", "Store", "Music").map { AppEntry(it, ComponentName("sample.${it.lowercase()}", "sample.Main"), Process.myUserHandle()) },
    )

    private fun tile(kind: String): HomeUiState {
        val tiles = Board.normalize(listOf(BoardTile(1, kind, if (kind == Board.GAME) hero.uri else "", "2x2")), 6, 3)
        return base.copy(heroFocus = HeroFocus(HomeViewModel.boardKey(1), 1L), board = BoardUi(tiles = tiles, games = mapOf(hero.uri to hero), random = hero))
    }

    private val places: Map<String, () -> HomeUiState> = linkedMapOf(
        "hero" to { base.copy(heroFocus = HeroFocus(HomeViewModel.KEY_HERO, 1L)) },
        "pinned" to { base.copy(heroFocus = HeroFocus(HomeViewModel.pinKey(pin), 1L)) },
        "grid" to { base.copy(view = HomeView.InSystem("gba"), viewGames = listOf(hero), heroFocus = HeroFocus(HomeViewModel.gridKey(hero), 1L)) },
        "collection" to {
            val c = CollectionEntry("c", "Favourites", listOf(hero), false)
            base.copy(collections = listOf(c), view = HomeView.InCollection("c"), viewGames = listOf(hero), heroFocus = HeroFocus(HomeViewModel.gridKey(hero), 1L))
        },
        "gametile" to { tile(Board.GAME) },
        "lastplayed" to { tile(Board.LAST_PLAYED) },
        "random" to { tile(Board.RANDOM) },
    )

    private fun setUp() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                    WiisTheme(spec = ThemeSpec().resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        androidx.compose.runtime.key(state.view, state.board.tiles, state.heroFocus) {
                            HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), NoActions) { _, _ -> }
                        }
                    }
                }
            }
        }
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }
    private fun go(s: HomeUiState) { compose.runOnUiThread { state = HomeUiState() }; settle(); compose.runOnUiThread { state = s }; settle() }
    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().count { it.layoutInfo.isPlaced }
    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size
    private fun press(key: Key) { compose.onNode(isFocused()).performKeyInput { pressKey(key) }; settle() }

    private fun open(s: HomeUiState) = s.copy(openGames = mapOf(hero.stableKey to true, pin.stableKey to true))

    private val words = listOf("Pin", "Unpin", "Menu", "Emulator", "Another", "Back", "Arrange", "Open")

    @Test fun `an open game keeps every hint it had - except X Pin at large text`() {
        setUp()
        val lost = ArrayList<String>()
        for (s in listOf(1f, 1.3f)) {
            compose.runOnUiThread { scale = s }
            for ((name, make) in places) {
                go(make())
                val before = words.associateWith { shown(it) }
                val playBefore = shown("Play")
                compose.onRoot().captureRoboImage(File(dir, "continue-tester-$name-${if (s == 1f) "1x" else "13x"}-closed.png").path)
                go(open(make()))
                val after = words.associateWith { shown(it) }
                compose.onRoot().captureRoboImage(File(dir, "continue-tester-$name-${if (s == 1f) "1x" else "13x"}.png").path)
                assertEquals("$name @$s: the A hint", 1, shown("Continue"))
                assertEquals("$name @$s: it was Play", 1, playBefore)
                for (w in words) if (after.getValue(w) < before.getValue(w)) lost += "$name@$s:$w"
            }
        }
        // The owner: X (pin) is what gives way, so "Select Menu" stays.
        assertEquals(listOf("hero@1.3:Pin", "pinned@1.3:Unpin", "grid@1.3:Pin", "collection@1.3:Pin", "gametile@1.3:Pin", "lastplayed@1.3:Pin"), lost)
    }

    @Test fun `long title on the card, closed and open`() {
        title = "The Legendary Adventures of the Star Courier and the Very Long Voyage"
        setUp()
        for ((suffix, s) in listOf("closed" to places.getValue("hero")(), "open" to open(places.getValue("hero")()))) {
            go(s)
            compose.onRoot().captureRoboImage(File(dir, "continue-tester-longtitle-$suffix.png").path)
        }
    }

    @Test fun `dark frames of each place`() {
        setUp()
        compose.runOnUiThread { dark = true }
        for ((name, make) in places) {
            go(open(make()))
            compose.onRoot().captureRoboImage(File(dir, "continue-tester-$name-1x-dark.png").path)
        }
    }

    @Test fun `Start over is in the menu of every kind of game, open ones only`() {
        setUp()
        for ((name, make) in places) {
            go(make())
            press(Key.ButtonSelect)
            assertEquals("$name closed: the menu is up", 1, compose.onAllNodes(hasText("Emulator") and hasAnyAncestor(hasTestTag("popup"))).fetchSemanticsNodes().size)
            assertEquals("$name closed", 0, count("Start over"))
            go(HomeUiState())
            go(open(make()))
            press(Key.ButtonSelect)
            assertEquals("$name open", 1, count("Start over"))
        }
    }
}
