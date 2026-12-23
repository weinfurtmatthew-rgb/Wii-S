package app.wiis.launcher.launch

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisFonts
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.home.CollectionEntry
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroFocus
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeModel
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.home.SystemEntry
import app.wiis.launcher.settings.controls.LocalSettingsHost
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.controls.PreviewSettingsHost
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.launcher.ui.ImageSource
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The input lock of the launch sequence on the real Home screen (checks 14 and 16). These always run; the screenshots of the same
 * screen are in HeroScreenshots (only with -Pscreenshots).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi", application = Application::class)
class LaunchLockKeysTest {
    @get:Rule val compose = createComposeRule()
    private val spec = ThemeSpec()

    private val library = listOf("gba" to "Pixel Quest", "gba" to "Sky Garden", "nds" to "Star Courier", "nds" to "Puzzle Parade", "gc" to "Coral Drift")
        .map { (sys, title) -> Game("sample:$sys/$title", "sample", title, title, "$title.rom", sys, 1) }
    private val names = mapOf("gba" to "Game Boy Advance", "nds" to "Nintendo DS", "gc" to "GameCube")

    private fun home(): HomeUiState {
        val (hero, recent) = HomeModel.heroAndRecent(library, { 0L }, spec.layout.recentCount, spec.layout.showRecent)
        val systems = HomeModel.systems(library, names, emptyMap(), spec.layout.systemOrder)
        return HomeUiState(
            section = Section.Games, library = LibraryStatus.Ready, hero = hero, pinned = recent, systems = systems,
            allPreview = HomeModel.allTilePreview(hero, recent, systems),
            systemSamples = HomeModel.systemSamples(library, { 0L }, { false }, hero),
            heroFocus = HeroFocus(HomeViewModel.KEY_HERO, 1L),
        )
    }

    private val images = object : ImageSource {
        override val artUpdates: Flow<String> = emptyFlow()
        override suspend fun art(game: Game, sizePx: Int): Bitmap? = null
        override suspend fun icon(app: AppEntry): Bitmap? = null
    }

    private fun render(state: () -> HomeUiState, actions: HeroActions) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                WiisTheme(spec = spec, fonts = WiisFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalImageSource provides images, LocalSystemControls provides PreviewSystemControls(), LocalSettingsHost provides PreviewSettingsHost()) {
                        HeroHomeScreen(state(), DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(30) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }

    /** Every button but B is ignored while the sequence runs, silently; B asks to turn it back; focus does not move. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun launchLocksTheButtons() {
        val calls = ArrayList<String>()
        var state by mutableStateOf(home().let { it.copy(launching = it.hero, launchAnimated = true, launchLocked = true) })
        val actions = object : HeroActions by NoActions {
            override fun selectSection(section: Section) { calls += "section" }
            override fun cycleSection(delta: Int) { calls += "cycle" }
            override fun onStart() { calls += "start" }
            override fun openSettings(page: String?) { calls += "settings" }
            override fun launchGame(game: Game) { calls += "launch" }
            override fun openPicker(game: Game) { calls += "picker" }
            override fun togglePin(game: Game, fromRow: Boolean) { calls += "pin" }
            override fun focusGame(game: Game) { calls += "focus:" + game.title }
            override fun focusSystem(entry: SystemEntry) { calls += "focus:" + entry.name }
            override fun closeView(): Boolean { calls += "close"; return false }
            override fun cancelLaunch(): Boolean { calls += "cancel"; return true }
            override fun focusApplied() { state = state.copy(heroFocus = null) }
        }
        render({ state }, actions)
        calls.clear()
        val before = compose.onAllNodes(isFocused()).fetchSemanticsNodes().single().boundsInRoot
        for (key in listOf(Key.DirectionRight, Key.DirectionDown, Key.DirectionLeft, Key.DirectionUp, Key.ButtonA, Key.ButtonX, Key.ButtonY, Key.ButtonSelect, Key.ButtonStart, Key.ButtonL1, Key.ButtonR1, Key.Enter)) {
            compose.onNode(isFocused()).performKeyInput { pressKey(key) }
            settle()
        }
        check(calls.isEmpty()) { "ignored keys did something: $calls" }
        check(compose.onAllNodes(isFocused()).fetchSemanticsNodes().single().boundsInRoot == before) { "focus moved" }
        // B asks to turn the sequence back, once per press, and nothing else happens.
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonB) }
        settle()
        check(calls == listOf("cancel")) { "B did: $calls" }
        // A key that went down during the sequence does nothing when it is let go, even once the sequence is gone.
        calls.clear()
        compose.onNode(isFocused()).performKeyInput { keyDown(Key.ButtonA) }
        settle()
        state = state.copy(launchLocked = false, launchAnimated = false, launching = null)
        settle()
        compose.onNode(isFocused()).performKeyInput { keyUp(Key.ButtonA) }
        settle()
        check(calls.none { it == "launch" }) { "the released A launched: $calls" }
        // After the lock, A works again.
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        settle()
        check(calls.contains("launch")) { "A after the sequence: $calls" }
    }

    /** Check 16: Back and Escape cancel like B, once per press (a held key repeating does not cancel again), and a cancel is never turned into a launch. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun launchCancelKeys() {
        val calls = ArrayList<String>()
        val state = home().let { it.copy(launching = it.hero, launchAnimated = true, launchLocked = true) }
        val actions = object : HeroActions by NoActions {
            override fun launchGame(game: Game) { calls += "launch" }
            override fun cancelLaunch(): Boolean { calls += "cancel"; return true }
            override fun closeView(): Boolean { calls += "close"; return false }
        }
        render({ state }, actions)
        calls.clear()
        for (key in listOf(Key.Back, Key.Escape, Key.ButtonB)) {
            compose.onNode(isFocused()).performKeyInput { pressKey(key) }
            settle()
        }
        check(calls == listOf("cancel", "cancel", "cancel")) { "Back, Escape and B did: $calls" }
        calls.clear()
        // Held: the first down cancels, the repeats do not.
        for (repeat in 0..2) {
            val e = android.view.KeyEvent(0L, 0L, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BUTTON_B, repeat)
            compose.onNode(isFocused()).performKeyPress(androidx.compose.ui.input.key.KeyEvent(e))
        }
        settle()
        compose.onNode(isFocused()).performKeyPress(androidx.compose.ui.input.key.KeyEvent(android.view.KeyEvent(0L, 0L, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BUTTON_B, 0)))
        settle()
        check(calls == listOf("cancel")) { "a held B did: $calls" }
    }


    /**
     * A Start that went down before the sequence began and is still held when it does: the hold does not mature into the quick panel under the
     * overlay (fix round 2, item "held Start"). Control: the same hold with no sequence opens it.
     */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun aHeldStartDoesNotOpenQuickSettingsWhileLocked() {
        var state by mutableStateOf(home())
        val actions = object : HeroActions by NoActions { override fun focusApplied() { state = state.copy(heroFocus = null) } }
        render({ state }, actions)
        compose.onNode(isFocused()).performKeyInput { keyDown(Key.ButtonStart) }
        compose.mainClock.advanceTimeBy(100); compose.waitForIdle()
        state = state.copy(launching = state.hero, launchAnimated = true, launchLocked = true)
        compose.mainClock.advanceTimeBy(spec.motion.holdMs + 500L); compose.waitForIdle()
        settle()
        check(compose.onAllNodesWithText("All settings").fetchSemanticsNodes().isEmpty()) { "the held Start opened quick settings under the launch" }
        compose.onNode(isFocused()).performKeyInput { keyUp(Key.ButtonStart) }
        settle()
        check(compose.onAllNodesWithText("All settings").fetchSemanticsNodes().isEmpty()) { "the released Start opened quick settings under the launch" }
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun aHeldStartOpensQuickSettingsWhenNothingIsLocked() {
        var state by mutableStateOf(home())
        val actions = object : HeroActions by NoActions { override fun focusApplied() { state = state.copy(heroFocus = null) } }
        render({ state }, actions)
        compose.onNode(isFocused()).performKeyInput { keyDown(Key.ButtonStart) }
        compose.mainClock.advanceTimeBy(spec.motion.holdMs + 500L); compose.waitForIdle()
        settle()
        check(compose.onAllNodesWithText("All settings").fetchSemanticsNodes().isNotEmpty()) { "control: a held Start should open quick settings" }
    }

    private object NoActions : HeroActions {
        override fun selectSection(section: Section) = Unit
        override fun cycleSection(delta: Int) = Unit
        override fun onStart() = Unit
        override fun openSystem(id: String) = Unit
        override fun closeView() = false
        override fun openCollection(id: String) = Unit
        override fun focusCollection(entry: CollectionEntry) = Unit
        override fun keepCollection(id: String) = Unit
        override fun renameCollection(id: String, name: String) = Unit
        override fun hideCollection(id: String) = Unit
        override fun addToCollection(id: String, game: Game) = Unit
        override fun removeFromCollection(id: String, game: Game) = Unit
        override fun createCollection(name: String, game: Game) = Unit
        override fun openSettings(page: String?) = Unit
        override fun closeSettings() = Unit
        override fun focusGame(game: Game) = Unit
        override fun focusSystem(entry: SystemEntry) = Unit
        override fun focusApp(app: AppEntry) = Unit
        override fun launchGame(game: Game) = Unit
        override fun openPicker(game: Game) = Unit
        override fun togglePin(game: Game, fromRow: Boolean) = Unit
        override fun launchApp(app: AppEntry) = Unit
        override fun openDockPicker(slot: Int) = Unit
        override fun focusApplied() = Unit
        override fun quietMoves() = Unit
        override fun pickFolder() = Unit
        override fun rescan() = Unit
    }
}
