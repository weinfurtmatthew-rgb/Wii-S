package app.wiis.launcher.screenshots

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.core.content.edit
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.emulator.LibrarySnapshot
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.PreviewSystemControls
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings > Games folder: Drop them removes the button that has focus; focus must land on Look for new games, not nowhere. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class DropFocusTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private var vm: HomeViewModel? = null
    @After fun stop() { vm?.viewModelScope?.cancel(); graph.shared.closeSettings() }

    private fun settle(steps: Int = 20) = repeat(steps) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }

    @Test fun focusMovesToLookForNewGamesAfterDrop() {
        val root = "content://nothing.here/tree/primary%3AROMs"
        val games = List(5) { Game("$root/document/primary%3AROMs%2Fsnes%2F$it", "nothing.here", "primary:ROMs/snes/$it", "Game $it", "Game $it.sfc", "snes", 1) }
        graph.prefs.edit(commit = true) { putString(HomeViewModel.KEY_ROOT, root) }
        graph.libraryStore.save(LibrarySnapshot(root, 1L, games, keptIds = games.take(2).map { it.documentId }))
        graph.artLibretro = false
        vm = HomeViewModel(graph)
        graph.shared.openSettings(SettingsRoute("wiis", "games"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                    }
                }
            }
        }
        settle()
        compose.onNodeWithText("Drop them").requestFocus()
        settle()
        compose.onNodeWithText("Drop them").assertIsFocused()
        compose.onNodeWithText("Drop them").performClick()
        settle()
        compose.onAllNodesWithText("Drop them").let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        // The view model drops them off the main thread, then the page reloads and the button is gone.
        var waited = 0
        while (compose.onAllNodesWithText("Drop them").fetchSemanticsNodes().isNotEmpty() && waited++ < 200) settle(1)
        settle()
        assertEquals("the button is gone", 0, compose.onAllNodesWithText("Drop them").fetchSemanticsNodes().size)
        assertEquals("exactly one node has focus", 1, compose.onAllNodes(isFocused()).fetchSemanticsNodes().size)
        compose.onNodeWithText("Look for new games").assertIsFocused()
        assertTrue(graph.libraryStore.load()!!.keptIds.isEmpty())
    }
}
