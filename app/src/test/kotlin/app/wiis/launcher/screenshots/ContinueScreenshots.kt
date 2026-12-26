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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

private const val SHORT = "Star Courier"
private const val LONG = "The Legendary Adventures of the Star Courier and the Very Long Voyage"

private fun game(title: String, system: String = "gba") = Game("sample:$system/$title", "sample", title, title, "$title.rom", system, 1)

/** Continue playing on the top screen: the chip, the A hint, and Start over in the Select menu. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class ContinueScreenshots {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val started = ArrayList<String>()
    private var state by mutableStateOf(HomeUiState())

    private val actions = object : HeroActions by NoActions {
        override fun startOver(game: Game) { started += game.title }
    }

    private fun home(title: String, focus: String, open: Boolean = true, canStartOver: Boolean = true, pinned: Boolean = true): HomeUiState {
        val hero = game(title)
        val pin = game(title, "nds")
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
    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    private fun press(key: Key) { compose.onNode(isFocused()).performKeyInput { pressKey(key) }; settle() }
    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size
    /** Hints the dock left out are composed but not placed. */
    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().count { it.layoutInfo.isPlaced }

    private fun chip(title: String, dark: Boolean, scale: Float, name: String) {
        show(home(title, HomeViewModel.KEY_HERO), dark, scale)
        assertEquals("the chip", 1, count("Continue playing"))
        assertEquals("the old chip is gone", 0, count("Jump back in"))
        assertEquals("the hint", 1, shown("Continue"))
        assertEquals("Select Menu stays", 1, shown("Menu"))
        // At 1.3x the three don't fit: X (pin) is the one that gives way.
        assertEquals(if (scale == 1f) 1 else 0, shown("Pin"))
        shot(name)
    }

    @Test fun chipShort() = chip(SHORT, false, 1f, "continue-hero-1x")
    @Test fun chipShortDark() = chip(SHORT, true, 1f, "continue-hero-1x-dark")
    @Test fun chipShortLarge() = chip(SHORT, false, 1.3f, "continue-hero-13x")
    @Test fun chipShortLargeDark() = chip(SHORT, true, 1.3f, "continue-hero-13x-dark")
    @Test fun chipLong() = chip(LONG, false, 1f, "continue-hero-long-1x")
    @Test fun chipLongDark() = chip(LONG, true, 1f, "continue-hero-long-1x-dark")
    @Test fun chipLongLarge() = chip(LONG, false, 1.3f, "continue-hero-long-13x")
    @Test fun chipLongLargeDark() = chip(LONG, true, 1.3f, "continue-hero-long-13x-dark")

    /** "The…" beside the chip says nothing: the chip goes below and the name gets the room. */
    @Test fun `a long name is never cut to its article`() {
        show(home(LONG, HomeViewModel.KEY_HERO, pinned = false))
        assertEquals(0, count("The…"))
        assertEquals("with the room below, several words show", 1, count("The Legendary Adventures of…"))
    }

    private fun pinned(dark: Boolean, scale: Float, name: String) {
        show(home(SHORT, HomeViewModel.pinKey(game(SHORT, "nds"))), dark, scale)
        shot(name)
        for (word in listOf("Continue", "Menu")) assertEquals("the whole hint $word", 1, shown(word))
        assertEquals(if (scale == 1f) 1 else 0, shown("Unpin"))
    }

    @Test fun pinnedHints() = pinned(false, 1f, "continue-pinned-1x")
    @Test fun pinnedHintsDark() = pinned(true, 1f, "continue-pinned-1x-dark")
    @Test fun pinnedHintsLarge() = pinned(false, 1.3f, "continue-pinned-13x")
    @Test fun pinnedHintsLargeDark() = pinned(true, 1.3f, "continue-pinned-13x-dark")

    @Test fun `a game that is not open keeps X Pin at large text`() {
        show(home(SHORT, HomeViewModel.KEY_HERO, open = false), scale = 1.3f)
        assertEquals(1, shown("Play"))
        assertEquals(1, shown("Pin"))
    }

    @Test fun `a game that is not open reads as before`() {
        show(home(SHORT, HomeViewModel.KEY_HERO, open = false))
        assertEquals(1, count("Jump back in"))
        assertEquals(1, count("Play"))
        assertEquals(0, count("Continue"))
        press(Key.ButtonSelect)
        assertEquals(0, count("Start over"))
    }

    @Test fun `a tile below Home reads Continue too`() {
        val g = game(SHORT)
        val tiles = Board.normalize(listOf(BoardTile(1, Board.GAME, g.uri, "2x2")), 6, 3)
        show(home(SHORT, HomeViewModel.boardKey(1)).copy(board = BoardUi(tiles = tiles, games = mapOf(g.uri to g))))
        assertEquals(1, count("Continue"))
        press(Key.ButtonSelect)
        assertEquals(1, count("Start over"))
    }

    private fun menu(dark: Boolean, scale: Float, name: String) {
        show(home(LONG, HomeViewModel.KEY_HERO), dark, scale)
        press(Key.ButtonSelect)
        assertEquals(1, count("Start over"))
        shot("$name-menu")
        walkTo("Start over")
        press(Key.DirectionCenter)
        assertEquals("the first press only asks", emptyList<String>(), started)
        assertEquals(1, count("Press again to start over"))
        shot("$name-menu-confirm")
    }

    @Test fun startOverMenu() = menu(false, 1f, "continue-1x")
    @Test fun startOverMenuDark() = menu(true, 1f, "continue-1x-dark")
    @Test fun startOverMenuLarge() = menu(false, 1.3f, "continue-13x")
    @Test fun startOverMenuLargeDark() = menu(true, 1.3f, "continue-13x-dark")

    private fun walkTo(label: String) {
        repeat(12) {
            if (compose.onAllNodes(isFocused() and androidx.compose.ui.test.hasText(label)).fetchSemanticsNodes().isNotEmpty()) return
            press(Key.DirectionDown)
        }
        throw AssertionError("never reached $label")
    }

    private fun openArmed() {
        show(home(SHORT, HomeViewModel.KEY_HERO))
        press(Key.ButtonSelect)
        walkTo("Start over")
        press(Key.DirectionCenter)
        assertEquals(1, count("Press again to start over"))
    }

    @Test fun `the second press starts over`() {
        openArmed()
        press(Key.DirectionCenter)
        assertEquals(listOf(SHORT), started)
        assertEquals("the menu is gone", 0, count("Start over") + count("Press again to start over"))
    }

    @Test fun `leaving Home or launching closes the menu`() {
        openArmed()
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        settle()
        assertEquals(0, count("Press again to start over") + count("Start over"))
    }

    @Test fun `moving away takes the question back`() {
        openArmed()
        press(Key.DirectionUp)
        assertEquals(0, count("Press again to start over"))
        assertEquals(1, count("Start over"))
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals("asks again", emptyList<String>(), started)
    }

    @Test fun `B, Select and Start cancel`() {
        openArmed()
        for (key in listOf(Key.ButtonB, Key.ButtonSelect, Key.ButtonStart)) {
            if (count("Press again to start over") == 0) {
                press(Key.ButtonSelect)
                walkTo("Start over")
                press(Key.DirectionCenter)
            }
            press(key)
            assertEquals("$key", 0, count("Press again to start over"))
        }
        assertEquals(emptyList<String>(), started)
    }

    @Test fun `no Start over where the emulator does not allow it`() {
        show(home(SHORT, HomeViewModel.KEY_HERO, canStartOver = false))
        press(Key.ButtonSelect)
        assertEquals(1, count("Emulator…"))
        assertEquals(0, count("Start over"))
    }
}

/** The bottom screen's button and hints for an open game. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi")
class ContinueBottomScreenshots {
    @get:Rule val compose = createComposeRule()

    private val application get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val playing = game("Star Courier and the Very Long Voyage")

    private fun open() {
        val pkg = "com.retroarch"
        shadowOf(application.packageManager).addActivityIfNotPresent(ComponentName(pkg, "com.retroarch.browser.retroactivity.RetroActivityFuture"))
        graph.openGames.save(OpenRecord(pkg, playing.stableKey, "x", "retroarch", emptyMap(), graph.openGames.bootCount(), graph.openGames.updateTime(pkg)!!, 1L))
    }

    private fun show(dark: Boolean, scale: Float, name: String, hints: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        graph.setAppearance(if (dark) "dark" else "light")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val spec by graph.themes.spec.collectAsState()
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                // The art dock's hints are a theme choice, off by default.
                val look = if (hints) spec.copy(companion = spec.companion.copy(showHints = true)) else spec
                WiisTheme(spec = look.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) { content() }
            }
        }
        repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
        compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)
    }

    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    private fun details(dark: Boolean, scale: Float, name: String) {
        open()
        graph.shared.setFocus(Focus.OnGame(playing))
        show(dark, scale, name) { app.wiis.launcher.companion.CompanionScreen() }
        assertEquals(1, count("Continue"))
        assertEquals(0, count("Play"))
        val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithText("Continue", useUnmergedTree = true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layout) }
        assertEquals("the word is not broken", 1, layout.first().lineCount)
    }

    @Test fun button() = details(false, 1f, "continue-bottom-1x")
    @Test fun buttonDark() = details(true, 1f, "continue-bottom-1x-dark")
    @Test fun buttonLarge() = details(false, 1.3f, "continue-bottom-13x")
    @Test fun buttonLargeDark() = details(true, 1.3f, "continue-bottom-13x-dark")

    @Test fun buttonLargePinned() {
        graph.togglePin(playing.stableKey)
        details(false, 1.3f, "continue-bottom-13x-pinned")
        val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithText("Unpin", useUnmergedTree = true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layout) }
        assertEquals("Unpin is not broken either", 1, layout.first().lineCount)
    }

    @Test fun `the Emulator row names the emulator the game is open in`() {
        val pkg = "me.magnum.melonds"
        shadowOf(application.packageManager).addActivityIfNotPresent(ComponentName(pkg, "me.magnum.melonds.ui.emulator.EmulatorActivity"))
        val ds = game("Star Courier", "nds")
        graph.openGames.save(OpenRecord(pkg, ds.stableKey, "x", "retroarch", emptyMap(), graph.openGames.bootCount(), graph.openGames.updateTime(pkg)!!, 1L))
        graph.shared.setFocus(Focus.OnGame(ds))
        show(false, 1f, "continue-bottom-emulator") { app.wiis.launcher.companion.CompanionScreen() }
        assertEquals("the one Continue goes to, not the system's default", 1, count("RetroArch"))
        assertEquals(0, count("melonDS"))
    }

    private fun dock(dark: Boolean, scale: Float, name: String) {
        show(dark, scale, name, hints = true) {
            app.wiis.launcher.companion.ArtDockScreen(Focus.OnGame(playing), null, null, emptyList(), {}, {}, { it }, openGames = setOf(playing.stableKey))
        }
        assertEquals(1, count("Continue"))
    }

    @Test fun artDock() = dock(false, 1f, "continue-artdock-1x")
    @Test fun artDockDark() = dock(true, 1f, "continue-artdock-1x-dark")
    @Test fun artDockLarge() = dock(false, 1.3f, "continue-artdock-13x")
    @Test fun artDockLargeDark() = dock(true, 1.3f, "continue-artdock-13x-dark")
}
