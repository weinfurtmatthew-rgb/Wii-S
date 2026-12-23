package app.wiis.launcher.screenshots

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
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
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Breaker, round 7: the Games folder page after the folder is changed, and its "Looking…" message. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerRound7SettingsTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private var vm: HomeViewModel? = null
    @After fun stop() { vm?.viewModelScope?.cancel(); graph.shared.closeSettings() }

    class Docs : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
            if (id == "brokenfolder") return null // a folder that can't be read at all
            val c = MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size"))
            if (id == "romsfolder") repeat(30) { c.addRow(arrayOf<Any>("romsfolder/p$it", "Pad $it.nes", "application/octet-stream", 1L)) }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    }

    private fun waitFor(ms: Long = 30_000, cond: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { compose.waitForIdle(); if (cond()) return true; Thread.sleep(25) }
        return cond()
    }

    private fun shown(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun show() {
        graph.shared.openSettings(SettingsRoute("wiis", "games"))
        compose.setContent {
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val r by graph.shared.settings.collectAsState()
                Box(Modifier.fillMaxSize()) { r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) } }
            }
        }
    }

    private fun seed(): Pair<Uri, Uri> {
        Robolectric.buildContentProvider(Docs::class.java).create("breaker.settings7")
        val roms = DocumentsContract.buildTreeDocumentUri("breaker.settings7", "romsfolder")
        val broken = DocumentsContract.buildTreeDocumentUri("breaker.settings7", "brokenfolder")
        val pad = List(30) { Game("content://breaker.settings7/tree/romsfolder/document/romsfolder%2Fp$it", "breaker.settings7", "romsfolder/p$it", "Pad $it", "Pad $it.nes", "nes", 1) }
        graph.libraryStore.save(LibrarySnapshot(roms.toString(), 1L, pad))
        graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, roms.toString()) }
        graph.artLibretro = false
        return roms to broken
    }

    /**
     * BREAK (low): GamesDetail reloads on Settings messages and on the library's save counter only. Choosing another folder changes the
     * "rom_root" setting but saves nothing until its scan has a library to save; when that scan fails (an unreadable folder) or is ignored
     * because another scan is running, the page goes on naming the OLD folder and counting its games, though the setting and Home have moved on.
     * Repeat: Settings > Wii-S > Games folder; Change folder... and pick a folder Android can't list.
     */
    @Test fun `the games folder page names the folder that is set after a pick whose scan fails`() {
        val (roms, broken) = seed()
        vm = HomeViewModel(graph)
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).also { it.launch { vm!!.state.collect {} } }
        show()
        assertTrue("the page names the first folder", waitFor { shown("romsfolder") && shown("30 games") })
        vm!!.onFolderPicked(broken)
        waitFor(3_000) { false }
        assertTrue("the setting is the new folder", graph.prefs.getString(HomeViewModel.KEY_ROOT, null) == broken.toString())
        assertTrue("the page still names the old folder (romsfolder: ${shown("romsfolder")}) and its 30 games (${shown("30 games")}); the new one is brokenfolder: ${shown("brokenfolder")}", shown("brokenfolder") && !shown("30 games"))
        watch.cancel()
    }

    /**
     * BREAK (low): "Look for new games" says "Looking for new games…" under the row, and nothing says anything else when the scan ends; the
     * words stay up (they are only replaced by another message for the same row) for a scan that finished long ago.
     */
    @Test fun `looking for new games stops being said once the scan has finished`() {
        seed()
        vm = HomeViewModel(graph)
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).also { it.launch { vm!!.state.collect {} } }
        // A quick scan can be over between two looks at the screen: the words are watched as they change, not only looked for.
        // Unconfined: told inside the call that says them. A watcher that waits for its turn can find them already gone.
        val said = java.util.concurrent.CopyOnWriteArrayList<String?>()
        val sayings = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch { graph.settingsSession.messages.collect { said += it["games"] } }
        show()
        assertTrue(waitFor { shown("Look for new games") })
        compose.onAllNodesWithText("Look for new games")[0].performClick()
        assertTrue("it says it is looking", waitFor { shown("Looking for new games") || said.any { it?.contains("Looking for new games") == true } })
        sayings.cancel()
        assertTrue("the scan ended and saved", waitFor { graph.libraryStore.saves.value >= 2 })
        // The words go in the scan's finally, a moment after the save: wait for them to go (a fixed 2 s is not enough on a busy machine).
        // The page itself shows "Looking…" (the sentence is only the message behind it), so both are looked at.
        assertTrue("the page still says it is looking after the scan ended", waitFor(20_000) { graph.settingsSession.messages.value["games"] == null && !shown("Looking") })
        watch.cancel()
    }
}
