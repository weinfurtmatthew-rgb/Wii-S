package app.wiis.launcher.hardening

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.LibrarySnapshot
import app.wiis.emulator.RomScanner
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Games folder says "nothing new" after "Look for new games" only when the ask really found nothing new. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class PolishR1NothingNewBreakTest {
    class Games : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
            val c = MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size"))
            val id = DocumentsContract.getDocumentId(uri)
            if (id == "root") c.addRow(arrayOf<Any>("nes", "nes", DocumentsContract.Document.MIME_TYPE_DIR, 0L))
            if (id == "nes") names.forEach { c.addRow(arrayOf<Any>("nes/$it", it, "application/octet-stream", 10L)) }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        companion object { @Volatile var names: List<String> = emptyList() }
    }

    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private var vm: HomeViewModel? = null
    @org.junit.After fun stop() { vm?.viewModelScope?.cancel() }

    private fun pump(ms: Long = 8_000, until: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
            if (until()) return true
            Thread.sleep(15)
        }
        return until()
    }

    /** A library of two games, then a third file is added and Settings' button is pressed [presses] times. */
    private fun lookAfterAddingAGame(presses: Int) {
        app.graph.artLibretro = false
        Games.names = listOf("Alpha.nes", "Beta.nes")
        Robolectric.buildContentProvider(Games::class.java).create("new.docs")
        val tree = DocumentsContract.buildTreeDocumentUri("new.docs", "root")
        val found = RomScanner(app.contentResolver, app.graph.detector).scan(tree)
        app.graph.libraryStore.save(LibrarySnapshot(tree.toString(), System.currentTimeMillis(), found.games, found.unrecognized, found.unrecognizedExamples, false))
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, tree.toString()) }
        val model = HomeViewModel(app.graph).also { vm = it }
        val watch = kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { model.state.collect {} }
        assertTrue(pump { model.state.value.games.size == 2 })
        pump(1_000) { false }

        Games.names = Games.names + "Gamma.nes"
        repeat(presses) { model.rescan() }
        assertTrue(pump { model.state.value.games.size == 3 && "games" !in app.graph.settingsSession.busy.value })
        pump(1_000) { false }
        assertTrue("both scans are over", "games" !in app.graph.settingsSession.busy.value)
        assertFalse("a game was just added, yet Games folder says \"nothing new\"", app.graph.settingsSession.nothingNew.value)
        watch.cancel()
    }

    @Test fun `one press that finds a game does not say nothing new`() = lookAfterAddingAGame(presses = 1)

    @Test fun `two quick presses that find a game do not say nothing new`() = lookAfterAddingAGame(presses = 2)
}
