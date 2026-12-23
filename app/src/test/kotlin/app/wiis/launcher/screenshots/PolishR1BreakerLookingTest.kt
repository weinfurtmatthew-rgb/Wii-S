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

/** Breaker on 0.8.5 polish round 1 (08a2f2c): "Look for new games" pressed twice, pressed again, and a scan that fails. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class PolishR1BreakerLookingTest {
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

    /** Pressed twice fast: the words are said, the scan runs (and again once more), and the words go once the last scan is over. */
    @Test fun `pressing look for new games twice fast ends with no words left`() {
        seed()
        vm = HomeViewModel(graph)
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).also { it.launch { vm!!.state.collect {} } }
        show()
        assertTrue(waitFor { shown("Look for new games") })
        val saves0 = graph.libraryStore.saves.value
        compose.onAllNodesWithText("Look for new games")[0].performClick()
        compose.onAllNodesWithText("Look for new games")[0].performClick()
        assertTrue("the scans ran and saved", waitFor(30_000) { graph.libraryStore.saves.value > saves0 })
        assertTrue("the words go once the scans are over", waitFor(30_000) { graph.settingsSession.messages.value["games"] == null && !shown("Looking") })
        watch.cancel()
    }

    /** A folder that can't be listed: the scan fails, the words go, and the failure is said on the top screen. */
    @Test fun `look for new games on a folder that cannot be read ends with no words left`() {
        val (_, broken) = seed()
        graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, broken.toString()) }
        vm = HomeViewModel(graph)
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).also { it.launch { vm!!.state.collect {} } }
        show()
        assertTrue(waitFor { shown("Look for new games") })
        compose.onAllNodesWithText("Look for new games")[0].performClick()
        assertTrue("the words go once the failed scan is over", waitFor(30_000) { graph.settingsSession.messages.value["games"] == null && !shown("Looking") })
        watch.cancel()
    }
}
