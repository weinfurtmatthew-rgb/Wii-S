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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Breaker, round 6: Settings › Wii-S › Games folder with games kept from a folder that couldn't be read, and Drop them. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerRound6SettingsTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private var vm: HomeViewModel? = null
    @After fun stop() { vm?.viewModelScope?.cancel(); graph.shared.closeSettings() }

    class Docs : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
            if (id == "dead") return null // a folder that can't be read at all
            if (clean) gate.await(30, TimeUnit.SECONDS)
            if (id == "snes" && !clean) return null // a folder that can't be read
            val c = MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size"))
            if (id == "root") {
                c.addRow(arrayOf<Any>("nes", "nes", DocumentsContract.Document.MIME_TYPE_DIR, 0L))
                c.addRow(arrayOf<Any>("snes", "snes", DocumentsContract.Document.MIME_TYPE_DIR, 0L))
            }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        companion object {
            /** False: the snes folder can't be read. True: every folder reads fine (empty), once [gate] is opened. */
            @Volatile var clean = false
            @Volatile var gate = CountDownLatch(1)
        }
    }

    private fun waitFor(ms: Long = 10_000, cond: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { compose.waitForIdle(); if (cond()) return true; Thread.sleep(25) }
        return cond()
    }

    private fun shown(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun seed(rootTree: Uri, snapshotRoot: Uri) {
        val pad = List(300) { Game("content://breaker.settings6/tree/root/document/nes%2Fp$it", "breaker.settings6", "nes/p$it", "Pad $it", "Pad $it.nes", "nes", 1) }
        val kept = Game("content://breaker.settings6/tree/root/document/snes%2F3", "breaker.settings6", "snes/3", "Kept", "Kept.sfc", "snes", 1)
        graph.libraryStore.save(LibrarySnapshot(snapshotRoot.toString(), 1L, pad + kept, keptIds = listOf("snes/3")))
        graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, rootTree.toString()) }
        graph.artLibretro = false
    }

    private fun show(route: SettingsRoute) {
        graph.shared.openSettings(route)
        compose.setContent {
            val spec by graph.themes.spec.collectAsState()
            WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val r by graph.shared.settings.collectAsState()
                Box(Modifier.fillMaxSize()) { r?.let { SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) } }
            }
        }
    }

    /**
     * BREAK (medium): GamesDetail reads the library once, and again only when a Settings message changes ("produceState(null, messages)").
     * "Look for new games" says "Looking for new games..." at once, so the page is read before the scan has finished; when a clean scan then
     * clears the kept games, nothing reloads the page: it keeps saying "N games kept from folders that couldn't be read" and keeps the Drop
     * them button, for a library that has none (Drop them then says "Dropped the games that were kept." and does nothing). The same happens
     * after Drop them itself whenever the page is read before the view model has saved (it failed 3 runs in 4 here).
     * Repeat: a library with one game kept from the snes folder; make the snes folder readable and empty; Settings > Wii-S > Games folder >
     * Look for new games; wait for the scan; the page still says it.
     */
    @Test fun `the games folder page stops saying games are kept once a clean scan has cleared them`() {
        Robolectric.buildContentProvider(Docs::class.java).create("breaker.settings6")
        Docs.clean = false; Docs.gate = CountDownLatch(1)
        val tree = DocumentsContract.buildTreeDocumentUri("breaker.settings6", "root")
        seed(tree, tree)
        vm = HomeViewModel(graph)
        val state = vm!!.state
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { state.collect {} }
        assertTrue("the view model has the library", waitFor { state.value.games.size == 301 })
        waitFor(1_500) { false } // the start-up scan (quiet, snes can't be read) leaves the saved library as it is
        assertTrue(graph.libraryStore.load()!!.keptIds == listOf("snes/3"))
        show(SettingsRoute("wiis", "games"))
        assertTrue("the page says games are kept", waitFor { shown("kept from folders that couldn't be read") })
        // The snes folder reads fine now (and is empty), but the scan has to wait for the gate: the page is read again in between.
        Docs.clean = true
        compose.onAllNodesWithText("Look for new games")[0].performClick()
        waitFor(1_000) { false }
        Docs.gate.countDown()
        assertTrue("the scan cleared the marker", waitFor { graph.libraryStore.load()?.keptIds?.isEmpty() == true })
        waitFor(3_000) { false }
        assertTrue("the page still says games are kept after the scan cleared them", !shown("kept from folders that couldn't be read"))
        watch.cancel()
    }

    /**
     * BREAK (low): the page shows the saved library's kept count under whatever folder is set now. Pick another folder (its scan fails, or
     * has not finished) and the page names the new folder, says "300 games" and "1 game kept from folders that couldn't be read", and offers
     * Drop them, for games of the old folder. GamesDetail never compares the saved library's rootUri with the folder in the settings.
     */
    @Test fun `the games folder page does not show the kept games of another folder`() {
        Robolectric.buildContentProvider(Docs::class.java).create("breaker.settings6")
        Docs.clean = false; Docs.gate = CountDownLatch(1)
        val old = DocumentsContract.buildTreeDocumentUri("breaker.settings6", "root")
        val other = DocumentsContract.buildTreeDocumentUri("breaker.settings6", "dead")
        seed(rootTree = other, snapshotRoot = old)
        show(SettingsRoute("wiis", "games"))
        assertTrue("the page names the new folder", waitFor { shown("Folder") && shown("Found") })
        assertTrue("the page shows another folder's kept games", !shown("kept from folders that couldn't be read"))
    }
}
