@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package app.wiis.launcher.screenshots

import android.content.ComponentName
import android.os.Process
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.emulator.OpenRecord
import app.wiis.launcher.AppGraph
import app.wiis.launcher.Focus
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.Board
import app.wiis.launcher.home.BoardTile
import app.wiis.launcher.home.BoardUi
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroFocus
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.SystemEntry
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode


private const val TITLE = "Star Courier"

private fun sample(title: String, system: String = "gba") = Game("sample:$system/$title", "sample", title, title, "$title.rom", system, 1)

/** An armed "Start over" must not wait for the next game. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class ContinueArmedBreakTest {
    @get:Rule val compose = createComposeRule()

    private val started = ArrayList<String>()
    private var state by mutableStateOf(HomeUiState())

    private val actions = object : HeroActions by NoActions {
        override fun startOver(game: Game) { started += game.title }
    }

    private fun home(title: String, focus: String, open: Boolean = true, canStartOver: Boolean = true, pinned: Boolean = true): HomeUiState {
        val hero = sample(title)
        val pin = sample(title, "nds")
        return HomeUiState(
            library = LibraryStatus.Ready,
            hero = hero,
            heroPlayedMillis = 3 * 3_600_000L,
            pinned = if (pinned) listOf(pin) else emptyList(),
            systems = listOf(SystemEntry("gba", "Game Boy Advance", 3), SystemEntry("nds", "Nintendo DS", 5)),
            games = listOf(hero, pin),
            dock = listOf("Browser", "Video", "Store", "Music").map { AppEntry(it, ComponentName("sample.${it.lowercase()}", "sample.Main"), Process.myUserHandle()) },
            heroFocus = HeroFocus(focus, 1L),
            openGames = if (open) mapOf(hero.stableKey to canStartOver, pin.stableKey to canStartOver) else emptyMap(),
        )
    }

    private fun show(initial: HomeUiState, dark: Boolean = false, scale: Float = 1f) {
        state = initial
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                    WiisTheme(spec = ThemeSpec().resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
    private fun press(key: Key) { compose.onNode(isFocused()).performKeyInput { pressKey(key) }; settle() }
    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size
    /** Hints the dock left out are composed but not placed. */
    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().count { it.layoutInfo.isPlaced }

    private fun walkTo(label: String) {
        repeat(12) {
            if (compose.onAllNodes(isFocused() and androidx.compose.ui.test.hasText(label)).fetchSemanticsNodes().isNotEmpty()) return
            press(Key.DirectionDown)
        }
        throw AssertionError("never reached $label")
    }

    private fun openArmed() {
        show(home(TITLE, HomeViewModel.KEY_HERO))
        press(Key.ButtonSelect)
        walkTo("Start over")
        press(Key.DirectionCenter)
        assertEquals(1, count("Press again to start over"))
    }

    @Test fun `going into the game from the bottom screen and back takes the question back`() {
        show(home(TITLE, HomeViewModel.KEY_HERO))
        press(Key.ButtonSelect)
        walkTo("Start over")
        press(Key.DirectionCenter)
        assertEquals(1, count("Press again to start over"))
        // The bottom screen's "Continue": the view model marks the launch, then onReturnedHome asks for the hero card.
        val hero = state.hero!!
        state = state.copy(launching = hero)
        settle()
        state = state.copy(launching = null, heroFocus = HeroFocus(HomeViewModel.KEY_HERO, 2L))
        settle()
        // Back from the game: one A, meant as Continue.
        press(Key.DirectionCenter)
        assertEquals("one press after playing closed the game", emptyList<String>(), started)
    }
}
