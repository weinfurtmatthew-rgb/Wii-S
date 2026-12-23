package app.wiis.launcher.hardening

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.emulator.Game
import app.wiis.emulator.LibrarySnapshot
import app.wiis.emulator.LibraryStore
import app.wiis.emulator.ScanResult
import app.wiis.launcher.settings.rows.keptGamesLine
import app.wiis.emulator.RomScanner
import app.wiis.emulator.SystemDetector
import app.wiis.launcher.Session
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import androidx.lifecycle.viewModelScope
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.SeriesFinder
import app.wiis.launcher.settings.rows.unreadableNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Audit fixes F1 (library save), F3 (series off the main thread) and F6 (partial scans), through the scanner and the view model. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LibraryFlowTest {

    private val viewModels = ArrayList<HomeViewModel>()
    /** A view model the test made; its scope is stopped when the test ends, so nothing of it runs on into the next test. */
    private fun started(vm: HomeViewModel): HomeViewModel = vm.also { viewModels += it }
    @org.junit.After fun stopViewModels() { viewModels.forEach { it.viewModelScope.cancel() } }

    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val context: Context get() = app

    class Doc(val id: String, val name: String, val dir: Boolean = false)

    class Fake : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
            if (id in broken) throw IllegalStateException("provider died")
            if (id in unreadable) return null
            val limit = cutAfter[id]
            val c = object : MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size")) {
                override fun onMove(oldPosition: Int, newPosition: Int): Boolean =
                    if (limit != null && newPosition >= limit) throw IllegalStateException("provider died while listing") else super.onMove(oldPosition, newPosition)
            }
            tree[id].orEmpty().forEach { c.addRow(arrayOf<Any>(it.id, it.name, if (it.dir) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream", 10L)) }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        companion object {
            var tree: Map<String, List<Doc>> = emptyMap()
            var unreadable: Set<String> = emptySet()
            var broken: Set<String> = emptySet()
            var cutAfter: Map<String, Int> = emptyMap()
        }
    }

    private fun setUp(unreadable: Set<String> = emptySet(), broken: Set<String> = emptySet()): Uri {
        Fake.tree = mapOf(
            "root" to listOf(Doc("nes", "nes", true), Doc("snes", "snes", true)),
            "nes" to listOf(Doc("nes/a", "Alpha.nes"), Doc("nes/b", "Beta.nes")),
            "snes" to listOf(Doc("snes/a", "Gamma.sfc")),
        )
        Fake.unreadable = unreadable
        Fake.broken = broken
        Fake.cutAfter = emptyMap()
        Robolectric.buildContentProvider(Fake::class.java).create("flow.docs")
        return DocumentsContract.buildTreeDocumentUri("flow.docs", "root")
    }

    private val detector get() = SystemDetector(app.graph.registry)

    @org.junit.Before fun noNetwork() { app.graph.artLibretro = false }

    private fun pump(ms: Long = 8_000, until: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
            if (until()) return true
            Thread.sleep(15)
        }
        return until()
    }

    private fun game(n: Int, sys: String = "nes") = Game("content://flow.docs/tree/root/document/$sys%2F$n", "flow.docs", "$sys/$n", "Title $n", "Title $n.nes", sys, 1)

    // ---- the scanner ----

    @Test fun `a folder below the root that answers null is named, and the scan is marked incomplete`() {
        val tree = setUp(unreadable = setOf("snes"))
        val r = RomScanner(context.contentResolver, detector).scan(tree)
        assertEquals(listOf("snes"), r.unreadable)
        assertTrue(r.truncated)
        assertEquals(2, r.games.size)
    }

    @Test fun `a folder below the root whose query throws is named too`() {
        val tree = setUp(broken = setOf("snes"))
        val r = RomScanner(context.contentResolver, detector).scan(tree)
        assertEquals(listOf("snes"), r.unreadable)
        assertEquals(2, r.games.size)
    }

    @Test fun `an unreadable root still fails the scan`() {
        val tree = setUp(unreadable = setOf("root"))
        assertTrue(runCatching { RomScanner(context.contentResolver, detector).scan(tree) }.exceptionOrNull() is java.io.IOException)
        val tree2 = setUp(broken = setOf("root"))
        assertTrue(runCatching { RomScanner(context.contentResolver, detector).scan(tree2) }.isFailure)
    }

    @Test fun `a clean scan lists nothing as unreadable`() {
        val r = RomScanner(context.contentResolver, detector).scan(setUp())
        assertTrue(r.unreadable.isEmpty())
        assertFalse(r.truncated)
    }

    // ---- the texts ----

    @Test fun `the unreadable folder texts`() {
        assertEquals("Couldn't read the \"snes\" folder, so some games may be missing.", HomeViewModel.unreadableMessage(listOf("snes")))
        assertEquals("Couldn't read 3 folders, so some games may be missing.", HomeViewModel.unreadableMessage(listOf("a", "b", "c")))
        assertEquals("Couldn't read \"snes\", so some games may be missing. Try Look for new games again.", unreadableNote(listOf("snes")))
        assertEquals("Couldn't read \"snes\" and \"psx\", so some games may be missing. Try Look for new games again.", unreadableNote(listOf("snes", "psx")))
        assertEquals("Couldn't read \"a\", \"b\" and \"c\", so some games may be missing. Try Look for new games again.", unreadableNote(listOf("a", "b", "c")))
        assertEquals("Couldn't read \"snes\", \"psx\" and 2 more, so some games may be missing. Try Look for new games again.", unreadableNote(listOf("snes", "psx", "gba", "nds")))
    }

    // ---- the view model ----

    private fun seedOldLibrary(tree: Uri) {
        val old = listOf(game(1), game(2), game(3, "snes"))
        app.graph.libraryStore.save(LibrarySnapshot(tree.toString(), 1L, old))
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, tree.toString()) }
    }

    @Test fun `a quiet scan that could not read a folder keeps the old library and says nothing, one you ask for replaces it and says so`() {
        val tree = setUp(unreadable = setOf("snes"))
        seedOldLibrary(tree)
        val vm = started(HomeViewModel(app.graph))
        val watch = kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        assertTrue(pump { vm.state.value.games.size == 3 })
        pump(2_000) { false }
        assertEquals(3, app.graph.libraryStore.load()!!.games.size)
        assertNull(vm.state.value.message)
        assertTrue(vm.state.value.library is LibraryStatus.Ready)

        vm.rescan()
        assertTrue(pump { vm.state.value.message != null })
        assertEquals("Couldn't read the \"snes\" folder, so some games may be missing.", vm.state.value.message)
        // The nes folder was read in full, so its old games are replaced by what is there now; the snes folder could not be read, so its saved game stays.
        assertEquals(listOf("nes/a", "nes/b", "snes/3"), app.graph.libraryStore.load()!!.games.map { it.documentId }.sorted())
        assertEquals(listOf("snes"), app.graph.libraryStore.load()!!.unreadable)
        assertTrue(vm.state.value.library is LibraryStatus.Ready)
        watch.cancel()
    }

    // ---- a folder that could not be read in full keeps its saved games ----

    private fun oldSnapshot(vararg docs: String) = LibrarySnapshot("t", 1L, docs.map { d -> val sys = d.substringBefore('/'); Game("content://flow.docs/tree/root/document/${d.replace("/", "%2F")}", "flow.docs", d, "T", d.substringAfterLast('/'), sys, 1) })
    private fun merged(old: LibrarySnapshot, r: app.wiis.emulator.ScanResult) = app.graph.libraryStore.keepFromIncompleteResult(old, r).games.map { it.documentId }.sorted()

    @Test fun `a folder cut off partway keeps the saved games it did not get to`() {
        val tree = setUp()
        Fake.cutAfter = mapOf("nes" to 1)
        val r = RomScanner(context.contentResolver, detector).scan(tree)
        assertEquals(listOf("nes/a", "snes/a"), r.games.map { it.documentId }.sorted())
        assertEquals(listOf("nes/a", "nes/b", "snes/a"), merged(oldSnapshot("nes/a", "nes/b", "snes/a", "snes/old"), r))
    }

    @Test fun `a later clean scan of that folder removes a game that has gone`() {
        val tree = setUp()
        val r = RomScanner(context.contentResolver, detector).scan(tree)
        assertTrue(r.incompleteFolderIds.isEmpty())
        // nes/gone is not in the folder any more, and nothing was cut, so nothing is kept.
        assertEquals(listOf("nes/a", "nes/b", "snes/a"), merged(oldSnapshot("nes/a", "nes/b", "nes/gone", "snes/a"), r))
    }

    @Test fun `a folder cut by the file limit keeps what it did not reach`() {
        // Ids that name their folders, as a real provider's do, so the cut folders' games can be told from the rest.
        Fake.tree = mapOf(
            "root" to listOf(Doc("root/nes", "nes", true), Doc("root/snes", "snes", true)),
            "root/nes" to listOf(Doc("root/nes/a", "Alpha.nes"), Doc("root/nes/b", "Beta.nes")),
            "root/snes" to listOf(Doc("root/snes/a", "Gamma.sfc")),
        )
        Fake.unreadable = emptySet(); Fake.broken = emptySet(); Fake.cutAfter = emptyMap()
        Robolectric.buildContentProvider(Fake::class.java).create("flow.docs")
        val r = RomScanner(context.contentResolver, detector, maxFiles = 3).scan(DocumentsContract.buildTreeDocumentUri("flow.docs", "root"))
        assertTrue(r.truncated)
        assertEquals("snes was never reached", listOf("root/nes/a", "root/nes/b"), r.games.map { it.documentId }.sorted())
        assertEquals(listOf("root/nes/a", "root/nes/b", "root/snes/a"), merged(oldSnapshot("root/nes/a", "root/nes/b", "root/snes/a"), r))
    }

    // ---- games kept from a folder that could not be read: counted, dropped on request, cleared by a clean scan, saved ----

    @Test fun `kept games are counted, saved with the library and cleared by a clean scan`() {
        val tree = setUp(unreadable = setOf("snes"))
        val r = RomScanner(context.contentResolver, detector).scan(tree)
        val kept = app.graph.libraryStore.keepFromIncompleteResult(oldSnapshot("nes/a", "snes/3", "snes/4"), r)
        assertEquals(listOf("snes/3", "snes/4"), kept.keptIds.sorted())
        assertEquals("2 games kept from folders that couldn't be read", keptGamesLine(kept.keptIds.size))
        assertEquals("1 game kept from folders that couldn't be read", keptGamesLine(1))
        // Saved and loaded again (a restart): the marker is still there.
        val file = File(app.filesDir, "kept-test-library.json").also { it.delete() }
        val store = LibraryStore(file)
        store.save(LibrarySnapshot("t", 1L, kept.games, keptIds = kept.keptIds))
        assertEquals(listOf("snes/3", "snes/4"), LibraryStore(file).load()!!.keptIds.sorted())
        // The folder reads in full later: nothing is kept, so the marker is empty.
        val clean = RomScanner(context.contentResolver, detector).scan(setUp())
        val after = app.graph.libraryStore.keepFromIncompleteResult(LibrarySnapshot("t", 2L, kept.games, keptIds = kept.keptIds), clean)
        assertTrue(after.keptIds.isEmpty())
        assertEquals(listOf("nes/a", "nes/b", "snes/a"), after.games.map { it.documentId }.sorted())
    }

    @Test fun `Drop them removes the kept games from the library and clears the marker`() {
        val tree = setUp(unreadable = setOf("snes"))
        val old = listOf(game(1), game(3, "snes"))
        app.graph.libraryStore.save(LibrarySnapshot(tree.toString(), 1L, old, keptIds = listOf("snes/3")))
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, tree.toString()) }
        val vm = started(HomeViewModel(app.graph))
        val watch = kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        assertTrue(pump { vm.state.value.games.size == 2 })
        app.graph.shared.requestDropKept()
        assertTrue(pump { vm.state.value.games.size == 1 })
        val saved = app.graph.libraryStore.load()!!
        assertEquals(listOf("nes/1"), saved.games.map { it.documentId })
        assertTrue(saved.keptIds.isEmpty())
        watch.cancel()
    }

    @Test fun `kept games are not slow to work out for a big library`() {
        val games = List(50_000) { Game("u$it", "flow.docs", "gba/Folder${it % 2000}/G$it.gba", "G$it", "G$it.gba", "gba", 1) }
        val next = ScanResult(listOf(game(1)), emptyMap(), emptyList(), incompleteFolderIds = List(3_000) { "other/F$it" })
        val t = System.nanoTime()
        app.graph.libraryStore.keepFromIncompleteResult(LibrarySnapshot("t", 1L, games), next)
        assertTrue("took ${(System.nanoTime() - t) / 1_000_000} ms", (System.nanoTime() - t) / 1_000_000 < 500)
    }

    /** Real titles holding a track word inside a longer word or name stay listed in a cut-off folder; only standalone track names are hidden. */
    @Test fun `titles that merely contain a track word are still games in a cut off folder`() {
        val names = listOf(
            "Spurious 2.bin", "Pistachio 3.bin", "Faixaria 2.bin", "Tracciato 3.bin", "Pistelli 1.bin", "Racetrack 2.bin",
            "Dirt Track 3 (USA).bin", "Soundtrack 2.bin", "Spurtrack 4.bin", "Zzz (Pista 01).bin", "Zzz (Faixa 02).bin", "Zzz (Traccia 3).bin",
        )
        Fake.tree = mapOf(
            "root" to listOf(Doc("root/psx", "psx", true)),
            "root/psx" to names.mapIndexed { i, n -> Doc("root/psx/$i", n) },
        )
        Fake.unreadable = emptySet(); Fake.broken = emptySet(); Fake.cutAfter = mapOf("root/psx" to names.size - 3)
        Robolectric.buildContentProvider(Fake::class.java).create("flow.docs")
        val r = RomScanner(context.contentResolver, detector).scan(DocumentsContract.buildTreeDocumentUri("flow.docs", "root"))
        assertEquals(names.take(names.size - 3).filter { !it.startsWith("Zzz") }.toSet(), r.games.map { it.fileName }.toSet())
    }

    @Test fun `an unreadable child folder keeps its saved games and the parent is replaced as usual`() {
        Fake.tree = mapOf(
            "root" to listOf(Doc("nes", "nes", true)),
            "nes" to listOf(Doc("nes/a", "Alpha.nes"), Doc("nes/sub", "more", true)),
            "nes/sub" to listOf(Doc("nes/sub/x", "Deep.nes")),
        )
        Fake.unreadable = setOf("nes/sub"); Fake.broken = emptySet(); Fake.cutAfter = emptyMap()
        Robolectric.buildContentProvider(Fake::class.java).create("flow.docs")
        val r = RomScanner(context.contentResolver, detector).scan(DocumentsContract.buildTreeDocumentUri("flow.docs", "root"))
        assertEquals(listOf("nes/sub"), r.incompleteFolderIds)
        // nes/old was in the parent, which was read in full: gone. nes/sub/x is under the folder that could not be read: stays.
        assertEquals(listOf("nes/a", "nes/sub/x"), merged(oldSnapshot("nes/a", "nes/old", "nes/sub/x"), r))
    }

    @Test fun `a library that cannot be saved still shows its games and says the storage may be full`() {
        val tree = setUp()
        File(app.filesDir, "library.json").delete()
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, tree.toString()) }
        // The save has no room: a non-empty directory sits where library.json would be renamed to.
        File(app.filesDir, "library.json/inner").apply { parentFile!!.mkdirs(); writeText("x") }
        val vm = started(HomeViewModel(app.graph))
        val watch = kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        assertTrue(pump { vm.state.value.games.size == 3 })
        assertTrue(pump { vm.state.value.message != null })
        assertEquals("Couldn't save the game list. The storage may be full.", vm.state.value.message)
        assertTrue(vm.state.value.library is LibraryStatus.Ready)
        watch.cancel()
        File(app.filesDir, "library.json").deleteRecursively()
    }

    @Test fun `the older of two quick libraries never overwrites the newer`() {
        val vm = started(HomeViewModel(app.graph))
        val watch = kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        val holdFirst = CountDownLatch(1)
        val first = listOf(game(1), game(2))
        val second = listOf(game(3), game(4), game(5))
        vm.findSeries = { list -> if (list == first) holdFirst.await(5, TimeUnit.SECONDS); SeriesFinder.find(list) }
        val a = kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.setGames(first, focusFirst = false) }
        val b = kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.setGames(second, focusFirst = false) }
        assertTrue(pump { vm.state.value.games.size == 3 })
        holdFirst.countDown()
        assertTrue(pump { a.isCompleted && b.isCompleted })
        assertEquals(second.map { it.uri }.toSet(), vm.state.value.games.map { it.uri }.toSet())
        watch.cancel()
    }

    @Test fun `coming back from a game and changing the layout do not work the series out again`() {
        val vm = started(HomeViewModel(app.graph))
        val watch = kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        var runs = 0
        vm.findSeries = { runs++; SeriesFinder.find(it) }
        val list = listOf(game(1), game(2))
        kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.setGames(list, focusFirst = false) }
        assertTrue(pump { vm.state.value.games.size == 2 })
        assertEquals(1, runs)
        app.graph.shared.startSession(Session(list[0], "Emu", false, System.currentTimeMillis() - 60_000))
        vm.onReturnedHome()
        pump(500) { false }
        assertEquals(1, runs)
        // A layout change.
        val spec = app.graph.themes.spec.value
        val changed = spec.copy(layout = spec.layout.copy(recentCount = spec.layout.recentCount + 1))
        val uri = Uri.parse("content://flow.docs/theme")
        shadowOf(context.contentResolver).registerInputStream(uri, java.io.ByteArrayInputStream(ThemeSpec.encode(changed).toByteArray()))
        assertTrue(app.graph.themes.import(uri).isSuccess)
        pump(800) { false }
        assertEquals(1, runs)
        watch.cancel()
    }

    @Test fun `buildHome and the other updates do not call the series finder, setGames does it only off the main thread`() {
        val text = File("src/main/kotlin/app/wiis/launcher/home/HomeViewModel.kt").readText()
        fun body(start: String): String {
            val from = text.indexOf(start)
            assertTrue("$start not found", from >= 0)
            return text.substring(from, text.indexOf("\n    }\n", from))
        }
        val buildHome = body("private fun buildHome(")
        assertFalse(buildHome.contains("SeriesFinder") || buildHome.contains("findSeries") || buildHome.contains("setHero") || buildHome.contains("publishHero"))
        val setGames = body("internal suspend fun setGames(")
        val at = setGames.indexOf("findSeries(")
        assertTrue(at > 0)
        assertTrue(setGames.substring(0, at).trimEnd().endsWith("withContext(Dispatchers.Default) {"))
        assertEquals("series is found in one place", 1, Regex("findSeries\\(").findAll(text).count())
    }

    @Test fun `a message from the bottom screen's dock reaches the top screen's message bar`() {
        val vm = started(HomeViewModel(app.graph))
        val watch = kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        pump(300) { false }
        app.graph.shared.say("Maps isn't installed any more.", error = true)
        assertTrue(pump { vm.state.value.message != null })
        assertEquals("Maps isn't installed any more.", vm.state.value.message)
        watch.cancel()
    }
}
