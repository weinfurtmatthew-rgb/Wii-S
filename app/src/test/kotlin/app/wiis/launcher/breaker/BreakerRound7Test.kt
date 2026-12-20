package app.wiis.launcher.breaker

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorRegistry
import app.wiis.emulator.Game
import app.wiis.emulator.LibrarySnapshot
import app.wiis.emulator.LibraryStore
import app.wiis.emulator.RomScanner
import app.wiis.emulator.SystemDetector
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.SeriesFinder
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
import java.io.File
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Breaker, round 7: the library lock, Drop them against scans, a folder picked during a scan, the ancestor walk across id styles,
 * and the temp files writeAtomically leaves. Tests named "control" hold today.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class BreakerRound7Test {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val context: Context get() = app
    private val viewModels = ArrayList<HomeViewModel>()
    private fun started(vm: HomeViewModel) = vm.also { viewModels += it }
    @After fun stop() { viewModels.forEach { it.viewModelScope.cancel() }; Tree7.reset() }

    class Tree7 : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
            entered += id
            gates[id]?.await(30, TimeUnit.SECONDS)
            if (id in dead) return null
            val limit = cut[id]
            val c = object : MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size")) {
                override fun onMove(oldPosition: Int, newPosition: Int): Boolean =
                    if (limit != null && newPosition >= limit) throw IllegalStateException("provider died while listing") else super.onMove(oldPosition, newPosition)
            }
            tree[id].orEmpty().forEach { (docId, name, dir) -> c.addRow(arrayOf<Any>(docId, name, if (dir) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream", 10L)) }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        companion object {
            @Volatile var tree: Map<String, List<Triple<String, String, Boolean>>> = emptyMap()
            @Volatile var dead: Set<String> = emptySet()
            @Volatile var cut: Map<String, Int> = emptyMap()
            @Volatile var gates: Map<String, CountDownLatch> = emptyMap()
            val entered: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
            fun reset() { tree = emptyMap(); dead = emptySet(); cut = emptyMap(); gates = emptyMap(); entered.clear() }
        }
    }

    private fun f(id: String, name: String) = Triple(id, name, false)
    private fun d(id: String, name: String) = Triple(id, name, true)
    private val authority = "breaker.docs7"
    private fun tree(root: String): Uri {
        Robolectric.buildContentProvider(Tree7::class.java).create(authority)
        return DocumentsContract.buildTreeDocumentUri(authority, root)
    }
    private fun oldGame(id: String) = Game("content://$authority/tree/x/document/${Uri.encode(id)}", authority, id, "T ${id.substringAfterLast('/')}", id.substringAfterLast('/') + ".nes", "nes", 1)

    private fun pump(ms: Long = 10_000, until: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
            if (until()) return true
            Thread.sleep(15)
        }
        return until()
    }

    private val libraryFile get() = File(app.filesDir, "library.json")

    // ================= a folder picked while another folder is being scanned =================

    /**
     * BREAK (medium): onFolderPicked saves the new folder and calls rescan(), and rescan() returns at once while a scan is running
     * (`if (scanning) return`). Round 7 keeps `scanning` on through the scan's keep, save and show, so the window is longer than before.
     * The running scan belongs to the OLD folder: it saves the old folder's games as the library, the new folder is never scanned, and
     * Settings says "Not scanned yet" for it with no scan to come (Home still shows the old folder's games).
     * Repeat: set the games folder (its scan takes a while: an SD card), choose another folder before it ends.
     */
    @Test fun `a folder picked while the first folder is still being scanned gets scanned`() {
        Tree7.tree = mapOf(
            "a" to listOf(f("a/x", "A1.nes")),
            "b" to listOf(f("b/y", "B1.nes"), f("b/z", "B2.nes")),
        )
        val gate = CountDownLatch(1)
        Tree7.gates = mapOf("a" to gate)
        val treeA = tree("a"); val treeB = tree("b")
        libraryFile.delete()
        app.graph.artLibretro = false
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, treeA.toString()) }
        val vm = started(HomeViewModel(app.graph))
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).also { it.launch { vm.state.collect {} } }
        assertTrue("the scan of folder a started", pump { "a" in Tree7.entered })
        vm.onFolderPicked(treeB)
        gate.countDown()
        assertTrue(pump { vm.state.value.library is LibraryStatus.Ready })
        pump(3_000) { libraryFile.exists() && "b" in Tree7.entered }
        watch.cancel()
        val saved = app.graph.libraryStore.load()
        assertEquals("the folder set now", treeB.toString(), app.graph.prefs.getString(HomeViewModel.KEY_ROOT, null))
        assertEquals("the saved library belongs to the folder set now (folder b was scanned: ${"b" in Tree7.entered})", treeB.toString(), saved?.rootUri)
    }

    // ================= temp files =================

    /**
     * BREAK (medium): nothing sweeps the .tmp files a killed write leaves (proved in emulator/BreakerRound7Test), so they stay for good: those
     * of the old fixed names too, left by every earlier version. Repeat: leave one of each beside the files the app writes, start the app's graph.
     */
    @Test fun `starting the app removes the temp files a killed write left`() {
        val stray = listOf(
            File(app.filesDir, "library.json.1a2b3c4d.tmp"), File(app.filesDir, "library.json.tmp"), File(app.filesDir, "theme.json.deadbeef.tmp"),
            File(app.filesDir, "collections.json.0badf00d.tmp"), File(app.filesDir, "art/nes/abc.img.cafef00d.tmp"), File(app.filesDir, "art/index.json.12345678.tmp"), File(app.filesDir, "tmp/library.json.99999999.tmp"),
        )
        stray.forEach { it.parentFile!!.mkdirs(); it.writeText("half a file") }
        app.graph.scope.cancel()
        val graph = AppGraph(app)
        graph.art
        graph.libraryStore.load()
        val vm = started(HomeViewModel(graph))
        pump(1_500) { false }
        graph.scope.cancel()
        assertEquals("temp files still there", emptyList<String>(), stray.filter { it.exists() }.map { it.name })
    }

    /**
     * BREAK (low): res/xml/data_extraction_rules.xml leaves library.json out of cloud backup and device transfer by its exact name. The temp
     * file a save writes first ("library.json.<hex>.tmp", in the same folder) is a different name, so a backup taken during a save, or after a
     * killed one, carries the whole library (folder URIs, every game) to the cloud and to the new device, which the rules say must not happen.
     */
    @Test fun `the backup rules also leave out the library's temp files`() {
        val xml = File("src/main/res/xml/data_extraction_rules.xml").readText()
        val excluded = Regex("""<exclude domain="file" path="([^"]+)"""").findAll(xml).map { it.groupValues[1] }.toList()
        // Android's rules take literal paths and folders, no wildcards, so a save writes its temp file into the folder LibraryStore.TEMP_DIR, which the rules exclude.
        val tmp = "${LibraryStore.TEMP_DIR}/library.json.1a2b3c4d.tmp"
        val covered = excluded.any { it == tmp || (it.endsWith("/") && tmp.startsWith(it)) || (it.contains("*") && Regex(it.replace(".", "\\.").replace("*", ".*")).matches(tmp)) }
        assertTrue("excluded: $excluded; library temp file covered: $covered", covered)
    }

    // ================= Drop them and a scan, one at a time =================

    private fun seedKept(): Pair<Uri, List<String>> {
        // root > nes (3 games), snes (unreadable). The library already holds 2 games of snes: they are kept by every scan.
        Tree7.tree = mapOf(
            "root" to listOf(d("nes", "nes"), d("snes", "snes")),
            "nes" to listOf(f("nes/a", "Alpha.nes"), f("nes/b", "Beta.nes"), f("nes/c", "Gamma.nes")),
        )
        Tree7.dead = setOf("snes")
        val t = tree("root")
        val old = listOf("nes/a", "nes/b", "nes/c", "snes/k1", "snes/k2").map { oldGame(it) }
        app.graph.libraryStore.save(LibrarySnapshot(t.toString(), 1L, old, keptIds = listOf("snes/k1", "snes/k2")))
        app.graph.prefs.edit { putString(HomeViewModel.KEY_ROOT, t.toString()) }
        app.graph.artLibretro = false
        return t to listOf("snes/k1", "snes/k2")
    }

    /**
     * Control: Drop them asked while a scan is in its keep, save and show (held there by the series step) waits its turn, then applies: no
     * deadlock, the scan's save is not lost to it and the games kept by that scan are the ones dropped; the file and the screen agree.
     */
    @Test fun `control - drop them asked in the middle of a scan's save waits, then drops what that scan kept`() {
        val (_, kept) = seedKept()
        val vm = started(HomeViewModel(app.graph))
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).also { it.launch { vm.state.collect {} } }
        assertTrue(pump { vm.state.value.games.size == 5 && vm.state.value.library is LibraryStatus.Ready })
        pump(1_000) { false }
        val hold = CountDownLatch(1); val inside = CountDownLatch(1)
        vm.findSeries = { list -> inside.countDown(); hold.await(20, TimeUnit.SECONDS); SeriesFinder.find(list) }
        vm.rescan()
        assertTrue("the scan reached its show step", pump { inside.count == 0L })
        app.graph.shared.requestDropKept()
        pump(500) { false }
        assertEquals("Drop waits behind the scan: nothing dropped yet", kept, app.graph.libraryStore.load()!!.keptIds)
        hold.countDown()
        assertTrue("Drop ran after the scan", pump { app.graph.libraryStore.load()!!.keptIds.isEmpty() })
        assertTrue(pump { vm.state.value.games.size == 3 })
        assertEquals(setOf("nes/a", "nes/b", "nes/c"), app.graph.libraryStore.load()!!.games.map { it.documentId }.toSet())
        watch.cancel()
    }

    /**
     * Fuzz: Drop them and rescans (quiet and asked) fired in random orders and gaps. Afterwards the file is whole, every kept id is a game
     * in it, and the games on screen are the games in the file. Nothing hangs.
     */
    @Test fun `drop them and rescans in any order leave the file and the screen in step`() {
        val (_, _) = seedKept()
        val vm = started(HomeViewModel(app.graph))
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).also { it.launch { vm.state.collect {} } }
        assertTrue(pump { vm.state.value.games.size == 5 })
        val rnd = java.util.Random(7)
        repeat(60) {
            when (rnd.nextInt(3)) {
                0 -> app.graph.shared.requestDropKept()
                1 -> app.graph.shared.requestRescan()
                else -> vm.rescan()
            }
            pump(rnd.nextLong() and 63) { false }
        }
        assertTrue("settled", pump { vm.state.value.library is LibraryStatus.Ready })
        pump(2_000) { false }
        val file = app.graph.libraryStore.load()!!
        val ids = file.games.map { it.documentId }.toSet()
        assertTrue("kept ids ${file.keptIds} are games in the file $ids", ids.containsAll(file.keptIds))
        assertEquals("the screen shows the file's games", ids, vm.state.value.games.map { it.documentId }.toSet())
        watch.cancel()
    }

    // ================= the ancestor walk, across id styles =================

    private val registry get() = EmulatorRegistry.parse(File("../emulator/src/main/assets/emulators.json").readText())

    /**
     * Differential fuzz: random folder trees under four id styles (a plain id, "primary:" with children "primary:Roms", "primary:Roms" with
     * slashes below it, "raw:/storage/..." with slashes everywhere), random unreadable folders, listings cut part way, a depth limit below the
     * deepest folder. For every game saved from an earlier library the expected answer is worked out from the TREE (the nearest folder the scan
     * listed decides: kept if that listing was cut or failed, replaced if it was read in full), never from the id strings.
     */
    @Test fun `the keep rule agrees with a tree model across id styles`() {
        class Node(val id: String, val name: String, val parent: Node?, val depth: Int) { val kids = ArrayList<Node>(); val games = ArrayList<String>() }
        val styles = listOf<(Node?, String) -> String>(
            { p, n -> if (p == null) "root" else p.id + "/" + n },
            { p, n -> if (p == null) "primary:" else if (p.id.endsWith(":")) p.id + n else p.id + "/" + n },
            { p, n -> if (p == null) "primary:Roms" else p.id + "/" + n },
            { p, n -> if (p == null) "raw:/storage/emulated/0/Roms" else p.id + "/" + n },
        )
        val problems = ArrayList<String>()
        var keptTotal = 0; var replacedTotal = 0
        repeat(120) { round ->
            val rnd = java.util.Random(round.toLong())
            val style = styles[round % styles.size]
            val root = Node(style(null, ""), "root", null, 0)
            val all = arrayListOf(root)
            fun grow(n: Node) {
                if (n.depth >= 7) return
                repeat(rnd.nextInt(4)) { i -> val k = Node(style(n, "f${n.kids.size}"), "f${n.kids.size}", n, n.depth + 1); n.kids += k; all += k; if (rnd.nextInt(10) < 7) grow(k) }
            }
            grow(root)
            val tree = HashMap<String, List<Triple<String, String, Boolean>>>()
            val oldIds = ArrayList<String>(); val nodeOf = HashMap<String, Node>()
            for (n in all) {
                repeat(rnd.nextInt(3)) { g -> val id = if (n.id.endsWith(":")) n.id + "g$g" else n.id + "/g$g"; n.games += id; nodeOf[id] = n }
                tree[n.id] = (n.kids.map { d(it.id, it.name) } + n.games.mapIndexed { i, id -> f(id, "Game$i.nes") }).shuffled(rnd)
            }
            // every game is in the old library, and so are games of folders deleted since (under random folders)
            for (n in all) { oldIds += n.games; repeat(rnd.nextInt(2)) { g -> val id = if (n.id.endsWith(":")) n.id + "gone$g" else n.id + "/gone$g"; oldIds += id; nodeOf[id] = n } }
            val dead = all.drop(1).filter { rnd.nextInt(12) == 0 }.map { it.id }.toSet()
            val cut = all.drop(1).filter { it.id !in dead && tree.getValue(it.id).size > 1 && rnd.nextInt(10) == 0 }.associate { it.id to rnd.nextInt(tree.getValue(it.id).size) }
            Tree7.reset(); Tree7.tree = tree; Tree7.dead = dead; Tree7.cut = cut
            val uri = tree(root.id)
            val r = RomScanner(context.contentResolver, SystemDetector(registry), maxDepth = 5).scan(uri)
            // the model
            val verdict = HashMap<String, Boolean>() // folder id -> true when its listing did not finish (kept), false when whole; absent: never listed
            fun visit(n: Node) {
                if (n.depth > 5) { verdict[n.id] = true; return }
                if (n.id in dead) { verdict[n.id] = true; return }
                val kids = tree.getValue(n.id)
                val stop = cut[n.id]
                verdict[n.id] = stop != null
                kids.forEachIndexed { i, k -> if (stop == null || i < stop) all.firstOrNull { it.id == k.first }?.let { visit(it) } }
            }
            visit(root)
            val old = LibrarySnapshot(uri.toString(), 0, oldIds.map { oldGame(it) })
            val expectedKept = oldIds.filter { id ->
                if (r.games.any { it.documentId == id }) return@filter false
                var n: Node? = nodeOf.getValue(id)
                while (n != null) { verdict[n.id]?.let { return@filter it }; n = n.parent }
                false
            }.toSet()
            val got = app.graph.libraryStore.keepFromIncompleteResult(old, r).keptIds.toSet()
            keptTotal += expectedKept.size; replacedTotal += oldIds.size - expectedKept.size
            if (got != expectedKept) problems += "round $round style ${round % styles.size}: kept wrongly ${got - expectedKept}, missed ${expectedKept - got}"
        }
        assertEquals(emptyList<String>(), problems.take(10))
        assertTrue("the fuzz exercised both answers: kept $keptTotal, replaced $replacedTotal", keptTotal > 100 && replacedTotal > 100)
    }
}
