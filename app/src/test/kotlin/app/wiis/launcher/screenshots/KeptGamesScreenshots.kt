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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.core.content.edit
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
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Tester, round 6: Settings > Games folder with games kept from folders that could not be read, and the Drop them confirm. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class KeptGamesScreenshots {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    private fun settle(steps: Int = 20) = repeat(steps) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }

    private fun game(i: Int) = Game("content://x/tree/primary%3AROMs/document/primary%3AROMs%2Fsnes%2F$i", "x", "primary:ROMs/snes/$i", "Game $i", "Game $i.sfc", "snes", 1)

    private fun show(kept: Int, dark: Boolean) {
        graph.prefs.edit(commit = true) { putString(HomeViewModel.KEY_ROOT, "content://x/tree/primary%3AROMs") }
        val games = List(5) { game(it) }
        graph.libraryStore.save(LibrarySnapshot("content://x/tree/primary%3AROMs", 1L, games, keptIds = games.take(kept).map { it.documentId }))
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(SettingsRoute("wiis", "games"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                    }
                }
            }
        }
        settle()
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    @Test fun keptLineAndButtonLight() {
        show(3, false)
        compose.onNodeWithText("3 games kept from folders that couldn't be read").assertIsDisplayed()
        compose.onNodeWithText("Drop them").assertIsDisplayed()
        shot("kept-01-games-light")
    }

    @Test fun keptLineAndButtonDark() {
        show(3, true)
        compose.onNodeWithText("3 games kept from folders that couldn't be read").assertIsDisplayed()
        compose.onNodeWithText("Drop them").assertIsDisplayed()
        shot("kept-02-games-dark")
    }

    /** With Drop them focused the pane scrolls so the whole button shows, clear of the bottom fade. */
    private fun focusedDrop(dark: Boolean, name: String) {
        show(3, dark)
        compose.onNodeWithText("Drop them").requestFocus()
        settle()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithText("Drop them").fetchSemanticsNode().boundsInRoot
        val fade = 32f * compose.density.density
        assertTrue("Drop them is whole above the bottom fade: ${button.bottom} of ${root.bottom}", button.top >= root.top && button.bottom <= root.bottom - fade / 2)
        shot(name)
    }

    @Test fun dropThemFocusedLight() = focusedDrop(false, "kept-06-drop-focused-light")

    @Test fun dropThemFocusedDark() = focusedDrop(true, "kept-07-drop-focused-dark")

    @Test fun oneGameIsSingular() {
        show(1, false)
        compose.onNodeWithText("1 game kept from folders that couldn't be read").assertIsDisplayed()
    }

    @Test fun nothingKeptShowsNoLineAndNoButton() {
        show(0, false)
        compose.onNodeWithText("Look for new games").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("Drop them").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("kept from folders", substring = true).fetchSemanticsNodes().size)
        shot("kept-03-none-light")
    }

    private fun openConfirm(dark: Boolean): AtomicInteger {
        show(3, dark)
        val dropped = AtomicInteger()
        val watch = CoroutineScope(Dispatchers.Main).launch { graph.shared.dropKept.collect { dropped.incrementAndGet() } }
        compose.onNodeWithText("Drop them").performClick()
        settle()
        compose.onNodeWithText("Drop the kept games?").assertIsDisplayed()
        compose.onNodeWithText("They leave your library and its shelves. Their pins and collections stay saved but hidden, and come back if a later scan finds the games. Your files stay where they are.").assertIsDisplayed()
        return dropped
    }

    @Test fun confirmCancelDropsNothing() {
        val dropped = openConfirm(false)
        shot("kept-04-confirm-light")
        compose.onAllNodesWithText("Cancel").let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        settle()
        assertEquals(0, dropped.get())
        assertEquals(0, compose.onAllNodesWithText("Drop the kept games?").fetchSemanticsNodes().size)
        compose.onNodeWithText("3 games kept from folders that couldn't be read").assertIsDisplayed()
    }

    @Test fun confirmDropAsksTheViewModelOnce() {
        val dropped = openConfirm(true)
        shot("kept-05-confirm-dark")
        compose.onAllNodesWithText("Drop them").let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        settle()
        assertEquals(1, dropped.get())
        assertEquals(0, compose.onAllNodesWithText("Drop the kept games?").fetchSemanticsNodes().size)
    }

    // ---- round 7: the page follows the library, and a library for another folder says "Not scanned yet" ----

    private fun saveOther(kept: Int, root: String = "content://x/tree/primary%3AROMs") {
        val games = List(5) { game(it) }
        graph.libraryStore.save(LibrarySnapshot(root, 2L, games, keptIds = games.take(kept).map { it.documentId }))
    }

    @Test fun pageReloadsWhenTheLibraryIsSavedWithoutAnyMessage() {
        show(3, false)
        compose.onNodeWithText("3 games kept from folders that couldn't be read").assertIsDisplayed()
        saveOther(0)
        settle()
        assertEquals(0, compose.onAllNodesWithText("kept from folders", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("Drop them").fetchSemanticsNodes().size)
        saveOther(2)
        settle()
        compose.onNodeWithText("2 games kept from folders that couldn't be read").assertIsDisplayed()
    }

    private fun notScanned(dark: Boolean, name: String) {
        show(3, dark)
        saveOther(3, root = "content://x/tree/primary%3AOtherFolder")
        settle()
        compose.onNodeWithText("Not scanned yet").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("kept from folders", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("Drop them").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("games for", substring = true).fetchSemanticsNodes().size)
        compose.onNodeWithText("Look for new games").assertIsDisplayed()
        shot(name)
    }

    @Test fun notScannedYetLight() = notScanned(false, "kept-08-not-scanned-light")
    @Test fun notScannedYetDark() = notScanned(true, "kept-09-not-scanned-dark")
}
