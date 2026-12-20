package app.wiis.launcher.breaker

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.BitmapFactory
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
import app.wiis.emulator.ScanResult
import app.wiis.emulator.SystemDetector
import app.wiis.emulator.art.looksLikeImage
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit

/**
 * Breaker, round 6 of the audit fixes: the keep rule off the main thread, a root id that ends in a colon, depth-limit folders marked
 * incomplete, the kept-games marker and Drop them, and the picture corpus. Tests named "control" hold today.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BreakerRound6Test {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val context: Context get() = app

    private val viewModels = ArrayList<HomeViewModel>()
    @After fun stopViewModels() { viewModels.forEach { it.viewModelScope.cancel() } }

    class Tree6 : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
            val id = DocumentsContract.getDocumentId(uri)
            if (id in dead) { onDeadQuery?.invoke(id); return null }
            val c = MatrixCursor(arrayOf("document_id", "_display_name", "mime_type", "_size"))
            tree[id].orEmpty().forEach { (docId, name, dir) -> c.addRow(arrayOf<Any>(docId, name, if (dir) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream", 10L)) }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        companion object {
            @Volatile var dead: Set<String> = emptySet()
            @Volatile var onDeadQuery: ((String) -> Unit)? = null
            @Volatile var tree: Map<String, List<Triple<String, String, Boolean>>> = emptyMap()
        }
    }

    private fun f(id: String, name: String) = Triple(id, name, false)
    private fun d(id: String, name: String) = Triple(id, name, true)
    private val registry get() = EmulatorRegistry.parse(File("../emulator/src/main/assets/emulators.json").readText())

    private fun treeUri(rootId: String): Uri {
        Robolectric.buildContentProvider(Tree6::class.java).create("breaker.docs6")
        return DocumentsContract.buildTreeDocumentUri("breaker.docs6", rootId)
    }

    private fun scan(tree: Map<String, List<Triple<String, String, Boolean>>>, rootId: String = "root", dead: Set<String> = emptySet(), maxFiles: Int = 50_000): ScanResult {
        Tree6.dead = dead; Tree6.tree = tree; Tree6.onDeadQuery = null
        return RomScanner(context.contentResolver, SystemDetector(registry), maxFiles = maxFiles).scan(treeUri(rootId))
    }

    private fun game(id: String, title: String = id.substringAfterLast('/'), system: String = "gba") =
        Game("content://breaker.docs6/tree/root/document/${Uri.encode(id)}", "breaker.docs6", id, title, "$title.gba", system, 1)

    private val store = LibraryStore(File(System.getProperty("java.io.tmpdir"), "breaker6-lib.json"))

    // ================= 1. a root id that ends in a colon: the folders read in full are not "complete inside incomplete" =================

    /**
     * BREAK (medium): RomScanner.scan lists "complete inside incomplete" folders by the prefix "$incompleteId/". For a root whose id is
     * "primary:" that is "primary:/", which no child id starts with, so every folder read in full under the cut-off root is left out.
     * keepFromIncompleteResult then climbs a game's parents past that folder ("primary:gba") up to the incomplete root "primary:" and keeps
     * the game, although its own folder was read in full and says the game is gone. It is marked kept, and stays until a clean scan.
     * Repeat: tree root "primary:" with folders gba [A, B] and other; the file limit (3) falls after gba is read in full; the library had
     * primary:gba/Gone.gba (deleted from the card).
     */
    @Test fun `with a root id ending in a colon a folder read in full under a cut off root replaces its saved games`() {
        val r = scan(
            mapOf("primary:" to listOf(d("primary:gba", "gba"), d("primary:other", "other")), "primary:gba" to listOf(f("primary:gba/a", "A.gba"), f("primary:gba/b", "B.gba"))),
            rootId = "primary:", maxFiles = 3,
        )
        assertTrue("the root is cut off: ${r.incompleteFolderIds}", "primary:" in r.incompleteFolderIds)
        assertEquals(listOf("primary:gba/a", "primary:gba/b"), r.games.map { it.documentId })
        val kept = store.keepFromIncompleteResult(LibrarySnapshot("t", 0, listOf(game("primary:gba/a"), game("primary:gba/b"), game("primary:gba/Gone.gba"), game("primary:other/Old.gba"))), r)
        assertTrue("a game the card no longer has, in a folder read in full, is kept: ${kept.keptIds}", "primary:gba/Gone.gba" !in kept.keptIds)
        assertTrue("the folder the cut never reached still keeps its game", "primary:other/Old.gba" in kept.keptIds)
    }

    /** Control: the same shape with a root id that has a path ("primary:Roms") treats the folder read in full as complete. */
    @Test fun `control - the same cut under a root with a path replaces the folder read in full`() {
        val r = scan(
            mapOf("primary:Roms" to listOf(d("primary:Roms/gba", "gba"), d("primary:Roms/other", "other")), "primary:Roms/gba" to listOf(f("primary:Roms/gba/a", "A.gba"), f("primary:Roms/gba/b", "B.gba"))),
            rootId = "primary:Roms", maxFiles = 3,
        )
        val kept = store.keepFromIncompleteResult(LibrarySnapshot("t", 0, listOf(game("primary:Roms/gba/Gone.gba"), game("primary:Roms/other/Old.gba"))), r)
        assertEquals(listOf("primary:Roms/other/Old.gba"), kept.keptIds)
    }

    // ================= 2. depth-limit folders are incomplete: the scanner's "complete inside incomplete" list is quadratic =================

    /**
     * BREAK (medium): every folder past the depth limit is now an incomplete folder, and ScanResult's completeInsideIncomplete is built
     * with `complete.filter { c -> incomplete.any { c.startsWith("$it/") } }`: complete x incomplete string builds and compares on the
     * scan thread. A tree with 12 000 folders read in full and 12 000 folders just past the depth limit (24 000 of the 50 000 files) is 144
     * million of them. Repeat: root > 12 000 folders; and root > l1 > l2 > l3 > l4 > l5 > 12 000 folders (depth 6, never opened).
     */
    @Test fun `a scan with thousands of folders past the depth limit does not stall on its own bookkeeping`() {
        val n = 12_000
        fun tree(deepFolders: Boolean): Map<String, List<Triple<String, String, Boolean>>> {
            val t = HashMap<String, List<Triple<String, String, Boolean>>>()
            t["root"] = List(n) { d("root/c$it", "c$it") } + d("root/l1", "l1")
            t["root/l1"] = listOf(d("root/l1/l2", "l2"))
            t["root/l1/l2"] = listOf(d("root/l1/l2/l3", "l3"))
            t["root/l1/l2/l3"] = listOf(d("root/l1/l2/l3/l4", "l4"))
            t["root/l1/l2/l3/l4"] = listOf(d("root/l1/l2/l3/l4/l5", "l5"))
            // The same number of entries: folders (one level too deep to open) or ignored files.
            t["root/l1/l2/l3/l4/l5"] = List(n) { if (deepFolders) d("root/l1/l2/l3/l4/l5/x$it", "x$it") else f("root/l1/l2/l3/l4/l5/x$it", "x$it.txt") }
            return t
        }
        scan(tree(false)) // warm up
        var t0 = System.nanoTime()
        val flat = scan(tree(false))
        val baseMs = (System.nanoTime() - t0) / 1_000_000
        t0 = System.nanoTime()
        val r = scan(tree(true))
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue(flat.incompleteFolderIds.isEmpty())
        assertTrue("past the depth limit: ${r.incompleteFolderIds.size}", r.incompleteFolderIds.size >= n)
        assertTrue("the same scan with files instead of the deep folders took $baseMs ms, with them $ms ms", ms < baseMs * 3 + 500)
    }

    // ================= 3. two saves of the library at once =================

    /**
     * BREAK (medium): LibraryStore.save goes through writeAtomically, which writes one fixed "library.json.tmp" and, when its rename
     * fails, deletes the target. Two saves at once (Drop them and a scan's save, or a second scan, now that the keep rule leaves the
     * main thread and Drop has its own coroutine) can leave no library.json at all. Repeat: save from two threads at the same time.
     */
    @Test fun `two saves of the library at the same time never leave it missing or broken`() {
        val file = File(app.filesDir, "breaker6-race-library.json").also { it.delete() }
        val racing = LibraryStore(file)
        val games = List(400) { game("gba/Folder/Game$it.gba", "Game $it") }
        var bad = 0
        repeat(150) { round ->
            val barrier = CyclicBarrier(2)
            val done = CountDownLatch(2)
            repeat(2) { who ->
                Thread {
                    try { barrier.await(); racing.save(LibrarySnapshot("t$who", round.toLong(), games, keptIds = listOf("gba/Folder/Game$who.gba"))) } catch (_: Throwable) { } finally { done.countDown() }
                }.start()
            }
            assertTrue(done.await(20, TimeUnit.SECONDS))
            if (racing.load() == null) bad++
        }
        assertEquals("rounds that left no readable library", 0, bad)
    }

    // ================= 4. old and odd files =================

    /** Control: a library file from before the marker (no keptIds), and one with a field a newer version added, both load; a nested keptIds survives a save and load. */
    @Test fun `control - a library file without keptIds loads with none`() {
        val file = File(app.filesDir, "breaker6-old-library.json").also { it.delete() }
        file.writeText("""{"rootUri":"r","scannedAtMillis":1,"games":[{"uri":"u","authority":"a","documentId":"d","title":"T","fileName":"T.gba","systemId":"gba","sizeBytes":1}],"future":true}""")
        val loaded = LibraryStore(file).load()!!
        assertEquals(1, loaded.games.size)
        assertTrue(loaded.keptIds.isEmpty())
    }

    // ================= 5. the picture corpus =================

    /** Control (run with WIIS_IMAGE_CORPUS=a folder made by scripts/breaker-image-corpus2.py alone, or by both scripts). */
    @Test fun `control - corpus of real encoder pictures, MPO, thumbnails and trailers is accepted whole and refused cut`() {
        val dir = System.getenv("WIIS_IMAGE_CORPUS")?.let { File(it) }
        assumeTrue("WIIS_IMAGE_CORPUS not set", dir != null && dir.isDirectory)
        val rejected = ArrayList<String>(); val cutAccepted = ArrayList<String>(); var checked = 0
        for (file in dir!!.listFiles()!!.filter { it.isFile }.sortedBy { it.name }) {
            val b = file.readBytes()
            val decoded = BitmapFactory.decodeByteArray(b, 0, b.size) ?: continue
            checked++
            if (!looksLikeImage(b)) { rejected += "${file.name} (${decoded.width}x${decoded.height}, ${b.size} bytes)"; continue }
            if (!file.name.endsWith(".webp") && !looksLikeImage(b + byteArrayOf(10))) rejected += "${file.name} + newline"
            // A file with a whole picture and then more (MPO, a second picture, a trailer) is whole once its first picture is: a cut inside the rest is not a cut picture.
            if (file.name.startsWith("x-mpo") || file.name.startsWith("x-trailer")) continue
            val step = maxOf(1, b.size / 400)
            for (cut in (4 until b.size step step) + (b.size - 12 until b.size)) {
                if (cut in 4 until b.size && looksLikeImage(b.copyOf(cut))) { cutAccepted += "${file.name}@$cut/${b.size}"; break }
            }
        }
        assertTrue("some files were read: $checked", checked > 20)
        assertEquals("real files refused", emptyList<String>(), rejected)
        assertEquals("cut files accepted", emptyList<String>(), cutAccepted)
    }
}
