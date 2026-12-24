package app.wiis.launcher.home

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
import app.wiis.launcher.Session
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Round 2: "See all games" stays in Collections, and B goes back to where it was pressed (or to the first collection made meanwhile). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class PolishRound2HomeTest {
    class Games : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
            val c = MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size"))
            val id = DocumentsContract.getDocumentId(uri)
            if (id == "root") c.addRow(arrayOf<Any>("nes", "nes", DocumentsContract.Document.MIME_TYPE_DIR, 0L))
            if (id == "nes") listOf("Alpha.nes", "Beta.nes").forEach { c.addRow(arrayOf<Any>("nes/$it", it, "application/octet-stream", 10L)) }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    }

    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private var vm: HomeViewModel? = null
    private var watch: kotlinx.coroutines.Job? = null
    @After fun stop() { watch?.cancel(); vm?.viewModelScope?.cancel() }

    private fun pump(ms: Long = 8_000, until: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
            if (until()) return true
            Thread.sleep(15)
        }
        return until()
    }

    private fun model(): HomeViewModel {
        app.graph.artLibretro = false
        Robolectric.buildContentProvider(Games::class.java).create("new.docs")
        val tree = DocumentsContract.buildTreeDocumentUri("new.docs", "root")
        val found = RomScanner(app.contentResolver, app.graph.detector).scan(tree)
        app.graph.libraryStore.save(LibrarySnapshot(tree.toString(), System.currentTimeMillis(), found.games, found.unrecognized, found.unrecognizedExamples, false))
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, tree.toString()) }
        val model = HomeViewModel(app.graph).also { vm = it }
        watch = kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { model.state.collect {} }
        assertTrue(pump { model.state.value.games.size == 2 })
        pump(1_000) { false }
        return model
    }

    private fun HomeViewModel.focusKey(): String? { pump(500) { false }; return state.value.heroFocus?.key }

    @Test fun `see all games keeps the section and B returns to the empty card`() {
        val m = model()
        m.selectSection(Section.Collections)
        assertEquals(HomeViewModel.KEY_NO_COLLECTIONS, m.focusKey())
        m.openSystem(HomeModel.ALL, HomeViewModel.KEY_NO_COLLECTIONS)
        pump(500) { false }
        assertEquals(Section.Collections, m.state.value.section)
        assertEquals(2, m.state.value.viewGames.size)
        assertTrue(m.closeView())
        assertEquals(HomeViewModel.KEY_NO_COLLECTIONS, m.focusKey())
        assertEquals(Section.Collections, m.state.value.section)
    }

    @Test fun `a collection made inside See all is where B lands, and hiding it goes back to the empty card`() {
        val m = model()
        m.selectSection(Section.Collections)
        m.openSystem(HomeModel.ALL, HomeViewModel.KEY_NO_COLLECTIONS)
        m.createCollection("Mine", m.state.value.games.first())
        assertTrue(pump { m.state.value.collections.isNotEmpty() })
        val made = m.state.value.collections.first().id
        assertTrue(m.closeView())
        assertEquals(HomeViewModel.colKey(made), m.focusKey())
        m.state.value.collections.map { it.id }.forEach(m::hideCollection)
        assertTrue(pump { m.state.value.collections.isEmpty() })
        assertEquals(HomeViewModel.KEY_NO_COLLECTIONS, m.focusKey())
    }

    @Test fun `B after playing a game from a collection opened in Collections lands on its card`() {
        val m = model()
        val game = m.state.value.games.first()
        m.createCollection("Mine", game)
        assertTrue(pump { m.state.value.collections.isNotEmpty() })
        val id = m.state.value.collections.first().id
        m.selectSection(Section.Collections)
        m.openCollection(id)
        app.graph.shared.startSession(Session(game, "Emu", false, System.currentTimeMillis() - 60_000))
        m.onReturnedHome()
        assertEquals(HomeViewModel.gridKey(game), m.focusKey())
        assertTrue(m.closeView())
        assertEquals(HomeViewModel.colKey(id), m.focusKey())
        assertEquals(Section.Collections, m.state.value.section)
    }

    @Test fun `after playing from See all, B goes to the All games tile`() {
        val m = model()
        m.selectSection(Section.Collections)
        m.openSystem(HomeModel.ALL, HomeViewModel.KEY_NO_COLLECTIONS)
        assertTrue(pump { m.state.value.viewGames.isNotEmpty() })
        val game = m.state.value.viewGames.first()
        app.graph.shared.startSession(Session(game, "Emu", false, System.currentTimeMillis() - 60_000))
        m.onReturnedHome()
        assertEquals(HomeViewModel.gridKey(game), m.focusKey())
        assertTrue(m.closeView())
        assertEquals(HomeViewModel.sysKey(HomeModel.ALL), m.focusKey())
    }

    /**
     * Breaker: a collection opened from a tile below Home (the Games section). Removing its last game sends focus to the
     * collection's card, which only the Collections section draws, so the Games section is left with nothing focused.
     */
    @Test fun `breaker - last game removed from a collection opened from a tile keeps focus on screen`() {
        val m = model()
        val game = m.state.value.games.first()
        m.createCollection("Mine", game)
        assertTrue(pump { m.state.value.collections.isNotEmpty() })
        val id = m.state.value.collections.first().id
        m.openCollection(id, back = HomeViewModel.boardKey(1))
        assertTrue(pump { m.state.value.viewGames.isNotEmpty() })
        m.removeFromCollection(id, game)
        pump(500) { false }
        assertEquals(Section.Games, m.state.value.section)
        val key = m.state.value.heroFocus?.key
        assertTrue("focus is on $key, which the Games section does not draw", key != HomeViewModel.colKey(id))
    }

    /**
     * Breaker: removing the last tile below Home should bring the empty page back with focus on its card ("board:empty",
     * plan 3.4 and check 16). boardRemove sends focus to "hero" instead, which is drawn only once a game has been played.
     */
    @Test fun `breaker - removing the last tile below Home focuses the empty page's card`() {
        val m = model()
        assertTrue(pump { app.graph.boardLoaded.value })
        assertTrue(m.boardAdd(Board.GAME, m.state.value.games.first().stableKey, null, null))
        assertTrue(pump { m.state.value.board.tiles.any { !Board.isGap(it) } })
        m.boardRemove(m.state.value.board.tiles.first { !Board.isGap(it) }.id)
        // The page shows its empty card when no tile is placed (gaps do not count), as in BoardPage.kt.
        assertTrue(pump { m.state.value.board.tiles.none { !Board.isGap(it) } })
        assertEquals("board:empty", m.focusKey())
    }
}
