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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.Modifier
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.emulator.Game
import app.wiis.emulator.LibrarySnapshot
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tester, polish round 1 (commit 08a2f2c): "Look for new games" says "Looking for new games…" before it asks for the scan.
 * The scan is asked for by emitting on the graph's rescans flow; a collector that runs inside that emit reads the message
 * at the moment of the ask. If the words came after the ask, that read would find nothing.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class TesterLookingOrderTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private var vm: HomeViewModel? = null
    @After fun stop() { vm?.viewModelScope?.cancel(); graph.shared.closeSettings() }

    class Docs : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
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

    private fun seed() {
        Robolectric.buildContentProvider(Docs::class.java).create("tester.lookingorder")
        val roms = DocumentsContract.buildTreeDocumentUri("tester.lookingorder", "romsfolder")
        val pad = List(30) { Game("content://tester.lookingorder/tree/romsfolder/document/romsfolder%2Fp$it", "tester.lookingorder", "romsfolder/p$it", "Pad $it", "Pad $it.nes", "nes", 1) }
        graph.libraryStore.save(LibrarySnapshot(roms.toString(), 1L, pad))
        graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, roms.toString()) }
        graph.artLibretro = false
    }

    @Test fun `looking for new games is said before the scan is asked for`() {
        seed()
        vm = HomeViewModel(graph)
        val watch = CoroutineScope(Dispatchers.Main).also { it.launch { vm!!.state.collect {} } }
        // Unconfined: the read happens inside the emit that asks for the scan.
        val atAsk = java.util.concurrent.CopyOnWriteArrayList<String?>()
        val asks = CoroutineScope(Dispatchers.Unconfined).launch { graph.shared.rescans.collect { atAsk += graph.settingsSession.messages.value["games"] } }
        show()
        assertTrue("the button is on the page", waitFor { shown("Look for new games") })
        compose.onAllNodesWithText("Look for new games")[0].performClick()
        assertTrue("the scan was asked for", waitFor { atAsk.isNotEmpty() })
        asks.cancel()
        watch.cancel()
        assertTrue("every ask found the words already up, but found $atAsk", atAsk.all { it?.contains("Looking for new games") == true })
    }
}
